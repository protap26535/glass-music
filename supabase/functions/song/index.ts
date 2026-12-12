// ============================================================================
// Supabase Edge Function: song
// Spotify-Style Song Landing Page, Server-Rendered Open Graph Metadata,
// Default Artwork PNG Endpoint, and Digital Asset Links Support.
//
// Supported Routes:
//   - GET /functions/v1/song/<uuid>
//   - GET /functions/v1/song?id=<uuid>
//   - GET /song/<uuid> (when proxied via custom domain e.g. https://glassmusic.app)
//   - GET /functions/v1/song/default-cover.png
//   - GET /functions/v1/song/.well-known/assetlinks.json
// ============================================================================

import { serve } from "https://deno.land/std@0.168.0/http/server.ts";

const DEFAULT_SUPABASE_URL = "https://oobzfsnjhpbcfhmubvgn.supabase.co";
const PROJECT_2_AUDIO_BASE = "https://kbczjhwbfbnjejesrxye.supabase.co/storage/v1/object/public/music";
const PROJECT_3_COVER_BASE = "https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers";
const ANDROID_PACKAGE_NAME = "com.aistudio.glassmusic.vwwmfh";
const ACTIVE_SHA256_FINGERPRINT =
  "55:69:0D:1B:D1:33:7B:6E:B8:5A:B9:D8:D9:BA:31:76:6B:EF:70:EB:A8:53:C6:A7:66:B0:1D:3B:89:38:E2:54";

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function getEnv(name: string): string {
  return (Deno.env.get(name) || "").trim();
}

function escapeHtml(str: string): string {
  return str
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#039;");
}

function formatDuration(seconds: number): string {
  if (!seconds || seconds <= 0) return "";
  const mins = Math.floor(seconds / 60);
  const secs = Math.floor(seconds % 60);
  return `${mins}:${secs < 10 ? "0" : ""}${secs}`;
}

function isSafeHttpUrl(raw: string): boolean {
  try {
    const parsed = new URL(raw);
    return parsed.protocol === "https:" || parsed.protocol === "http:";
  } catch {
    return false;
  }
}

function sanitizeMediaUrl(raw: string | null | undefined, fallbackBucketBase: string): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.toLowerCase() === "null") return null;

  let resolved = trimmed;
  if (!/^https?:\/\//i.test(resolved)) {
    // Reject non-HTTP schemes like javascript:, data:, file:
    if (/^[a-z][a-z0-9+.-]*:/i.test(resolved)) {
      return null;
    }
    const cleanRel = resolved.replace(/^\/+/, "").replace(/^(covers|music)\//i, "");
    resolved = `${fallbackBucketBase}/${cleanRel}`;
  }

  // Safely encode spaces and unencoded characters in URL path and enforce HTTPS for crawlers
  try {
    const parsed = new URL(resolved);
    if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
      return null;
    }
    if (parsed.protocol === "http:" && parsed.hostname !== "localhost" && parsed.hostname !== "127.0.0.1") {
      parsed.protocol = "https:";
    }
    parsed.pathname = parsed.pathname
      .split("/")
      .map((seg) => {
        try {
          return encodeURIComponent(decodeURIComponent(seg));
        } catch {
          return encodeURIComponent(seg);
        }
      })
      .join("/");
    const finalUrl = parsed.toString();
    if (/['"()\\<>\s]/.test(finalUrl)) {
      return null;
    }
    return finalUrl;
  } catch {
    const encoded = resolved.replace(/ /g, "%20");
    if (/['"()\\<>\s]/.test(encoded)) {
      return null;
    }
    return isSafeHttpUrl(encoded) ? encoded : null;
  }
}

function safeJsonForScript(value: unknown): string {
  return JSON.stringify(value)
    .replace(/</g, "\\u003c")
    .replace(/>/g, "\\u003e")
    .replace(/\//g, "\\u002f")
    .replace(/\u2028/g, "\\u2028")
    .replace(/\u2029/g, "\\u2029");
}

function inferImageMimeType(imageUrl: string): string | null {
  const lower = imageUrl.split("?")[0].toLowerCase();
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".webp")) return "image/webp";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  return null;
}

function resolveBaseShareOrigin(requestUrl: URL): { origin: string; isCustomDomain: boolean } {
  const configuredPublicBase = getEnv("PUBLIC_SHARE_BASE_URL").replace(/\/+$/, "");
  if (configuredPublicBase && isSafeHttpUrl(configuredPublicBase)) {
    return { origin: configuredPublicBase, isCustomDomain: true };
  }
  return { origin: requestUrl.origin, isCustomDomain: false };
}

function buildCanonicalSongUrl(requestUrl: URL, songId: string): string {
  const { origin, isCustomDomain } = resolveBaseShareOrigin(requestUrl);
  if (isCustomDomain) {
    return `${origin}/song/${encodeURIComponent(songId)}`;
  }
  return `${origin}/functions/v1/song/${encodeURIComponent(songId)}`;
}

function buildDefaultCoverUrl(requestUrl: URL): string {
  const { origin, isCustomDomain } = resolveBaseShareOrigin(requestUrl);
  if (isCustomDomain) {
    return `${origin}/song/default-cover.png`;
  }
  return `${origin}/functions/v1/song/default-cover.png`;
}

function extractSongIdFromRequest(url: URL): string | null {
  const queryId = url.searchParams.get("id") || url.searchParams.get("song_id");
  if (queryId && queryId.trim().length > 0) {
    return queryId.trim();
  }

  const segments = url.pathname.split("/").filter(Boolean);
  const songIdx = segments.lastIndexOf("song");
  if (songIdx >= 0 && songIdx + 1 < segments.length) {
    const candidate = decodeURIComponent(segments[songIdx + 1]).trim();
    if (candidate && candidate !== ".well-known" && candidate !== "default-cover.png") {
      return candidate;
    }
  }
  return null;
}

// ============================================================================
// Self-contained 512x512 Fallback Cover PNG Generator (cached in memory)
// Ensures og:image always resolves with HTTP 200 and valid image/png headers
// even when a song record has no custom cover_url.
// ============================================================================
let cachedFallbackPng: Uint8Array | null = null;

function crc32(bytes: Uint8Array): number {
  let c = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    c ^= bytes[i];
    for (let k = 0; k < 8; k++) {
      c = (c >>> 1) ^ (c & 1 ? 0xedb88320 : 0);
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

function makePngChunk(type: string, data: Uint8Array): Uint8Array {
  const out = new Uint8Array(12 + data.length);
  const view = new DataView(out.buffer);
  view.setUint32(0, data.length, false);
  for (let i = 0; i < 4; i++) out[4 + i] = type.charCodeAt(i);
  out.set(data, 8);
  const crc = crc32(out.subarray(4, 8 + data.length));
  view.setUint32(8 + data.length, crc, false);
  return out;
}

async function getFallbackCoverPng(): Promise<Uint8Array> {
  if (cachedFallbackPng) return cachedFallbackPng;

  const size = 512;
  const raw = new Uint8Array(size * (1 + size * 4));
  const cx = size / 2;
  const cy = size / 2;

  for (let y = 0; y < size; y++) {
    const rowOffset = y * (1 + size * 4);
    raw[rowOffset] = 0; // filter type 0
    for (let x = 0; x < size; x++) {
      const dx = x - cx;
      const dy = y - cy;
      const dist = Math.sqrt(dx * dx + dy * dy);
      const norm = Math.min(1, dist / (size * 0.72));

      // Sleek dark obsidian with subtle warm amber-slate radial studio glow
      let r = Math.round(14 + (1 - norm) * 44);
      let g = Math.round(16 + (1 - norm) * 28);
      let b = Math.round(24 + (1 - norm) * 26);

      // Minimal centered geometric ring emblem
      if (dist >= 112 && dist <= 122) {
        r = 215;
        g = 158;
        b = 108;
      } else if (dist >= 58 && dist <= 66) {
        r = 240;
        g = 240;
        b = 245;
      }

      const px = rowOffset + 1 + x * 4;
      raw[px] = r;
      raw[px + 1] = g;
      raw[px + 2] = b;
      raw[px + 3] = 255;
    }
  }

  const cs = new CompressionStream("deflate");
  const writer = cs.writable.getWriter();
  writer.write(raw);
  writer.close();
  const compressedChunks: Uint8Array[] = [];
  const reader = cs.readable.getReader();
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) compressedChunks.push(value);
  }
  const totalLen = compressedChunks.reduce((acc, c) => acc + c.length, 0);
  const idatData = new Uint8Array(totalLen);
  let offset = 0;
  for (const chunk of compressedChunks) {
    idatData.set(chunk, offset);
    offset += chunk.length;
  }

  const sig = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10]);
  const ihdrData = new Uint8Array(13);
  const ihdrView = new DataView(ihdrData.buffer);
  ihdrView.setUint32(0, size, false);
  ihdrView.setUint32(4, size, false);
  ihdrData[8] = 8; // bit depth
  ihdrData[9] = 6; // RGBA
  ihdrData[10] = 0;
  ihdrData[11] = 0;
  ihdrData[12] = 0;

  const ihdr = makePngChunk("IHDR", ihdrData);
  const idat = makePngChunk("IDAT", idatData);
  const iend = makePngChunk("IEND", new Uint8Array(0));

  const png = new Uint8Array(sig.length + ihdr.length + idat.length + iend.length);
  png.set(sig, 0);
  png.set(ihdr, sig.length);
  png.set(idat, sig.length + ihdr.length);
  png.set(iend, sig.length + ihdr.length + idat.length);

  cachedFallbackPng = png;
  return png;
}

function renderAssetLinksJson(): string {
  return JSON.stringify(
    [
      {
        relation: ["delegate_permission/common.handle_all_urls"],
        target: {
          namespace: "android_app",
          package_name: ANDROID_PACKAGE_NAME,
          sha256_cert_fingerprints: [ACTIVE_SHA256_FINGERPRINT],
        },
      },
    ],
    null,
    2
  );
}

const SECURITY_HEADERS = {
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer-when-downgrade",
  "Access-Control-Allow-Origin": "*",
};

serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response(null, {
      status: 204,
      headers: {
        ...SECURITY_HEADERS,
        "Access-Control-Allow-Methods": "GET, HEAD, OPTIONS",
        "Access-Control-Allow-Headers": "*",
      },
    });
  }

  if (req.method !== "GET" && req.method !== "HEAD") {
    return new Response("Method Not Allowed", { status: 405, headers: SECURITY_HEADERS });
  }

  const isHead = req.method === "HEAD";
  const url = new URL(req.url);

  // Serve Digital Asset Links JSON for verified Android App Links
  if (url.pathname.endsWith("/.well-known/assetlinks.json") || url.searchParams.get("asset") === "assetlinks") {
    const jsonBody = renderAssetLinksJson();
    return new Response(isHead ? null : jsonBody, {
      status: 200,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "application/json; charset=utf-8",
        "Cache-Control": "public, max-age=3600",
      },
    });
  }

  // Serve reliable PNG fallback artwork for Open Graph crawlers
  if (url.pathname.endsWith("/default-cover.png") || url.searchParams.get("asset") === "default-cover") {
    const pngBytes = await getFallbackCoverPng();
    return new Response(isHead ? null : pngBytes, {
      status: 200,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "image/png",
        "Content-Length": String(pngBytes.byteLength),
        "Cache-Control": "public, max-age=86400, s-maxage=86400",
      },
    });
  }

  const rawSongId = extractSongIdFromRequest(url);
  if (!rawSongId) {
    const portalHtml = renderPortalHtml(url);
    return new Response(isHead ? null : portalHtml, {
      status: 200,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "public, max-age=3600",
      },
    });
  }

  const cleanId = rawSongId.trim();
  if (!UUID_REGEX.test(cleanId)) {
    const notFoundHtml = renderNotFoundHtml(url);
    return new Response(isHead ? null : notFoundHtml, {
      status: 404,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "public, max-age=60",
      },
    });
  }

  try {
    const supabaseUrl = (getEnv("SUPABASE_URL") || DEFAULT_SUPABASE_URL).replace(/\/+$/, "");
    // Prefer least-privilege anon key for public read-only published metadata; fallback to service role if needed.
    const apiKey = getEnv("SUPABASE_ANON_KEY") || getEnv("SUPABASE_SERVICE_ROLE_KEY");

    if (!apiKey) {
      console.error("Missing Supabase server credentials in Edge Function environment.");
      const unavailableHtml = renderNotFoundHtml(url);
      return new Response(isHead ? null : unavailableHtml, {
        status: 503,
        headers: {
          ...SECURITY_HEADERS,
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
        },
      });
    }

    const selectWithArtist =
      "id,title,artist,album,genre,duration,duration_ms,cover_url,audio_url,is_published,description,artist_id,artists(id,name)";
    const baseQuery = `${supabaseUrl}/rest/v1/songs?id=eq.${encodeURIComponent(cleanId)}&is_published=eq.true&limit=1`;

    let res = await fetch(`${baseQuery}&select=${encodeURIComponent(selectWithArtist)}`, {
      headers: {
        apikey: apiKey,
        Authorization: `Bearer ${apiKey}`,
        Accept: "application/json",
      },
    });

    // Fallback query without artists relation if schema differs
    if (!res.ok) {
      res = await fetch(`${baseQuery}&select=*`, {
        headers: {
          apikey: apiKey,
          Authorization: `Bearer ${apiKey}`,
          Accept: "application/json",
        },
      });
    }

    if (!res.ok) {
      console.error(`Supabase query failed: HTTP ${res.status}`);
      const notFoundHtml = renderNotFoundHtml(url);
      return new Response(isHead ? null : notFoundHtml, {
        status: 404,
        headers: {
          ...SECURITY_HEADERS,
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "public, max-age=60",
        },
      });
    }

    const songs = await res.json();
    const song: SongRecord | undefined = Array.isArray(songs) ? songs[0] : undefined;

    if (!song || song.is_published === false) {
      const notFoundHtml = renderNotFoundHtml(url);
      return new Response(isHead ? null : notFoundHtml, {
        status: 404,
        headers: {
          ...SECURITY_HEADERS,
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "public, max-age=60",
        },
      });
    }

    const canonicalUrl = buildCanonicalSongUrl(url, song.id || cleanId);
    const html = renderSongLandingPage(song, url, canonicalUrl);

    return new Response(isHead ? null : html, {
      status: 200,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "public, max-age=300, s-maxage=600",
      },
    });
  } catch (err: unknown) {
    const errorMsg = err instanceof Error ? err.message : String(err);
    console.error("Error in song edge function:", errorMsg);
    const notFoundHtml = renderNotFoundHtml(url);
    return new Response(isHead ? null : notFoundHtml, {
      status: 500,
      headers: {
        ...SECURITY_HEADERS,
        "Content-Type": "text/html; charset=utf-8",
      },
    });
  }
});

interface SongRecord {
  id: string;
  title?: string;
  artist?: string;
  album?: string;
  genre?: string;
  duration?: number;
  duration_ms?: number;
  cover_url?: string;
  audio_url?: string;
  r2_object_key?: string;
  is_published?: boolean;
  description?: string;
  artists?: { id?: string; name?: string; artist_name?: string } | null;
}

function resolveSongArtist(song: SongRecord): string {
  const joined = song.artists?.artist_name || song.artists?.name || "";
  const direct = song.artist || "";
  const chosen = (direct.trim() && direct.trim() !== "<unknown>") ? direct.trim() : joined.trim();
  return chosen && chosen !== "<unknown>" ? chosen : "Unknown Artist";
}

function resolveSongCoverUrl(song: SongRecord, requestUrl: URL): string {
  const explicit = sanitizeMediaUrl(song.cover_url, PROJECT_3_COVER_BASE);
  if (explicit) return explicit;

  const r2Base = getEnv("R2_PUBLIC_BASE_URL").replace(/\/+$/, "");
  if (r2Base && song.r2_object_key && isSafeHttpUrl(r2Base)) {
    const cleanKey = song.r2_object_key.trim().replace(/^\/+/, "").replace(/^music\//i, "");
    const baseName = cleanKey.includes(".") ? cleanKey.substring(0, cleanKey.lastIndexOf(".")) : cleanKey;
    const candidate = `${r2Base}/covers/${encodeURIComponent(baseName)}.webp`;
    if (isSafeHttpUrl(candidate)) return candidate;
  }

  return buildDefaultCoverUrl(requestUrl);
}

function renderSongLandingPage(song: SongRecord, requestUrl: URL, canonicalUrl: string): string {
  const title = song.title?.trim() || "Untitled Track";
  const artist = resolveSongArtist(song);
  const album = song.album?.trim() || "";
  const genre = song.genre?.trim() || "Music";
  const durationSec = song.duration && song.duration > 0
    ? Math.round(song.duration < 10000 ? song.duration : song.duration / 1000)
    : (song.duration_ms ? Math.round(song.duration_ms / 1000) : 0);
  const formattedDuration = formatDuration(durationSec);

  const coverUrl = resolveSongCoverUrl(song, requestUrl);
  const coverMimeType = inferImageMimeType(coverUrl);
  const audioUrl = sanitizeMediaUrl(song.audio_url, PROJECT_2_AUDIO_BASE) || "";

  const configuredInstallUrl = getEnv("APP_INSTALL_URL");
  const validInstallUrl = configuredInstallUrl && isSafeHttpUrl(configuredInstallUrl) ? configuredInstallUrl : "";

  const encodedId = encodeURIComponent(song.id);
  const customSchemeLink = `remixglass://song/${encodedId}`;
  const fallbackBrowserTarget = validInstallUrl || canonicalUrl;
  const androidIntentLink =
    `intent://song/${encodedId}#Intent;scheme=remixglass;package=${ANDROID_PACKAGE_NAME};S.browser_fallback_url=${encodeURIComponent(fallbackBrowserTarget)};end`;

  const safeTitle = escapeHtml(title);
  const safeArtist = escapeHtml(artist);
  const safeAlbum = escapeHtml(album);
  const safeGenre = escapeHtml(genre);
  const safeCoverUrl = escapeHtml(coverUrl);
  const safeAudioUrl = escapeHtml(audioUrl);
  const safeCanonicalUrl = escapeHtml(canonicalUrl);
  const safeCustomSchemeLink = escapeHtml(customSchemeLink);
  const safeInstallUrl = escapeHtml(validInstallUrl);

  const pageTitle = artist !== "Unknown Artist" ? `${safeTitle} — ${safeArtist}` : safeTitle;
  const ogTitle = safeTitle;
  const baseDesc = artist !== "Unknown Artist"
    ? `${artist} — Listen on Glass Music`
    : "Listen on Glass Music";
  const safeDescription = escapeHtml(baseDesc);
  const safeMetaDescription = escapeHtml(
    formattedDuration
      ? `${baseDesc}${album ? ` • ${album}` : ""} (${formattedDuration})`
      : `${baseDesc}${album ? ` • ${album}` : ""}`
  );

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
  <title>${pageTitle} | Glass Music</title>
  <meta name="description" content="${safeMetaDescription}">
  <link rel="canonical" href="${safeCanonicalUrl}">

  <!-- Open Graph / WhatsApp / Messenger / Facebook / Telegram / Discord -->
  <meta property="og:site_name" content="Glass Music">
  <meta property="og:type" content="music.song">
  <meta property="og:title" content="${ogTitle}">
  <meta property="og:description" content="${safeDescription}">
  <meta property="og:image" content="${safeCoverUrl}">
  <meta property="og:image:secure_url" content="${safeCoverUrl}">
  ${coverMimeType ? `<meta property="og:image:type" content="${coverMimeType}">` : ""}
  <meta property="og:image:width" content="640">
  <meta property="og:image:height" content="640">
  <meta property="og:image:alt" content="${pageTitle} album artwork">
  <meta property="og:url" content="${safeCanonicalUrl}">
  ${durationSec > 0 ? `<meta property="music:duration" content="${durationSec}">` : ""}
  ${audioUrl ? `<meta property="og:audio" content="${safeAudioUrl}"><meta property="og:audio:type" content="audio/mpeg">` : ""}

  <!-- Twitter / X Cards -->
  <meta name="twitter:card" content="summary_large_image">
  <meta name="twitter:title" content="${ogTitle}">
  <meta name="twitter:description" content="${safeDescription}">
  <meta name="twitter:image" content="${safeCoverUrl}">
  <meta name="twitter:image:alt" content="${pageTitle} album artwork">

  <!-- Mobile App / Theme Color -->
  <meta name="theme-color" content="#0B0D14">
  <meta name="apple-mobile-web-app-capable" content="yes">
  <meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">

  <style>
    * {
      box-sizing: border-box;
      margin: 0;
      padding: 0;
      -webkit-tap-highlight-color: transparent;
    }

    body {
      background-color: #07090F;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, 'SF Pro Display', 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      padding: 24px 16px;
      position: relative;
      overflow-x: hidden;
    }

    .ambient-backdrop {
      position: fixed;
      inset: 0;
      background-image: url('${safeCoverUrl}');
      background-size: cover;
      background-position: center;
      filter: blur(72px) saturate(1.35) brightness(0.32);
      transform: scale(1.25);
      z-index: 0;
      pointer-events: none;
    }

    .ambient-scrim {
      position: fixed;
      inset: 0;
      background: radial-gradient(circle at 50% 25%, rgba(12, 15, 24, 0.25) 0%, rgba(7, 9, 15, 0.88) 78%);
      z-index: 0;
      pointer-events: none;
    }

    .container {
      position: relative;
      z-index: 1;
      width: 100%;
      max-width: 420px;
      background: rgba(255, 255, 255, 0.07);
      backdrop-filter: blur(32px);
      -webkit-backdrop-filter: blur(32px);
      border: 1px solid rgba(255, 255, 255, 0.16);
      border-radius: 30px;
      padding: 28px 24px;
      box-shadow: 0 28px 64px rgba(0, 0, 0, 0.62);
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
    }

    .app-brand {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      font-size: 12px;
      font-weight: 700;
      letter-spacing: 1.6px;
      text-transform: uppercase;
      color: rgba(255, 255, 255, 0.78);
      margin-bottom: 22px;
    }

    .artwork-wrapper {
      width: 248px;
      height: 248px;
      border-radius: 24px;
      overflow: hidden;
      margin-bottom: 22px;
      box-shadow: 0 20px 44px rgba(0, 0, 0, 0.55);
      border: 1px solid rgba(255, 255, 255, 0.20);
      background: rgba(255, 255, 255, 0.05);
    }

    .artwork {
      width: 100%;
      height: 100%;
      object-fit: cover;
      display: block;
    }

    .song-title {
      font-size: 23px;
      font-weight: 800;
      color: #FFFFFF;
      line-height: 1.25;
      margin-bottom: 6px;
      letter-spacing: -0.3px;
      word-break: break-word;
    }

    .song-artist {
      font-size: 16px;
      font-weight: 600;
      color: rgba(255, 255, 255, 0.78);
      margin-bottom: 4px;
    }

    .song-album {
      font-size: 13px;
      color: rgba(255, 255, 255, 0.50);
      margin-bottom: 16px;
    }

    .badge-pill {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 5px 12px;
      border-radius: 9999px;
      background: rgba(255, 255, 255, 0.08);
      border: 1px solid rgba(255, 255, 255, 0.14);
      font-size: 11px;
      font-weight: 600;
      color: rgba(255, 255, 255, 0.72);
      margin-bottom: 20px;
    }

    .audio-player-wrapper {
      width: 100%;
      margin-bottom: 18px;
      background: rgba(0, 0, 0, 0.28);
      border-radius: 16px;
      padding: 8px 12px;
      border: 1px solid rgba(255, 255, 255, 0.08);
    }

    audio {
      width: 100%;
      height: 36px;
    }

    .actions-stack {
      width: 100%;
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .btn-primary {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 10px;
      width: 100%;
      padding: 15px 22px;
      background: rgba(255, 255, 255, 0.94);
      color: #0B0D14;
      font-size: 15px;
      font-weight: 700;
      border-radius: 9999px;
      text-decoration: none;
      box-shadow: 0 10px 26px rgba(0, 0, 0, 0.35);
      transition: transform 0.15s ease, opacity 0.15s ease;
    }

    .btn-primary:active {
      transform: scale(0.98);
    }

    .btn-secondary {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 100%;
      padding: 13px 20px;
      background: rgba(255, 255, 255, 0.10);
      border: 1px solid rgba(255, 255, 255, 0.18);
      color: #FFFFFF;
      font-size: 14px;
      font-weight: 600;
      border-radius: 9999px;
      text-decoration: none;
    }

    .app-note {
      font-size: 12px;
      color: rgba(255, 255, 255, 0.52);
      margin-top: 14px;
      line-height: 1.5;
    }

    .footer {
      position: relative;
      z-index: 1;
      margin-top: 22px;
      font-size: 11px;
      color: rgba(255, 255, 255, 0.36);
      text-align: center;
    }
  </style>
</head>
<body>
  <div class="ambient-backdrop"></div>
  <div class="ambient-scrim"></div>

  <div class="container">
    <div class="app-brand">
      <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
        <path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/>
      </svg>
      <span>Glass Music</span>
    </div>

    <div class="artwork-wrapper">
      <img src="${safeCoverUrl}" alt="${safeTitle} cover" class="artwork" loading="eager" />
    </div>

    <h1 class="song-title">${safeTitle}</h1>
    <div class="song-artist">${safeArtist}</div>
    ${safeAlbum ? `<div class="song-album">${safeAlbum}</div>` : ""}

    <div class="badge-pill">
      <span>${safeGenre}</span>
      ${formattedDuration ? `<span>•</span><span>${formattedDuration}</span>` : ""}
    </div>

    ${safeAudioUrl ? `
    <div class="audio-player-wrapper">
      <audio controls preload="metadata">
        <source src="${safeAudioUrl}" type="audio/mpeg">
        Your browser does not support audio playback.
      </audio>
    </div>` : ""}

    <div class="actions-stack">
      <a href="${safeCustomSchemeLink}" class="btn-primary" id="openAppBtn">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <path d="M8 5v14l11-7z"/>
        </svg>
        <span>Open in Glass Music</span>
      </a>
      ${safeInstallUrl ? `
      <a href="${safeInstallUrl}" class="btn-secondary" rel="noopener noreferrer">
        Get Glass Music App
      </a>` : ""}
    </div>

    <p class="app-note">
      Have Glass Music installed? Tap <strong>Open in Glass Music</strong> to launch playback with synchronized lyrics.
    </p>
  </div>

  <div class="footer">
    Glass Music
  </div>

  <script>
    (function() {
      var btn = document.getElementById('openAppBtn');
      if (!btn) return;
      var isAndroid = /Android/i.test(navigator.userAgent || '');
      if (isAndroid) {
        btn.setAttribute('href', ${safeJsonForScript(androidIntentLink)});
      }
    })();
  </script>
</body>
</html>`;
}

function renderNotFoundHtml(requestUrl: URL): string {
  const defaultCover = escapeHtml(buildDefaultCoverUrl(requestUrl));
  const canonicalUrl = escapeHtml(`${requestUrl.origin}${requestUrl.pathname}`);
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>Track Unavailable — Glass Music</title>
  <meta property="og:site_name" content="Glass Music">
  <meta property="og:type" content="website">
  <meta property="og:title" content="Track Unavailable — Glass Music">
  <meta property="og:description" content="This track is unavailable or unpublished on Glass Music.">
  <meta property="og:image" content="${defaultCover}">
  <meta property="og:url" content="${canonicalUrl}">
  <meta name="twitter:card" content="summary_large_image">
  <meta name="twitter:title" content="Track Unavailable — Glass Music">
  <meta name="twitter:description" content="This track is unavailable or unpublished on Glass Music.">
  <meta name="twitter:image" content="${defaultCover}">
  <meta name="theme-color" content="#0B0D14">
  <style>
    body {
      background-color: #07090F;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
      text-align: center;
    }
    .box {
      max-width: 400px;
      background: rgba(255,255,255,0.06);
      border: 1px solid rgba(255,255,255,0.12);
      border-radius: 24px;
      padding: 32px 24px;
    }
    h1 { font-size: 20px; margin-bottom: 8px; }
    p { font-size: 14px; color: rgba(255,255,255,0.62); margin-bottom: 20px; line-height: 1.5; }
    a {
      display: inline-block;
      background: rgba(255,255,255,0.92);
      color: #0B0D14;
      padding: 12px 24px;
      border-radius: 9999px;
      text-decoration: none;
      font-weight: 700;
    }
  </style>
</head>
<body>
  <div class="box">
    <h1>Track Unavailable</h1>
    <p>This track could not be found or has not been published on Glass Music.</p>
    <a href="remixglass://home">Open Glass Music</a>
  </div>
</body>
</html>`;
}

function renderPortalHtml(requestUrl: URL): string {
  const defaultCover = escapeHtml(buildDefaultCoverUrl(requestUrl));
  const canonicalUrl = escapeHtml(`${requestUrl.origin}${requestUrl.pathname}`);
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>Glass Music</title>
  <meta property="og:site_name" content="Glass Music">
  <meta property="og:type" content="website">
  <meta property="og:title" content="Glass Music">
  <meta property="og:description" content="Stream music with synchronized lyrics in a refined Liquid Glass interface.">
  <meta property="og:image" content="${defaultCover}">
  <meta property="og:url" content="${canonicalUrl}">
  <meta name="twitter:card" content="summary_large_image">
  <meta name="twitter:title" content="Glass Music">
  <meta name="twitter:description" content="Stream music with synchronized lyrics in a refined Liquid Glass interface.">
  <meta name="twitter:image" content="${defaultCover}">
  <meta name="theme-color" content="#0B0D14">
  <style>
    body {
      background-color: #07090F;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
      text-align: center;
    }
    .box {
      max-width: 420px;
      background: rgba(255,255,255,0.06);
      border: 1px solid rgba(255,255,255,0.12);
      border-radius: 28px;
      padding: 34px 26px;
    }
    h1 { font-size: 24px; font-weight: 800; margin-bottom: 10px; }
    p { font-size: 14px; color: rgba(255,255,255,0.65); line-height: 1.6; margin-bottom: 22px; }
    a {
      display: inline-block;
      background: rgba(255,255,255,0.92);
      color: #0B0D14;
      padding: 13px 26px;
      border-radius: 9999px;
      text-decoration: none;
      font-weight: 700;
    }
  </style>
</head>
<body>
  <div class="box">
    <h1>Glass Music</h1>
    <p>Stream curated tracks and synchronized lyrics on Glass Music.</p>
    <a href="remixglass://home">Open Glass Music</a>
  </div>
</body>
</html>`;
}
