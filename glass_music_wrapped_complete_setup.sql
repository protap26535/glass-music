-- ==============================================================================
-- glass_music_wrapped_complete_setup.sql
-- GLASS MUSIC — ULTIMATE MUSIC WRAPPED ECOSYSTEM (SUPABASE MAIN BACKEND)
-- ==============================================================================
-- TARGET INSTANCE:
--   Project 1 — Main Relational Database (https://oobzfsnjhpbcfhmubvgn.supabase.co)
--
-- FEATURES IMPLEMENTED IN THIS SINGLE IDEMPOTENT SCRIPT:
--   1. Admin & Privacy Settings (`public.wrapped_settings`, `public.wrapped_user_profiles`)
--   2. Deduplicated Listening Sessions & Events (`public.listening_sessions`, `public.listening_events`)
--      including safe playback context (`playback_context`, `context_playlist_id`, `context_playlist_name`),
--      `album_id`, and `track_release_year`
--   3. Automatic `Asia/Dhaka` Date-Component & Server Qualification Trigger on `listening_events`
--   4. Immutable Personal & Global Wrapped Snapshots (`personal_wrapped_snapshots`, `global_wrapped_snapshots`)
--      with Top 20 Songs, Top 20 Artists, Top 10 Albums, Top 10 Genres + per-genre top tracks,
--      First Song, Top Playlist, Listening Age (data-gated), Habits, Timeline, Discoveries,
--      Emerging Artists, Global Personality Distribution, & Analytics Scores
--   5. Privacy-Safe Anonymous Audio Twin Matcher (`public.get_anonymous_audio_twin`)
--   6. Exact `Asia/Dhaka` Publication & Expiration Window Functions:
--        - Yearly Wrapped: Data [Jan 1 .. Dec 19], Published Dec 20, Active Dec 20..Jan 12, Archived >= Jan 13
--        - Monthly Wrapped: Data [Previous Month], Published 1st, Active 1st..5th, Archived >= 6th
--   7. Auto Catch-Up Scheduler & Job Audit (`public.wrapped_job_runs`, `public.run_due_wrapped_jobs`)
--   8. Zero-Trust Row Level Security (RLS) with Fixed `search_path`
--   9. Safe Conditional `pg_cron` Schedule Registration (`18:05 UTC` == `00:05 Asia/Dhaka` daily)
--
-- EXECUTION:
--   Open Supabase Dashboard -> Project 1 -> SQL Editor -> Paste entire script & Run.
-- ==============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ==============================================================================
-- SECTION 1: SETTINGS & LISTENER PROFILE METADATA
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.wrapped_settings (
    id INTEGER PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    exclude_admin_from_global BOOLEAN NOT NULL DEFAULT true,
    admin_emails TEXT[] NOT NULL DEFAULT ARRAY['protapbarmon865@gmail.com', 'b98072997@gmail.com'],
    admin_uids TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    excluded_user_ids TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    min_global_listeners INTEGER NOT NULL DEFAULT 3 CHECK (min_global_listeners >= 1),
    min_qualified_listen_ms INTEGER NOT NULL DEFAULT 30000 CHECK (min_qualified_listen_ms >= 3000),
    min_short_track_floor_ms INTEGER NOT NULL DEFAULT 3000 CHECK (min_short_track_floor_ms >= 1000),
    max_daily_user_listen_ms BIGINT NOT NULL DEFAULT 79200000 CHECK (max_daily_user_listen_ms > 0),
    timezone TEXT NOT NULL DEFAULT 'Asia/Dhaka',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO public.wrapped_settings (id)
VALUES (1)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.wrapped_user_profiles (
    user_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL DEFAULT 'Glass Listener',
    avatar_url TEXT,
    is_admin BOOLEAN NOT NULL DEFAULT false,
    is_test_account BOOLEAN NOT NULL DEFAULT false,
    exclude_from_global BOOLEAN NOT NULL DEFAULT false,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ==============================================================================
-- SECTION 2: LISTENING SESSIONS, EVENTS & LIFECYCLE AUDIT (ACCURATE REAL PLAYBACK)
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.listening_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id TEXT NOT NULL UNIQUE,
    user_id TEXT NOT NULL,
    device_id TEXT NOT NULL DEFAULT 'android',
    song_id TEXT NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    total_listened_ms BIGINT NOT NULL DEFAULT 0 CHECK (total_listened_ms >= 0),
    actual_listened_ms BIGINT NOT NULL DEFAULT 0 CHECK (actual_listened_ms >= 0),
    song_duration_ms BIGINT NOT NULL DEFAULT 0 CHECK (song_duration_ms >= 0),
    qualified_play BOOLEAN NOT NULL DEFAULT false,
    completed BOOLEAN NOT NULL DEFAULT false,
    last_position_ms BIGINT NOT NULL DEFAULT 0 CHECK (last_position_ms >= 0),
    playback_context TEXT NOT NULL DEFAULT 'library',
    context_playlist_id TEXT,
    context_playlist_name TEXT,
    pause_count INTEGER NOT NULL DEFAULT 0,
    seek_count INTEGER NOT NULL DEFAULT 0,
    buffer_count INTEGER NOT NULL DEFAULT 0,
    sync_status TEXT NOT NULL DEFAULT 'synced',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS actual_listened_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS song_duration_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS qualified_play BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS completed BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS last_position_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS playback_context TEXT NOT NULL DEFAULT 'library';
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS context_playlist_id TEXT;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS context_playlist_name TEXT;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS pause_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS seek_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS buffer_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_sessions ADD COLUMN IF NOT EXISTS sync_status TEXT NOT NULL DEFAULT 'synced';

CREATE TABLE IF NOT EXISTS public.listening_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id TEXT NOT NULL UNIQUE,
    session_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    device_id TEXT NOT NULL DEFAULT 'android',
    event_type TEXT NOT NULL DEFAULT 'session_summary',
    song_id TEXT NOT NULL,
    catalog_song_id UUID REFERENCES public.songs(id) ON DELETE SET NULL,
    song_title TEXT NOT NULL,
    artist_id TEXT,
    artist_name TEXT NOT NULL,
    album_id TEXT,
    album_name TEXT NOT NULL DEFAULT 'Unknown Album',
    genre TEXT NOT NULL DEFAULT 'Unknown',
    artwork_url TEXT,
    is_online_track BOOLEAN NOT NULL DEFAULT false,
    track_release_year INTEGER NOT NULL DEFAULT 0,
    track_duration_ms BIGINT NOT NULL DEFAULT 0 CHECK (track_duration_ms >= 0),
    listened_ms BIGINT NOT NULL CHECK (listened_ms > 0 AND listened_ms <= 86400000),
    playback_position_ms BIGINT NOT NULL DEFAULT 0,
    listened_delta_ms BIGINT NOT NULL DEFAULT 0,
    last_position_ms BIGINT NOT NULL DEFAULT 0,
    pause_count INTEGER NOT NULL DEFAULT 0,
    seek_count INTEGER NOT NULL DEFAULT 0,
    buffer_count INTEGER NOT NULL DEFAULT 0,
    is_qualified_play BOOLEAN NOT NULL DEFAULT false,
    completed BOOLEAN NOT NULL DEFAULT false,
    playback_context TEXT NOT NULL DEFAULT 'library',
    context_playlist_id TEXT,
    context_playlist_name TEXT,
    sync_status TEXT NOT NULL DEFAULT 'synced',
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    played_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ NOT NULL,
    dhaka_date DATE NOT NULL,
    dhaka_year INTEGER NOT NULL,
    dhaka_month INTEGER NOT NULL CHECK (dhaka_month BETWEEN 1 AND 12),
    dhaka_hour INTEGER NOT NULL CHECK (dhaka_hour BETWEEN 0 AND 23),
    dhaka_weekday INTEGER NOT NULL CHECK (dhaka_weekday BETWEEN 1 AND 7),
    is_excluded_from_global BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Non-destructive column additions if upgrading an earlier listening_events table
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS album_id TEXT;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS playback_context TEXT NOT NULL DEFAULT 'library';
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS context_playlist_id TEXT;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS context_playlist_name TEXT;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS track_release_year INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS event_type TEXT NOT NULL DEFAULT 'session_summary';
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS playback_position_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS listened_delta_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS last_position_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS pause_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS seek_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS buffer_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS sync_status TEXT NOT NULL DEFAULT 'synced';
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS metadata JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE public.listening_events ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE TABLE IF NOT EXISTS public.listening_lifecycle_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    log_id TEXT NOT NULL UNIQUE,
    session_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    song_id TEXT NOT NULL,
    event_type TEXT NOT NULL CHECK (event_type IN ('start', 'pause', 'resume', 'seek', 'skip', 'complete', 'buffer_start', 'buffer_end', 'checkpoint', 'stop')),
    playback_position_ms BIGINT NOT NULL DEFAULT 0,
    listened_delta_ms BIGINT NOT NULL DEFAULT 0,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_listening_events_user_played_at
    ON public.listening_events (user_id, played_at DESC);

CREATE INDEX IF NOT EXISTS idx_listening_events_played_at
    ON public.listening_events (played_at DESC);

CREATE INDEX IF NOT EXISTS idx_listening_events_dhaka_ym_user
    ON public.listening_events (dhaka_year, dhaka_month, user_id);

CREATE INDEX IF NOT EXISTS idx_listening_events_song_id
    ON public.listening_events (song_id, played_at DESC);

CREATE INDEX IF NOT EXISTS idx_listening_events_global_eligible
    ON public.listening_events (played_at, is_excluded_from_global, is_qualified_play);

CREATE INDEX IF NOT EXISTS idx_listening_events_playlist_ctx
    ON public.listening_events (user_id, context_playlist_name, played_at DESC)
    WHERE context_playlist_name IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_listening_sessions_user_started
    ON public.listening_sessions (user_id, started_at DESC);

CREATE INDEX IF NOT EXISTS idx_listening_lifecycle_user_session
    ON public.listening_lifecycle_logs (user_id, session_id, occurred_at ASC);

-- ==============================================================================
-- SECTION 3: MAINTAINED ANALYTICS TABLES, NORMALIZED WRAPPED SNAPSHOTS & ITEMS
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.user_daily_statistics (
    user_id TEXT NOT NULL,
    stat_date DATE NOT NULL,
    dhaka_year INTEGER NOT NULL,
    dhaka_month INTEGER NOT NULL CHECK (dhaka_month BETWEEN 1 AND 12),
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    qualified_plays INTEGER NOT NULL DEFAULT 0,
    sessions_count INTEGER NOT NULL DEFAULT 0,
    completed_plays INTEGER NOT NULL DEFAULT 0,
    unique_songs_count INTEGER NOT NULL DEFAULT 0,
    unique_artists_count INTEGER NOT NULL DEFAULT 0,
    morning_ms BIGINT NOT NULL DEFAULT 0,
    afternoon_ms BIGINT NOT NULL DEFAULT 0,
    evening_ms BIGINT NOT NULL DEFAULT 0,
    night_ms BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, stat_date)
);

CREATE TABLE IF NOT EXISTS public.user_song_statistics (
    user_id TEXT NOT NULL,
    song_id TEXT NOT NULL,
    song_title TEXT NOT NULL,
    artist_id TEXT,
    artist_name TEXT NOT NULL,
    album_id TEXT,
    album_name TEXT NOT NULL DEFAULT 'Unknown Album',
    genre TEXT NOT NULL DEFAULT 'Unknown',
    artwork_url TEXT,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    qualified_plays INTEGER NOT NULL DEFAULT 0,
    completed_plays INTEGER NOT NULL DEFAULT 0,
    first_listened_at TIMESTAMPTZ NOT NULL,
    last_listened_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, song_id)
);

CREATE TABLE IF NOT EXISTS public.user_artist_statistics (
    user_id TEXT NOT NULL,
    artist_key TEXT NOT NULL,
    artist_id TEXT,
    artist_name TEXT NOT NULL,
    image_url TEXT,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    qualified_plays INTEGER NOT NULL DEFAULT 0,
    distinct_songs_count INTEGER NOT NULL DEFAULT 0,
    active_days_count INTEGER NOT NULL DEFAULT 0,
    first_listened_at TIMESTAMPTZ NOT NULL,
    last_listened_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, artist_key)
);

CREATE TABLE IF NOT EXISTS public.user_album_statistics (
    user_id TEXT NOT NULL,
    album_key TEXT NOT NULL,
    album_id TEXT,
    album_name TEXT NOT NULL,
    artist_name TEXT NOT NULL,
    artwork_url TEXT,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    qualified_plays INTEGER NOT NULL DEFAULT 0,
    distinct_songs_count INTEGER NOT NULL DEFAULT 0,
    first_listened_at TIMESTAMPTZ NOT NULL,
    last_listened_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, album_key)
);

CREATE TABLE IF NOT EXISTS public.user_genre_statistics (
    user_id TEXT NOT NULL,
    genre_key TEXT NOT NULL,
    genre_name TEXT NOT NULL,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    qualified_plays INTEGER NOT NULL DEFAULT 0,
    distinct_songs_count INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, genre_key)
);

CREATE INDEX IF NOT EXISTS idx_user_daily_stats_ym
    ON public.user_daily_statistics (user_id, dhaka_year, dhaka_month);

CREATE INDEX IF NOT EXISTS idx_user_song_stats_rank
    ON public.user_song_statistics (user_id, qualified_plays DESC, total_listen_ms DESC);

CREATE INDEX IF NOT EXISTS idx_user_artist_stats_rank
    ON public.user_artist_statistics (user_id, total_listen_ms DESC, qualified_plays DESC);

CREATE INDEX IF NOT EXISTS idx_user_album_stats_rank
    ON public.user_album_statistics (user_id, total_listen_ms DESC, qualified_plays DESC);

CREATE TABLE IF NOT EXISTS public.personal_wrapped_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id TEXT NOT NULL,
    period_type TEXT NOT NULL CHECK (period_type IN ('monthly', 'yearly')),
    period_key TEXT NOT NULL,
    period_year INTEGER NOT NULL,
    period_month INTEGER CHECK (period_month IS NULL OR (period_month BETWEEN 1 AND 12)),
    window_start TIMESTAMPTZ NOT NULL,
    window_end TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status TEXT NOT NULL DEFAULT 'published',
    is_immutable BOOLEAN NOT NULL DEFAULT true,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    total_listening_ms BIGINT NOT NULL DEFAULT 0,
    total_qualified_plays INTEGER NOT NULL DEFAULT 0,
    unique_songs_count INTEGER NOT NULL DEFAULT 0,
    unique_artists_count INTEGER NOT NULL DEFAULT 0,
    unique_albums_count INTEGER NOT NULL DEFAULT 0,
    total_genres_count INTEGER NOT NULL DEFAULT 0,
    active_days INTEGER NOT NULL DEFAULT 0,
    longest_streak INTEGER NOT NULL DEFAULT 0,
    current_streak INTEGER NOT NULL DEFAULT 0,
    top_song_id TEXT,
    top_artist_id TEXT,
    top_album_id TEXT,
    top_genre TEXT,
    first_listened_song_id TEXT,
    last_listened_song_id TEXT,
    most_replayed_song_id TEXT,
    listening_personality_code TEXT NOT NULL DEFAULT 'new_listener',
    personality_title TEXT NOT NULL DEFAULT 'New Listener',
    listening_archetype TEXT NOT NULL DEFAULT 'New Listener',
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    report_generated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    calculation_version INTEGER NOT NULL DEFAULT 2,
    generated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, period_type, period_key)
);

-- Non-destructive upgrade columns for existing personal_wrapped_snapshots installations
ALTER TABLE public.personal_wrapped_snapshots DROP CONSTRAINT IF EXISTS personal_wrapped_snapshots_status_check;
ALTER TABLE public.personal_wrapped_snapshots
    ADD CONSTRAINT personal_wrapped_snapshots_status_check
    CHECK (status IN ('in_progress', 'published', 'archived'));

ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS total_listening_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS unique_albums_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS total_genres_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS active_days INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS longest_streak INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS current_streak INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS top_song_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS top_artist_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS top_album_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS top_genre TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS first_listened_song_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS last_listened_song_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS most_replayed_song_id TEXT;
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS listening_archetype TEXT NOT NULL DEFAULT 'New Listener';
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS report_generated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.personal_wrapped_snapshots ADD COLUMN IF NOT EXISTS calculation_version INTEGER NOT NULL DEFAULT 2;

CREATE INDEX IF NOT EXISTS idx_personal_wrapped_user_lookup
    ON public.personal_wrapped_snapshots (user_id, period_type, period_year DESC, period_month DESC);

CREATE TABLE IF NOT EXISTS public.personal_wrapped_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    snapshot_id UUID REFERENCES public.personal_wrapped_snapshots(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL,
    period_type TEXT NOT NULL CHECK (period_type IN ('monthly', 'yearly')),
    period_key TEXT NOT NULL,
    item_type TEXT NOT NULL CHECK (item_type IN ('top_song', 'top_artist', 'top_album', 'top_genre', 'discovery')),
    item_rank INTEGER NOT NULL,
    song_id TEXT,
    artist_id TEXT,
    album_id TEXT,
    genre TEXT,
    title TEXT NOT NULL,
    subtitle TEXT,
    artwork_url TEXT,
    play_count INTEGER NOT NULL DEFAULT 0,
    listened_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, period_type, period_key, item_type, item_rank)
);

CREATE INDEX IF NOT EXISTS idx_personal_wrapped_items_lookup
    ON public.personal_wrapped_items (user_id, period_type, period_key, item_type, item_rank);

CREATE TABLE IF NOT EXISTS public.global_wrapped_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    period_type TEXT NOT NULL CHECK (period_type IN ('monthly', 'yearly')),
    period_key TEXT NOT NULL,
    period_year INTEGER NOT NULL,
    period_month INTEGER CHECK (period_month IS NULL OR (period_month BETWEEN 1 AND 12)),
    window_start TIMESTAMPTZ NOT NULL,
    window_end TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status TEXT NOT NULL DEFAULT 'published' CHECK (status IN ('published', 'archived')),
    is_immutable BOOLEAN NOT NULL DEFAULT true,
    is_sufficient_data BOOLEAN NOT NULL DEFAULT false,
    eligible_listeners_count INTEGER NOT NULL DEFAULT 0,
    total_listen_ms BIGINT NOT NULL DEFAULT 0,
    total_qualified_plays INTEGER NOT NULL DEFAULT 0,
    excluded_admin_events BOOLEAN NOT NULL DEFAULT true,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    generated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (period_type, period_key)
);

CREATE INDEX IF NOT EXISTS idx_global_wrapped_lookup
    ON public.global_wrapped_snapshots (period_type, period_year DESC, period_month DESC);

CREATE TABLE IF NOT EXISTS public.wrapped_job_runs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_name TEXT NOT NULL,
    period_type TEXT NOT NULL CHECK (period_type IN ('monthly', 'yearly', 'maintenance')),
    period_key TEXT NOT NULL,
    triggered_by TEXT NOT NULL DEFAULT 'scheduler',
    status TEXT NOT NULL CHECK (status IN ('running', 'succeeded', 'skipped', 'failed')),
    processed_users INTEGER NOT NULL DEFAULT 0,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_wrapped_job_runs_lookup
    ON public.wrapped_job_runs (period_type, period_key, started_at DESC);

-- ==============================================================================
-- SECTION 4: TRIGGERS FOR UPDATED_AT & ASIA/DHAKA EVENT NORMALIZATION
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.wrapped_touch_updated_at()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = public, pg_temp
AS $$
BEGIN
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_wrapped_settings_updated_at ON public.wrapped_settings;
CREATE TRIGGER trg_wrapped_settings_updated_at
BEFORE UPDATE ON public.wrapped_settings
FOR EACH ROW EXECUTE FUNCTION public.wrapped_touch_updated_at();

DROP TRIGGER IF EXISTS trg_wrapped_user_profiles_updated_at ON public.wrapped_user_profiles;
CREATE TRIGGER trg_wrapped_user_profiles_updated_at
BEFORE UPDATE ON public.wrapped_user_profiles
FOR EACH ROW EXECUTE FUNCTION public.wrapped_touch_updated_at();

DROP TRIGGER IF EXISTS trg_listening_sessions_updated_at ON public.listening_sessions;
CREATE TRIGGER trg_listening_sessions_updated_at
BEFORE UPDATE ON public.listening_sessions
FOR EACH ROW EXECUTE FUNCTION public.wrapped_touch_updated_at();

DROP TRIGGER IF EXISTS trg_personal_wrapped_updated_at ON public.personal_wrapped_snapshots;
CREATE TRIGGER trg_personal_wrapped_updated_at
BEFORE UPDATE ON public.personal_wrapped_snapshots
FOR EACH ROW EXECUTE FUNCTION public.wrapped_touch_updated_at();

DROP TRIGGER IF EXISTS trg_global_wrapped_updated_at ON public.global_wrapped_snapshots;
CREATE TRIGGER trg_global_wrapped_updated_at
BEFORE UPDATE ON public.global_wrapped_snapshots
FOR EACH ROW EXECUTE FUNCTION public.wrapped_touch_updated_at();

CREATE OR REPLACE FUNCTION public.wrapped_normalize_listening_event()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_dhaka TIMESTAMP;
    v_settings public.wrapped_settings%ROWTYPE;
    v_profile public.wrapped_user_profiles%ROWTYPE;
    v_standard_ms BIGINT;
BEGIN
    SELECT * INTO v_settings FROM public.wrapped_settings WHERE id = 1;
    SELECT * INTO v_profile FROM public.wrapped_user_profiles WHERE user_id = NEW.user_id;

    -- Derive Asia/Dhaka breakdown deterministically on server
    v_dhaka := NEW.played_at AT TIME ZONE 'Asia/Dhaka';
    NEW.dhaka_date := v_dhaka::date;
    NEW.dhaka_year := EXTRACT(YEAR FROM v_dhaka)::integer;
    NEW.dhaka_month := EXTRACT(MONTH FROM v_dhaka)::integer;
    NEW.dhaka_hour := EXTRACT(HOUR FROM v_dhaka)::integer;
    NEW.dhaka_weekday := EXTRACT(ISODOW FROM v_dhaka)::integer;

    -- Authoritative qualified-play policy (identical to Kotlin ListeningSessionAccumulator.computeQualifiedPlay):
    --   - Tracks > 30s: at least 30s (min_qualified_listen_ms) of actual active listening.
    --   - Tracks 6s..30s: at least 50% of track duration (>= 3s floor).
    --   - Ultra-short tracks (1s..<6s): completed AND >= max(1s, duration/2).
    --   - Unknown duration (<=0): >= 30s OR (completed AND >= 3s).
    v_standard_ms := COALESCE(v_settings.min_qualified_listen_ms, 30000);
    IF NEW.listened_ms <= 0 THEN
        NEW.is_qualified_play := false;
    ELSIF NEW.track_duration_ms > v_standard_ms THEN
        NEW.is_qualified_play := NEW.listened_ms >= v_standard_ms;
    ELSIF NEW.track_duration_ms >= 6000 THEN
        NEW.is_qualified_play := NEW.listened_ms >= GREATEST(COALESCE(v_settings.min_short_track_floor_ms, 3000), NEW.track_duration_ms / 2);
    ELSIF NEW.track_duration_ms >= 1000 THEN
        NEW.is_qualified_play := COALESCE(NEW.completed, false)
            AND NEW.listened_ms >= GREATEST(1000, NEW.track_duration_ms / 2);
    ELSE
        NEW.is_qualified_play := NEW.listened_ms >= v_standard_ms
            OR (COALESCE(NEW.completed, false) AND NEW.listened_ms >= COALESCE(v_settings.min_short_track_floor_ms, 3000));
    END IF;

    -- Respect admin & test-account global exclusion setting
    IF (
        (COALESCE(v_settings.exclude_admin_from_global, true) AND (
            COALESCE(v_profile.is_admin, false)
            OR NEW.user_id = ANY(COALESCE(v_settings.admin_uids, ARRAY[]::TEXT[]))
        ))
        OR COALESCE(v_profile.is_test_account, false)
        OR COALESCE(v_profile.exclude_from_global, false)
        OR NEW.user_id = ANY(COALESCE(v_settings.excluded_user_ids, ARRAY[]::TEXT[]))
    ) THEN
        NEW.is_excluded_from_global := true;
    END IF;

    IF NEW.ended_at < NEW.played_at THEN
        NEW.ended_at := NEW.played_at + ((NEW.listened_ms::text || ' milliseconds')::interval);
    END IF;

    IF COALESCE(trim(NEW.playback_context), '') = '' THEN
        NEW.playback_context := 'library';
    END IF;
    IF COALESCE(trim(NEW.event_type), '') = '' THEN
        NEW.event_type := 'session_summary';
    END IF;
    IF COALESCE(trim(NEW.sync_status), '') = '' THEN
        NEW.sync_status := 'synced';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_wrapped_normalize_listening_event ON public.listening_events;
CREATE TRIGGER trg_wrapped_normalize_listening_event
BEFORE INSERT ON public.listening_events
FOR EACH ROW EXECUTE FUNCTION public.wrapped_normalize_listening_event();

-- ==============================================================================
-- SECTION 5: EXACT ASIA/DHAKA PUBLICATION & WINDOW CALCULATORS
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.wrapped_monthly_window(p_release_year INTEGER, p_release_month INTEGER)
RETURNS TABLE (
    period_type TEXT,
    period_key TEXT,
    period_year INTEGER,
    period_month INTEGER,
    window_start TIMESTAMPTZ,
    window_end TIMESTAMPTZ,
    published_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ
)
LANGUAGE plpgsql
IMMUTABLE
SET search_path = public, pg_temp
AS $$
DECLARE
    v_release_start TIMESTAMP;
    v_data_start TIMESTAMP;
    v_data_year INTEGER;
    v_data_month INTEGER;
BEGIN
    v_release_start := make_timestamp(p_release_year, p_release_month, 1, 0, 0, 0);
    v_data_start := v_release_start - INTERVAL '1 month';
    v_data_year := EXTRACT(YEAR FROM v_data_start)::integer;
    v_data_month := EXTRACT(MONTH FROM v_data_start)::integer;

    period_type := 'monthly';
    period_key := format('%s-%s', v_data_year, lpad(v_data_month::text, 2, '0'));
    period_year := v_data_year;
    period_month := v_data_month;
    window_start := v_data_start AT TIME ZONE 'Asia/Dhaka';
    window_end := v_release_start AT TIME ZONE 'Asia/Dhaka';
    published_at := v_release_start AT TIME ZONE 'Asia/Dhaka';
    expires_at := make_timestamp(p_release_year, p_release_month, 6, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    RETURN NEXT;
END;
$$;

CREATE OR REPLACE FUNCTION public.wrapped_yearly_window(p_recap_year INTEGER)
RETURNS TABLE (
    period_type TEXT,
    period_key TEXT,
    period_year INTEGER,
    period_month INTEGER,
    window_start TIMESTAMPTZ,
    window_end TIMESTAMPTZ,
    published_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ
)
LANGUAGE plpgsql
IMMUTABLE
SET search_path = public, pg_temp
AS $$
BEGIN
    period_type := 'yearly';
    period_key := p_recap_year::text;
    period_year := p_recap_year;
    period_month := NULL;
    window_start := make_timestamp(p_recap_year, 1, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    window_end := make_timestamp(p_recap_year, 12, 20, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    published_at := make_timestamp(p_recap_year, 12, 20, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    expires_at := make_timestamp(p_recap_year + 1, 1, 13, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    RETURN NEXT;
END;
$$;

CREATE OR REPLACE FUNCTION public.wrapped_get_publication_status(p_now TIMESTAMPTZ DEFAULT NOW())
RETURNS JSONB
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_dhaka TIMESTAMP := p_now AT TIME ZONE 'Asia/Dhaka';
    v_year INTEGER := EXTRACT(YEAR FROM v_dhaka)::integer;
    v_month INTEGER := EXTRACT(MONTH FROM v_dhaka)::integer;
    v_day INTEGER := EXTRACT(DAY FROM v_dhaka)::integer;
    v_monthly RECORD;
    v_yearly RECORD;
    v_yearly_target_year INTEGER;
    v_monthly_active BOOLEAN := false;
    v_yearly_active BOOLEAN := false;
BEGIN
    SELECT * INTO v_monthly FROM public.wrapped_monthly_window(v_year, v_month);
    v_monthly_active := p_now >= v_monthly.published_at AND p_now < v_monthly.expires_at;

    IF v_month = 12 AND v_day >= 20 THEN
        v_yearly_target_year := v_year;
    ELSE
        v_yearly_target_year := v_year - 1;
    END IF;

    SELECT * INTO v_yearly FROM public.wrapped_yearly_window(v_yearly_target_year);
    v_yearly_active := p_now >= v_yearly.published_at AND p_now < v_yearly.expires_at;

    RETURN jsonb_build_object(
        'timezone', 'Asia/Dhaka',
        'dhaka_now', to_char(v_dhaka, 'YYYY-MM-DD"T"HH24:MI:SS'),
        'monthly', jsonb_build_object(
            'is_active', v_monthly_active,
            'period_key', v_monthly.period_key,
            'period_year', v_monthly.period_year,
            'period_month', v_monthly.period_month,
            'published_at', v_monthly.published_at,
            'expires_at', v_monthly.expires_at,
            'is_due_to_publish', p_now >= v_monthly.published_at
        ),
        'yearly', jsonb_build_object(
            'is_active', v_yearly_active,
            'period_key', v_yearly.period_key,
            'period_year', v_yearly.period_year,
            'published_at', v_yearly.published_at,
            'expires_at', v_yearly.expires_at,
            'is_due_to_publish', p_now >= v_yearly.published_at
        )
    );
END;
$$;

-- ==============================================================================
-- SECTION 6: DETERMINISTIC PERSONALITY CLASSIFIER (RULE-BASED)
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.wrapped_compute_personality(
    p_total_plays INTEGER,
    p_unique_songs INTEGER,
    p_night_ratio NUMERIC,
    p_day_ratio NUMERIC,
    p_repeat_concentration NUMERIC,
    p_discovery_ratio NUMERIC,
    p_genre_count INTEGER
)
RETURNS JSONB
LANGUAGE plpgsql
IMMUTABLE
SET search_path = public, pg_temp
AS $$
DECLARE
    v_code TEXT := 'balanced_listener';
    v_title TEXT := 'The Rhythmic Curator';
    v_subtitle TEXT := 'You balance familiar favorites with fresh sounds throughout the week.';
    v_reason TEXT;
BEGIN
    IF COALESCE(p_total_plays, 0) < 3 THEN
        RETURN jsonb_build_object(
            'code', 'fresh_explorer',
            'title', 'The Fresh Listener',
            'subtitle', 'Your Wrapped journey is just getting started—every track shapes your soundprint.',
            'reason', format('%s qualified plays recorded so far.', COALESCE(p_total_plays, 0))
        );
    END IF;

    IF p_night_ratio >= 0.58 THEN
        v_code := 'midnight_dreamer';
        v_title := 'The Midnight Listener';
        v_subtitle := 'When the city quiets down, your headphones come alive.';
        v_reason := format('%s%% of your listening happened at night.', round(p_night_ratio * 100));
    ELSIF p_repeat_concentration >= 0.42 THEN
        v_code := 'loop_devotee';
        v_title := 'The Loop Devotee';
        v_subtitle := 'When a song captures your mood, you keep it on repeat until you know every note.';
        v_reason := format('%s%% of your plays went to your top favorites.', round(p_repeat_concentration * 100));
    ELSIF p_discovery_ratio >= 0.50 AND p_unique_songs >= 8 THEN
        v_code := 'sound_explorer';
        v_title := 'The Sound Explorer';
        v_subtitle := 'Always chasing what is next—you constantly welcome new artists and tracks.';
        v_reason := format('%s%% of your songs were brand new discoveries.', round(p_discovery_ratio * 100));
    ELSIF p_genre_count >= 4 AND p_unique_songs >= 10 THEN
        v_code := 'genre_voyager';
        v_title := 'The Genre Voyager';
        v_subtitle := 'Your queue shifts seamlessly across moods, tempos, and musical worlds.';
        v_reason := format('You explored %s distinct genres.', p_genre_count);
    ELSIF p_day_ratio >= 0.62 THEN
        v_code := 'daylight_groove';
        v_title := 'The Daylight Companion';
        v_subtitle := 'Music powers your mornings, commutes, and afternoons from sunrise onward.';
        v_reason := format('%s%% of your listening happened during daytime hours.', round(p_day_ratio * 100));
    ELSE
        v_code := 'melody_architect';
        v_title := 'The Melody Architect';
        v_subtitle := 'Thoughtful, consistent, and deeply connected to the songs that define your moments.';
        v_reason := format('%s songs across %s qualified plays.', p_unique_songs, p_total_plays);
    END IF;

    RETURN jsonb_build_object(
        'code', v_code,
        'title', v_title,
        'subtitle', v_subtitle,
        'reason', v_reason
    );
END;
$$;

-- ==============================================================================
-- SECTION 7: CONTINUOUS ANALYTICS AGGREGATE REFRESH + EVENT INGESTION RPC
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.refresh_user_listening_statistics(p_user_id TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
    IF COALESCE(trim(p_user_id), '') = '' THEN
        RETURN;
    END IF;

    -- 1. Daily summary statistics (Asia/Dhaka)
    DELETE FROM public.user_daily_statistics WHERE user_id = p_user_id;
    INSERT INTO public.user_daily_statistics (
        user_id, stat_date, dhaka_year, dhaka_month,
        total_listen_ms, qualified_plays, sessions_count, completed_plays,
        unique_songs_count, unique_artists_count,
        morning_ms, afternoon_ms, evening_ms, night_ms, updated_at
    )
    SELECT
        p_user_id,
        e.dhaka_date,
        MAX(e.dhaka_year)::integer,
        MAX(e.dhaka_month)::integer,
        COALESCE(SUM(e.listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT e.session_id), 0)::integer,
        COALESCE(COUNT(*) FILTER (WHERE e.completed), 0)::integer,
        COALESCE(COUNT(DISTINCT e.song_id) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(e.artist_name))) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(SUM(e.listened_ms) FILTER (WHERE e.dhaka_hour BETWEEN 5 AND 11), 0)::bigint,
        COALESCE(SUM(e.listened_ms) FILTER (WHERE e.dhaka_hour BETWEEN 12 AND 16), 0)::bigint,
        COALESCE(SUM(e.listened_ms) FILTER (WHERE e.dhaka_hour BETWEEN 17 AND 20), 0)::bigint,
        COALESCE(SUM(e.listened_ms) FILTER (WHERE e.dhaka_hour >= 21 OR e.dhaka_hour < 5), 0)::bigint,
        NOW()
    FROM public.listening_events e
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
    GROUP BY e.dhaka_date;

    -- 2. Song lifetime statistics
    DELETE FROM public.user_song_statistics WHERE user_id = p_user_id;
    INSERT INTO public.user_song_statistics (
        user_id, song_id, song_title, artist_id, artist_name,
        album_id, album_name, genre, artwork_url,
        total_listen_ms, qualified_plays, completed_plays,
        first_listened_at, last_listened_at, updated_at
    )
    SELECT
        p_user_id,
        e.song_id,
        MAX(COALESCE(s.title, e.song_title)),
        MAX(COALESCE(e.artist_id, s.artist_id::text)),
        MAX(COALESCE(s.artist, e.artist_name)),
        MAX(COALESCE(e.album_id, s.album_id::text)),
        MAX(COALESCE(s.album, e.album_name)),
        MAX(COALESCE(s.genre, e.genre)),
        MAX(COALESCE(s.cover_url, e.artwork_url)),
        COALESCE(SUM(e.listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(*) FILTER (WHERE e.completed), 0)::integer,
        MIN(e.played_at),
        MAX(e.played_at),
        NOW()
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
    GROUP BY e.song_id;

    -- 3. Artist lifetime statistics
    DELETE FROM public.user_artist_statistics WHERE user_id = p_user_id;
    INSERT INTO public.user_artist_statistics (
        user_id, artist_key, artist_id, artist_name, image_url,
        total_listen_ms, qualified_plays, distinct_songs_count, active_days_count,
        first_listened_at, last_listened_at, updated_at
    )
    SELECT
        p_user_id,
        lower(trim(e.artist_name)),
        MAX(e.artist_id),
        MAX(e.artist_name),
        MAX(COALESCE(a.image_url, e.artwork_url)),
        COALESCE(SUM(e.listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT e.song_id) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT e.dhaka_date) FILTER (WHERE e.is_qualified_play), 0)::integer,
        MIN(e.played_at),
        MAX(e.played_at),
        NOW()
    FROM public.listening_events e
    LEFT JOIN public.artists a
        ON (e.artist_id IS NOT NULL AND a.id::text = e.artist_id)
        OR lower(trim(a.name)) = lower(trim(e.artist_name))
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
    GROUP BY lower(trim(e.artist_name));

    -- 4. Album lifetime statistics
    DELETE FROM public.user_album_statistics WHERE user_id = p_user_id;
    INSERT INTO public.user_album_statistics (
        user_id, album_key, album_id, album_name, artist_name, artwork_url,
        total_listen_ms, qualified_plays, distinct_songs_count,
        first_listened_at, last_listened_at, updated_at
    )
    SELECT
        p_user_id,
        lower(trim(e.album_name)),
        MAX(COALESCE(e.album_id, s.album_id::text)),
        MAX(e.album_name),
        MAX(e.artist_name),
        MAX(COALESCE(s.cover_url, e.artwork_url)),
        COALESCE(SUM(e.listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT e.song_id) FILTER (WHERE e.is_qualified_play), 0)::integer,
        MIN(e.played_at),
        MAX(e.played_at),
        NOW()
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND NULLIF(trim(e.album_name), '') IS NOT NULL
    GROUP BY lower(trim(e.album_name));

    -- 5. Genre lifetime statistics
    DELETE FROM public.user_genre_statistics WHERE user_id = p_user_id;
    INSERT INTO public.user_genre_statistics (
        user_id, genre_key, genre_name,
        total_listen_ms, qualified_plays, distinct_songs_count, updated_at
    )
    SELECT
        p_user_id,
        lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))),
        MAX(COALESCE(NULLIF(trim(e.genre), ''), 'Other')),
        COALESCE(SUM(e.listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE e.is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT e.song_id) FILTER (WHERE e.is_qualified_play), 0)::integer,
        NOW()
    FROM public.listening_events e
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
    GROUP BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other')));
END;
$$;

CREATE OR REPLACE FUNCTION public.record_listening_events_batch(
    p_user_id TEXT,
    p_display_name TEXT,
    p_is_admin BOOLEAN,
    p_events JSONB
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_item JSONB;
    v_log JSONB;
    v_inserted INTEGER := 0;
    v_skipped INTEGER := 0;
    v_song_id TEXT;
    v_catalog_uuid UUID;
    v_session_id TEXT;
    v_event_id TEXT;
    v_event_type TEXT;
    v_played_at TIMESTAMPTZ;
    v_ended_at TIMESTAMPTZ;
    v_listened_ms BIGINT;
    v_duration_ms BIGINT;
    v_last_pos_ms BIGINT;
    v_pos_ms BIGINT;
    v_delta_ms BIGINT;
    v_pause_cnt INTEGER;
    v_seek_cnt INTEGER;
    v_buffer_cnt INTEGER;
    v_release_year INTEGER;
    v_meta JSONB;
    v_dhaka_ts TIMESTAMP;
    v_touched_ym TEXT[] := ARRAY[]::TEXT[];
    v_ym_rec RECORD;
    v_refreshed_snapshots INTEGER := 0;
    v_log_id TEXT;
    v_log_type TEXT;
    v_is_qual BOOLEAN;
BEGIN
    IF COALESCE(trim(p_user_id), '') = '' THEN
        RAISE EXCEPTION 'user_id is required';
    END IF;

    INSERT INTO public.wrapped_user_profiles (user_id, display_name, is_admin, last_seen_at)
    VALUES (
        p_user_id,
        COALESCE(NULLIF(trim(p_display_name), ''), 'Glass Listener'),
        COALESCE(p_is_admin, false),
        NOW()
    )
    ON CONFLICT (user_id) DO UPDATE SET
        display_name = COALESCE(NULLIF(trim(EXCLUDED.display_name), ''), public.wrapped_user_profiles.display_name),
        is_admin = EXCLUDED.is_admin,
        last_seen_at = NOW();

    IF p_events IS NULL OR jsonb_typeof(p_events) <> 'array' THEN
        RETURN jsonb_build_object('inserted', 0, 'skipped', 0, 'refreshed_snapshots', 0);
    END IF;

    FOR v_item IN SELECT value FROM jsonb_array_elements(p_events)
    LOOP
        v_event_id := NULLIF(trim(COALESCE(v_item->>'event_id', '')), '');
        v_session_id := NULLIF(trim(COALESCE(v_item->>'session_id', '')), '');
        v_song_id := NULLIF(trim(COALESCE(v_item->>'song_id', '')), '');
        v_event_type := COALESCE(NULLIF(trim(v_item->>'event_type'), ''), 'session_summary');
        v_listened_ms := COALESCE((v_item->>'listened_ms')::bigint, 0);
        v_duration_ms := GREATEST(0, COALESCE((v_item->>'track_duration_ms')::bigint, 0));
        v_last_pos_ms := GREATEST(0, COALESCE((v_item->>'last_position_ms')::bigint, (v_item->>'playback_position_ms')::bigint, 0));
        v_pos_ms := GREATEST(0, COALESCE((v_item->>'playback_position_ms')::bigint, v_last_pos_ms));
        v_delta_ms := GREATEST(0, COALESCE((v_item->>'listened_delta_ms')::bigint, v_listened_ms));
        v_pause_cnt := GREATEST(0, COALESCE((v_item->>'pause_count')::integer, 0));
        v_seek_cnt := GREATEST(0, COALESCE((v_item->>'seek_count')::integer, 0));
        v_buffer_cnt := GREATEST(0, COALESCE((v_item->>'buffer_count')::integer, 0));
        v_release_year := GREATEST(0, COALESCE((v_item->>'track_release_year')::integer, 0));
        v_meta := CASE WHEN jsonb_typeof(v_item->'metadata') = 'object' THEN v_item->'metadata' ELSE '{}'::jsonb END;

        IF v_event_id IS NULL OR v_session_id IS NULL OR v_song_id IS NULL OR v_listened_ms <= 0 OR v_listened_ms > 86400000 THEN
            v_skipped := v_skipped + 1;
            CONTINUE;
        END IF;

        v_played_at := COALESCE(NULLIF(v_item->>'played_at', '')::timestamptz, NOW());
        v_ended_at := COALESCE(NULLIF(v_item->>'ended_at', '')::timestamptz, v_played_at);

        IF v_song_id ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN
            SELECT id INTO v_catalog_uuid FROM public.songs WHERE id = v_song_id::uuid LIMIT 1;
        ELSE
            v_catalog_uuid := NULL;
        END IF;

        v_is_qual := COALESCE((v_item->>'is_qualified_play')::boolean, false);

        INSERT INTO public.listening_sessions (
            session_id, user_id, device_id, song_id, started_at, ended_at,
            total_listened_ms, actual_listened_ms, song_duration_ms,
            qualified_play, completed, last_position_ms,
            playback_context, context_playlist_id, context_playlist_name,
            pause_count, seek_count, buffer_count, sync_status
        )
        VALUES (
            v_session_id,
            p_user_id,
            COALESCE(NULLIF(v_item->>'device_id', ''), 'android'),
            v_song_id,
            v_played_at,
            v_ended_at,
            v_listened_ms,
            v_listened_ms,
            v_duration_ms,
            v_is_qual,
            COALESCE((v_item->>'completed')::boolean, false),
            v_last_pos_ms,
            COALESCE(NULLIF(v_item->>'playback_context', ''), 'library'),
            NULLIF(v_item->>'context_playlist_id', ''),
            NULLIF(v_item->>'context_playlist_name', ''),
            v_pause_cnt,
            v_seek_cnt,
            v_buffer_cnt,
            'synced'
        )
        ON CONFLICT (session_id) DO UPDATE SET
            ended_at = GREATEST(public.listening_sessions.ended_at, EXCLUDED.ended_at),
            total_listened_ms = GREATEST(public.listening_sessions.total_listened_ms, EXCLUDED.total_listened_ms),
            actual_listened_ms = GREATEST(public.listening_sessions.actual_listened_ms, EXCLUDED.actual_listened_ms),
            song_duration_ms = GREATEST(public.listening_sessions.song_duration_ms, EXCLUDED.song_duration_ms),
            qualified_play = (public.listening_sessions.qualified_play OR EXCLUDED.qualified_play),
            completed = (public.listening_sessions.completed OR EXCLUDED.completed),
            last_position_ms = GREATEST(public.listening_sessions.last_position_ms, EXCLUDED.last_position_ms),
            pause_count = GREATEST(public.listening_sessions.pause_count, EXCLUDED.pause_count),
            seek_count = GREATEST(public.listening_sessions.seek_count, EXCLUDED.seek_count),
            buffer_count = GREATEST(public.listening_sessions.buffer_count, EXCLUDED.buffer_count),
            sync_status = 'synced';

        INSERT INTO public.listening_events (
            event_id, session_id, user_id, device_id, event_type, song_id, catalog_song_id,
            song_title, artist_id, artist_name, album_id, album_name, genre, artwork_url,
            is_online_track, track_release_year, track_duration_ms, listened_ms,
            playback_position_ms, listened_delta_ms, last_position_ms,
            pause_count, seek_count, buffer_count,
            is_qualified_play, completed, playback_context, context_playlist_id, context_playlist_name,
            sync_status, metadata, played_at, ended_at
        )
        VALUES (
            v_event_id,
            v_session_id,
            p_user_id,
            COALESCE(NULLIF(v_item->>'device_id', ''), 'android'),
            v_event_type,
            v_song_id,
            v_catalog_uuid,
            COALESCE(NULLIF(v_item->>'song_title', ''), 'Untitled Track'),
            NULLIF(v_item->>'artist_id', ''),
            COALESCE(NULLIF(v_item->>'artist_name', ''), 'Unknown Artist'),
            NULLIF(v_item->>'album_id', ''),
            COALESCE(NULLIF(v_item->>'album_name', ''), 'Unknown Album'),
            COALESCE(NULLIF(v_item->>'genre', ''), 'Unknown'),
            NULLIF(v_item->>'artwork_url', ''),
            COALESCE((v_item->>'is_online_track')::boolean, false),
            v_release_year,
            v_duration_ms,
            v_listened_ms,
            v_pos_ms,
            v_delta_ms,
            v_last_pos_ms,
            v_pause_cnt,
            v_seek_cnt,
            v_buffer_cnt,
            v_is_qual,
            COALESCE((v_item->>'completed')::boolean, false),
            COALESCE(NULLIF(v_item->>'playback_context', ''), 'library'),
            NULLIF(v_item->>'context_playlist_id', ''),
            NULLIF(v_item->>'context_playlist_name', ''),
            'synced',
            v_meta,
            v_played_at,
            v_ended_at
        )
        ON CONFLICT (event_id) DO NOTHING;

        IF FOUND THEN
            v_inserted := v_inserted + 1;

            -- Update session qualified_play from authoritative server trigger value
            UPDATE public.listening_sessions s
            SET qualified_play = (
                s.qualified_play OR COALESCE((
                    SELECT e.is_qualified_play FROM public.listening_events e WHERE e.event_id = v_event_id LIMIT 1
                ), false)
            )
            WHERE s.session_id = v_session_id;

            -- Record granular lifecycle trail if supplied in metadata.lifecycle array
            IF jsonb_typeof(v_meta->'lifecycle') = 'array' THEN
                FOR v_log IN SELECT value FROM jsonb_array_elements(v_meta->'lifecycle')
                LOOP
                    v_log_type := lower(trim(COALESCE(v_log->>'event_type', '')));
                    IF v_log_type IN ('start', 'pause', 'resume', 'seek', 'skip', 'complete', 'buffer_start', 'buffer_end', 'checkpoint', 'stop') THEN
                        v_log_id := COALESCE(NULLIF(v_log->>'log_id', ''), v_event_id || '_' || v_log_type || '_' || COALESCE(v_log->>'seq', '0'));
                        INSERT INTO public.listening_lifecycle_logs (
                            log_id, session_id, user_id, song_id, event_type,
                            playback_position_ms, listened_delta_ms, metadata, occurred_at
                        )
                        VALUES (
                            v_log_id,
                            v_session_id,
                            p_user_id,
                            v_song_id,
                            v_log_type,
                            GREATEST(0, COALESCE((v_log->>'playback_position_ms')::bigint, 0)),
                            GREATEST(0, COALESCE((v_log->>'listened_delta_ms')::bigint, 0)),
                            COALESCE(v_log, '{}'::jsonb),
                            COALESCE(NULLIF(v_log->>'occurred_at', '')::timestamptz, v_played_at)
                        )
                        ON CONFLICT (log_id) DO NOTHING;
                    END IF;
                END LOOP;
            END IF;

            v_dhaka_ts := v_played_at AT TIME ZONE 'Asia/Dhaka';
            v_touched_ym := array_append(
                v_touched_ym,
                format('%s-%s', EXTRACT(YEAR FROM v_dhaka_ts)::integer, lpad(EXTRACT(MONTH FROM v_dhaka_ts)::text, 2, '0'))
            );
        ELSE
            v_skipped := v_skipped + 1;
        END IF;
    END LOOP;

    -- Continuous Analytics Pipeline: immediately refresh aggregate tables & active Wrapped snapshots
    IF v_inserted > 0 THEN
        PERFORM public.refresh_user_listening_statistics(p_user_id);

        FOR v_ym_rec IN
            SELECT DISTINCT
                split_part(ym, '-', 1)::integer AS y,
                split_part(ym, '-', 2)::integer AS m
            FROM unnest(v_touched_ym) AS ym
        LOOP
            PERFORM public.generate_personal_wrapped(p_user_id, 'monthly', v_ym_rec.y, v_ym_rec.m, true);
            PERFORM public.generate_personal_wrapped(p_user_id, 'yearly', v_ym_rec.y, NULL, true);
            v_refreshed_snapshots := v_refreshed_snapshots + 2;
        END LOOP;
    END IF;

    RETURN jsonb_build_object(
        'inserted', v_inserted,
        'skipped', v_skipped,
        'refreshed_snapshots', v_refreshed_snapshots
    );
END;
$$;

-- ==============================================================================
-- SECTION 8: PERSONAL WRAPPED AGGREGATION, ITEMS & NORMALIZED SNAPSHOT GENERATOR
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.generate_personal_wrapped(
    p_user_id TEXT,
    p_period_type TEXT,
    p_period_year INTEGER,
    p_period_month INTEGER DEFAULT NULL,
    p_force_recompute BOOLEAN DEFAULT false
)
RETURNS public.personal_wrapped_snapshots
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_existing public.personal_wrapped_snapshots%ROWTYPE;
    v_win RECORD;
    v_prev_win RECORD;
    v_release_year INTEGER;
    v_release_month INTEGER;
    v_release_ts TIMESTAMP;
    v_prev_release_ts TIMESTAMP;
    v_status TEXT;
    v_total_ms BIGINT := 0;
    v_total_plays INTEGER := 0;
    v_unique_songs INTEGER := 0;
    v_unique_artists INTEGER := 0;
    v_unique_albums INTEGER := 0;
    v_genre_count INTEGER := 0;
    v_morning_ms BIGINT := 0;
    v_afternoon_ms BIGINT := 0;
    v_evening_ms BIGINT := 0;
    v_night_ms BIGINT := 0;
    v_day_ms BIGINT := 0;
    v_active_days INTEGER := 0;
    v_longest_streak INTEGER := 0;
    v_current_streak INTEGER := 0;
    v_longest_session_ms BIGINT := 0;
    v_avg_session_ms BIGINT := 0;
    v_top_hour INTEGER;
    v_top_weekday INTEGER;
    v_most_active_date TEXT;
    v_most_active_day_ms BIGINT := 0;
    v_most_active_month INTEGER;
    v_most_active_month_ms BIGINT := 0;
    v_prev_total_ms BIGINT := 0;
    v_prev_total_plays INTEGER := 0;
    v_first_song JSONB := NULL;
    v_last_song JSONB := NULL;
    v_first_song_id TEXT := NULL;
    v_last_song_id TEXT := NULL;
    v_most_replayed JSONB := NULL;
    v_top_playlist JSONB := NULL;
    v_listening_age JSONB := NULL;
    v_year_sample_count INTEGER := 0;
    v_weighted_release_year NUMERIC := 0;
    v_top_songs JSONB := '[]'::jsonb;
    v_top_artists JSONB := '[]'::jsonb;
    v_top_albums JSONB := '[]'::jsonb;
    v_genres JSONB := '[]'::jsonb;
    v_discoveries JSONB := '[]'::jsonb;
    v_monthly_timeline JSONB := '[]'::jsonb;
    v_discovery_count INTEGER := 0;
    v_new_artists_count INTEGER := 0;
    v_new_albums_count INTEGER := 0;
    v_new_genres_count INTEGER := 0;
    v_top3_ms BIGINT := 0;
    v_top_artist_share NUMERIC := 0;
    v_personality JSONB;
    v_payload JSONB;
    v_result public.personal_wrapped_snapshots%ROWTYPE;
    v_top_song_id TEXT := NULL;
    v_top_artist_id TEXT := NULL;
    v_top_album_id TEXT := NULL;
    v_top_genre TEXT := NULL;
    v_most_replayed_song_id TEXT := NULL;
    v_today_dhaka DATE := (NOW() AT TIME ZONE 'Asia/Dhaka')::date;
    v_latest_active_date DATE := NULL;
BEGIN
    IF p_period_type NOT IN ('monthly', 'yearly') THEN
        RAISE EXCEPTION 'Unsupported period_type: %', p_period_type;
    END IF;

    IF p_period_type = 'monthly' THEN
        IF p_period_month IS NULL OR p_period_month NOT BETWEEN 1 AND 12 THEN
            RAISE EXCEPTION 'p_period_month (1..12) is required for monthly wrapped';
        END IF;
        v_release_ts := make_timestamp(p_period_year, p_period_month, 1, 0, 0, 0) + INTERVAL '1 month';
        v_release_year := EXTRACT(YEAR FROM v_release_ts)::integer;
        v_release_month := EXTRACT(MONTH FROM v_release_ts)::integer;
        SELECT * INTO v_win FROM public.wrapped_monthly_window(v_release_year, v_release_month);

        v_prev_release_ts := make_timestamp(p_period_year, p_period_month, 1, 0, 0, 0);
        SELECT * INTO v_prev_win FROM public.wrapped_monthly_window(
            EXTRACT(YEAR FROM v_prev_release_ts)::integer,
            EXTRACT(MONTH FROM v_prev_release_ts)::integer
        );
    ELSE
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
        SELECT * INTO v_prev_win FROM public.wrapped_yearly_window(p_period_year - 1);
    END IF;

    v_status := CASE
        WHEN NOW() >= v_win.expires_at THEN 'archived'
        WHEN NOW() >= v_win.published_at THEN 'published'
        ELSE 'in_progress'
    END;

    SELECT * INTO v_existing
    FROM public.personal_wrapped_snapshots
    WHERE user_id = p_user_id
      AND period_type = p_period_type
      AND period_key = v_win.period_key;

    IF FOUND AND v_existing.is_immutable AND NOT p_force_recompute THEN
        IF v_status = 'archived' OR NOT EXISTS (
            SELECT 1 FROM public.listening_events e
            WHERE e.user_id = p_user_id
              AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
              AND e.played_at >= v_win.window_start
              AND e.played_at < v_win.window_end
              AND e.created_at > v_existing.generated_at
        ) THEN
            IF v_existing.status <> v_status THEN
                UPDATE public.personal_wrapped_snapshots
                SET status = v_status
                WHERE id = v_existing.id
                RETURNING * INTO v_existing;
            END IF;
            RETURN v_existing;
        END IF;
    END IF;

    -- Core totals strictly inside [window_start, window_end)
    SELECT
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT song_id) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(artist_name))) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(album_name))) FILTER (WHERE is_qualified_play AND NULLIF(trim(album_name), '') IS NOT NULL), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(genre))) FILTER (WHERE is_qualified_play AND lower(trim(genre)) NOT IN ('', 'unknown', 'other')), 0)::integer,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 5 AND 11), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 12 AND 16), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 17 AND 20), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour >= 21 OR dhaka_hour < 5), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour >= 6 AND dhaka_hour < 18), 0)::bigint,
        COALESCE(COUNT(DISTINCT dhaka_date) FILTER (WHERE is_qualified_play), 0)::integer
    INTO
        v_total_ms, v_total_plays, v_unique_songs, v_unique_artists,
        v_unique_albums, v_genre_count,
        v_morning_ms, v_afternoon_ms, v_evening_ms, v_night_ms, v_day_ms,
        v_active_days
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start
      AND played_at < v_win.window_end;

    -- Longest & average session duration
    SELECT
        COALESCE(MAX(total_listened_ms), 0)::bigint,
        COALESCE(AVG(total_listened_ms), 0)::bigint
    INTO v_longest_session_ms, v_avg_session_ms
    FROM public.listening_sessions
    WHERE user_id = p_user_id
      AND started_at >= v_win.window_start
      AND started_at < v_win.window_end;

    -- Previous comparison period totals
    SELECT
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer
    INTO v_prev_total_ms, v_prev_total_plays
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_prev_win.window_start
      AND played_at < v_prev_win.window_end;

    -- First song listened to in this period
    SELECT
        e.song_id,
        jsonb_build_object(
            'song_id', e.song_id,
            'title', COALESCE(s.title, e.song_title),
            'artist_name', COALESCE(s.artist, e.artist_name),
            'album_name', COALESCE(s.album, e.album_name),
            'artwork_url', COALESCE(s.cover_url, e.artwork_url),
            'played_at', e.played_at
        )
    INTO v_first_song_id, v_first_song
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
    ORDER BY e.played_at ASC
    LIMIT 1;

    -- Last song listened to in this period
    SELECT
        e.song_id,
        jsonb_build_object(
            'song_id', e.song_id,
            'title', COALESCE(s.title, e.song_title),
            'artist_name', COALESCE(s.artist, e.artist_name),
            'album_name', COALESCE(s.album, e.album_name),
            'artwork_url', COALESCE(s.cover_url, e.artwork_url),
            'played_at', e.played_at
        )
    INTO v_last_song_id, v_last_song
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
    ORDER BY e.played_at DESC
    LIMIT 1;

    -- Top Played Playlist (strictly from real recorded playlist context)
    SELECT jsonb_build_object(
        'playlist_id', context_playlist_id,
        'playlist_name', MAX(context_playlist_name),
        'play_count', COUNT(*) FILTER (WHERE is_qualified_play)::integer,
        'listen_ms', SUM(listened_ms)::bigint,
        'artwork_url', MAX(artwork_url)
    )
    INTO v_top_playlist
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start
      AND played_at < v_win.window_end
      AND playback_context = 'playlist'
      AND NULLIF(trim(context_playlist_name), '') IS NOT NULL
    GROUP BY COALESCE(context_playlist_id, lower(trim(context_playlist_name))), context_playlist_id
    HAVING COUNT(*) FILTER (WHERE is_qualified_play) > 0
    ORDER BY SUM(listened_ms) DESC, COUNT(*) FILTER (WHERE is_qualified_play) DESC
    LIMIT 1;

    -- Data-gated Listening Age (requires >= 5 qualified plays with real release year > 1940)
    WITH year_data AS (
        SELECT
            CASE
                WHEN e.track_release_year BETWEEN 1940 AND (EXTRACT(YEAR FROM NOW())::integer + 1) THEN e.track_release_year
                WHEN (to_jsonb(s)->>'release_year') ~ '^\d{4}$'
                     AND (to_jsonb(s)->>'release_year')::integer BETWEEN 1940 AND (EXTRACT(YEAR FROM NOW())::integer + 1)
                    THEN (to_jsonb(s)->>'release_year')::integer
                WHEN (to_jsonb(s)->>'year') ~ '^\d{4}$'
                     AND (to_jsonb(s)->>'year')::integer BETWEEN 1940 AND (EXTRACT(YEAR FROM NOW())::integer + 1)
                    THEN (to_jsonb(s)->>'year')::integer
                ELSE NULL
            END AS rel_year,
            e.listened_ms
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
    )
    SELECT
        COUNT(*) FILTER (WHERE rel_year IS NOT NULL)::integer,
        CASE WHEN SUM(listened_ms) FILTER (WHERE rel_year IS NOT NULL) > 0
             THEN SUM(rel_year::numeric * listened_ms::numeric) FILTER (WHERE rel_year IS NOT NULL)
                  / SUM(listened_ms::numeric) FILTER (WHERE rel_year IS NOT NULL)
             ELSE 0 END
    INTO v_year_sample_count, v_weighted_release_year
    FROM year_data;

    IF v_year_sample_count >= 5 AND v_weighted_release_year >= 1940 THEN
        v_listening_age := jsonb_build_object(
            'age', LEAST(85, GREATEST(16, ROUND((EXTRACT(YEAR FROM NOW())::numeric - v_weighted_release_year) + 18)::integer)),
            'weighted_release_year', ROUND(v_weighted_release_year)::integer,
            'sample_tracks', v_year_sample_count,
            'explanation', format(
                'Based on %s qualified tracks whose weighted average release era centers around %s.',
                v_year_sample_count,
                ROUND(v_weighted_release_year)::integer
            )
        );
    END IF;

    -- Longest & Current consecutive listening streak (Asia/Dhaka dates)
    WITH active_dates AS (
        SELECT DISTINCT dhaka_date
        FROM public.listening_events
        WHERE user_id = p_user_id
          AND COALESCE(event_type, 'session_summary') = 'session_summary'
          AND played_at >= v_win.window_start
          AND played_at < v_win.window_end
          AND is_qualified_play = true
    ),
    islands AS (
        SELECT dhaka_date, (dhaka_date - (ROW_NUMBER() OVER (ORDER BY dhaka_date))::integer) AS grp
        FROM active_dates
    ),
    streak_groups AS (
        SELECT COUNT(*)::integer AS cnt, MAX(dhaka_date) AS max_d
        FROM islands
        GROUP BY grp
    )
    SELECT
        COALESCE(MAX(cnt), 0)::integer,
        MAX(max_d)
    INTO v_longest_streak, v_latest_active_date
    FROM streak_groups;

    IF v_latest_active_date IS NOT NULL AND (v_status <> 'in_progress' OR v_latest_active_date >= (v_today_dhaka - 1)) THEN
        WITH active_dates AS (
            SELECT DISTINCT dhaka_date
            FROM public.listening_events
            WHERE user_id = p_user_id
              AND COALESCE(event_type, 'session_summary') = 'session_summary'
              AND played_at >= v_win.window_start
              AND played_at < v_win.window_end
              AND is_qualified_play = true
        ),
        islands AS (
            SELECT dhaka_date, (dhaka_date - (ROW_NUMBER() OVER (ORDER BY dhaka_date))::integer) AS grp
            FROM active_dates
        )
        SELECT COUNT(*)::integer INTO v_current_streak
        FROM islands
        WHERE grp = (SELECT grp FROM islands ORDER BY dhaka_date DESC LIMIT 1);
    ELSE
        v_current_streak := 0;
    END IF;

    -- Peak hour & weekday & active date & active month
    SELECT dhaka_hour INTO v_top_hour
    FROM public.listening_events
    WHERE user_id = p_user_id AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_hour
    ORDER BY SUM(listened_ms) DESC, COUNT(*) DESC
    LIMIT 1;

    SELECT dhaka_weekday INTO v_top_weekday
    FROM public.listening_events
    WHERE user_id = p_user_id AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_weekday
    ORDER BY SUM(listened_ms) DESC, COUNT(*) DESC
    LIMIT 1;

    SELECT to_char(dhaka_date, 'YYYY-MM-DD'), SUM(listened_ms)::bigint
    INTO v_most_active_date, v_most_active_day_ms
    FROM public.listening_events
    WHERE user_id = p_user_id AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_date
    ORDER BY SUM(listened_ms) DESC
    LIMIT 1;

    SELECT dhaka_month, SUM(listened_ms)::bigint
    INTO v_most_active_month, v_most_active_month_ms
    FROM public.listening_events
    WHERE user_id = p_user_id AND COALESCE(event_type, 'session_summary') = 'session_summary'
      AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_month
    ORDER BY SUM(listened_ms) DESC
    LIMIT 1;

    -- Top 20 Songs (ranked by qualified plays DESC, total listen_ms DESC)
    WITH ranked_songs AS (
        SELECT
            e.song_id,
            MAX(COALESCE(s.title, e.song_title)) AS title,
            MAX(COALESCE(e.artist_id, s.artist_id::text)) AS artist_id,
            MAX(COALESCE(s.artist, e.artist_name)) AS artist_name,
            MAX(COALESCE(e.album_id, s.album_id::text)) AS album_id,
            MAX(COALESCE(s.album, e.album_name)) AS album_name,
            MAX(COALESCE(s.genre, e.genre)) AS genre,
            MAX(COALESCE(s.cover_url, e.artwork_url)) AS artwork_url,
            MAX(COALESCE(s.audio_url, '')) AS audio_url,
            BOOL_OR(e.is_online_track OR s.id IS NOT NULL) AS is_online,
            MAX(e.track_duration_ms)::bigint AS track_duration_ms,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms,
            MIN(e.played_at) FILTER (WHERE e.is_qualified_play) AS first_heard_at
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
        GROUP BY e.song_id
        HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
        ORDER BY play_count DESC, listen_ms DESC, title ASC
        LIMIT 20
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'rank', rn,
            'song_id', song_id,
            'title', title,
            'artist_id', artist_id,
            'artist_name', artist_name,
            'album_id', album_id,
            'album_name', album_name,
            'genre', genre,
            'artwork_url', artwork_url,
            'audio_url', audio_url,
            'is_online', is_online,
            'track_duration_ms', track_duration_ms,
            'play_count', play_count,
            'listen_ms', listen_ms,
            'first_heard_at', first_heard_at
        ) ORDER BY rn
    ), '[]'::jsonb)
    INTO v_top_songs
    FROM (
        SELECT ROW_NUMBER() OVER (ORDER BY play_count DESC, listen_ms DESC, title ASC) AS rn, *
        FROM ranked_songs
    ) rs;

    v_most_replayed := CASE WHEN jsonb_array_length(v_top_songs) > 0 THEN v_top_songs->0 ELSE NULL END;
    v_top_song_id := CASE WHEN jsonb_array_length(v_top_songs) > 0 THEN (v_top_songs->0)->>'song_id' ELSE NULL END;
    v_most_replayed_song_id := v_top_song_id;

    SELECT COALESCE(SUM((elem->>'listen_ms')::bigint), 0)::bigint INTO v_top3_ms
    FROM jsonb_array_elements(v_top_songs) AS elem
    WHERE (elem->>'rank')::integer <= 3;

    -- Top 20 Artists (enriched with first_heard_at, days_listened, top_song_title)
    WITH artist_song_best AS (
        SELECT DISTINCT ON (lower(trim(e.artist_name)))
            lower(trim(e.artist_name)) AS a_key,
            e.song_id AS best_song_id,
            COALESCE(s.title, e.song_title) AS best_song_title
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
        GROUP BY lower(trim(e.artist_name)), e.song_id, COALESCE(s.title, e.song_title)
        ORDER BY lower(trim(e.artist_name)), SUM(e.listened_ms) DESC, COUNT(*) DESC
    ),
    ranked_artists AS (
        SELECT
            lower(trim(e.artist_name)) AS a_key,
            MAX(e.artist_id) AS artist_id,
            MAX(e.artist_name) AS artist_name,
            MAX(COALESCE(a.image_url, e.artwork_url)) AS image_url,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms,
            COUNT(DISTINCT e.song_id) FILTER (WHERE e.is_qualified_play)::integer AS distinct_songs,
            COUNT(DISTINCT e.dhaka_date) FILTER (WHERE e.is_qualified_play)::integer AS days_listened,
            MIN(e.played_at) FILTER (WHERE e.is_qualified_play) AS first_heard_at
        FROM public.listening_events e
        LEFT JOIN public.artists a
            ON (e.artist_id IS NOT NULL AND a.id::text = e.artist_id)
            OR lower(trim(a.name)) = lower(trim(e.artist_name))
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
        GROUP BY lower(trim(e.artist_name))
        HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
        ORDER BY listen_ms DESC, play_count DESC
        LIMIT 20
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'rank', rn,
            'artist_id', ra.artist_id,
            'artist_name', ra.artist_name,
            'image_url', ra.image_url,
            'play_count', ra.play_count,
            'listen_ms', ra.listen_ms,
            'distinct_songs', ra.distinct_songs,
            'days_listened', ra.days_listened,
            'first_heard_at', ra.first_heard_at,
            'top_song_id', asb.best_song_id,
            'top_song_title', asb.best_song_title
        ) ORDER BY rn
    ), '[]'::jsonb)
    INTO v_top_artists
    FROM (
        SELECT ROW_NUMBER() OVER (ORDER BY listen_ms DESC, play_count DESC, artist_name ASC) AS rn, *
        FROM ranked_artists
    ) ra
    LEFT JOIN artist_song_best asb ON asb.a_key = ra.a_key;

    IF jsonb_array_length(v_top_artists) > 0 THEN
        v_top_artist_id := COALESCE(NULLIF((v_top_artists->0)->>'artist_id', ''), (v_top_artists->0)->>'artist_name');
        IF v_total_ms > 0 THEN
            v_top_artist_share := (((v_top_artists->0)->>'listen_ms')::numeric / v_total_ms::numeric) * 100;
        END IF;
    END IF;

    -- Top 10 Albums
    WITH ranked_albums AS (
        SELECT
            MAX(COALESCE(e.album_id, s.album_id::text)) AS album_id,
            MAX(e.album_name) AS album_name,
            MAX(e.artist_name) AS artist_name,
            MAX(COALESCE(s.cover_url, e.artwork_url)) AS artwork_url,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND NULLIF(trim(e.album_name), '') IS NOT NULL
        GROUP BY lower(trim(e.album_name))
        HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
        ORDER BY listen_ms DESC, play_count DESC
        LIMIT 10
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'rank', rn,
            'album_id', album_id,
            'album_name', album_name,
            'artist_name', artist_name,
            'artwork_url', artwork_url,
            'play_count', play_count,
            'listen_ms', listen_ms
        ) ORDER BY rn
    ), '[]'::jsonb)
    INTO v_top_albums
    FROM (
        SELECT ROW_NUMBER() OVER (ORDER BY listen_ms DESC, play_count DESC, album_name ASC) AS rn, *
        FROM ranked_albums
    ) ral;

    IF jsonb_array_length(v_top_albums) > 0 THEN
        v_top_album_id := COALESCE(NULLIF((v_top_albums->0)->>'album_id', ''), (v_top_albums->0)->>'album_name');
    END IF;

    -- Top 10 Genres + best representative song per genre
    WITH genre_best_song AS (
        SELECT DISTINCT ON (lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))))
            lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))) AS g_key,
            e.song_id,
            COALESCE(s.title, e.song_title) AS title,
            COALESCE(s.artist, e.artist_name) AS artist_name,
            COALESCE(s.cover_url, e.artwork_url) AS artwork_url,
            COALESCE(s.audio_url, '') AS audio_url,
            (e.is_online_track OR s.id IS NOT NULL) AS is_online
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
        GROUP BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))),
                 e.song_id, COALESCE(s.title, e.song_title),
                 COALESCE(s.artist, e.artist_name), COALESCE(s.cover_url, e.artwork_url),
                 COALESCE(s.audio_url, ''), (e.is_online_track OR s.id IS NOT NULL)
        ORDER BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))), SUM(e.listened_ms) DESC, COUNT(*) DESC
    ),
    genre_stats AS (
        SELECT
            lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))) AS g_key,
            MAX(COALESCE(NULLIF(trim(e.genre), ''), 'Other')) AS genre_name,
            SUM(e.listened_ms)::bigint AS listen_ms,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count
        FROM public.listening_events e
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
        GROUP BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other')))
        ORDER BY listen_ms DESC
        LIMIT 10
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'genre', gs.genre_name,
            'listen_ms', gs.listen_ms,
            'play_count', gs.play_count,
            'percentage', CASE WHEN v_total_ms > 0 THEN round((gs.listen_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'top_song', CASE WHEN gbs.song_id IS NOT NULL THEN jsonb_build_object(
                'song_id', gbs.song_id,
                'title', gbs.title,
                'artist_name', gbs.artist_name,
                'artwork_url', gbs.artwork_url,
                'audio_url', gbs.audio_url,
                'is_online', gbs.is_online
            ) ELSE NULL END
        ) ORDER BY gs.listen_ms DESC
    ), '[]'::jsonb)
    INTO v_genres
    FROM genre_stats gs
    LEFT JOIN genre_best_song gbs ON gbs.g_key = gs.g_key;

    IF jsonb_array_length(v_genres) > 0 THEN
        v_top_genre := (v_genres->0)->>'genre';
    END IF;

    -- Genuine First-Time Song, Artist, Album & Genre Discoveries
    WITH discoveries AS (
        SELECT
            e.song_id,
            MAX(e.song_title) AS title,
            MAX(e.artist_name) AS artist_name,
            MAX(e.artwork_url) AS artwork_url,
            MIN(e.played_at) AS first_heard_at,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms
        FROM public.listening_events e
        WHERE e.user_id = p_user_id
          AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
          AND NOT EXISTS (
              SELECT 1 FROM public.listening_events prev
              WHERE prev.user_id = p_user_id
                AND prev.song_id = e.song_id
                AND prev.played_at < v_win.window_start
                AND prev.is_qualified_play = true
          )
        GROUP BY e.song_id
        ORDER BY play_count DESC, first_heard_at ASC
        LIMIT 15
    )
    SELECT
        COUNT(*)::integer,
        COALESCE(jsonb_agg(
            jsonb_build_object(
                'song_id', song_id,
                'title', title,
                'artist_name', artist_name,
                'artwork_url', artwork_url,
                'first_heard_at', first_heard_at,
                'play_count', play_count,
                'listen_ms', listen_ms
            ) ORDER BY play_count DESC, first_heard_at ASC
        ), '[]'::jsonb)
    INTO v_discovery_count, v_discoveries
    FROM discoveries;

    SELECT COUNT(DISTINCT lower(trim(e.artist_name)))::integer INTO v_new_artists_count
    FROM public.listening_events e
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND NOT EXISTS (
          SELECT 1 FROM public.listening_events prev
          WHERE prev.user_id = p_user_id
            AND lower(trim(prev.artist_name)) = lower(trim(e.artist_name))
            AND prev.played_at < v_win.window_start
            AND prev.is_qualified_play = true
      );

    SELECT COUNT(DISTINCT lower(trim(e.album_name)))::integer INTO v_new_albums_count
    FROM public.listening_events e
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND NULLIF(trim(e.album_name), '') IS NOT NULL
      AND NOT EXISTS (
          SELECT 1 FROM public.listening_events prev
          WHERE prev.user_id = p_user_id
            AND lower(trim(prev.album_name)) = lower(trim(e.album_name))
            AND prev.played_at < v_win.window_start
            AND prev.is_qualified_play = true
      );

    SELECT COUNT(DISTINCT lower(trim(e.genre)))::integer INTO v_new_genres_count
    FROM public.listening_events e
    WHERE e.user_id = p_user_id
      AND COALESCE(e.event_type, 'session_summary') = 'session_summary'
      AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND lower(trim(e.genre)) NOT IN ('', 'unknown', 'other')
      AND NOT EXISTS (
          SELECT 1 FROM public.listening_events prev
          WHERE prev.user_id = p_user_id
            AND lower(trim(prev.genre)) = lower(trim(e.genre))
            AND prev.played_at < v_win.window_start
            AND prev.is_qualified_play = true
      );

    -- Monthly Timeline
    WITH months AS (
        SELECT m
        FROM generate_series(
            CASE WHEN p_period_type = 'yearly' THEN 1 ELSE p_period_month END,
            CASE WHEN p_period_type = 'yearly' THEN 12 ELSE p_period_month END
        ) AS m
    ),
    monthly_agg AS (
        SELECT
            dhaka_month AS m,
            COALESCE(SUM(listened_ms), 0)::bigint AS listen_ms,
            COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer AS plays
        FROM public.listening_events
        WHERE user_id = p_user_id
          AND COALESCE(event_type, 'session_summary') = 'session_summary'
          AND played_at >= v_win.window_start
          AND played_at < v_win.window_end
        GROUP BY dhaka_month
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'month', months.m,
            'listen_ms', COALESCE(ma.listen_ms, 0),
            'plays', COALESCE(ma.plays, 0)
        ) ORDER BY months.m
    ), '[]'::jsonb)
    INTO v_monthly_timeline
    FROM months
    LEFT JOIN monthly_agg ma ON ma.m = months.m;

    v_personality := public.wrapped_compute_personality(
        p_total_plays => v_total_plays,
        p_unique_songs => v_unique_songs,
        p_night_ratio => CASE WHEN v_total_ms > 0 THEN v_night_ms::numeric / v_total_ms::numeric ELSE 0 END,
        p_day_ratio => CASE WHEN v_total_ms > 0 THEN v_day_ms::numeric / v_total_ms::numeric ELSE 0 END,
        p_repeat_concentration => CASE WHEN v_total_ms > 0 THEN v_top3_ms::numeric / v_total_ms::numeric ELSE 0 END,
        p_discovery_ratio => CASE WHEN v_unique_songs > 0 THEN v_discovery_count::numeric / v_unique_songs::numeric ELSE 0 END,
        p_genre_count => v_genre_count
    );

    v_payload := jsonb_build_object(
        'period_type', p_period_type,
        'period_key', v_win.period_key,
        'period_year', v_win.period_year,
        'period_month', v_win.period_month,
        'calculation_version', 2,
        'is_empty', (v_total_plays = 0 AND v_total_ms = 0),
        'totals', jsonb_build_object(
            'total_listen_ms', v_total_ms,
            'total_qualified_plays', v_total_plays,
            'unique_songs', v_unique_songs,
            'unique_artists', v_unique_artists,
            'unique_albums', v_unique_albums,
            'longest_session_ms', v_longest_session_ms,
            'avg_session_duration_ms', v_avg_session_ms,
            'avg_daily_listen_ms', CASE WHEN v_active_days > 0 THEN (v_total_ms / v_active_days) ELSE 0 END,
            'artist_loyalty_percent', round(v_top_artist_share, 1),
            'genre_diversity_count', v_genre_count,
            'discovery_score_percent', CASE WHEN v_unique_songs > 0 THEN round((v_discovery_count::numeric / v_unique_songs::numeric) * 100, 1) ELSE 0 END,
            'new_artists_count', v_new_artists_count,
            'new_albums_count', v_new_albums_count,
            'new_genres_count', v_new_genres_count
        ),
        'comparison', jsonb_build_object(
            'prev_listen_ms', v_prev_total_ms,
            'prev_plays', v_prev_total_plays,
            'listen_delta_ms', v_total_ms - v_prev_total_ms,
            'plays_delta', v_total_plays - v_prev_total_plays,
            'has_previous_data', (v_prev_total_plays > 0 OR v_prev_total_ms > 0)
        ),
        'first_song', v_first_song,
        'last_song', v_last_song,
        'most_replayed_song', v_most_replayed,
        'top_playlist', v_top_playlist,
        'listening_age', v_listening_age,
        'top_songs', v_top_songs,
        'top_artists', v_top_artists,
        'top_albums', v_top_albums,
        'genres', v_genres,
        'discoveries', v_discoveries,
        'discovery_count', v_discovery_count,
        'habits', jsonb_build_object(
            'active_days', v_active_days,
            'longest_streak_days', v_longest_streak,
            'current_streak_days', v_current_streak,
            'night_ratio', CASE WHEN v_total_ms > 0 THEN round((v_night_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'day_ratio', CASE WHEN v_total_ms > 0 THEN round((v_day_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'morning_ratio', CASE WHEN v_total_ms > 0 THEN round((v_morning_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'afternoon_ratio', CASE WHEN v_total_ms > 0 THEN round((v_afternoon_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'evening_ratio', CASE WHEN v_total_ms > 0 THEN round((v_evening_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'peak_hour_dhaka', v_top_hour,
            'peak_weekday_iso', v_top_weekday,
            'most_active_date', v_most_active_date,
            'most_active_date_ms', v_most_active_day_ms,
            'most_active_month', v_most_active_month,
            'most_active_month_ms', v_most_active_month_ms
        ),
        'timeline', v_monthly_timeline,
        'personality', v_personality
    );

    INSERT INTO public.personal_wrapped_snapshots (
        user_id, period_type, period_key, period_year, period_month,
        window_start, window_end, published_at, expires_at,
        status, is_immutable,
        total_listen_ms, total_listening_ms, total_qualified_plays,
        unique_songs_count, unique_artists_count, unique_albums_count, total_genres_count,
        active_days, longest_streak, current_streak,
        top_song_id, top_artist_id, top_album_id, top_genre,
        first_listened_song_id, last_listened_song_id, most_replayed_song_id,
        listening_personality_code, personality_title, listening_archetype,
        payload, report_generated_at, calculation_version, generated_at
    )
    VALUES (
        p_user_id, p_period_type, v_win.period_key, v_win.period_year, v_win.period_month,
        v_win.window_start, v_win.window_end, v_win.published_at, v_win.expires_at,
        v_status, true,
        v_total_ms, v_total_ms, v_total_plays,
        v_unique_songs, v_unique_artists, v_unique_albums, v_genre_count,
        v_active_days, v_longest_streak, v_current_streak,
        v_top_song_id, v_top_artist_id, v_top_album_id, v_top_genre,
        v_first_song_id, v_last_song_id, v_most_replayed_song_id,
        COALESCE(v_personality->>'code', 'new_listener'),
        COALESCE(v_personality->>'title', 'New Listener'),
        COALESCE(v_personality->>'title', 'New Listener'),
        v_payload, NOW(), 2, NOW()
    )
    ON CONFLICT (user_id, period_type, period_key) DO UPDATE SET
        status = EXCLUDED.status,
        total_listen_ms = EXCLUDED.total_listen_ms,
        total_listening_ms = EXCLUDED.total_listening_ms,
        total_qualified_plays = EXCLUDED.total_qualified_plays,
        unique_songs_count = EXCLUDED.unique_songs_count,
        unique_artists_count = EXCLUDED.unique_artists_count,
        unique_albums_count = EXCLUDED.unique_albums_count,
        total_genres_count = EXCLUDED.total_genres_count,
        active_days = EXCLUDED.active_days,
        longest_streak = EXCLUDED.longest_streak,
        current_streak = EXCLUDED.current_streak,
        top_song_id = EXCLUDED.top_song_id,
        top_artist_id = EXCLUDED.top_artist_id,
        top_album_id = EXCLUDED.top_album_id,
        top_genre = EXCLUDED.top_genre,
        first_listened_song_id = EXCLUDED.first_listened_song_id,
        last_listened_song_id = EXCLUDED.last_listened_song_id,
        most_replayed_song_id = EXCLUDED.most_replayed_song_id,
        listening_personality_code = EXCLUDED.listening_personality_code,
        personality_title = EXCLUDED.personality_title,
        listening_archetype = EXCLUDED.listening_archetype,
        payload = EXCLUDED.payload,
        report_generated_at = NOW(),
        calculation_version = 2,
        generated_at = NOW()
    RETURNING * INTO v_result;

    -- Populate normalized personal_wrapped_items for direct Table Editor / SQL inspection
    DELETE FROM public.personal_wrapped_items
    WHERE user_id = p_user_id
      AND period_type = p_period_type
      AND period_key = v_win.period_key;

    INSERT INTO public.personal_wrapped_items (
        snapshot_id, user_id, period_type, period_key, item_type, item_rank,
        song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms
    )
    SELECT
        v_result.id, p_user_id, p_period_type, v_win.period_key, 'top_song',
        COALESCE((elem->>'rank')::integer, ord::integer),
        elem->>'song_id', elem->>'artist_id', elem->>'album_id', elem->>'genre',
        COALESCE(elem->>'title', 'Untitled Track'), elem->>'artist_name', elem->>'artwork_url',
        COALESCE((elem->>'play_count')::integer, 0), COALESCE((elem->>'listen_ms')::bigint, 0)
    FROM jsonb_array_elements(v_top_songs) WITH ORDINALITY AS t(elem, ord);

    INSERT INTO public.personal_wrapped_items (
        snapshot_id, user_id, period_type, period_key, item_type, item_rank,
        song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms
    )
    SELECT
        v_result.id, p_user_id, p_period_type, v_win.period_key, 'top_artist',
        COALESCE((elem->>'rank')::integer, ord::integer),
        elem->>'top_song_id', elem->>'artist_id', NULL, NULL,
        COALESCE(elem->>'artist_name', 'Unknown Artist'), elem->>'top_song_title', elem->>'image_url',
        COALESCE((elem->>'play_count')::integer, 0), COALESCE((elem->>'listen_ms')::bigint, 0)
    FROM jsonb_array_elements(v_top_artists) WITH ORDINALITY AS t(elem, ord);

    INSERT INTO public.personal_wrapped_items (
        snapshot_id, user_id, period_type, period_key, item_type, item_rank,
        song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms
    )
    SELECT
        v_result.id, p_user_id, p_period_type, v_win.period_key, 'top_album',
        COALESCE((elem->>'rank')::integer, ord::integer),
        NULL, NULL, elem->>'album_id', NULL,
        COALESCE(elem->>'album_name', 'Unknown Album'), elem->>'artist_name', elem->>'artwork_url',
        COALESCE((elem->>'play_count')::integer, 0), COALESCE((elem->>'listen_ms')::bigint, 0)
    FROM jsonb_array_elements(v_top_albums) WITH ORDINALITY AS t(elem, ord);

    INSERT INTO public.personal_wrapped_items (
        snapshot_id, user_id, period_type, period_key, item_type, item_rank,
        song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms
    )
    SELECT
        v_result.id, p_user_id, p_period_type, v_win.period_key, 'top_genre',
        ord::integer,
        (elem->'top_song')->>'song_id', NULL, NULL, elem->>'genre',
        COALESCE(elem->>'genre', 'Other'), (elem->'top_song')->>'title', (elem->'top_song')->>'artwork_url',
        COALESCE((elem->>'play_count')::integer, 0), COALESCE((elem->>'listen_ms')::bigint, 0)
    FROM jsonb_array_elements(v_genres) WITH ORDINALITY AS t(elem, ord);

    INSERT INTO public.personal_wrapped_items (
        snapshot_id, user_id, period_type, period_key, item_type, item_rank,
        song_id, artist_id, album_id, genre, title, subtitle, artwork_url, play_count, listened_ms
    )
    SELECT
        v_result.id, p_user_id, p_period_type, v_win.period_key, 'discovery',
        ord::integer,
        elem->>'song_id', NULL, NULL, NULL,
        COALESCE(elem->>'title', 'Untitled Track'), elem->>'artist_name', elem->>'artwork_url',
        COALESCE((elem->>'play_count')::integer, 0), COALESCE((elem->>'listen_ms')::bigint, 0)
    FROM jsonb_array_elements(v_discoveries) WITH ORDINALITY AS t(elem, ord);

    RETURN v_result;
END;
$$;

-- ==============================================================================
-- SECTION 9: GLOBAL WRAPPED AGGREGATION (PRIVACY-PRESERVING & ADMIN FILTERED)
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.generate_global_wrapped(
    p_period_type TEXT,
    p_period_year INTEGER,
    p_period_month INTEGER DEFAULT NULL,
    p_force_recompute BOOLEAN DEFAULT false
)
RETURNS public.global_wrapped_snapshots
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_settings public.wrapped_settings%ROWTYPE;
    v_existing public.global_wrapped_snapshots%ROWTYPE;
    v_win RECORD;
    v_prev_win RECORD;
    v_release_ts TIMESTAMP;
    v_prev_release_ts TIMESTAMP;
    v_status TEXT;
    v_eligible_listeners INTEGER := 0;
    v_total_ms BIGINT := 0;
    v_total_plays INTEGER := 0;
    v_prev_ms BIGINT := 0;
    v_prev_plays INTEGER := 0;
    v_is_sufficient BOOLEAN := false;
    v_top_songs JSONB := '[]'::jsonb;
    v_top_artists JSONB := '[]'::jsonb;
    v_top_albums JSONB := '[]'::jsonb;
    v_top_genres JSONB := '[]'::jsonb;
    v_emerging_artists JSONB := '[]'::jsonb;
    v_most_discovered JSONB := NULL;
    v_peak_hour INTEGER;
    v_peak_weekday INTEGER;
    v_most_active_date TEXT;
    v_payload JSONB;
    v_result public.global_wrapped_snapshots%ROWTYPE;
BEGIN
    SELECT * INTO v_settings FROM public.wrapped_settings WHERE id = 1;

    IF p_period_type NOT IN ('monthly', 'yearly') THEN
        RAISE EXCEPTION 'Unsupported period_type: %', p_period_type;
    END IF;

    IF p_period_type = 'monthly' THEN
        IF p_period_month IS NULL OR p_period_month NOT BETWEEN 1 AND 12 THEN
            RAISE EXCEPTION 'p_period_month (1..12) is required for monthly wrapped';
        END IF;
        v_release_ts := make_timestamp(p_period_year, p_period_month, 1, 0, 0, 0) + INTERVAL '1 month';
        SELECT * INTO v_win FROM public.wrapped_monthly_window(
            EXTRACT(YEAR FROM v_release_ts)::integer,
            EXTRACT(MONTH FROM v_release_ts)::integer
        );
        v_prev_release_ts := make_timestamp(p_period_year, p_period_month, 1, 0, 0, 0);
        SELECT * INTO v_prev_win FROM public.wrapped_monthly_window(
            EXTRACT(YEAR FROM v_prev_release_ts)::integer,
            EXTRACT(MONTH FROM v_prev_release_ts)::integer
        );
    ELSE
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
        SELECT * INTO v_prev_win FROM public.wrapped_yearly_window(p_period_year - 1);
    END IF;

    v_status := CASE WHEN NOW() >= v_win.expires_at THEN 'archived' ELSE 'published' END;

    SELECT * INTO v_existing
    FROM public.global_wrapped_snapshots
    WHERE period_type = p_period_type
      AND period_key = v_win.period_key;

    IF FOUND AND v_existing.is_immutable AND NOT p_force_recompute THEN
        IF v_status = 'archived' OR (
            NOT EXISTS (
                SELECT 1 FROM public.listening_events e
                WHERE e.played_at >= v_win.window_start
                  AND e.played_at < v_win.window_end
                  AND e.created_at > v_existing.generated_at
            )
            AND NOT EXISTS (
                SELECT 1 FROM public.wrapped_settings s
                WHERE s.id = 1
                  AND s.updated_at > v_existing.generated_at
            )
        ) THEN
            IF v_existing.status <> v_status THEN
                UPDATE public.global_wrapped_snapshots
                SET status = v_status
                WHERE id = v_existing.id
                RETURNING * INTO v_existing;
            END IF;
            RETURN v_existing;
        END IF;
    END IF;

    WITH filtered_events AS (
        SELECT e.*
        FROM public.listening_events e
        LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
        WHERE e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_excluded_from_global = false
          AND COALESCE(p.is_test_account, false) = false
          AND COALESCE(p.exclude_from_global, false) = false
          AND (NOT COALESCE(v_settings.exclude_admin_from_global, true) OR COALESCE(p.is_admin, false) = false)
    )
    SELECT
        COALESCE(COUNT(DISTINCT user_id) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer
    INTO v_eligible_listeners, v_total_ms, v_total_plays
    FROM filtered_events;

    v_is_sufficient := v_eligible_listeners >= COALESCE(v_settings.min_global_listeners, 3) AND v_total_plays > 0;

    IF v_is_sufficient THEN
        WITH filtered_events AS (
            SELECT e.*
            FROM public.listening_events e
            LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
            WHERE e.played_at >= v_win.window_start
              AND e.played_at < v_win.window_end
              AND e.is_excluded_from_global = false
              AND COALESCE(p.is_test_account, false) = false
              AND COALESCE(p.exclude_from_global, false) = false
              AND (NOT COALESCE(v_settings.exclude_admin_from_global, true) OR COALESCE(p.is_admin, false) = false)
        ),
        ranked_songs AS (
            SELECT
                e.song_id,
                MAX(COALESCE(s.title, e.song_title)) AS title,
                MAX(COALESCE(e.artist_id, s.artist_id::text)) AS artist_id,
                MAX(COALESCE(s.artist, e.artist_name)) AS artist_name,
                MAX(COALESCE(s.album, e.album_name)) AS album_name,
                MAX(COALESCE(s.genre, e.genre)) AS genre,
                MAX(COALESCE(s.cover_url, e.artwork_url)) AS artwork_url,
                MAX(COALESCE(s.audio_url, '')) AS audio_url,
                BOOL_OR(e.is_online_track OR s.id IS NOT NULL) AS is_online,
                COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
                COUNT(DISTINCT e.user_id) FILTER (WHERE e.is_qualified_play)::integer AS unique_listeners,
                SUM(e.listened_ms)::bigint AS listen_ms
            FROM filtered_events e
            LEFT JOIN public.songs s ON s.id = e.catalog_song_id
            WHERE e.is_online_track = true OR e.catalog_song_id IS NOT NULL
            GROUP BY e.song_id
            HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
            ORDER BY unique_listeners DESC, play_count DESC, listen_ms DESC
            LIMIT 20
        )
        SELECT COALESCE(jsonb_agg(
            jsonb_build_object(
                'rank', rn,
                'song_id', song_id,
                'title', title,
                'artist_id', artist_id,
                'artist_name', artist_name,
                'album_name', album_name,
                'genre', genre,
                'artwork_url', artwork_url,
                'audio_url', audio_url,
                'is_online', is_online,
                'play_count', play_count,
                'unique_listeners', unique_listeners,
                'listen_ms', listen_ms
            ) ORDER BY rn
        ), '[]'::jsonb)
        INTO v_top_songs
        FROM (
            SELECT ROW_NUMBER() OVER (ORDER BY unique_listeners DESC, play_count DESC, listen_ms DESC, title ASC) AS rn, *
            FROM ranked_songs
        ) rs;

        WITH filtered_events AS (
            SELECT e.*
            FROM public.listening_events e
            LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
            WHERE e.played_at >= v_win.window_start
              AND e.played_at < v_win.window_end
              AND e.is_excluded_from_global = false
              AND COALESCE(p.is_test_account, false) = false
              AND COALESCE(p.exclude_from_global, false) = false
              AND (NOT COALESCE(v_settings.exclude_admin_from_global, true) OR COALESCE(p.is_admin, false) = false)
        ),
        ranked_artists AS (
            SELECT
                MAX(e.artist_id) AS artist_id,
                MAX(e.artist_name) AS artist_name,
                MAX(COALESCE(a.image_url, e.artwork_url)) AS image_url,
                COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
                COUNT(DISTINCT e.user_id) FILTER (WHERE e.is_qualified_play)::integer AS unique_listeners,
                SUM(e.listened_ms)::bigint AS listen_ms
            FROM filtered_events e
            LEFT JOIN public.artists a
                ON (e.artist_id IS NOT NULL AND a.id::text = e.artist_id)
                OR lower(trim(a.name)) = lower(trim(e.artist_name))
            WHERE e.is_online_track = true OR e.catalog_song_id IS NOT NULL
            GROUP BY lower(trim(e.artist_name))
            HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
            ORDER BY unique_listeners DESC, listen_ms DESC, play_count DESC
            LIMIT 10
        )
        SELECT COALESCE(jsonb_agg(
            jsonb_build_object(
                'rank', rn,
                'artist_id', artist_id,
                'artist_name', artist_name,
                'image_url', image_url,
                'play_count', play_count,
                'unique_listeners', unique_listeners,
                'listen_ms', listen_ms
            ) ORDER BY rn
        ), '[]'::jsonb)
        INTO v_top_artists
        FROM (
            SELECT ROW_NUMBER() OVER (ORDER BY unique_listeners DESC, listen_ms DESC, play_count DESC, artist_name ASC) AS rn, *
            FROM ranked_artists
        ) ra;

        WITH filtered_events AS (
            SELECT e.*
            FROM public.listening_events e
            LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
            WHERE e.played_at >= v_win.window_start
              AND e.played_at < v_win.window_end
              AND e.is_excluded_from_global = false
              AND COALESCE(p.is_test_account, false) = false
              AND COALESCE(p.exclude_from_global, false) = false
              AND (NOT COALESCE(v_settings.exclude_admin_from_global, true) OR COALESCE(p.is_admin, false) = false)
        ),
        ranked_albums AS (
            SELECT
                MAX(e.album_name) AS album_name,
                MAX(e.artist_name) AS artist_name,
                MAX(COALESCE(s.cover_url, e.artwork_url)) AS artwork_url,
                COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
                SUM(e.listened_ms)::bigint AS listen_ms
            FROM filtered_events e
            LEFT JOIN public.songs s ON s.id = e.catalog_song_id
            WHERE (e.is_online_track = true OR e.catalog_song_id IS NOT NULL)
              AND NULLIF(trim(e.album_name), '') IS NOT NULL
            GROUP BY lower(trim(e.album_name))
            HAVING COUNT(*) FILTER (WHERE e.is_qualified_play) > 0
            ORDER BY listen_ms DESC, play_count DESC
            LIMIT 10
        )
        SELECT COALESCE(jsonb_agg(
            jsonb_build_object(
                'rank', rn,
                'album_name', album_name,
                'artist_name', artist_name,
                'artwork_url', artwork_url,
                'play_count', play_count,
                'listen_ms', listen_ms
            ) ORDER BY rn
        ), '[]'::jsonb)
        INTO v_top_albums
        FROM (
            SELECT ROW_NUMBER() OVER (ORDER BY listen_ms DESC, play_count DESC, album_name ASC) AS rn, *
            FROM ranked_albums
        ) ral;

        WITH filtered_events AS (
            SELECT e.*
            FROM public.listening_events e
            LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
            WHERE e.played_at >= v_win.window_start
              AND e.played_at < v_win.window_end
              AND e.is_excluded_from_global = false
              AND COALESCE(p.is_test_account, false) = false
              AND COALESCE(p.exclude_from_global, false) = false
              AND (NOT COALESCE(v_settings.exclude_admin_from_global, true) OR COALESCE(p.is_admin, false) = false)
        ),
        genre_stats AS (
            SELECT
                MAX(COALESCE(NULLIF(trim(e.genre), ''), 'Other')) AS genre_name,
                SUM(e.listened_ms)::bigint AS listen_ms,
                COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count
            FROM filtered_events e
            GROUP BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other')))
            ORDER BY listen_ms DESC
            LIMIT 10
        )
        SELECT COALESCE(jsonb_agg(
            jsonb_build_object(
                'genre', genre_name,
                'listen_ms', listen_ms,
                'play_count', play_count,
                'percentage', CASE WHEN v_total_ms > 0 THEN round((listen_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END
            ) ORDER BY listen_ms DESC
        ), '[]'::jsonb)
        INTO v_top_genres
        FROM genre_stats;

        SELECT dhaka_hour INTO v_peak_hour
        FROM public.listening_events
        WHERE played_at >= v_win.window_start AND played_at < v_win.window_end AND is_excluded_from_global = false
        GROUP BY dhaka_hour ORDER BY SUM(listened_ms) DESC LIMIT 1;

        SELECT dhaka_weekday INTO v_peak_weekday
        FROM public.listening_events
        WHERE played_at >= v_win.window_start AND played_at < v_win.window_end AND is_excluded_from_global = false
        GROUP BY dhaka_weekday ORDER BY SUM(listened_ms) DESC LIMIT 1;

        SELECT to_char(dhaka_date, 'YYYY-MM-DD') INTO v_most_active_date
        FROM public.listening_events
        WHERE played_at >= v_win.window_start AND played_at < v_win.window_end AND is_excluded_from_global = false
        GROUP BY dhaka_date ORDER BY SUM(listened_ms) DESC LIMIT 1;
    END IF;

    SELECT
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer
    INTO v_prev_ms, v_prev_plays
    FROM public.listening_events
    WHERE played_at >= v_prev_win.window_start
      AND played_at < v_prev_win.window_end
      AND is_excluded_from_global = false;

    v_payload := jsonb_build_object(
        'period_type', p_period_type,
        'period_key', v_win.period_key,
        'period_year', v_win.period_year,
        'period_month', v_win.period_month,
        'is_sufficient_data', v_is_sufficient,
        'min_listeners_required', COALESCE(v_settings.min_global_listeners, 3),
        'eligible_listeners', v_eligible_listeners,
        'excluded_admin_events', COALESCE(v_settings.exclude_admin_from_global, true),
        'totals', jsonb_build_object(
            'total_listen_ms', v_total_ms,
            'total_qualified_plays', v_total_plays,
            'avg_listen_ms_per_listener', CASE WHEN v_eligible_listeners > 0 THEN (v_total_ms / v_eligible_listeners) ELSE 0 END
        ),
        'comparison', jsonb_build_object(
            'prev_listen_ms', v_prev_ms,
            'prev_plays', v_prev_plays,
            'listen_delta_ms', v_total_ms - v_prev_ms,
            'plays_delta', v_total_plays - v_prev_plays,
            'has_previous_data', (v_prev_plays > 0 OR v_prev_ms > 0)
        ),
        'top_songs', v_top_songs,
        'top_artists', v_top_artists,
        'top_albums', v_top_albums,
        'genres', v_top_genres,
        'peak_hour_dhaka', v_peak_hour,
        'peak_weekday_iso', v_peak_weekday,
        'most_active_date', v_most_active_date
    );

    INSERT INTO public.global_wrapped_snapshots (
        period_type, period_key, period_year, period_month,
        window_start, window_end, published_at, expires_at,
        status, is_immutable, is_sufficient_data,
        eligible_listeners_count, total_listen_ms, total_qualified_plays,
        excluded_admin_events, payload, generated_at
    )
    VALUES (
        p_period_type, v_win.period_key, v_win.period_year, v_win.period_month,
        v_win.window_start, v_win.window_end, v_win.published_at, v_win.expires_at,
        v_status, true, v_is_sufficient,
        v_eligible_listeners, v_total_ms, v_total_plays,
        COALESCE(v_settings.exclude_admin_from_global, true), v_payload, NOW()
    )
    ON CONFLICT (period_type, period_key) DO UPDATE SET
        status = EXCLUDED.status,
        is_sufficient_data = EXCLUDED.is_sufficient_data,
        eligible_listeners_count = EXCLUDED.eligible_listeners_count,
        total_listen_ms = EXCLUDED.total_listen_ms,
        total_qualified_plays = EXCLUDED.total_qualified_plays,
        excluded_admin_events = EXCLUDED.excluded_admin_events,
        payload = EXCLUDED.payload,
        generated_at = NOW()
    RETURNING * INTO v_result;

    RETURN v_result;
END;
$$;

-- ==============================================================================
-- SECTION 9B: PRIVACY-SAFE ANONYMOUS AUDIO TWIN MATCHER (NO USER PII LEAKAGE)
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.get_anonymous_audio_twin(
    p_user_id TEXT,
    p_period_type TEXT,
    p_period_year INTEGER,
    p_period_month INTEGER DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_settings public.wrapped_settings%ROWTYPE;
    v_win RECORD;
    v_release_ts TIMESTAMP;
    v_eligible_pool INTEGER := 0;
    v_user_plays INTEGER := 0;
    v_best_match_score NUMERIC := 0;
    v_matched_uid TEXT := NULL;
    v_shared_artists JSONB := '[]'::jsonb;
    v_shared_genres JSONB := '[]'::jsonb;
    v_shared_songs JSONB := '[]'::jsonb;
    v_recommended_song JSONB := NULL;
BEGIN
    SELECT * INTO v_settings FROM public.wrapped_settings WHERE id = 1;

    IF p_period_type = 'monthly' THEN
        IF p_period_month IS NULL OR p_period_month NOT BETWEEN 1 AND 12 THEN
            RETURN jsonb_build_object('has_match', false);
        END IF;
        v_release_ts := make_timestamp(p_period_year, p_period_month, 1, 0, 0, 0) + INTERVAL '1 month';
        SELECT * INTO v_win FROM public.wrapped_monthly_window(
            EXTRACT(YEAR FROM v_release_ts)::integer,
            EXTRACT(MONTH FROM v_release_ts)::integer
        );
    ELSE
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
    END IF;

    SELECT COUNT(*) FILTER (WHERE is_qualified_play)::integer INTO v_user_plays
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND played_at >= v_win.window_start
      AND played_at < v_win.window_end;

    IF v_user_plays < 3 THEN
        RETURN jsonb_build_object('has_match', false, 'reason', 'insufficient_personal_plays');
    END IF;

    SELECT COUNT(DISTINCT e.user_id)::integer INTO v_eligible_pool
    FROM public.listening_events e
    LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
    WHERE e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND e.is_excluded_from_global = false
      AND COALESCE(p.is_test_account, false) = false
      AND COALESCE(p.exclude_from_global, false) = false;

    IF v_eligible_pool < COALESCE(v_settings.min_global_listeners, 3) THEN
        RETURN jsonb_build_object('has_match', false, 'reason', 'insufficient_community_pool');
    END IF;

    -- Find best anonymous taste overlap using online/catalog songs & artists only
    WITH my_artists AS (
        SELECT DISTINCT lower(trim(artist_name)) AS a_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
    ),
    my_genres AS (
        SELECT DISTINCT lower(trim(genre)) AS g_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
          AND lower(trim(genre)) NOT IN ('', 'unknown', 'other')
    ),
    candidate_scores AS (
        SELECT
            e.user_id AS candidate_uid,
            (
                COUNT(DISTINCT CASE WHEN ma.a_key IS NOT NULL THEN lower(trim(e.artist_name)) END) * 18 +
                COUNT(DISTINCT CASE WHEN mg.g_key IS NOT NULL THEN lower(trim(e.genre)) END) * 12
            )::numeric AS raw_score
        FROM public.listening_events e
        LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
        LEFT JOIN my_artists ma ON ma.a_key = lower(trim(e.artist_name))
        LEFT JOIN my_genres mg ON mg.g_key = lower(trim(e.genre))
        WHERE e.user_id <> p_user_id
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
          AND e.is_excluded_from_global = false
          AND COALESCE(p.is_test_account, false) = false
          AND COALESCE(p.exclude_from_global, false) = false
        GROUP BY e.user_id
        HAVING COUNT(*) >= 3
        ORDER BY raw_score DESC
        LIMIT 1
    )
    SELECT candidate_uid, LEAST(99, GREATEST(0, ROUND(raw_score)))
    INTO v_matched_uid, v_best_match_score
    FROM candidate_scores
    WHERE raw_score >= 24;

    IF v_matched_uid IS NULL THEN
        RETURN jsonb_build_object('has_match', false, 'reason', 'no_strong_match_yet');
    END IF;

    -- Extract anonymized shared artists (no UID, no name, no personal metadata)
    WITH my_a AS (
        SELECT DISTINCT lower(trim(artist_name)) AS a_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
    )
    SELECT COALESCE(jsonb_agg(DISTINCT MAX(e.artist_name)), '[]'::jsonb)
    INTO v_shared_artists
    FROM public.listening_events e
    JOIN my_a ON my_a.a_key = lower(trim(e.artist_name))
    WHERE e.user_id = v_matched_uid AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
    GROUP BY lower(trim(e.artist_name))
    LIMIT 5;

    WITH my_g AS (
        SELECT DISTINCT lower(trim(genre)) AS g_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
          AND lower(trim(genre)) NOT IN ('', 'unknown', 'other')
    )
    SELECT COALESCE(jsonb_agg(DISTINCT MAX(e.genre)), '[]'::jsonb)
    INTO v_shared_genres
    FROM public.listening_events e
    JOIN my_g ON my_g.g_key = lower(trim(e.genre))
    WHERE e.user_id = v_matched_uid AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
    GROUP BY lower(trim(e.genre))
    LIMIT 4;

    -- Suggest 1 public catalog song from the anonymous twin that p_user_id hasn't heard yet
    SELECT jsonb_build_object(
        'song_id', s.id::text,
        'title', s.title,
        'artist_name', s.artist,
        'album_name', s.album,
        'genre', s.genre,
        'artwork_url', s.cover_url,
        'audio_url', s.audio_url,
        'is_online', true
    )
    INTO v_recommended_song
    FROM public.listening_events e
    JOIN public.songs s ON s.id = e.catalog_song_id AND COALESCE(s.is_published, true) = true
    WHERE e.user_id = v_matched_uid
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND NOT EXISTS (
          SELECT 1 FROM public.listening_events mine
          WHERE mine.user_id = p_user_id AND mine.song_id = e.song_id
      )
    GROUP BY s.id, s.title, s.artist, s.album, s.genre, s.cover_url, s.audio_url
    ORDER BY SUM(e.listened_ms) DESC
    LIMIT 1;

    RETURN jsonb_build_object(
        'has_match', true,
        'match_score_percent', v_best_match_score,
        'shared_artists', v_shared_artists,
        'shared_genres', v_shared_genres,
        'shared_songs', v_shared_songs,
        'recommended_song', v_recommended_song
    );
END;
$$;

-- ==============================================================================
-- SECTION 10: AUTOMATED DUE JOB RUNNER + ARCHIVAL TRANSITION (IDEMPOTENT)
-- ==============================================================================
CREATE OR REPLACE FUNCTION public.run_due_wrapped_jobs(
    p_triggered_by TEXT DEFAULT 'scheduler',
    p_now TIMESTAMPTZ DEFAULT NOW()
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_dhaka TIMESTAMP := p_now AT TIME ZONE 'Asia/Dhaka';
    v_year INTEGER := EXTRACT(YEAR FROM v_dhaka)::integer;
    v_month INTEGER := EXTRACT(MONTH FROM v_dhaka)::integer;
    v_day INTEGER := EXTRACT(DAY FROM v_dhaka)::integer;
    v_m_win RECORD;
    v_y_win RECORD;
    v_y_target INTEGER;
    v_uid RECORD;
    v_user_count INTEGER := 0;
    v_archived_count INTEGER := 0;
    v_monthly_generated BOOLEAN := false;
    v_yearly_generated BOOLEAN := false;
BEGIN
    WITH upd_p AS (
        UPDATE public.personal_wrapped_snapshots
        SET status = 'archived'
        WHERE status = 'published' AND p_now >= expires_at
        RETURNING 1
    ),
    upd_g AS (
        UPDATE public.global_wrapped_snapshots
        SET status = 'archived'
        WHERE status = 'published' AND p_now >= expires_at
        RETURNING 1
    )
    SELECT (SELECT COUNT(*) FROM upd_p) + (SELECT COUNT(*) FROM upd_g) INTO v_archived_count;

    SELECT * INTO v_m_win FROM public.wrapped_monthly_window(v_year, v_month);
    IF p_now >= v_m_win.published_at THEN
        PERFORM public.generate_global_wrapped('monthly', v_m_win.period_year, v_m_win.period_month, false);
        FOR v_uid IN
            SELECT DISTINCT user_id FROM public.listening_events
            WHERE played_at >= v_m_win.window_start AND played_at < v_m_win.window_end
        LOOP
            PERFORM public.generate_personal_wrapped(v_uid.user_id, 'monthly', v_m_win.period_year, v_m_win.period_month, false);
            v_user_count := v_user_count + 1;
        END LOOP;
        v_monthly_generated := true;

        INSERT INTO public.wrapped_job_runs (job_name, period_type, period_key, triggered_by, status, processed_users, completed_at)
        VALUES ('monthly_due_publish', 'monthly', v_m_win.period_key, p_triggered_by, 'succeeded', v_user_count, NOW());
    END IF;

    IF v_month = 12 AND v_day >= 20 THEN
        v_y_target := v_year;
    ELSE
        v_y_target := v_year - 1;
    END IF;

    SELECT * INTO v_y_win FROM public.wrapped_yearly_window(v_y_target);
    IF p_now >= v_y_win.published_at THEN
        PERFORM public.generate_global_wrapped('yearly', v_y_win.period_year, NULL, false);
        FOR v_uid IN
            SELECT DISTINCT user_id FROM public.listening_events
            WHERE played_at >= v_y_win.window_start AND played_at < v_y_win.window_end
        LOOP
            PERFORM public.generate_personal_wrapped(v_uid.user_id, 'yearly', v_y_win.period_year, NULL, false);
            v_user_count := v_user_count + 1;
        END LOOP;
        v_yearly_generated := true;

        INSERT INTO public.wrapped_job_runs (job_name, period_type, period_key, triggered_by, status, processed_users, completed_at)
        VALUES ('yearly_due_publish', 'yearly', v_y_win.period_key, p_triggered_by, 'succeeded', v_user_count, NOW());
    END IF;

    RETURN jsonb_build_object(
        'dhaka_now', to_char(v_dhaka, 'YYYY-MM-DD"T"HH24:MI:SS'),
        'archived_snapshots', v_archived_count,
        'monthly_checked', v_m_win.period_key,
        'monthly_due_run', v_monthly_generated,
        'yearly_checked', v_y_win.period_key,
        'yearly_due_run', v_yearly_generated,
        'processed_user_snapshots', v_user_count
    );
END;
$$;

-- ==============================================================================
-- SECTION 10B: READABLE TABLE EDITOR & SQL INSPECTION VIEWS
-- ==============================================================================
CREATE OR REPLACE VIEW public.v_wrapped_user_listening_feed
WITH (security_invoker = true) AS
SELECT
    e.user_id,
    COALESCE(p.display_name, 'Glass Listener') AS display_name,
    e.session_id,
    e.event_id,
    e.event_type,
    e.song_id,
    e.song_title,
    e.artist_name,
    e.album_name,
    e.genre,
    e.listened_ms,
    round(e.listened_ms::numeric / 60000.0, 2) AS listened_minutes,
    e.track_duration_ms,
    e.is_qualified_play,
    e.completed,
    e.pause_count,
    e.seek_count,
    e.buffer_count,
    e.playback_context,
    e.context_playlist_name,
    e.dhaka_date,
    e.dhaka_year,
    e.dhaka_month,
    e.played_at,
    e.ended_at
FROM public.listening_events e
LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
WHERE COALESCE(e.event_type, 'session_summary') = 'session_summary';

CREATE OR REPLACE VIEW public.v_wrapped_user_summary_reports
WITH (security_invoker = true) AS
SELECT
    s.user_id,
    COALESCE(p.display_name, 'Glass Listener') AS display_name,
    s.period_type,
    s.period_key,
    s.status,
    s.total_listening_ms,
    round(s.total_listening_ms::numeric / 60000.0, 2) AS total_listening_minutes,
    s.total_qualified_plays,
    s.unique_songs_count,
    s.unique_artists_count,
    s.unique_albums_count,
    s.total_genres_count,
    s.active_days,
    s.longest_streak,
    s.current_streak,
    s.top_song_id,
    s.top_artist_id,
    s.top_album_id,
    s.top_genre,
    s.first_listened_song_id,
    s.last_listened_song_id,
    s.most_replayed_song_id,
    s.listening_archetype,
    s.report_generated_at,
    s.calculation_version
FROM public.personal_wrapped_snapshots s
LEFT JOIN public.wrapped_user_profiles p ON p.user_id = s.user_id;

CREATE OR REPLACE VIEW public.v_wrapped_global_charts
WITH (security_invoker = true) AS
SELECT
    period_type,
    period_key,
    status,
    is_sufficient_data,
    eligible_listeners_count,
    total_listen_ms,
    total_qualified_plays,
    (payload->'top_songs')->0->>'title' AS top_song_title,
    (payload->'top_artists')->0->>'artist_name' AS top_artist_name,
    generated_at
FROM public.global_wrapped_snapshots;

-- ==============================================================================
-- SECTION 11: STRICT ZERO-TRUST ROW LEVEL SECURITY (RLS)
-- ==============================================================================
ALTER TABLE public.wrapped_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.wrapped_user_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.listening_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.listening_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.listening_lifecycle_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_daily_statistics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_song_statistics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_artist_statistics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_album_statistics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_genre_statistics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.personal_wrapped_snapshots ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.personal_wrapped_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.global_wrapped_snapshots ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.wrapped_job_runs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "service_role_all_wrapped_settings" ON public.wrapped_settings;
CREATE POLICY "service_role_all_wrapped_settings"
ON public.wrapped_settings FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_wrapped_profiles" ON public.wrapped_user_profiles;
CREATE POLICY "service_role_all_wrapped_profiles"
ON public.wrapped_user_profiles FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_listening_sessions" ON public.listening_sessions;
CREATE POLICY "service_role_all_listening_sessions"
ON public.listening_sessions FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_listening_events" ON public.listening_events;
CREATE POLICY "service_role_all_listening_events"
ON public.listening_events FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_listening_lifecycle_logs" ON public.listening_lifecycle_logs;
CREATE POLICY "service_role_all_listening_lifecycle_logs"
ON public.listening_lifecycle_logs FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_user_daily_statistics" ON public.user_daily_statistics;
CREATE POLICY "service_role_all_user_daily_statistics"
ON public.user_daily_statistics FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_user_song_statistics" ON public.user_song_statistics;
CREATE POLICY "service_role_all_user_song_statistics"
ON public.user_song_statistics FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_user_artist_statistics" ON public.user_artist_statistics;
CREATE POLICY "service_role_all_user_artist_statistics"
ON public.user_artist_statistics FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_user_album_statistics" ON public.user_album_statistics;
CREATE POLICY "service_role_all_user_album_statistics"
ON public.user_album_statistics FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_user_genre_statistics" ON public.user_genre_statistics;
CREATE POLICY "service_role_all_user_genre_statistics"
ON public.user_genre_statistics FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_personal_wrapped" ON public.personal_wrapped_snapshots;
CREATE POLICY "service_role_all_personal_wrapped"
ON public.personal_wrapped_snapshots FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_personal_wrapped_items" ON public.personal_wrapped_items;
CREATE POLICY "service_role_all_personal_wrapped_items"
ON public.personal_wrapped_items FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_global_wrapped" ON public.global_wrapped_snapshots;
CREATE POLICY "service_role_all_global_wrapped"
ON public.global_wrapped_snapshots FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "service_role_all_wrapped_jobs" ON public.wrapped_job_runs;
CREATE POLICY "service_role_all_wrapped_jobs"
ON public.wrapped_job_runs FOR ALL TO service_role USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "public_read_global_wrapped_snapshots" ON public.global_wrapped_snapshots;
CREATE POLICY "public_read_global_wrapped_snapshots"
ON public.global_wrapped_snapshots FOR SELECT TO anon, authenticated USING (true);

DROP POLICY IF EXISTS "user_read_own_personal_wrapped" ON public.personal_wrapped_snapshots;
CREATE POLICY "user_read_own_personal_wrapped"
ON public.personal_wrapped_snapshots FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_personal_wrapped_items" ON public.personal_wrapped_items;
CREATE POLICY "user_read_own_personal_wrapped_items"
ON public.personal_wrapped_items FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_listening_events" ON public.listening_events;
CREATE POLICY "user_read_own_listening_events"
ON public.listening_events FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_listening_sessions" ON public.listening_sessions;
CREATE POLICY "user_read_own_listening_sessions"
ON public.listening_sessions FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_daily_statistics" ON public.user_daily_statistics;
CREATE POLICY "user_read_own_daily_statistics"
ON public.user_daily_statistics FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_song_statistics" ON public.user_song_statistics;
CREATE POLICY "user_read_own_song_statistics"
ON public.user_song_statistics FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_artist_statistics" ON public.user_artist_statistics;
CREATE POLICY "user_read_own_artist_statistics"
ON public.user_artist_statistics FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_album_statistics" ON public.user_album_statistics;
CREATE POLICY "user_read_own_album_statistics"
ON public.user_album_statistics FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

DROP POLICY IF EXISTS "user_read_own_genre_statistics" ON public.user_genre_statistics;
CREATE POLICY "user_read_own_genre_statistics"
ON public.user_genre_statistics FOR SELECT TO authenticated
USING (auth.uid() IS NOT NULL AND auth.uid()::text = user_id);

REVOKE ALL ON FUNCTION public.refresh_user_listening_statistics(TEXT) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.refresh_user_listening_statistics(TEXT) TO service_role;

REVOKE ALL ON FUNCTION public.record_listening_events_batch(TEXT, TEXT, BOOLEAN, JSONB) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.record_listening_events_batch(TEXT, TEXT, BOOLEAN, JSONB) TO service_role;

REVOKE ALL ON FUNCTION public.generate_personal_wrapped(TEXT, TEXT, INTEGER, INTEGER, BOOLEAN) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.generate_personal_wrapped(TEXT, TEXT, INTEGER, INTEGER, BOOLEAN) TO service_role;

REVOKE ALL ON FUNCTION public.generate_global_wrapped(TEXT, INTEGER, INTEGER, BOOLEAN) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.generate_global_wrapped(TEXT, INTEGER, INTEGER, BOOLEAN) TO service_role;

REVOKE ALL ON FUNCTION public.get_anonymous_audio_twin(TEXT, TEXT, INTEGER, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_anonymous_audio_twin(TEXT, TEXT, INTEGER, INTEGER) TO service_role;

REVOKE ALL ON FUNCTION public.run_due_wrapped_jobs(TEXT, TIMESTAMPTZ) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.run_due_wrapped_jobs(TEXT, TIMESTAMPTZ) TO service_role;

GRANT EXECUTE ON FUNCTION public.wrapped_get_publication_status(TIMESTAMPTZ) TO anon, authenticated, service_role;
GRANT SELECT ON public.v_wrapped_global_charts TO anon, authenticated, service_role;
GRANT SELECT ON public.v_wrapped_user_listening_feed TO authenticated, service_role;
GRANT SELECT ON public.v_wrapped_user_summary_reports TO authenticated, service_role;

-- ==============================================================================
-- SECTION 12: SAFE CONDITIONAL PG_CRON SCHEDULE (ASIA/DHAKA 00:05 == UTC 18:05)
-- ==============================================================================
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_cron') THEN
        PERFORM cron.unschedule(jobid)
        FROM cron.job
        WHERE jobname = 'glass-music-wrapped-daily-scheduler';

        PERFORM cron.schedule(
            'glass-music-wrapped-daily-scheduler',
            '5 18 * * *',
            $cron$SELECT public.run_due_wrapped_jobs('pg_cron', NOW());$cron$
        );
    END IF;
EXCEPTION
    WHEN OTHERS THEN
        RAISE NOTICE 'pg_cron registration skipped (%). Use Edge Function fallback.', SQLERRM;
END $$;
