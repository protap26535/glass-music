// ============================================================================
// Supabase Edge Function: notify-new-song
//
// Securely dispatches Firebase Cloud Messaging (FCM HTTP v1) push notifications
// to topic "all_users" when a new song is published in public.songs.
//
// Supported Invocation Payloads:
// 1. Async trigger / direct dispatch:
//    { "event_id": "<uuid>", "song_id": "<uuid>" }
// 2. Supabase Database Webhook on public.songs or public.song_notification_events:
//    { "type": "INSERT"|"UPDATE", "table": "songs"|"song_notification_events", "record": {...}, "old_record": {...} }
// 3. Safe background retry of pending/failed outbox rows:
//    { "mode": "retry_pending", "limit": 10 }
//
// Required Supabase Edge Function Secrets:
//   - SUPABASE_URL                  (provided automatically by Supabase)
//   - SUPABASE_SERVICE_ROLE_KEY     (provided automatically by Supabase)
//   - NOTIFY_WEBHOOK_SECRET         (random secret matching Vault secret 'notify_webhook_secret')
//   - FIREBASE_SERVICE_ACCOUNT_JSON (full Firebase Service Account JSON string)
//     OR separate: FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL, FIREBASE_PRIVATE_KEY
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts";

const SUPABASE_URL = (Deno.env.get("SUPABASE_URL") ?? "https://oobzfsnjhpbcfhmubvgn.supabase.co").replace(/\/+$/, "");
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const NOTIFY_WEBHOOK_SECRET = Deno.env.get("NOTIFY_WEBHOOK_SECRET") ?? "";
const EXPECTED_FIREBASE_PROJECT_ID = "glass-music-online-55a68";
const TOPIC_ALL_USERS = "all_users";
const NEW_MUSIC_CHANNEL_ID = "new_music_alerts";
const MAX_RETRY_ATTEMPTS = 5;
const STALE_PROCESSING_MS = 2 * 60 * 1000;

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

interface OutboxEvent {
  id: string;
  song_id: string;
  song_title: string;
  artist_name: string;
  cover_url: string | null;
  notification_type: string;
  topic: string;
  published_at?: string | null;
  status: string;
  attempts: number;
  last_attempt_at: string | null;
}

interface SongRow {
  id: string;
  title: string | null;
  artist: string | null;
  cover_url: string | null;
  is_published: boolean | null;
  created_at?: string | null;
  updated_at?: string | null;
}

function constantTimeEquals(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function isAuthorizedRequest(req: Request): boolean {
  const webhookHeader = req.headers.get("x-webhook-secret") ?? "";
  if (NOTIFY_WEBHOOK_SECRET && constantTimeEquals(webhookHeader, NOTIFY_WEBHOOK_SECRET)) {
    return true;
  }
  const authHeader = req.headers.get("authorization") ?? "";
  const bearerToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
  if (SUPABASE_SERVICE_ROLE_KEY && constantTimeEquals(bearerToken, SUPABASE_SERVICE_ROLE_KEY)) {
    return true;
  }
  return false;
}

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}

function getFirebaseServiceAccount(): ServiceAccount {
  const rawJson = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (rawJson && rawJson.trim().length > 0) {
    const parsed = JSON.parse(rawJson);
    if (!parsed.project_id || !parsed.client_email || !parsed.private_key) {
      throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON missing required fields (project_id, client_email, private_key).");
    }
    return {
      project_id: String(parsed.project_id).trim(),
      client_email: String(parsed.client_email).trim(),
      private_key: String(parsed.private_key).replace(/\\n/g, "\n"),
    };
  }

  const project_id = (Deno.env.get("FIREBASE_PROJECT_ID") ?? "").trim();
  const client_email = (Deno.env.get("FIREBASE_CLIENT_EMAIL") ?? "").trim();
  const private_key = (Deno.env.get("FIREBASE_PRIVATE_KEY") ?? "").replace(/\\n/g, "\n");
  if (!project_id || !client_email || !private_key) {
    throw new Error("Firebase Service Account credentials are not configured in Edge Function Secrets.");
  }
  return { project_id, client_email, private_key };
}

function base64UrlEncodeBytes(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlEncodeJson(obj: Record<string, unknown>): string {
  return base64UrlEncodeBytes(new TextEncoder().encode(JSON.stringify(obj)));
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  if (pem.includes("BEGIN RSA PRIVATE KEY")) {
    throw new Error("Unsupported RSA PKCS#1 private key header; provide Firebase Service Account PKCS#8 PRIVATE KEY.");
  }
  const normalized = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  if (!normalized) {
    throw new Error("Firebase service account private_key is empty after PEM normalization.");
  }
  const binary = atob(normalized);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getFirebaseAccessToken(sa: ServiceAccount): Promise<string> {
  console.log(`[GlassMusicFCM] Requesting OAuth2 access token for project=${sa.project_id}, client=${sa.client_email}`);
  const nowSec = Math.floor(Date.now() / 1000);
  const header = base64UrlEncodeJson({ alg: "RS256", typ: "JWT" });
  const claimSet = base64UrlEncodeJson({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: nowSec,
    exp: nowSec + 3600,
  });

  const unsignedJwt = `${header}.${claimSet}`;
  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );

  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    new TextEncoder().encode(unsignedJwt),
  );
  const assertion = `${unsignedJwt}.${base64UrlEncodeBytes(new Uint8Array(signature))}`;

  const tokenRes = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });

  const tokenJson = await tokenRes.json();
  if (!tokenRes.ok || !tokenJson.access_token) {
    console.error(`[GlassMusicFCM] OAuth2 token exchange failed HTTP ${tokenRes.status}`);
    throw new Error(`OAuth2 token exchange failed (${tokenRes.status}): ${JSON.stringify(tokenJson)}`);
  }
  console.log(`[GlassMusicFCM] OAuth2 access token acquired successfully (project=${sa.project_id})`);
  return String(tokenJson.access_token);
}

async function supabaseRest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${path}`, {
    ...init,
    headers: {
      "apikey": SUPABASE_SERVICE_ROLE_KEY,
      "Authorization": `Bearer ${SUPABASE_SERVICE_ROLE_KEY}`,
      "Content-Type": "application/json",
      ...(init.headers ?? {}),
    },
  });

  const text = await res.text();
  if (!res.ok) {
    throw new Error(`Supabase REST ${path} failed (${res.status}): ${text}`);
  }
  return text ? (JSON.parse(text) as T) : ([] as unknown as T);
}

async function fetchSongById(songId: string): Promise<SongRow | null> {
  const rows = await supabaseRest<SongRow[]>(
    `songs?id=eq.${encodeURIComponent(songId)}&select=*&limit=1`,
  );
  return rows.length > 0 ? rows[0] : null;
}

async function fetchOutboxEventById(eventId: string): Promise<OutboxEvent | null> {
  const rows = await supabaseRest<OutboxEvent[]>(
    `song_notification_events?id=eq.${encodeURIComponent(eventId)}&select=*&limit=1`,
  );
  return rows.length > 0 ? rows[0] : null;
}

async function ensureOutboxEvent(song: SongRow): Promise<OutboxEvent | null> {
  const songTitle = (song.title ?? "").trim() || "New Track";
  const artistName = (song.artist ?? "").trim() || "Glass Music Artist";
  const coverUrl = song.cover_url && song.cover_url.trim().length > 0 ? song.cover_url.trim() : null;
  const publishedAt = (song.updated_at ?? song.created_at ?? "").trim() || new Date().toISOString();

  await supabaseRest(
    "song_notification_events?on_conflict=song_id",
    {
      method: "POST",
      headers: { "Prefer": "resolution=ignore-duplicates,return=minimal" },
      body: JSON.stringify({
        song_id: song.id,
        song_title: songTitle,
        artist_name: artistName,
        cover_url: coverUrl,
        notification_type: "new_song",
        topic: TOPIC_ALL_USERS,
        published_at: publishedAt,
        idempotency_key: `new_song:${song.id}`,
        status: "pending",
      }),
    },
  );

  const rows = await supabaseRest<OutboxEvent[]>(
    `song_notification_events?song_id=eq.${encodeURIComponent(song.id)}&select=*&limit=1`,
  );
  return rows.length > 0 ? rows[0] : null;
}

async function claimEventForDelivery(event: OutboxEvent): Promise<OutboxEvent | null> {
  if (event.status === "sent" || event.status === "cancelled") {
    return null;
  }
  if (event.attempts >= MAX_RETRY_ATTEMPTS) {
    return null;
  }
  if (event.status === "processing" && event.last_attempt_at) {
    const elapsed = Date.now() - Date.parse(event.last_attempt_at);
    if (!Number.isNaN(elapsed) && elapsed < STALE_PROCESSING_MS) {
      return null;
    }
  }

  const nextAttempts = (event.attempts ?? 0) + 1;
  const filter = event.status === "processing"
    ? `id=eq.${encodeURIComponent(event.id)}&status=eq.processing&attempts=eq.${event.attempts}`
    : `id=eq.${encodeURIComponent(event.id)}&status=in.(pending,failed)&attempts=eq.${event.attempts}`;

  const updated = await supabaseRest<OutboxEvent[]>(
    `song_notification_events?${filter}`,
    {
      method: "PATCH",
      headers: { "Prefer": "return=representation" },
      body: JSON.stringify({
        status: "processing",
        attempts: nextAttempts,
        last_attempt_at: new Date().toISOString(),
        updated_at: new Date().toISOString(),
      }),
    },
  );

  return updated.length > 0 ? updated[0] : null;
}

async function recordDeliveryOutcome(params: {
  eventId: string;
  songId: string;
  attemptNumber: number;
  status: "sent" | "failed" | "cancelled";
  httpStatus: number | null;
  fcmMessageId: string | null;
  errorMessage: string | null;
  responsePayload: unknown;
}) {
  const nowIso = new Date().toISOString();
  await supabaseRest(
    `song_notification_events?id=eq.${encodeURIComponent(params.eventId)}`,
    {
      method: "PATCH",
      headers: { "Prefer": "return=minimal" },
      body: JSON.stringify({
        status: params.status,
        http_status: params.httpStatus,
        fcm_message_id: params.fcmMessageId,
        last_error: params.errorMessage,
        response_payload: params.responsePayload ?? null,
        sent_at: params.status === "sent" ? nowIso : null,
        updated_at: nowIso,
      }),
    },
  );

  await supabaseRest(
    "song_notification_delivery_logs",
    {
      method: "POST",
      headers: { "Prefer": "return=minimal" },
      body: JSON.stringify({
        event_id: params.eventId,
        song_id: params.songId,
        attempt_number: params.attemptNumber,
        status: params.status === "cancelled" ? "skipped" : params.status,
        http_status: params.httpStatus,
        fcm_message_id: params.fcmMessageId,
        error_message: params.errorMessage,
        response_payload: params.responsePayload ?? null,
      }),
    },
  );
}

async function sendDirectDiagnosticFcmTest(body: Record<string, unknown>): Promise<{ status: number; payload: Record<string, unknown> }> {
  const dryRun = body.dry_run === true;
  const topic = typeof body.topic === "string" && body.topic.trim().length > 0
    ? body.topic.trim()
    : TOPIC_ALL_USERS;
  const title = typeof body.title === "string" && body.title.trim().length > 0
    ? body.title.trim()
    : "Glass Music Notification Test";
  const messageBody = typeof body.body === "string" && body.body.trim().length > 0
    ? body.body.trim()
    : "Diagnostic FCM HTTP v1 topic delivery check for Glass Music.";
  const songId = typeof body.song_id === "string" && body.song_id.trim().length > 0
    ? body.song_id.trim()
    : "";

  console.log(`[GlassMusicFCM] [GlassMusicTopic] Starting direct backend FCM test (topic=${topic}, dryRun=${dryRun})`);
  const sa = getFirebaseServiceAccount();
  const projectMatches = sa.project_id === EXPECTED_FIREBASE_PROJECT_ID;
  const accessToken = await getFirebaseAccessToken(sa);

  const fcmMessage: Record<string, unknown> = {
    topic,
    notification: {
      title,
      body: messageBody,
    },
    data: {
      notification_type: songId ? "new_song" : "diagnostic_test",
      diagnostic_test: "true",
      ...(songId ? { song_id: songId } : {}),
    },
    android: {
      priority: "HIGH",
      notification: {
        channel_id: NEW_MUSIC_CHANNEL_ID,
        icon: "ic_notification",
        color: "#6200EE",
        default_sound: true,
      },
    },
  };

  const fcmRes = await fetch(
    `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(sa.project_id)}/messages:send`,
    {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${accessToken}`,
        "Content-Type": "application/json; charset=utf-8",
      },
      body: JSON.stringify({
        validate_only: dryRun,
        message: fcmMessage,
      }),
    },
  );

  const fcmText = await fcmRes.text();
  let fcmJson: Record<string, unknown> | null = null;
  try {
    fcmJson = fcmText ? JSON.parse(fcmText) : null;
  } catch {
    fcmJson = { raw: fcmText };
  }

  const fcmMessageId = typeof fcmJson?.name === "string" ? fcmJson.name : null;
  console.log(`[GlassMusicFCM] Direct FCM test finished: httpStatus=${fcmRes.status}, ok=${fcmRes.ok}, projectMatches=${projectMatches}, fcmMessageId=${fcmMessageId}`);

  return {
    status: fcmRes.ok ? 200 : 502,
    payload: {
      ok: fcmRes.ok,
      mode: "test_fcm",
      dry_run: dryRun,
      firebase_project_id: sa.project_id,
      expected_android_project_id: EXPECTED_FIREBASE_PROJECT_ID,
      project_id_matches_android: projectMatches,
      service_account_email: sa.client_email,
      oauth_token_acquired: true,
      topic,
      channel_id: NEW_MUSIC_CHANNEL_ID,
      fcm_http_status: fcmRes.status,
      fcm_message_id: fcmMessageId,
      fcm_response: fcmJson,
    },
  };
}

async function collectBackendDiagnostics(): Promise<Record<string, unknown>> {
  console.log("[GlassMusicBackend] Collecting Edge Function & outbox diagnostics");
  let firebaseConfigured = false;
  let firebaseProjectId: string | null = null;
  let firebaseError: string | null = null;

  try {
    const sa = getFirebaseServiceAccount();
    firebaseConfigured = true;
    firebaseProjectId = sa.project_id;
  } catch (err: unknown) {
    firebaseError = err instanceof Error ? err.message : String(err);
  }

  const recentEvents = await supabaseRest<Array<Record<string, unknown>>>(
    "song_notification_events?order=created_at.desc&limit=5&select=id,song_id,song_title,status,attempts,http_status,last_error,fcm_message_id,created_at,sent_at",
  );

  return {
    ok: true,
    mode: "diagnostics",
    supabase_url_configured: Boolean(SUPABASE_URL),
    service_role_configured: Boolean(SUPABASE_SERVICE_ROLE_KEY),
    webhook_secret_configured: Boolean(NOTIFY_WEBHOOK_SECRET),
    firebase_credentials_configured: firebaseConfigured,
    firebase_project_id: firebaseProjectId,
    expected_android_project_id: EXPECTED_FIREBASE_PROJECT_ID,
    project_id_matches_android: firebaseProjectId === EXPECTED_FIREBASE_PROJECT_ID,
    firebase_error: firebaseError,
    expected_topic: TOPIC_ALL_USERS,
    expected_channel_id: NEW_MUSIC_CHANNEL_ID,
    recent_outbox_events: recentEvents,
  };
}

function isTransientHttpStatus(status: number): boolean {
  return status === 408 || status === 429 || (status >= 500 && status <= 599);
}

function isTransientErrorMessage(msg: string): boolean {
  const lower = msg.toLowerCase();
  return lower.includes("timeout") ||
    lower.includes("network") ||
    lower.includes("connection") ||
    lower.includes("econnreset") ||
    lower.includes("503") ||
    lower.includes("502") ||
    lower.includes("429");
}

function sleepMs(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function recordPreClaimError(eventId: string | undefined, errMsg: string): Promise<void> {
  if (!eventId) return;
  await supabaseRest(
    `song_notification_events?id=eq.${encodeURIComponent(eventId)}`,
    {
      method: "PATCH",
      headers: { "Prefer": "return=minimal" },
      body: JSON.stringify({
        last_error: errMsg,
        updated_at: new Date().toISOString(),
      }),
    },
  ).catch(() => {});
}

async function processSongNotification(
  songId: string,
  fallbackEventId?: string,
): Promise<Record<string, unknown>> {
  console.log(`[GlassMusicPublish] Processing new song notification: songId=${songId}`);
  const song = await fetchSongById(songId);
  if (!song) {
    console.warn(`[GlassMusicBackend] Skipping songId=${songId}: song_not_found`);
    await recordPreClaimError(fallbackEventId, "Song record not found in public.songs");
    return { song_id: songId, skipped: true, reason: "song_not_found" };
  }
  if (song.is_published !== true) {
    console.log(`[GlassMusicPublish] Skipping songId=${songId}: is_published=${song.is_published}`);
    return { song_id: songId, skipped: true, reason: "song_not_published" };
  }

  let outboxEvent = await ensureOutboxEvent(song);
  if (!outboxEvent) {
    console.error(`[GlassMusicBackend] Skipping songId=${songId}: outbox_unavailable`);
    await recordPreClaimError(fallbackEventId, "Unable to locate or create outbox row");
    return { song_id: songId, skipped: true, reason: "outbox_unavailable" };
  }
  if (outboxEvent.status === "sent") {
    console.log(`[GlassMusicPublish] Skipping duplicate send for songId=${songId}, eventId=${outboxEvent.id}, fcmMessageId=${outboxEvent.fcm_message_id}`);
    return { song_id: songId, event_id: outboxEvent.id, skipped: true, reason: "already_sent", fcm_message_id: outboxEvent.fcm_message_id };
  }

  const maxInRequestAttempts = 3;
  const retryDelaysMs = [1200, 2500];
  let lastResult: Record<string, unknown> | null = null;

  for (let pass = 0; pass < maxInRequestAttempts; pass++) {
    if (pass > 0) {
      const refreshed = await fetchOutboxEventById(outboxEvent.id);
      if (!refreshed || refreshed.status === "sent" || refreshed.status === "cancelled") {
        return {
          song_id: songId,
          event_id: outboxEvent.id,
          skipped: true,
          reason: refreshed ? `already_${refreshed.status}` : "event_missing",
          fcm_message_id: refreshed?.fcm_message_id ?? null,
        };
      }
      outboxEvent = refreshed;
    }

    const claimed = await claimEventForDelivery(outboxEvent);
    if (!claimed) {
      if (pass === 0) {
        console.log(`[GlassMusicBackend] Claim skipped for songId=${songId}, status=${outboxEvent.status}, attempts=${outboxEvent.attempts}`);
        return { song_id: songId, event_id: outboxEvent.id, skipped: true, reason: `locked_or_exhausted (${outboxEvent.status})` };
      }
      break;
    }

    const songTitle = (song.title ?? "").trim() || claimed.song_title || "New Song";
    const artistName = (song.artist ?? "").trim() || claimed.artist_name || "Glass Music Artist";
    const rawCover = (song.cover_url ?? claimed.cover_url ?? "").trim();
    const validCoverUrl = /^https:\/\/.+/i.test(rawCover) ? rawCover : "";
    const publishedAt = (claimed.published_at ?? song.updated_at ?? song.created_at ?? "").trim() || new Date().toISOString();
    const topic = claimed.topic || TOPIC_ALL_USERS;

    const notificationTitle = "New Music Available!";
    const notificationBody = `${songTitle} by ${artistName} is now available on Glass Music. Tap to listen!`;

    try {
      const sa = getFirebaseServiceAccount();
      if (sa.project_id !== EXPECTED_FIREBASE_PROJECT_ID) {
        console.warn(`[GlassMusicFCM] Firebase project mismatch! Edge Function project=${sa.project_id}, Android google-services.json project=${EXPECTED_FIREBASE_PROJECT_ID}`);
      }
      const accessToken = await getFirebaseAccessToken(sa);

      const fcmMessage: Record<string, unknown> = {
        topic,
        notification: {
          title: notificationTitle,
          body: notificationBody,
          ...(validCoverUrl ? { image: validCoverUrl } : {}),
        },
        data: {
          song_id: String(song.id),
          song_title: songTitle,
          artist_name: artistName,
          cover_url: validCoverUrl,
          published_at: publishedAt,
          notification_type: "new_song",
        },
        android: {
          priority: "HIGH",
          notification: {
            channel_id: NEW_MUSIC_CHANNEL_ID,
            icon: "ic_notification",
            color: "#6200EE",
            default_sound: true,
            ...(validCoverUrl ? { image: validCoverUrl } : {}),
          },
        },
      };

      console.log(`[GlassMusicFCM] [GlassMusicTopic] Dispatching FCM HTTP v1 POST for song=${song.id}, topic=${topic}, attempt=${claimed.attempts}`);
      const fcmRes = await fetch(
        `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(sa.project_id)}/messages:send`,
        {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${accessToken}`,
            "Content-Type": "application/json; charset=utf-8",
          },
          body: JSON.stringify({ message: fcmMessage }),
        },
      );

      const fcmText = await fcmRes.text();
      let fcmJson: Record<string, unknown> | null = null;
      try {
        fcmJson = fcmText ? JSON.parse(fcmText) : null;
      } catch {
        fcmJson = { raw: fcmText };
      }

      if (fcmRes.ok) {
        const fcmMessageId = typeof fcmJson?.name === "string" ? fcmJson.name : null;
        console.log(`[GlassMusicFCM] FCM HTTP ${fcmRes.status} send succeeded: song=${song.id}, fcmMessageId=${fcmMessageId}`);
        await recordDeliveryOutcome({
          eventId: claimed.id,
          songId: song.id,
          attemptNumber: claimed.attempts,
          status: "sent",
          httpStatus: fcmRes.status,
          fcmMessageId,
          errorMessage: null,
          responsePayload: fcmJson,
        });
        return {
          song_id: song.id,
          event_id: claimed.id,
          status: "sent",
          attempts: claimed.attempts,
          fcm_message_id: fcmMessageId,
          topic,
        };
      }

      const errMsg = `FCM HTTP ${fcmRes.status}: ${fcmText}`;
      console.error(`[GlassMusicFCM] FCM send failed for song=${song.id} (attempt=${claimed.attempts}): ${errMsg}`);
      await recordDeliveryOutcome({
        eventId: claimed.id,
        songId: song.id,
        attemptNumber: claimed.attempts,
        status: "failed",
        httpStatus: fcmRes.status,
        fcmMessageId: null,
        errorMessage: errMsg,
        responsePayload: fcmJson,
      });

      lastResult = {
        song_id: song.id,
        event_id: claimed.id,
        status: "failed",
        attempts: claimed.attempts,
        http_status: fcmRes.status,
        error: errMsg,
      };

      const canRetryTransient = isTransientHttpStatus(fcmRes.status) &&
        pass + 1 < maxInRequestAttempts &&
        claimed.attempts < MAX_RETRY_ATTEMPTS;
      if (!canRetryTransient) {
        return lastResult;
      }
      await sleepMs(retryDelaysMs[pass] ?? 2000);
    } catch (err: unknown) {
      const errMsg = err instanceof Error ? err.message : String(err);
      console.error(`[GlassMusicFCM] Exception sending FCM for song=${song.id} (attempt=${claimed.attempts}): ${errMsg}`);
      await recordDeliveryOutcome({
        eventId: claimed.id,
        songId: song.id,
        attemptNumber: claimed.attempts,
        status: "failed",
        httpStatus: null,
        fcmMessageId: null,
        errorMessage: errMsg,
        responsePayload: null,
      });

      lastResult = {
        song_id: song.id,
        event_id: claimed.id,
        status: "failed",
        attempts: claimed.attempts,
        error: errMsg,
      };

      const canRetryTransient = isTransientErrorMessage(errMsg) &&
        pass + 1 < maxInRequestAttempts &&
        claimed.attempts < MAX_RETRY_ATTEMPTS;
      if (!canRetryTransient) {
        return lastResult;
      }
      await sleepMs(retryDelaysMs[pass] ?? 2000);
    }
  }

  return lastResult ?? { song_id: song.id, event_id: outboxEvent.id, status: "failed", error: "Retry attempts exhausted" };
}

async function sweepEligiblePendingEvents(
  limit: number,
  excludeSongId?: string,
): Promise<Array<Record<string, unknown>>> {
  const safeLimit = Math.min(Math.max(limit, 1), 25);
  const excludeFilter = excludeSongId ? `&song_id=neq.${encodeURIComponent(excludeSongId)}` : "";
  const pendingEvents = await supabaseRest<OutboxEvent[]>(
    `song_notification_events?status=in.(pending,failed)&attempts=lt.${MAX_RETRY_ATTEMPTS}${excludeFilter}&order=created_at.asc&limit=${safeLimit}&select=*`,
  );
  const results: Array<Record<string, unknown>> = [];
  for (const evt of pendingEvents) {
    try {
      results.push(await processSongNotification(evt.song_id, evt.id));
    } catch (evtErr: unknown) {
      const errMsg = evtErr instanceof Error ? evtErr.message : String(evtErr);
      console.error(`[GlassMusicBackend] Pending event sweep failed for event=${evt.id}, song=${evt.song_id}: ${errMsg}`);
      await recordPreClaimError(evt.id, errMsg);
      results.push({ song_id: evt.song_id, event_id: evt.id, status: "failed", error: errMsg });
    }
  }
  return results;
}

serve(async (req: Request) => {
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  if (!SUPABASE_URL || !SUPABASE_SERVICE_ROLE_KEY) {
    console.error("[GlassMusicBackend] Missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY");
    return jsonResponse({ error: "Server Supabase environment not configured" }, 500);
  }

  if (!isAuthorizedRequest(req)) {
    console.warn("[GlassMusicBackend] Unauthorized request rejected (HTTP 401)");
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  try {
    const body = await req.json();

    // Diagnostic Mode 1: Direct backend-only FCM HTTP v1 test on all_users topic
    if (body?.mode === "test_fcm") {
      const testRes = await sendDirectDiagnosticFcmTest(body as Record<string, unknown>);
      return jsonResponse(testRes.payload, testRes.status);
    }

    // Diagnostic Mode 2: Backend configuration & outbox inspection
    if (body?.mode === "diagnostics") {
      const diag = await collectBackendDiagnostics();
      return jsonResponse(diag, 200);
    }

    // Mode A: Explicit batch retry / recovery of pending or failed events
    if (body?.mode === "retry_pending" || body?.mode === "recover_pending") {
      const limit = Math.min(Math.max(Number(body.limit ?? 10), 1), 25);
      console.log(`[GlassMusicBackend] Running ${body.mode} (limit=${limit})`);
      const results = await sweepEligiblePendingEvents(limit);
      return jsonResponse({ processed: results.length, results }, 200);
    }

    // Mode B: Direct DB trigger payload ({ song_id, event_id })
    if (typeof body?.song_id === "string" && body.song_id.trim().length > 0) {
      const songId = body.song_id.trim();
      const eventId = typeof body?.event_id === "string" ? body.event_id.trim() : undefined;
      console.log(`[GlassMusicPublish] Trigger payload received for song_id=${songId}`);
      try {
        const result = await processSongNotification(songId, eventId);
        // Opportunistically drain up to 5 older pending/recoverable events without requiring pg_cron
        const swept = await sweepEligiblePendingEvents(5, songId).catch((e) => {
          console.warn(`[GlassMusicBackend] Background sweep skipped: ${e instanceof Error ? e.message : String(e)}`);
          return [];
        });
        return jsonResponse({ ...result, swept_pending_count: swept.length }, result.status === "failed" ? 502 : 200);
      } catch (err: unknown) {
        const msg = err instanceof Error ? err.message : String(err);
        await recordPreClaimError(eventId, msg);
        throw err;
      }
    }

    // Mode B2: Direct event_id recovery/dispatch ({ event_id })
    if (typeof body?.event_id === "string" && body.event_id.trim().length > 0) {
      const evt = await fetchOutboxEventById(body.event_id.trim());
      if (!evt) {
        return jsonResponse({ error: "Outbox event not found", event_id: body.event_id.trim() }, 404);
      }
      console.log(`[GlassMusicPublish] Event payload dispatch for event_id=${evt.id}, song_id=${evt.song_id}`);
      const result = await processSongNotification(evt.song_id, evt.id);
      return jsonResponse(result, result.status === "failed" ? 502 : 200);
    }

    // Mode C: Supabase Database Webhook payload ({ type, table, record, old_record })
    if (body?.table === "songs" && body?.record?.id) {
      const opType = String(body.type ?? "").toUpperCase();
      const newPublished = body.record.is_published === true;
      const oldPublished = body.old_record?.is_published === true;
      console.log(`[GlassMusicPublish] Database webhook received for public.songs: op=${opType}, song_id=${body.record.id}, oldPublished=${oldPublished}, newPublished=${newPublished}`);

      if (opType === "DELETE" || !newPublished || (opType === "UPDATE" && oldPublished)) {
        return jsonResponse({
          skipped: true,
          reason: "not_an_initial_publish_transition",
          song_id: body.record.id,
        }, 200);
      }

      const songId = String(body.record.id);
      const result = await processSongNotification(songId);
      const swept = await sweepEligiblePendingEvents(5, songId).catch(() => []);
      return jsonResponse({ ...result, swept_pending_count: swept.length }, result.status === "failed" ? 502 : 200);
    }

    if (body?.table === "song_notification_events" && body?.record?.song_id) {
      const songId = String(body.record.song_id);
      const eventId = typeof body?.record?.id === "string" ? body.record.id : undefined;
      console.log(`[GlassMusicBackend] Database webhook received for public.song_notification_events: song_id=${songId}`);
      const result = await processSongNotification(songId, eventId);
      return jsonResponse(result, result.status === "failed" ? 502 : 200);
    }

    return jsonResponse({ error: "Missing song_id or supported webhook payload" }, 400);
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : String(err);
    console.error("[GlassMusicBackend] notify-new-song fatal error:", message);
    return jsonResponse({ error: message }, 500);
  }
});
