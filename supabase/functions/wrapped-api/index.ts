// ============================================================================
// Supabase Edge Function: wrapped-api
//
// Zero-trust backend gateway for Glass Music Wrapped & Continuous Analytics.
// - Cryptographically verifies Firebase RS256 ID Tokens using Google's JWK set.
// - Never trusts client-supplied user IDs, timestamps, or admin flags.
// - Always keeps listening analytics ingestion, session/lifecycle logging,
//   user statistics refresh, and guest-to-user migration active 365 days/year.
// - Strictly gates Wrapped presentation endpoints (`get_my_wrapped`,
//   `get_global_wrapped`, `get_wrapped_history`) against authoritative
//   Asia/Dhaka Yearly (Jan 1..10) & Quarterly Q1/Q2/Q3 (Apr/Jul/Oct 1..7)
//   windows with zero archive / zero Q4 / zero monthly presentation access.
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.45.0";

const SUPABASE_URL = (Deno.env.get("SUPABASE_URL") ?? "https://oobzfsnjhpbcfhmubvgn.supabase.co").replace(/\/+$/, "");
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const WRAPPED_CRON_SECRET = Deno.env.get("WRAPPED_CRON_SECRET") ?? Deno.env.get("NOTIFY_WEBHOOK_SECRET") ?? "";
const FIREBASE_PROJECT_ID = "glass-music-online-55a68";
const FIREBASE_ISSUER = `https://securetoken.google.com/${FIREBASE_PROJECT_ID}`;
const GOOGLE_JWK_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const ADMIN_EMAILS = new Set(["protapbarmon865@gmail.com", "b98072997@gmail.com"]);
const DHAKA_OFFSET_MS = 6 * 60 * 60 * 1000;

interface VerifiedFirebaseUser {
  uid: string;
  email: string | null;
  emailVerified: boolean;
  displayName: string;
  isAdmin: boolean;
}

interface JwkCache {
  keys: Record<string, JsonWebKey>;
  expiresAtMs: number;
}

interface WrappedWindowMeta {
  period_type: "yearly" | "quarterly";
  period_key: string;
  period_year: number;
  period_quarter: number | null;
  period_month: number | null;
  window_start_ms: number;
  window_end_ms: number;
  published_at_ms: number;
  expires_at_ms: number;
  published_at: string;
  expires_at: string;
  is_active: boolean;
}

let jwkCache: JwkCache | null = null;

function dhakaEpochMs(year: number, month: number, day: number, hour = 0, minute = 0, second = 0): number {
  return Date.UTC(year, month - 1, day, hour, minute, second, 0) - DHAKA_OFFSET_MS;
}

function getDhakaParts(epochMs: number): {
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
  second: number;
  isoString: string;
} {
  const d = new Date(epochMs + DHAKA_OFFSET_MS);
  const year = d.getUTCFullYear();
  const month = d.getUTCMonth() + 1;
  const day = d.getUTCDate();
  const hour = d.getUTCHours();
  const minute = d.getUTCMinutes();
  const second = d.getUTCSeconds();
  const pad = (n: number) => String(n).padStart(2, "0");
  return {
    year,
    month,
    day,
    hour,
    minute,
    second,
    isoString: `${year}-${pad(month)}-${pad(day)}T${pad(hour)}:${pad(minute)}:${pad(second)}`,
  };
}

function buildYearlyWindow(recapYear: number, nowMs: number): WrappedWindowMeta {
  const windowStartMs = dhakaEpochMs(recapYear, 1, 1);
  const windowEndMs = dhakaEpochMs(recapYear + 1, 1, 1);
  const publishedAtMs = windowEndMs;
  const expiresAtMs = dhakaEpochMs(recapYear + 1, 1, 11);
  return {
    period_type: "yearly",
    period_key: String(recapYear),
    period_year: recapYear,
    period_quarter: null,
    period_month: null,
    window_start_ms: windowStartMs,
    window_end_ms: windowEndMs,
    published_at_ms: publishedAtMs,
    expires_at_ms: expiresAtMs,
    published_at: new Date(publishedAtMs).toISOString(),
    expires_at: new Date(expiresAtMs).toISOString(),
    is_active: nowMs >= publishedAtMs && nowMs < expiresAtMs,
  };
}

function buildQuarterlyWindow(quarterYear: number, quarter: 1 | 2 | 3, nowMs: number): WrappedWindowMeta {
  const startMonth = (quarter - 1) * 3 + 1;
  const releaseMonth = quarter * 3 + 1;
  const windowStartMs = dhakaEpochMs(quarterYear, startMonth, 1);
  const windowEndMs = dhakaEpochMs(quarterYear, releaseMonth, 1);
  const publishedAtMs = windowEndMs;
  const expiresAtMs = dhakaEpochMs(quarterYear, releaseMonth, 8);
  return {
    period_type: "quarterly",
    period_key: `${quarterYear}-Q${quarter}`,
    period_year: quarterYear,
    period_quarter: quarter,
    period_month: quarter,
    window_start_ms: windowStartMs,
    window_end_ms: windowEndMs,
    published_at_ms: publishedAtMs,
    expires_at_ms: expiresAtMs,
    published_at: new Date(publishedAtMs).toISOString(),
    expires_at: new Date(expiresAtMs).toISOString(),
    is_active: nowMs >= publishedAtMs && nowMs < expiresAtMs,
  };
}

function computePublicationStatus(nowMs: number): {
  timezone: string;
  dhaka_now: string;
  server_now_epoch_ms: number;
  is_any_wrapped_available: boolean;
  active_window: WrappedWindowMeta | null;
  quarterly: WrappedWindowMeta;
  yearly: WrappedWindowMeta;
  monthly: { is_active: boolean; disabled: boolean };
} {
  const parts = getDhakaParts(nowMs);
  const yearly = buildYearlyWindow(parts.year - 1, nowMs);
  const q1 = buildQuarterlyWindow(parts.year, 1, nowMs);
  const q2 = buildQuarterlyWindow(parts.year, 2, nowMs);
  const q3 = buildQuarterlyWindow(parts.year, 3, nowMs);

  const quarterly = q1.is_active
    ? q1
    : q2.is_active
      ? q2
      : q3.is_active
        ? q3
        : parts.month >= 10
          ? q3
          : parts.month >= 7
            ? q2
            : q1;

  const activeWindow = yearly.is_active ? yearly : quarterly.is_active ? quarterly : null;

  return {
    timezone: "Asia/Dhaka",
    dhaka_now: parts.isoString,
    server_now_epoch_ms: nowMs,
    is_any_wrapped_available: Boolean(activeWindow),
    active_window: activeWindow,
    quarterly,
    yearly,
    monthly: { is_active: false, disabled: true },
  };
}

function evaluateWrappedAccess(
  rawPeriodType: unknown,
  periodYear: number,
  rawPeriodSub: number | null,
  nowMs: number,
):
  | { allowed: true; window: WrappedWindowMeta }
  | {
    allowed: false;
    status: number;
    code: string;
    expired: boolean;
    error: string;
    server_now_epoch_ms: number;
  } {
  const periodType = typeof rawPeriodType === "string" ? rawPeriodType.trim().toLowerCase() : "";
  if (periodType === "monthly") {
    return {
      allowed: false,
      status: 410,
      code: "WRAPPED_PERIOD_DISABLED",
      expired: true,
      error: "Monthly Wrapped has been replaced by Quarterly (Q1-Q3) and Yearly Wrapped.",
      server_now_epoch_ms: nowMs,
    };
  }
  if (periodType === "yearly") {
    const win = buildYearlyWindow(periodYear, nowMs);
    if (win.is_active) {
      return { allowed: true, window: win };
    }
    const expired = nowMs >= win.expires_at_ms;
    return {
      allowed: false,
      status: expired ? 410 : 403,
      code: expired ? "WRAPPED_EXPIRED" : "WRAPPED_NOT_AVAILABLE",
      expired,
      error: expired
        ? `${win.period_key} Yearly Wrapped expired on Jan 11 (Asia/Dhaka) and is no longer available.`
        : `${win.period_key} Yearly Wrapped is only available Jan 1-10 ${periodYear + 1} (Asia/Dhaka).`,
      server_now_epoch_ms: nowMs,
    };
  }
  if (periodType === "quarterly") {
    if (rawPeriodSub === 4) {
      return {
        allowed: false,
        status: 403,
        code: "WRAPPED_Q4_DISABLED",
        expired: false,
        error: "Q4 does not have a separate Quarterly Wrapped. Full-year Wrapped opens Jan 1-10 (Asia/Dhaka).",
        server_now_epoch_ms: nowMs,
      };
    }
    if (rawPeriodSub !== 1 && rawPeriodSub !== 2 && rawPeriodSub !== 3) {
      return {
        allowed: false,
        status: 400,
        code: "INVALID_QUARTER",
        expired: false,
        error: "Quarterly Wrapped only supports Q1, Q2, and Q3.",
        server_now_epoch_ms: nowMs,
      };
    }
    const win = buildQuarterlyWindow(periodYear, rawPeriodSub, nowMs);
    if (win.is_active) {
      return { allowed: true, window: win };
    }
    const expired = nowMs >= win.expires_at_ms;
    return {
      allowed: false,
      status: expired ? 410 : 403,
      code: expired ? "WRAPPED_EXPIRED" : "WRAPPED_NOT_AVAILABLE",
      expired,
      error: expired
        ? `${win.period_key} Wrapped has expired and is no longer available.`
        : `${win.period_key} Wrapped is not currently open.`,
      server_now_epoch_ms: nowMs,
    };
  }
  return {
    allowed: false,
    status: 400,
    code: "INVALID_PERIOD_TYPE",
    expired: false,
    error: `Unsupported period_type: ${String(rawPeriodType ?? "")}`,
    server_now_epoch_ms: nowMs,
  };
}

function corsHeaders(): Record<string, string> {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-firebase-auth, x-cron-secret",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Content-Type": "application/json; charset=utf-8",
  };
}

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  const payload = body.server_now_epoch_ms === undefined
    ? { ...body, server_now_epoch_ms: Date.now(), timezone: "Asia/Dhaka" }
    : body;
  return new Response(JSON.stringify(payload), {
    status,
    headers: corsHeaders(),
  });
}

function constantTimeEquals(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function base64UrlToBytes(b64u: string): Uint8Array {
  const padded = b64u.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (b64u.length % 4)) % 4);
  const raw = atob(padded);
  const bytes = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) {
    bytes[i] = raw.charCodeAt(i);
  }
  return bytes;
}

async function getGoogleJwks(): Promise<Record<string, JsonWebKey>> {
  const now = Date.now();
  if (jwkCache && now < jwkCache.expiresAtMs) {
    return jwkCache.keys;
  }
  const resp = await fetch(GOOGLE_JWK_URL);
  if (!resp.ok) {
    throw new Error(`Failed to fetch Google Firebase JWKs: HTTP ${resp.status}`);
  }
  const cc = resp.headers.get("cache-control") ?? "";
  const match = cc.match(/max-age=(\d+)/i);
  const maxAgeSec = match ? Math.max(60, Number(match[1])) : 3600;
  const data = await resp.json() as { keys?: Array<JsonWebKey & { kid?: string }> };
  const mapped: Record<string, JsonWebKey> = {};
  for (const k of data.keys ?? []) {
    if (k.kid) mapped[k.kid] = k;
  }
  jwkCache = {
    keys: mapped,
    expiresAtMs: now + maxAgeSec * 1000,
  };
  return mapped;
}

async function verifyFirebaseIdToken(token: string): Promise<VerifiedFirebaseUser> {
  const parts = token.trim().split(".");
  if (parts.length !== 3) {
    throw new Error("Invalid authentication token structure");
  }
  const [headerB64, payloadB64, sigB64] = parts;
  const header = JSON.parse(new TextDecoder().decode(base64UrlToBytes(headerB64))) as {
    alg?: string;
    kid?: string;
  };
  if (header.alg !== "RS256" || !header.kid) {
    throw new Error("Unsupported token algorithm or missing key ID");
  }

  const jwks = await getGoogleJwks();
  let jwk = jwks[header.kid];
  if (!jwk) {
    jwkCache = null;
    const refreshed = await getGoogleJwks();
    jwk = refreshed[header.kid];
  }
  if (!jwk) {
    throw new Error("Signing key not recognized");
  }

  const cryptoKey = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"],
  );
  const signingInput = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const signatureBytes = base64UrlToBytes(sigB64);
  const verified = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    signatureBytes,
    signingInput,
  );
  if (!verified) {
    throw new Error("Invalid token signature");
  }

  const payload = JSON.parse(new TextDecoder().decode(base64UrlToBytes(payloadB64))) as Record<string, unknown>;
  const nowSec = Math.floor(Date.now() / 1000);
  if (payload.aud !== FIREBASE_PROJECT_ID) {
    throw new Error("Token audience mismatch");
  }
  if (payload.iss !== FIREBASE_ISSUER) {
    throw new Error("Token issuer mismatch");
  }
  if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
    throw new Error("Token expired");
  }
  if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) {
    throw new Error("Invalid token issue time");
  }
  const sub = typeof payload.sub === "string" ? payload.sub.trim() : "";
  if (!sub || sub.length > 128) {
    throw new Error("Missing subject claim");
  }

  const email = typeof payload.email === "string" ? payload.email.trim() : null;
  const emailVerified = payload.email_verified === true;
  const hasAdminClaim = payload.admin === true;
  const isAdmin = hasAdminClaim || (email !== null && emailVerified && ADMIN_EMAILS.has(email.toLowerCase()));
  const displayName = typeof payload.name === "string" && payload.name.trim().length > 0
    ? payload.name.trim()
    : (email ? email.split("@")[0] : "Glass Listener");

  return {
    uid: sub,
    email,
    emailVerified,
    displayName,
    isAdmin,
  };
}

function isServiceOrCronAuthorized(req: Request): boolean {
  const cronSecret = req.headers.get("x-cron-secret") ?? "";
  if (WRAPPED_CRON_SECRET && constantTimeEquals(cronSecret, WRAPPED_CRON_SECRET)) {
    return true;
  }
  const auth = req.headers.get("authorization") ?? "";
  const bearer = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
  if (SUPABASE_SERVICE_ROLE_KEY && constantTimeEquals(bearer, SUPABASE_SERVICE_ROLE_KEY)) {
    return true;
  }
  return false;
}

async function getOptionalVerifiedUser(req: Request): Promise<VerifiedFirebaseUser | null> {
  const firebaseToken = req.headers.get("x-firebase-auth")?.trim() ?? "";
  if (!firebaseToken) return null;
  return await verifyFirebaseIdToken(firebaseToken);
}

function parseOptionalSubPeriod(body: Record<string, unknown>): number | null {
  const raw = body.period_quarter !== undefined && body.period_quarter !== null
    ? body.period_quarter
    : body.period_month;
  if (raw === undefined || raw === null) return null;
  const num = Number(raw);
  return Number.isInteger(num) ? num : NaN;
}

serve(async (req: Request): Promise<Response> => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders() });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }
  if (!SUPABASE_SERVICE_ROLE_KEY) {
    return jsonResponse({ error: "Server configuration incomplete" }, 500);
  }

  try {
    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const body = await req.json().catch(() => ({})) as Record<string, unknown>;
    const action = typeof body.action === "string" ? body.action.trim() : "";
    const nowMs = Date.now();

    if (action === "get_publication_status") {
      // Query DB clock RPC when available, while falling back/normalizing to authoritative server clock
      const { data } = await supabase.rpc("wrapped_get_publication_status");
      const computed = computePublicationStatus(nowMs);
      const dbObj = (data && typeof data === "object") ? (data as Record<string, unknown>) : null;
      const serverNowMs = typeof dbObj?.server_now_epoch_ms === "number"
        ? dbObj.server_now_epoch_ms
        : computed.server_now_epoch_ms;
      const authoritative = computePublicationStatus(serverNowMs);
      return jsonResponse({
        ok: true,
        server_now_epoch_ms: authoritative.server_now_epoch_ms,
        timezone: "Asia/Dhaka",
        status: authoritative,
      });
    }

    if (action === "ensure_due_wrapped") {
      let authorized = isServiceOrCronAuthorized(req);
      if (!authorized) {
        const user = await getOptionalVerifiedUser(req);
        authorized = Boolean(user?.isAdmin);
      }
      if (!authorized) {
        return jsonResponse({ error: "Unauthorized" }, 401);
      }
      const { data, error } = await supabase.rpc("run_due_wrapped_jobs", {
        p_triggered_by: "wrapped_api",
      });
      if (error) return jsonResponse({ error: error.message }, 500);
      return jsonResponse({ ok: true, result: data });
    }

    if (action === "get_global_wrapped") {
      const periodYear = Number(body.period_year);
      const periodSub = parseOptionalSubPeriod(body);
      if (!Number.isInteger(periodYear) || periodYear < 2020 || periodYear > 2100) {
        return jsonResponse({ error: "Invalid period_year" }, 400);
      }
      const access = evaluateWrappedAccess(body.period_type, periodYear, periodSub, nowMs);
      if (!access.allowed) {
        return jsonResponse(
          {
            ok: false,
            available: false,
            expired: access.expired,
            code: access.code,
            error: access.error,
            server_now_epoch_ms: access.server_now_epoch_ms,
            timezone: "Asia/Dhaka",
          },
          access.status,
        );
      }

      const { data, error } = await supabase.rpc("generate_global_wrapped", {
        p_period_type: access.window.period_type,
        p_period_year: access.window.period_year,
        p_period_month: access.window.period_quarter,
        p_force_recompute: false,
      });
      if (error) return jsonResponse({ error: error.message }, 500);
      return jsonResponse({
        ok: true,
        available: true,
        server_now_epoch_ms: nowMs,
        timezone: "Asia/Dhaka",
        snapshot: data,
      });
    }

    // All remaining routes require a cryptographically verified Firebase user
    const firebaseToken = req.headers.get("x-firebase-auth")?.trim() ?? "";
    if (!firebaseToken) {
      return jsonResponse({ error: "Authentication required" }, 401);
    }
    const verifiedUser = await verifyFirebaseIdToken(firebaseToken);

    if (action === "sync_events") {
      const events = Array.isArray(body.events) ? body.events.slice(0, 100) : [];
      console.log(`[WRAPPED_PIPELINE] sync_events start count=${events.length} isAdmin=${verifiedUser.isAdmin}`);
      const { data, error } = await supabase.rpc("record_listening_events_batch", {
        p_user_id: verifiedUser.uid,
        p_display_name: verifiedUser.displayName,
        p_is_admin: verifiedUser.isAdmin,
        p_events: events,
      });
      if (error) {
        console.error(`[WRAPPED_PIPELINE] sync_events rpc error: ${error.message}`);
        return jsonResponse({ error: error.message }, 500);
      }
      console.log(`[WRAPPED_PIPELINE] sync_events done result=${JSON.stringify(data ?? {})}`);
      return jsonResponse({ ok: true, result: data });
    }

    if (action === "migrate_guest_events") {
      const guestUserId = typeof body.guest_user_id === "string" ? body.guest_user_id.trim() : "";
      if (!guestUserId || guestUserId.length > 128) {
        return jsonResponse({ error: "Invalid guest_user_id" }, 400);
      }
      const events = Array.isArray(body.events) ? body.events.slice(0, 200) : [];
      console.log(`[WRAPPED_PIPELINE] migrate_guest_events guest=${guestUserId} count=${events.length}`);
      const { data, error } = await supabase.rpc("migrate_guest_listening_events", {
        p_user_id: verifiedUser.uid,
        p_guest_user_id: guestUserId,
        p_display_name: verifiedUser.displayName,
        p_is_admin: verifiedUser.isAdmin,
        p_events: events,
      });
      if (error) {
        console.error(`[WRAPPED_PIPELINE] migrate_guest_events rpc error: ${error.message}`);
        return jsonResponse({ error: error.message }, 500);
      }
      console.log(`[WRAPPED_PIPELINE] migrate_guest_events done result=${JSON.stringify(data ?? {})}`);
      return jsonResponse({ ok: true, result: data });
    }

    if (action === "get_my_wrapped") {
      const periodYear = Number(body.period_year);
      const periodSub = parseOptionalSubPeriod(body);
      const forcePersonal = body.force === true;
      const forceGlobal = body.force === true && verifiedUser.isAdmin;

      if (!Number.isInteger(periodYear) || periodYear < 2020 || periodYear > 2100) {
        return jsonResponse({ error: "Invalid period_year" }, 400);
      }

      const access = evaluateWrappedAccess(body.period_type, periodYear, periodSub, nowMs);
      if (!access.allowed) {
        return jsonResponse(
          {
            ok: false,
            available: false,
            expired: access.expired,
            code: access.code,
            error: access.error,
            server_now_epoch_ms: access.server_now_epoch_ms,
            timezone: "Asia/Dhaka",
          },
          access.status,
        );
      }

      if (forcePersonal) {
        const refreshRes = await supabase.rpc("refresh_user_listening_statistics", {
          p_user_id: verifiedUser.uid,
        });
        if (refreshRes.error) {
          console.warn(`[WRAPPED_PIPELINE] refresh_user_listening_statistics warning: ${refreshRes.error.message}`);
        }
      }

      const periodType = access.window.period_type;
      const periodQuarter = access.window.period_quarter;

      const [personalRes, globalRes, twinRes] = await Promise.all([
        supabase.rpc("generate_personal_wrapped", {
          p_user_id: verifiedUser.uid,
          p_period_type: periodType,
          p_period_year: access.window.period_year,
          p_period_month: periodQuarter,
          p_force_recompute: forcePersonal,
        }),
        supabase.rpc("generate_global_wrapped", {
          p_period_type: periodType,
          p_period_year: access.window.period_year,
          p_period_month: periodQuarter,
          p_force_recompute: forceGlobal,
        }),
        supabase.rpc("get_anonymous_audio_twin", {
          p_user_id: verifiedUser.uid,
          p_period_type: periodType,
          p_period_year: access.window.period_year,
          p_period_month: periodQuarter,
        }),
      ]);

      if (personalRes.error) {
        console.error(`[WRAPPED_PIPELINE] generate_personal_wrapped error: ${personalRes.error.message}`);
        return jsonResponse({ error: personalRes.error.message }, 500);
      }
      if (twinRes.error) {
        console.warn(`[WRAPPED_PIPELINE] get_anonymous_audio_twin warning: ${twinRes.error.message}`);
      }
      const periodKey = access.window.period_key;

      const itemsRes = await supabase
        .from("personal_wrapped_items")
        .select("id, item_type, item_rank, song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms")
        .eq("user_id", verifiedUser.uid)
        .eq("period_type", periodType)
        .eq("period_key", periodKey)
        .order("item_type", { ascending: true })
        .order("item_rank", { ascending: true });

      if (itemsRes.error) {
        console.warn(`[WRAPPED_PIPELINE] personal_wrapped_items select warning: ${itemsRes.error.message}`);
      }

      return jsonResponse({
        ok: true,
        available: true,
        server_now_epoch_ms: nowMs,
        timezone: "Asia/Dhaka",
        personal_snapshot: personalRes.data,
        items: itemsRes.error ? [] : (itemsRes.data ?? []),
        global_snapshot: globalRes.error ? null : globalRes.data,
        audio_twin: twinRes.error ? null : twinRes.data,
      });
    }

    if (action === "get_wrapped_history") {
      // Zero-archive policy: never serve expired or archived Wrapped snapshots.
      // Return only the currently active window if one is open right now; otherwise empty.
      const pubStatus = computePublicationStatus(nowMs);
      const active = pubStatus.active_window;
      if (!active) {
        return jsonResponse({
          ok: true,
          available: false,
          expired: false,
          code: "WRAPPED_NOT_AVAILABLE",
          server_now_epoch_ms: nowMs,
          timezone: "Asia/Dhaka",
          personal_snapshots: [],
          global_snapshots: [],
        });
      }

      const [personalActive, globalActive] = await Promise.all([
        supabase
          .from("personal_wrapped_snapshots")
          .select("*")
          .eq("user_id", verifiedUser.uid)
          .eq("period_type", active.period_type)
          .eq("period_key", active.period_key),
        supabase
          .from("global_wrapped_snapshots")
          .select("*")
          .eq("period_type", active.period_type)
          .eq("period_key", active.period_key),
      ]);

      if (personalActive.error) return jsonResponse({ error: personalActive.error.message }, 500);
      if (globalActive.error) return jsonResponse({ error: globalActive.error.message }, 500);
      return jsonResponse({
        ok: true,
        available: true,
        server_now_epoch_ms: nowMs,
        timezone: "Asia/Dhaka",
        personal_snapshots: personalActive.data ?? [],
        global_snapshots: globalActive.data ?? [],
      });
    }

    if (action === "get_my_sync_diagnostics") {
      const [
        sessionsRes,
        eventsRes,
        snapshotsRes,
        daysRes,
        hourlyRes,
        songsRes,
        artistsRes,
        albumsRes,
        genresRes,
      ] = await Promise.all([
        supabase.from("listening_sessions").select("session_id", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("listening_events").select("event_id", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("personal_wrapped_snapshots").select("id", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_daily_statistics").select("stat_date", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_hourly_statistics").select("dhaka_hour", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_song_statistics").select("song_id", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_artist_statistics").select("artist_key", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_album_statistics").select("album_key", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
        supabase.from("user_genre_statistics").select("genre_key", { count: "exact", head: true }).eq("user_id", verifiedUser.uid),
      ]);
      return jsonResponse({
        ok: true,
        user_counts: {
          listening_sessions: sessionsRes.count ?? 0,
          listening_events: eventsRes.count ?? 0,
          personal_wrapped_snapshots: snapshotsRes.count ?? 0,
          active_days: daysRes.count ?? 0,
          user_daily_statistics: daysRes.count ?? 0,
          user_hourly_statistics: hourlyRes.count ?? 0,
          user_song_statistics: songsRes.count ?? 0,
          user_artist_statistics: artistsRes.count ?? 0,
          user_album_statistics: albumsRes.count ?? 0,
          user_genre_statistics: genresRes.count ?? 0,
        },
      });
    }

    if (action === "admin_wrapped_diagnostics") {
      if (!verifiedUser.isAdmin) {
        return jsonResponse({ error: "Forbidden" }, 403);
      }
      const [
        sessionsRes,
        eventsRes,
        logsRes,
        personalRes,
        itemsRes,
        globalRes,
        dailyRes,
        hourlyRes,
        songsRes,
        artistsRes,
        albumsRes,
        genresRes,
        jobsRes,
      ] = await Promise.all([
        supabase.from("listening_sessions").select("session_id", { count: "exact", head: true }),
        supabase.from("listening_events").select("event_id", { count: "exact", head: true }),
        supabase.from("listening_lifecycle_logs").select("log_id", { count: "exact", head: true }),
        supabase.from("personal_wrapped_snapshots").select("id", { count: "exact", head: true }),
        supabase.from("personal_wrapped_items").select("id", { count: "exact", head: true }),
        supabase.from("global_wrapped_snapshots").select("id", { count: "exact", head: true }),
        supabase.from("user_daily_statistics").select("user_id", { count: "exact", head: true }),
        supabase.from("user_hourly_statistics").select("user_id", { count: "exact", head: true }),
        supabase.from("user_song_statistics").select("user_id", { count: "exact", head: true }),
        supabase.from("user_artist_statistics").select("user_id", { count: "exact", head: true }),
        supabase.from("user_album_statistics").select("user_id", { count: "exact", head: true }),
        supabase.from("user_genre_statistics").select("user_id", { count: "exact", head: true }),
        supabase
          .from("wrapped_job_runs")
          .select("id, job_name, period_type, period_key, triggered_by, status, processed_users, details, started_at, completed_at")
          .order("started_at", { ascending: false })
          .limit(10),
      ]);
      return jsonResponse({
        ok: true,
        counts: {
          listening_sessions: sessionsRes.count ?? 0,
          listening_events: eventsRes.count ?? 0,
          listening_lifecycle_logs: logsRes.count ?? 0,
          personal_wrapped_snapshots: personalRes.count ?? 0,
          personal_wrapped_items: itemsRes.count ?? 0,
          global_wrapped_snapshots: globalRes.count ?? 0,
          user_daily_statistics: dailyRes.count ?? 0,
          user_hourly_statistics: hourlyRes.count ?? 0,
          user_song_statistics: songsRes.count ?? 0,
          user_artist_statistics: artistsRes.count ?? 0,
          user_album_statistics: albumsRes.count ?? 0,
          user_genre_statistics: genresRes.count ?? 0,
        },
        recent_jobs: jobsRes.error ? [] : (jobsRes.data ?? []),
      });
    }

    if (action === "admin_settings") {
      if (!verifiedUser.isAdmin) {
        return jsonResponse({ error: "Forbidden" }, 403);
      }
      const mode = typeof body.mode === "string" ? body.mode : "get";
      if (mode === "update") {
        const patch: Record<string, unknown> = {};
        if (typeof body.exclude_admin_from_global === "boolean") {
          patch.exclude_admin_from_global = body.exclude_admin_from_global;
        }
        if (typeof body.min_global_listeners === "number" && Number.isInteger(body.min_global_listeners) && body.min_global_listeners >= 1) {
          patch.min_global_listeners = body.min_global_listeners;
        }
        if (Object.keys(patch).length > 0) {
          const { error: updErr } = await supabase
            .from("wrapped_settings")
            .update(patch)
            .eq("id", 1);
          if (updErr) return jsonResponse({ error: updErr.message }, 500);
        }
      }
      const { data: settingsData, error: selErr } = await supabase
        .from("wrapped_settings")
        .select("*")
        .eq("id", 1)
        .single();
      if (selErr) return jsonResponse({ error: selErr.message }, 500);
      return jsonResponse({ ok: true, settings: settingsData });
    }

    return jsonResponse({ error: `Unknown action: ${action}` }, 400);
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err);
    const status = message.toLowerCase().includes("token") || message.toLowerCase().includes("auth") ? 401 : 500;
    return jsonResponse({ error: message }, status);
  }
});
