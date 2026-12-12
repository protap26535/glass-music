-- ==============================================================================
-- 03_auto_new_song_notifications.sql
-- GLASS MUSIC — AUTOMATIC NEW SONG PUSH NOTIFICATION OUTBOX & TRIGGER
-- ==============================================================================
-- TARGET INSTANCE:
-- Project 1 — Main Relational Database (https://oobzfsnjhpbcfhmubvgn.supabase.co)
--
-- BEHAVIOR:
-- 1. Enqueues exactly ONE notification event per unique song_id when:
--    - A new song is inserted with is_published = true, OR
--    - An existing unpublished song transitions is_published: false -> true.
-- 2. NEVER fires when:
--    - An unpublished draft is inserted/updated (is_published = false).
--    - An already-published song's title, artist, album, cover, or lyrics are edited.
--    - Unrelated database operations occur.
-- 3. Guarantees idempotency via UNIQUE(song_id) & UNIQUE(idempotency_key).
-- 4. Invokes Edge Function 'notify-new-song' asynchronously via pg_net if enabled
--    (and never blocks song upload/publish even if pg_net or Vault is unconfigured).
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_net') THEN
        CREATE EXTENSION IF NOT EXISTS pg_net;
    END IF;
EXCEPTION WHEN OTHERS THEN
    RAISE NOTICE 'Enable pg_net from Supabase Dashboard -> Database -> Extensions if automatic creation is restricted: %', SQLERRM;
END $$;

-- ==============================================================================
-- 1. NOTIFICATION OUTBOX TABLE (Idempotent per song_id)
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.song_notification_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    song_id UUID NOT NULL REFERENCES public.songs(id) ON DELETE CASCADE,
    song_title TEXT NOT NULL,
    artist_name TEXT NOT NULL,
    cover_url TEXT,
    notification_type TEXT NOT NULL DEFAULT 'new_song',
    topic TEXT NOT NULL DEFAULT 'all_users',
    published_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    idempotency_key TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending'
        CHECK (status IN ('pending', 'processing', 'sent', 'failed', 'cancelled')),
    attempts INTEGER NOT NULL DEFAULT 0,
    fcm_message_id TEXT,
    http_status INTEGER,
    last_error TEXT,
    response_payload JSONB,
    last_attempt_at TIMESTAMPTZ,
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_song_notification_events_song_id UNIQUE (song_id),
    CONSTRAINT uq_song_notification_events_idempotency UNIQUE (idempotency_key)
);

ALTER TABLE public.song_notification_events
    ADD COLUMN IF NOT EXISTS published_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_song_notification_events_status_created
    ON public.song_notification_events(status, created_at);

-- ==============================================================================
-- 2. DELIVERY ATTEMPT AUDIT LOG TABLE
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.song_notification_delivery_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES public.song_notification_events(id) ON DELETE CASCADE,
    song_id UUID NOT NULL,
    attempt_number INTEGER NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('sent', 'failed', 'skipped')),
    http_status INTEGER,
    fcm_message_id TEXT,
    error_message TEXT,
    response_payload JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_song_notification_delivery_logs_event_id
    ON public.song_notification_delivery_logs(event_id, created_at DESC);

-- ==============================================================================
-- 3. ZERO-TRUST ROW LEVEL SECURITY (RLS)
-- ==============================================================================
ALTER TABLE public.song_notification_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.song_notification_delivery_logs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Service role full access on song_notification_events" ON public.song_notification_events;
DROP POLICY IF EXISTS "Admin read song_notification_events" ON public.song_notification_events;
CREATE POLICY "Service role full access on song_notification_events"
    ON public.song_notification_events FOR ALL
    USING ((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role')
    WITH CHECK ((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role');

CREATE POLICY "Admin read song_notification_events"
    ON public.song_notification_events FOR SELECT
    TO anon, authenticated
    USING (public.is_admin());

DROP POLICY IF EXISTS "Service role full access on song_notification_delivery_logs" ON public.song_notification_delivery_logs;
DROP POLICY IF EXISTS "Admin read song_notification_delivery_logs" ON public.song_notification_delivery_logs;
CREATE POLICY "Service role full access on song_notification_delivery_logs"
    ON public.song_notification_delivery_logs FOR ALL
    USING ((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role')
    WITH CHECK ((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role');

CREATE POLICY "Admin read song_notification_delivery_logs"
    ON public.song_notification_delivery_logs FOR SELECT
    TO anon, authenticated
    USING (public.is_admin());

-- ==============================================================================
-- 4. TRIGGER FUNCTION: ENQUEUE + ASYNC NON-BLOCKING EDGE FUNCTION DISPATCH
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.handle_song_published_notification()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, vault, extensions, net
AS $$
DECLARE
    v_event_id UUID;
    v_title TEXT;
    v_artist TEXT;
    v_cover TEXT;
    v_edge_url TEXT;
    v_webhook_secret TEXT;
    v_headers JSONB;
    v_payload JSONB;
    v_net_request_id BIGINT;
    v_diag_msg TEXT;
    v_published_at TIMESTAMPTZ;
    v_new_json JSONB;
BEGIN
    v_new_json := to_jsonb(NEW);

    -- Strict publish detection:
    -- 1. INSERT only when is_published = true
    -- 2. UPDATE only when transitioning false -> true
    IF TG_OP = 'INSERT' THEN
        IF COALESCE(NEW.is_published, false) IS NOT TRUE THEN
            RETURN NEW;
        END IF;
        v_published_at := COALESCE(NULLIF(v_new_json->>'created_at', '')::timestamptz, NOW());
    ELSIF TG_OP = 'UPDATE' THEN
        IF COALESCE(OLD.is_published, false) IS TRUE OR COALESCE(NEW.is_published, false) IS NOT TRUE THEN
            RETURN NEW;
        END IF;
        v_published_at := COALESCE(NULLIF(v_new_json->>'updated_at', '')::timestamptz, NOW());
    ELSE
        RETURN NEW;
    END IF;

    v_title := COALESCE(NULLIF(BTRIM(NEW.title), ''), 'New Track');
    v_artist := COALESCE(NULLIF(BTRIM(NEW.artist), ''), 'Glass Music Artist');
    v_cover := NULLIF(BTRIM(COALESCE(NEW.cover_url, '')), '');

    -- Idempotent enqueue: guaranteed at most one event row ever per unique song_id
    INSERT INTO public.song_notification_events (
        song_id,
        song_title,
        artist_name,
        cover_url,
        notification_type,
        topic,
        published_at,
        idempotency_key,
        status
    )
    VALUES (
        NEW.id,
        v_title,
        v_artist,
        v_cover,
        'new_song',
        'all_users',
        v_published_at,
        'new_song:' || NEW.id::text,
        'pending'
    )
    ON CONFLICT (song_id) DO NOTHING
    RETURNING id INTO v_event_id;

    -- Skip dispatch if this song already had an event created previously
    IF v_event_id IS NULL THEN
        RETURN NEW;
    END IF;

    -- Asynchronous non-blocking Edge Function invocation via pg_net (if installed)
    -- Wrapped in EXCEPTION block so network/secret issues NEVER block song uploads.
    BEGIN
        IF NOT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = 'net') THEN
            v_diag_msg := 'pg_net extension (net schema) is not enabled; enable pg_net or use a Supabase Database Webhook on public.songs/song_notification_events -> notify-new-song';
            UPDATE public.song_notification_events
            SET last_error = v_diag_msg, updated_at = NOW()
            WHERE id = v_event_id;
            RAISE WARNING '[GlassMusicBackend] % (song=%, event=%)', v_diag_msg, NEW.id, v_event_id;
            RETURN NEW;
        END IF;

        BEGIN
            SELECT decrypted_secret INTO v_edge_url
            FROM vault.decrypted_secrets
            WHERE name = 'glass_music_notify_edge_url'
            LIMIT 1;
        EXCEPTION WHEN OTHERS THEN
            v_edge_url := NULL;
        END;

        IF v_edge_url IS NULL OR BTRIM(v_edge_url) = '' THEN
            v_edge_url := 'https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/notify-new-song';
        END IF;

        BEGIN
            SELECT decrypted_secret INTO v_webhook_secret
            FROM vault.decrypted_secrets
            WHERE name = 'notify_webhook_secret'
            LIMIT 1;
        EXCEPTION WHEN OTHERS THEN
            v_webhook_secret := NULL;
        END;

        IF v_webhook_secret IS NULL OR BTRIM(v_webhook_secret) = '' THEN
            v_diag_msg := 'Vault secret notify_webhook_secret is missing or inaccessible; create it in Vault or configure a Supabase Database Webhook with x-webhook-secret header';
            UPDATE public.song_notification_events
            SET last_error = v_diag_msg, updated_at = NOW()
            WHERE id = v_event_id;
            RAISE WARNING '[GlassMusicBackend] % (song=%, event=%)', v_diag_msg, NEW.id, v_event_id;
            RETURN NEW;
        END IF;

        v_headers := jsonb_build_object(
            'Content-Type', 'application/json',
            'x-webhook-secret', v_webhook_secret
        );
        v_payload := jsonb_build_object(
            'event_id', v_event_id,
            'song_id', NEW.id,
            'song_title', v_title,
            'artist_name', v_artist,
            'cover_url', v_cover,
            'published_at', v_published_at,
            'notification_type', 'new_song',
            'trigger_op', TG_OP
        );

        SELECT net.http_post(
            url := v_edge_url,
            headers := v_headers,
            body := v_payload,
            timeout_milliseconds := 10000
        ) INTO v_net_request_id;

        RAISE LOG '[GlassMusicPublish] Queued async notify-new-song pg_net request_id=% for song=% event=%', v_net_request_id, NEW.id, v_event_id;
    EXCEPTION WHEN OTHERS THEN
        v_diag_msg := 'pg_net async dispatch error: ' || SQLERRM;
        BEGIN
            UPDATE public.song_notification_events
            SET last_error = v_diag_msg, updated_at = NOW()
            WHERE id = v_event_id;
        EXCEPTION WHEN OTHERS THEN
            NULL;
        END;
        RAISE WARNING '[GlassMusicBackend] notify-new-song async dispatch skipped for song %: %', NEW.id, SQLERRM;
    END;

    RETURN NEW;
END;
$$;

-- ==============================================================================
-- 5. ATTACH TRIGGER STRICTLY ON INSERT OR is_published COLUMN UPDATES
-- ==============================================================================
DROP TRIGGER IF EXISTS trg_notify_new_song_published ON public.songs;
CREATE TRIGGER trg_notify_new_song_published
    AFTER INSERT OR UPDATE OF is_published ON public.songs
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_song_published_notification();

-- Reload PostgREST schema cache
NOTIFY pgrst, 'reload schema';

-- ==============================================================================
-- 6. VAULT SECRETS & OPTIONAL RETRY SCHEDULE SETUP (RUN ONCE IN SQL EDITOR)
-- ==============================================================================
-- Replace <STRONG_RANDOM_SECRET> with the same NOTIFY_WEBHOOK_SECRET set in
-- Supabase Edge Function Secrets:
--
--   SELECT vault.create_secret('<STRONG_RANDOM_SECRET>', 'notify_webhook_secret');
--   SELECT vault.create_secret(
--     'https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/notify-new-song',
--     'glass_music_notify_edge_url'
--   );
--
-- Optional: Enable pg_net & pg_cron in Dashboard -> Database -> Extensions, then
-- schedule safe automatic retry of failed/pending notifications every 5 minutes:
--
--   SELECT cron.schedule(
--     'retry-pending-new-song-notifications',
--     '*/5 * * * *',
--     $$
--     SELECT net.http_post(
--       url := 'https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/notify-new-song',
--       headers := jsonb_build_object(
--         'Content-Type', 'application/json',
--         'x-webhook-secret', (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'notify_webhook_secret' LIMIT 1)
--       ),
--       body := '{"mode":"retry_pending","limit":10}'::jsonb
--     );
--     $$
--   );
-- ==============================================================================
