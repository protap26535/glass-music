-- ============================================================================
-- Migration: 20261211000001_strict_wrapped_availability_quarterly.sql
--
-- Additive, non-destructive upgrade for Glass Music Wrapped:
-- 1. Preserves ALL existing user tables, listening history, statistics,
--    sessions, lifecycle logs, songs, artists, albums, and playlists.
-- 2. Transitions Wrapped schedule to strict Asia/Dhaka active windows:
--      - Yearly Wrapped (previous calendar year Y):
--          Data:   [Jan 1 Y 00:00:00, Jan 1 (Y+1) 00:00:00) Asia/Dhaka
--          Active: [Jan 1 (Y+1) 00:00:00, Jan 11 (Y+1) 00:00:00) (Jan 1..10)
--      - Quarterly Wrapped (Q1, Q2, Q3 ONLY — NO Q4, NO Monthly):
--          Q1: Data [Jan 1 Y, Apr 1 Y) -> Active [Apr 1 Y, Apr 8 Y) (Apr 1..7)
--          Q2: Data [Apr 1 Y, Jul 1 Y) -> Active [Jul 1 Y, Jul 8 Y) (Jul 1..7)
--          Q3: Data [Jul 1 Y, Oct 1 Y) -> Active [Oct 1 Y, Oct 8 Y) (Oct 1..7)
--          Q4: Disabled (never generated or exposed)
-- 3. Adds server-authoritative availability guard RPC (`wrapped_is_window_active`),
--    upgrades `wrapped_get_publication_status` with `server_now_epoch_ms`,
--    keeps continuous analytics ingestion & 6 stats tables running 365 days/year.
-- ============================================================================

-- 1. Safely extend period_type CHECK constraints to allow 'quarterly'
--    while keeping 'monthly' allowed for historical rows (zero data deletion).
DO $$
DECLARE
    v_tbl TEXT;
    v_con RECORD;
BEGIN
    FOREACH v_tbl IN ARRAY ARRAY[
        'personal_wrapped_snapshots',
        'personal_wrapped_items',
        'global_wrapped_snapshots',
        'wrapped_job_runs'
    ]
    LOOP
        IF to_regclass('public.' || v_tbl) IS NOT NULL THEN
            FOR v_con IN
                SELECT c.conname
                FROM pg_constraint c
                JOIN pg_class t ON t.oid = c.conrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = 'public'
                  AND t.relname = v_tbl
                  AND c.contype = 'c'
                  AND pg_get_constraintdef(c.oid) ILIKE '%period_type%'
            LOOP
                EXECUTE format('ALTER TABLE public.%I DROP CONSTRAINT IF EXISTS %I', v_tbl, v_con.conname);
            END LOOP;

            IF v_tbl = 'wrapped_job_runs' THEN
                EXECUTE format(
                    'ALTER TABLE public.%I ADD CONSTRAINT %I CHECK (period_type IN (''monthly'', ''quarterly'', ''yearly'', ''maintenance''))',
                    v_tbl,
                    v_tbl || '_period_type_check'
                );
            ELSE
                EXECUTE format(
                    'ALTER TABLE public.%I ADD CONSTRAINT %I CHECK (period_type IN (''monthly'', ''quarterly'', ''yearly''))',
                    v_tbl,
                    v_tbl || '_period_type_check'
                );
            END IF;
        END IF;
    END LOOP;
END $$;

ALTER TABLE IF EXISTS public.personal_wrapped_snapshots
    ADD COLUMN IF NOT EXISTS period_quarter INTEGER;

ALTER TABLE IF EXISTS public.global_wrapped_snapshots
    ADD COLUMN IF NOT EXISTS period_quarter INTEGER;

-- 2. Strict Asia/Dhaka Window Calculators (Yearly + Q1/Q2/Q3 Quarterly)
CREATE OR REPLACE FUNCTION public.wrapped_quarterly_window(
    p_quarter_year INTEGER,
    p_quarter INTEGER
)
RETURNS TABLE (
    period_type TEXT,
    period_key TEXT,
    period_year INTEGER,
    period_month INTEGER,
    period_quarter INTEGER,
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
    v_start_month INTEGER;
    v_release_month INTEGER;
BEGIN
    IF p_quarter IS NULL OR p_quarter NOT IN (1, 2, 3) THEN
        RAISE EXCEPTION 'Quarterly Wrapped is only defined for Q1, Q2, and Q3 (got quarter=%)', p_quarter;
    END IF;

    v_start_month := (p_quarter - 1) * 3 + 1;   -- 1, 4, 7
    v_release_month := p_quarter * 3 + 1;       -- 4, 7, 10

    period_type := 'quarterly';
    period_key := format('%s-Q%s', p_quarter_year, p_quarter);
    period_year := p_quarter_year;
    -- Store quarter number 1..3 in period_month as well for index compatibility
    period_month := p_quarter;
    period_quarter := p_quarter;
    window_start := make_timestamp(p_quarter_year, v_start_month, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    window_end := make_timestamp(p_quarter_year, v_release_month, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    published_at := window_end;
    expires_at := make_timestamp(p_quarter_year, v_release_month, 8, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    RETURN NEXT;
END;
$$;

DROP FUNCTION IF EXISTS public.wrapped_yearly_window(INTEGER);

CREATE OR REPLACE FUNCTION public.wrapped_yearly_window(p_recap_year INTEGER)
RETURNS TABLE (
    period_type TEXT,
    period_key TEXT,
    period_year INTEGER,
    period_month INTEGER,
    period_quarter INTEGER,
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
    period_quarter := NULL;
    window_start := make_timestamp(p_recap_year, 1, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    window_end := make_timestamp(p_recap_year + 1, 1, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    published_at := make_timestamp(p_recap_year + 1, 1, 1, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    expires_at := make_timestamp(p_recap_year + 1, 1, 11, 0, 0, 0) AT TIME ZONE 'Asia/Dhaka';
    RETURN NEXT;
END;
$$;

-- 3. Authoritative Availability Checker (Zero Archive / Zero Q4 / Zero Monthly)
CREATE OR REPLACE FUNCTION public.wrapped_is_window_active(
    p_period_type TEXT,
    p_period_year INTEGER,
    p_period_sub INTEGER DEFAULT NULL,
    p_now TIMESTAMPTZ DEFAULT NOW()
)
RETURNS JSONB
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_type TEXT := lower(trim(COALESCE(p_period_type, '')));
    v_win RECORD;
    v_now_ms BIGINT := (EXTRACT(EPOCH FROM p_now) * 1000)::bigint;
    v_available BOOLEAN := false;
    v_expired BOOLEAN := false;
    v_code TEXT := 'WRAPPED_NOT_AVAILABLE';
BEGIN
    IF v_type = 'monthly' THEN
        RETURN jsonb_build_object(
            'available', false,
            'expired', true,
            'reason_code', 'WRAPPED_PERIOD_DISABLED',
            'period_key', format('%s-%s', p_period_year, COALESCE(p_period_sub, 0)),
            'server_now_epoch_ms', v_now_ms,
            'timezone', 'Asia/Dhaka'
        );
    END IF;

    IF v_type = 'quarterly' THEN
        IF p_period_sub IS NULL OR p_period_sub NOT IN (1, 2, 3) THEN
            RETURN jsonb_build_object(
                'available', false,
                'expired', false,
                'reason_code', 'WRAPPED_Q4_DISABLED',
                'period_key', format('%s-Q%s', p_period_year, COALESCE(p_period_sub, 4)),
                'server_now_epoch_ms', v_now_ms,
                'timezone', 'Asia/Dhaka'
            );
        END IF;
        SELECT * INTO v_win FROM public.wrapped_quarterly_window(p_period_year, p_period_sub);
    ELSIF v_type = 'yearly' THEN
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
    ELSE
        RETURN jsonb_build_object(
            'available', false,
            'expired', false,
            'reason_code', 'WRAPPED_INVALID_PERIOD',
            'period_key', '',
            'server_now_epoch_ms', v_now_ms,
            'timezone', 'Asia/Dhaka'
        );
    END IF;

    v_available := p_now >= v_win.published_at AND p_now < v_win.expires_at;
    v_expired := p_now >= v_win.expires_at;
    v_code := CASE
        WHEN v_available THEN 'OK'
        WHEN v_expired THEN 'WRAPPED_EXPIRED'
        ELSE 'WRAPPED_NOT_YET_AVAILABLE'
    END;

    RETURN jsonb_build_object(
        'available', v_available,
        'expired', v_expired,
        'reason_code', v_code,
        'period_type', v_win.period_type,
        'period_key', v_win.period_key,
        'period_year', v_win.period_year,
        'period_quarter', v_win.period_quarter,
        'published_at', v_win.published_at,
        'expires_at', v_win.expires_at,
        'server_now_epoch_ms', v_now_ms,
        'timezone', 'Asia/Dhaka'
    );
END;
$$;

-- 4. Authoritative Publication Status RPC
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
    v_now_ms BIGINT := (EXTRACT(EPOCH FROM p_now) * 1000)::bigint;
    v_yearly RECORD;
    v_q1 RECORD;
    v_q2 RECORD;
    v_q3 RECORD;
    v_quarterly JSONB := NULL;
    v_yearly_active BOOLEAN := false;
    v_quarterly_active BOOLEAN := false;
    v_active_quarter INTEGER := NULL;
    v_active_window JSONB := NULL;
    v_yearly_json JSONB;
    v_quarterly_json JSONB;
BEGIN
    -- Yearly Wrapped for previous calendar year (v_year - 1) is active Jan 1..10 of v_year
    SELECT * INTO v_yearly FROM public.wrapped_yearly_window(v_year - 1);
    v_yearly_active := p_now >= v_yearly.published_at AND p_now < v_yearly.expires_at;

    v_yearly_json := jsonb_build_object(
        'is_active', v_yearly_active,
        'period_type', 'yearly',
        'period_key', v_yearly.period_key,
        'period_year', v_yearly.period_year,
        'published_at', v_yearly.published_at,
        'expires_at', v_yearly.expires_at,
        'is_due_to_publish', p_now >= v_yearly.published_at
    );

    -- Check Q1 (Apr 1..7), Q2 (Jul 1..7), Q3 (Oct 1..7)
    SELECT * INTO v_q1 FROM public.wrapped_quarterly_window(v_year, 1);
    SELECT * INTO v_q2 FROM public.wrapped_quarterly_window(v_year, 2);
    SELECT * INTO v_q3 FROM public.wrapped_quarterly_window(v_year, 3);

    IF p_now >= v_q1.published_at AND p_now < v_q1.expires_at THEN
        v_quarterly_active := true;
        v_active_quarter := 1;
        v_quarterly_json := jsonb_build_object(
            'is_active', true,
            'period_type', 'quarterly',
            'period_key', v_q1.period_key,
            'period_year', v_q1.period_year,
            'period_quarter', 1,
            'period_month', 1,
            'published_at', v_q1.published_at,
            'expires_at', v_q1.expires_at
        );
    ELSIF p_now >= v_q2.published_at AND p_now < v_q2.expires_at THEN
        v_quarterly_active := true;
        v_active_quarter := 2;
        v_quarterly_json := jsonb_build_object(
            'is_active', true,
            'period_type', 'quarterly',
            'period_key', v_q2.period_key,
            'period_year', v_q2.period_year,
            'period_quarter', 2,
            'period_month', 2,
            'published_at', v_q2.published_at,
            'expires_at', v_q2.expires_at
        );
    ELSIF p_now >= v_q3.published_at AND p_now < v_q3.expires_at THEN
        v_quarterly_active := true;
        v_active_quarter := 3;
        v_quarterly_json := jsonb_build_object(
            'is_active', true,
            'period_type', 'quarterly',
            'period_key', v_q3.period_key,
            'period_year', v_q3.period_year,
            'period_quarter', 3,
            'period_month', 3,
            'published_at', v_q3.published_at,
            'expires_at', v_q3.expires_at
        );
    ELSE
        -- Surface metadata only with is_active = false
        IF v_month >= 10 THEN
            v_quarterly_json := jsonb_build_object(
                'is_active', false,
                'period_type', 'quarterly',
                'period_key', v_q3.period_key,
                'period_year', v_q3.period_year,
                'period_quarter', 3,
                'period_month', 3,
                'published_at', v_q3.published_at,
                'expires_at', v_q3.expires_at
            );
        ELSIF v_month >= 7 THEN
            v_quarterly_json := jsonb_build_object(
                'is_active', false,
                'period_type', 'quarterly',
                'period_key', v_q2.period_key,
                'period_year', v_q2.period_year,
                'period_quarter', 2,
                'period_month', 2,
                'published_at', v_q2.published_at,
                'expires_at', v_q2.expires_at
            );
        ELSE
            v_quarterly_json := jsonb_build_object(
                'is_active', false,
                'period_type', 'quarterly',
                'period_key', v_q1.period_key,
                'period_year', v_q1.period_year,
                'period_quarter', 1,
                'period_month', 1,
                'published_at', v_q1.published_at,
                'expires_at', v_q1.expires_at
            );
        END IF;
    END IF;

    IF v_yearly_active THEN
        v_active_window := v_yearly_json;
    ELSIF v_quarterly_active THEN
        v_active_window := v_quarterly_json;
    END IF;

    RETURN jsonb_build_object(
        'timezone', 'Asia/Dhaka',
        'dhaka_now', to_char(v_dhaka, 'YYYY-MM-DD"T"HH24:MI:SS'),
        'server_now_epoch_ms', v_now_ms,
        'is_any_wrapped_available', (v_yearly_active OR v_quarterly_active),
        'active_window', v_active_window,
        'quarterly', v_quarterly_json,
        'yearly', v_yearly_json,
        'monthly', jsonb_build_object('is_active', false, 'disabled', true)
    );
END;
$$;

-- 5. Update Personal Wrapped Generator for Quarterly (Q1..Q3) & Full-Year Yearly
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
    v_settings public.wrapped_settings%ROWTYPE;
    v_existing public.personal_wrapped_snapshots%ROWTYPE;
    v_win RECORD;
    v_prev_win RECORD;
    v_status TEXT;
    v_total_ms BIGINT := 0;
    v_total_plays INTEGER := 0;
    v_total_skips INTEGER := 0;
    v_total_replays INTEGER := 0;
    v_overall_completion NUMERIC := 0;
    v_unique_songs INTEGER := 0;
    v_unique_artists INTEGER := 0;
    v_unique_albums INTEGER := 0;
    v_genre_count INTEGER := 0;
    v_morning_ms BIGINT := 0;
    v_afternoon_ms BIGINT := 0;
    v_evening_ms BIGINT := 0;
    v_night_ms BIGINT := 0;
    v_day_ms BIGINT := 0;
    v_weekend_ms BIGINT := 0;
    v_weekday_ms BIGINT := 0;
    v_active_days INTEGER := 0;
    v_longest_streak INTEGER := 0;
    v_current_streak INTEGER := 0;
    v_consecutive_sessions_max INTEGER := 0;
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
    v_most_completed JSONB := NULL;
    v_most_skipped JSONB := NULL;
    v_most_replayed_artist JSONB := NULL;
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
    v_hourly_breakdown JSONB := '[]'::jsonb;
    v_daily_heatmap JSONB := '[]'::jsonb;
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
    v_has_window_events BOOLEAN := false;
    v_eligible_pool INTEGER := 0;
    v_allow_fan_ranks BOOLEAN := false;
    v_timeline_start INTEGER := 1;
    v_timeline_end INTEGER := 12;
BEGIN
    SELECT * INTO v_settings FROM public.wrapped_settings WHERE id = 1;

    IF p_period_type NOT IN ('quarterly', 'yearly') THEN
        RAISE EXCEPTION 'Unsupported period_type: %', p_period_type;
    END IF;

    IF p_period_type = 'quarterly' THEN
        IF p_period_month IS NULL OR p_period_month NOT IN (1, 2, 3) THEN
            RAISE EXCEPTION 'Quarterly Wrapped is only available for Q1, Q2, and Q3 (got %)', p_period_month;
        END IF;
        SELECT * INTO v_win FROM public.wrapped_quarterly_window(p_period_year, p_period_month);
        IF p_period_month = 1 THEN
            SELECT * INTO v_prev_win FROM public.wrapped_quarterly_window(p_period_year - 1, 3);
        ELSE
            SELECT * INTO v_prev_win FROM public.wrapped_quarterly_window(p_period_year, p_period_month - 1);
        END IF;
        v_timeline_start := (p_period_month - 1) * 3 + 1;
        v_timeline_end := p_period_month * 3;
    ELSE
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
        SELECT * INTO v_prev_win FROM public.wrapped_yearly_window(p_period_year - 1);
        v_timeline_start := 1;
        v_timeline_end := 12;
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

    SELECT EXISTS (
        SELECT 1 FROM public.listening_events e
        WHERE e.user_id = p_user_id
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
    ) INTO v_has_window_events;

    IF FOUND AND v_existing.is_immutable AND NOT p_force_recompute THEN
        IF NOT (v_has_window_events AND v_existing.total_listen_ms = 0 AND v_existing.total_qualified_plays = 0) THEN
            IF v_status = 'archived' OR NOT EXISTS (
                SELECT 1 FROM public.listening_events e
                WHERE e.user_id = p_user_id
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
    END IF;

    IF v_has_window_events AND NOT EXISTS (
        SELECT 1 FROM public.user_song_statistics WHERE user_id = p_user_id
    ) THEN
        PERFORM public.refresh_user_listening_statistics(p_user_id);
    END IF;

    SELECT
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(*) FILTER (WHERE event_type = 'skip'), 0)::integer,
        COALESCE(COUNT(DISTINCT song_id) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(artist_name))) FILTER (WHERE is_qualified_play), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(album_name))) FILTER (WHERE is_qualified_play AND NULLIF(trim(album_name), '') IS NOT NULL), 0)::integer,
        COALESCE(COUNT(DISTINCT lower(trim(genre))) FILTER (WHERE is_qualified_play AND lower(trim(genre)) NOT IN ('', 'unknown', 'other')), 0)::integer,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 5 AND 11), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 12 AND 16), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour BETWEEN 17 AND 20), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour >= 21 OR dhaka_hour < 5), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_hour >= 6 AND dhaka_hour < 18), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_weekday IN (6, 7)), 0)::bigint,
        COALESCE(SUM(listened_ms) FILTER (WHERE dhaka_weekday BETWEEN 1 AND 5), 0)::bigint,
        COALESCE(COUNT(DISTINCT dhaka_date) FILTER (WHERE is_qualified_play), 0)::integer,
        CASE
            WHEN COUNT(*) FILTER (WHERE track_duration_ms > 0) > 0 THEN
                LEAST(100.0, ROUND(AVG(
                    CASE WHEN track_duration_ms > 0
                         THEN (LEAST(listened_ms, track_duration_ms)::numeric / track_duration_ms::numeric) * 100.0
                         ELSE NULL END
                ), 1))
            ELSE
                LEAST(100.0, ROUND((COUNT(*) FILTER (WHERE completed)::numeric / GREATEST(COUNT(*), 1)::numeric) * 100.0, 1))
        END
    INTO
        v_total_ms, v_total_plays, v_total_skips, v_unique_songs, v_unique_artists,
        v_unique_albums, v_genre_count,
        v_morning_ms, v_afternoon_ms, v_evening_ms, v_night_ms, v_day_ms,
        v_weekend_ms, v_weekday_ms,
        v_active_days, v_overall_completion
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND played_at >= v_win.window_start
      AND played_at < v_win.window_end;

    WITH ordered_sessions AS (
        SELECT
            session_id,
            started_at,
            COALESCE(ended_at, started_at) AS ended_at,
            LAG(COALESCE(ended_at, started_at)) OVER (ORDER BY started_at ASC) AS prev_ended_at
        FROM public.listening_sessions
        WHERE user_id = p_user_id
          AND started_at >= v_win.window_start
          AND started_at < v_win.window_end
    ),
    chained_sessions AS (
        SELECT
            session_id,
            SUM(CASE WHEN prev_ended_at IS NULL OR (started_at - prev_ended_at) > INTERVAL '15 minutes' THEN 1 ELSE 0 END)
                OVER (ORDER BY started_at ASC) AS chain_grp
        FROM ordered_sessions
    ),
    chain_lengths AS (
        SELECT COUNT(*)::integer AS len
        FROM chained_sessions
        GROUP BY chain_grp
    )
    SELECT
        COALESCE((SELECT MAX(total_listened_ms) FROM public.listening_sessions WHERE user_id = p_user_id AND started_at >= v_win.window_start AND started_at < v_win.window_end), 0)::bigint,
        COALESCE((SELECT AVG(total_listened_ms) FROM public.listening_sessions WHERE user_id = p_user_id AND started_at >= v_win.window_start AND started_at < v_win.window_end), 0)::bigint,
        COALESCE((SELECT MAX(len) FROM chain_lengths), 0)::integer
    INTO v_longest_session_ms, v_avg_session_ms, v_consecutive_sessions_max;

    SELECT
        COALESCE(SUM(listened_ms), 0)::bigint,
        COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer
    INTO v_prev_total_ms, v_prev_total_plays
    FROM public.listening_events
    WHERE user_id = p_user_id
      AND played_at >= v_prev_win.window_start
      AND played_at < v_prev_win.window_end;

    SELECT
        e.song_id,
        jsonb_build_object(
            'song_id', e.song_id,
            'title', COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title),
            'artist_name', COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name),
            'album_name', COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name),
            'artwork_url', COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url),
            'played_at', e.played_at
        )
    INTO v_first_song_id, v_first_song
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
    ORDER BY e.played_at ASC
    LIMIT 1;

    SELECT
        e.song_id,
        jsonb_build_object(
            'song_id', e.song_id,
            'title', COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title),
            'artist_name', COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name),
            'album_name', COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name),
            'artwork_url', COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url),
            'played_at', e.played_at
        )
    INTO v_last_song_id, v_last_song
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
    ORDER BY e.played_at DESC
    LIMIT 1;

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
      AND played_at >= v_win.window_start
      AND played_at < v_win.window_end
      AND playback_context = 'playlist'
      AND NULLIF(trim(context_playlist_name), '') IS NOT NULL
    GROUP BY COALESCE(context_playlist_id, lower(trim(context_playlist_name))), context_playlist_id
    HAVING COUNT(*) FILTER (WHERE is_qualified_play) > 0
    ORDER BY SUM(listened_ms) DESC, COUNT(*) FILTER (WHERE is_qualified_play) DESC
    LIMIT 1;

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

    WITH active_dates AS (
        SELECT DISTINCT dhaka_date
        FROM public.listening_events
        WHERE user_id = p_user_id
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

    SELECT dhaka_hour INTO v_top_hour
    FROM public.listening_events
    WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_hour
    ORDER BY SUM(listened_ms) DESC, COUNT(*) DESC
    LIMIT 1;

    SELECT dhaka_weekday INTO v_top_weekday
    FROM public.listening_events
    WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_weekday
    ORDER BY SUM(listened_ms) DESC, COUNT(*) DESC
    LIMIT 1;

    SELECT to_char(dhaka_date, 'YYYY-MM-DD'), SUM(listened_ms)::bigint
    INTO v_most_active_date, v_most_active_day_ms
    FROM public.listening_events
    WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_date
    ORDER BY SUM(listened_ms) DESC
    LIMIT 1;

    SELECT dhaka_month, SUM(listened_ms)::bigint
    INTO v_most_active_month, v_most_active_month_ms
    FROM public.listening_events
    WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end
    GROUP BY dhaka_month
    ORDER BY SUM(listened_ms) DESC
    LIMIT 1;

    WITH ranked_songs AS (
        SELECT
            e.song_id,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title)) AS title,
            MAX(COALESCE(NULLIF(trim(e.artist_id), ''), NULLIF(to_jsonb(s)->>'artist_id', ''))) AS artist_id,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name)) AS artist_name,
            MAX(COALESCE(NULLIF(trim(e.album_id), ''), NULLIF(to_jsonb(s)->>'album_id', ''))) AS album_id,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name)) AS album_name,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre)) AS genre,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)) AS artwork_url,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), '')) AS audio_url,
            BOOL_OR(e.is_online_track OR s.id IS NOT NULL) AS is_online,
            MAX(e.track_duration_ms)::bigint AS track_duration_ms,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms,
            COALESCE(COUNT(*) FILTER (WHERE e.event_type = 'skip'), 0)::integer AS skip_count,
            GREATEST(0, COUNT(*) FILTER (WHERE e.is_qualified_play) - 1)::integer AS replay_count,
            COALESCE(ROUND(AVG(e.listened_ms)), 0)::bigint AS average_listen_ms,
            CASE
                WHEN COUNT(*) FILTER (WHERE e.track_duration_ms > 0) > 0 THEN
                    LEAST(100.0, ROUND(AVG(
                        CASE WHEN e.track_duration_ms > 0
                             THEN (LEAST(e.listened_ms, e.track_duration_ms)::numeric / e.track_duration_ms::numeric) * 100.0
                             ELSE NULL END
                    ), 1))
                ELSE
                    LEAST(100.0, ROUND((COUNT(*) FILTER (WHERE e.completed)::numeric / GREATEST(COUNT(*), 1)::numeric) * 100.0, 1))
            END AS completion_percentage,
            MIN(e.played_at) FILTER (WHERE e.is_qualified_play) AS first_heard_at
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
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
            'skip_count', skip_count,
            'replay_count', replay_count,
            'average_listen_ms', average_listen_ms,
            'completion_percentage', completion_percentage,
            'first_heard_at', first_heard_at
        ) ORDER BY rn
    ), '[]'::jsonb)
    INTO v_top_songs
    FROM (
        SELECT ROW_NUMBER() OVER (ORDER BY play_count DESC, listen_ms DESC, title ASC) AS rn, *
        FROM ranked_songs
    ) rs;

    SELECT COALESCE(SUM(GREATEST(0, (elem->>'play_count')::integer - 1)), 0)::integer
    INTO v_total_replays
    FROM jsonb_array_elements(v_top_songs) AS elem;

    v_most_replayed := CASE WHEN jsonb_array_length(v_top_songs) > 0 THEN v_top_songs->0 ELSE NULL END;
    v_top_song_id := CASE WHEN jsonb_array_length(v_top_songs) > 0 THEN (v_top_songs->0)->>'song_id' ELSE NULL END;
    v_most_replayed_song_id := v_top_song_id;

    SELECT jsonb_build_object(
        'rank', 1,
        'song_id', e.song_id,
        'title', MAX(COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title)),
        'artist_name', MAX(COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name)),
        'album_name', MAX(COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name)),
        'genre', MAX(COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre)),
        'artwork_url', MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)),
        'play_count', COUNT(*) FILTER (WHERE e.completed)::integer,
        'listen_ms', SUM(e.listened_ms)::bigint,
        'skip_count', COUNT(*) FILTER (WHERE e.event_type = 'skip')::integer,
        'replay_count', GREATEST(0, COUNT(*) FILTER (WHERE e.is_qualified_play) - 1)::integer
    )
    INTO v_most_completed
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
    GROUP BY e.song_id
    HAVING COUNT(*) FILTER (WHERE e.completed) > 0
    ORDER BY COUNT(*) FILTER (WHERE e.completed) DESC, SUM(e.listened_ms) DESC
    LIMIT 1;

    SELECT jsonb_build_object(
        'rank', 1,
        'song_id', e.song_id,
        'title', MAX(COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title)),
        'artist_name', MAX(COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name)),
        'album_name', MAX(COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name)),
        'genre', MAX(COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre)),
        'artwork_url', MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)),
        'play_count', COUNT(*) FILTER (WHERE e.is_qualified_play)::integer,
        'listen_ms', SUM(e.listened_ms)::bigint,
        'skip_count', COUNT(*) FILTER (WHERE e.event_type = 'skip')::integer
    )
    INTO v_most_skipped
    FROM public.listening_events e
    LEFT JOIN public.songs s ON s.id = e.catalog_song_id
    WHERE e.user_id = p_user_id
      AND e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
    GROUP BY e.song_id
    HAVING COUNT(*) FILTER (WHERE e.event_type = 'skip') > 0
    ORDER BY COUNT(*) FILTER (WHERE e.event_type = 'skip') DESC, SUM(e.listened_ms) ASC
    LIMIT 1;

    SELECT COALESCE(SUM((elem->>'listen_ms')::bigint), 0)::bigint INTO v_top3_ms
    FROM jsonb_array_elements(v_top_songs) AS elem
    WHERE (elem->>'rank')::integer <= 3;

    SELECT COUNT(DISTINCT e.user_id)::integer INTO v_eligible_pool
    FROM public.listening_events e
    LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
    WHERE e.played_at >= v_win.window_start
      AND e.played_at < v_win.window_end
      AND e.is_qualified_play = true
      AND e.is_excluded_from_global = false
      AND COALESCE(p.is_test_account, false) = false
      AND COALESCE(p.exclude_from_global, false) = false;

    v_allow_fan_ranks := v_eligible_pool >= COALESCE(v_settings.min_global_listeners, 3);

    WITH artist_song_best AS (
        SELECT DISTINCT ON (lower(trim(e.artist_name)))
            lower(trim(e.artist_name)) AS a_key,
            e.song_id AS best_song_id,
            COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title) AS best_song_title
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
        GROUP BY lower(trim(e.artist_name)), e.song_id, COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title)
        ORDER BY lower(trim(e.artist_name)), SUM(e.listened_ms) DESC, COUNT(*) DESC
    ),
    community_artist_ranks AS (
        SELECT
            lower(trim(e.artist_name)) AS a_key,
            e.user_id,
            ROW_NUMBER() OVER (
                PARTITION BY lower(trim(e.artist_name))
                ORDER BY SUM(e.listened_ms) DESC, COUNT(*) FILTER (WHERE e.is_qualified_play) DESC
            )::integer AS fan_rank,
            COUNT(*) OVER (PARTITION BY lower(trim(e.artist_name)))::integer AS total_artist_fans
        FROM public.listening_events e
        LEFT JOIN public.wrapped_user_profiles p ON p.user_id = e.user_id
        WHERE e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
          AND e.is_excluded_from_global = false
          AND COALESCE(p.is_test_account, false) = false
          AND COALESCE(p.exclude_from_global, false) = false
        GROUP BY lower(trim(e.artist_name)), e.user_id
    ),
    ranked_artists AS (
        SELECT
            lower(trim(e.artist_name)) AS a_key,
            MAX(e.artist_id) AS artist_id,
            MAX(e.artist_name) AS artist_name,
            MAX(COALESCE(NULLIF(to_jsonb(a)->>'image_url', ''), e.artwork_url)) AS image_url,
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
            'top_song_title', asb.best_song_title,
            'global_fan_rank', CASE WHEN v_allow_fan_ranks THEN car.fan_rank ELSE NULL END,
            'top_fan_percent', CASE
                WHEN v_allow_fan_ranks AND car.total_artist_fans >= COALESCE(v_settings.min_global_listeners, 3)
                THEN GREATEST(0.1, ROUND((car.fan_rank::numeric / car.total_artist_fans::numeric) * 100.0, 1))
                ELSE NULL
            END
        ) ORDER BY rn
    ), '[]'::jsonb)
    INTO v_top_artists
    FROM (
        SELECT ROW_NUMBER() OVER (ORDER BY listen_ms DESC, play_count DESC, artist_name ASC) AS rn, *
        FROM ranked_artists
    ) ra
    LEFT JOIN artist_song_best asb ON asb.a_key = ra.a_key
    LEFT JOIN community_artist_ranks car ON car.a_key = ra.a_key AND car.user_id = p_user_id;

    IF jsonb_array_length(v_top_artists) > 0 THEN
        v_top_artist_id := COALESCE(NULLIF((v_top_artists->0)->>'artist_id', ''), (v_top_artists->0)->>'artist_name');
        IF v_total_ms > 0 THEN
            v_top_artist_share := (((v_top_artists->0)->>'listen_ms')::numeric / v_total_ms::numeric) * 100;
        END IF;
        SELECT elem INTO v_most_replayed_artist
        FROM jsonb_array_elements(v_top_artists) AS elem
        ORDER BY COALESCE((elem->>'play_count')::integer, 0) DESC, COALESCE((elem->>'listen_ms')::bigint, 0) DESC
        LIMIT 1;
    END IF;

    WITH ranked_albums AS (
        SELECT
            MAX(COALESCE(NULLIF(trim(e.album_id), ''), NULLIF(to_jsonb(s)->>'album_id', ''))) AS album_id,
            MAX(e.album_name) AS album_name,
            MAX(e.artist_name) AS artist_name,
            MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)) AS artwork_url,
            COUNT(*) FILTER (WHERE e.is_qualified_play)::integer AS play_count,
            SUM(e.listened_ms)::bigint AS listen_ms
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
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

    WITH genre_best_song AS (
        SELECT DISTINCT ON (lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))))
            lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))) AS g_key,
            e.song_id,
            COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title) AS title,
            COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name) AS artist_name,
            COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url) AS artwork_url,
            COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), '') AS audio_url,
            (e.is_online_track OR s.id IS NOT NULL) AS is_online
        FROM public.listening_events e
        LEFT JOIN public.songs s ON s.id = e.catalog_song_id
        WHERE e.user_id = p_user_id
          AND e.played_at >= v_win.window_start
          AND e.played_at < v_win.window_end
          AND e.is_qualified_play = true
        GROUP BY lower(trim(COALESCE(NULLIF(e.genre, ''), 'Other'))),
                 e.song_id, COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title),
                 COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name), COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url),
                 COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), ''), (e.is_online_track OR s.id IS NOT NULL)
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

    WITH months AS (
        SELECT m FROM generate_series(v_timeline_start, v_timeline_end) AS m
    ),
    monthly_agg AS (
        SELECT
            dhaka_month AS m,
            COALESCE(SUM(listened_ms), 0)::bigint AS listen_ms,
            COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer AS plays
        FROM public.listening_events
        WHERE user_id = p_user_id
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

    WITH hours AS (
        SELECT generate_series(0, 23) AS h
    ),
    hourly_agg AS (
        SELECT
            dhaka_hour AS h,
            COALESCE(SUM(listened_ms), 0)::bigint AS listen_ms,
            COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer AS plays
        FROM public.listening_events
        WHERE user_id = p_user_id
          AND played_at >= v_win.window_start
          AND played_at < v_win.window_end
        GROUP BY dhaka_hour
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'hour', hours.h,
            'listen_ms', COALESCE(ha.listen_ms, 0),
            'plays', COALESCE(ha.plays, 0)
        ) ORDER BY hours.h
    ), '[]'::jsonb)
    INTO v_hourly_breakdown
    FROM hours
    LEFT JOIN hourly_agg ha ON ha.h = hours.h;

    WITH daily_agg AS (
        SELECT
            to_char(dhaka_date, 'YYYY-MM-DD') AS date_key,
            COALESCE(SUM(listened_ms), 0)::bigint AS listen_ms,
            COALESCE(COUNT(*) FILTER (WHERE is_qualified_play), 0)::integer AS qualified_plays,
            COALESCE(COUNT(DISTINCT session_id), 0)::integer AS sessions_count
        FROM public.listening_events
        WHERE user_id = p_user_id
          AND played_at >= v_win.window_start
          AND played_at < v_win.window_end
        GROUP BY dhaka_date
        ORDER BY dhaka_date ASC
    )
    SELECT COALESCE(jsonb_agg(
        jsonb_build_object(
            'date', date_key,
            'listen_ms', listen_ms,
            'qualified_plays', qualified_plays,
            'sessions_count', sessions_count
        ) ORDER BY date_key ASC
    ), '[]'::jsonb)
    INTO v_daily_heatmap
    FROM daily_agg;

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
        'period_quarter', v_win.period_quarter,
        'calculation_version', 5,
        'is_empty', (v_total_plays = 0 AND v_total_ms = 0),
        'totals', jsonb_build_object(
            'total_listen_ms', v_total_ms,
            'total_qualified_plays', v_total_plays,
            'total_skip_count', v_total_skips,
            'total_replay_count', v_total_replays,
            'overall_completion_percent', v_overall_completion,
            'unique_songs', v_unique_songs,
            'unique_artists', v_unique_artists,
            'unique_albums', v_unique_albums,
            'longest_session_ms', v_longest_session_ms,
            'avg_session_duration_ms', v_avg_session_ms,
            'consecutive_sessions_max', v_consecutive_sessions_max,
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
        'most_completed_song', v_most_completed,
        'most_skipped_song', v_most_skipped,
        'most_replayed_artist', v_most_replayed_artist,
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
            'weekend_listen_ms', v_weekend_ms,
            'weekday_listen_ms', v_weekday_ms,
            'weekend_ratio', CASE WHEN v_total_ms > 0 THEN round((v_weekend_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'weekday_ratio', CASE WHEN v_total_ms > 0 THEN round((v_weekday_ms::numeric / v_total_ms::numeric) * 100, 1) ELSE 0 END,
            'peak_hour_dhaka', v_top_hour,
            'peak_weekday_iso', v_top_weekday,
            'most_active_date', v_most_active_date,
            'most_active_date_ms', v_most_active_day_ms,
            'most_active_month', v_most_active_month,
            'most_active_month_ms', v_most_active_month_ms
        ),
        'timeline', v_monthly_timeline,
        'hourly_breakdown', v_hourly_breakdown,
        'daily_heatmap', v_daily_heatmap,
        'personality', v_personality
    );

    INSERT INTO public.personal_wrapped_snapshots (
        user_id, period_type, period_key, period_year, period_month, period_quarter,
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
        p_user_id, p_period_type, v_win.period_key, v_win.period_year, v_win.period_month, v_win.period_quarter,
        v_win.window_start, v_win.window_end, v_win.published_at, v_win.expires_at,
        v_status, true,
        v_total_ms, v_total_ms, v_total_plays,
        v_unique_songs, v_unique_artists, v_unique_albums, v_genre_count,
        v_active_days, v_longest_streak, v_current_streak,
        v_top_song_id, v_top_artist_id, v_top_album_id, v_top_genre,
        v_first_song_id, v_last_song_id, v_most_replayed_song_id,
        COALESCE(v_personality->>'code', 'fresh_explorer'),
        COALESCE(v_personality->>'title', 'The Fresh Listener'),
        COALESCE(v_personality->>'title', 'The Fresh Listener'),
        v_payload, NOW(), 5, NOW()
    )
    ON CONFLICT (user_id, period_type, period_key) DO UPDATE SET
        status = EXCLUDED.status,
        period_quarter = EXCLUDED.period_quarter,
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
        calculation_version = 5,
        generated_at = NOW()
    RETURNING * INTO v_result;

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

-- 6. Update Global Wrapped Generator for Quarterly (Q1..Q3) & Full-Year Yearly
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
    v_peak_hour INTEGER;
    v_peak_weekday INTEGER;
    v_most_active_date TEXT;
    v_payload JSONB;
    v_result public.global_wrapped_snapshots%ROWTYPE;
BEGIN
    SELECT * INTO v_settings FROM public.wrapped_settings WHERE id = 1;

    IF p_period_type NOT IN ('quarterly', 'yearly') THEN
        RAISE EXCEPTION 'Unsupported period_type: %', p_period_type;
    END IF;

    IF p_period_type = 'quarterly' THEN
        IF p_period_month IS NULL OR p_period_month NOT IN (1, 2, 3) THEN
            RAISE EXCEPTION 'Quarterly Wrapped is only available for Q1, Q2, and Q3 (got %)', p_period_month;
        END IF;
        SELECT * INTO v_win FROM public.wrapped_quarterly_window(p_period_year, p_period_month);
        IF p_period_month = 1 THEN
            SELECT * INTO v_prev_win FROM public.wrapped_quarterly_window(p_period_year - 1, 3);
        ELSE
            SELECT * INTO v_prev_win FROM public.wrapped_quarterly_window(p_period_year, p_period_month - 1);
        END IF;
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
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title)) AS title,
                MAX(COALESCE(NULLIF(trim(e.artist_id), ''), NULLIF(to_jsonb(s)->>'artist_id', ''))) AS artist_id,
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name)) AS artist_name,
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name)) AS album_name,
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre)) AS genre,
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)) AS artwork_url,
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), '')) AS audio_url,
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
                MAX(COALESCE(NULLIF(to_jsonb(a)->>'image_url', ''), e.artwork_url)) AS image_url,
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
                MAX(COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url)) AS artwork_url,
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
        'period_quarter', v_win.period_quarter,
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
        period_type, period_key, period_year, period_month, period_quarter,
        window_start, window_end, published_at, expires_at,
        status, is_immutable, is_sufficient_data,
        eligible_listeners_count, total_listen_ms, total_qualified_plays,
        excluded_admin_events, payload, generated_at
    )
    VALUES (
        p_period_type, v_win.period_key, v_win.period_year, v_win.period_month, v_win.period_quarter,
        v_win.window_start, v_win.window_end, v_win.published_at, v_win.expires_at,
        v_status, true, v_is_sufficient,
        v_eligible_listeners, v_total_ms, v_total_plays,
        COALESCE(v_settings.exclude_admin_from_global, true), v_payload, NOW()
    )
    ON CONFLICT (period_type, period_key) DO UPDATE SET
        status = EXCLUDED.status,
        period_quarter = EXCLUDED.period_quarter,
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

-- 7. Update Audio Twin & Due Job Runner for Quarterly (Q1..Q3) & Yearly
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

    IF p_period_type = 'quarterly' THEN
        IF p_period_month IS NULL OR p_period_month NOT IN (1, 2, 3) THEN
            RETURN jsonb_build_object('has_match', false);
        END IF;
        SELECT * INTO v_win FROM public.wrapped_quarterly_window(p_period_year, p_period_month);
    ELSIF p_period_type = 'yearly' THEN
        SELECT * INTO v_win FROM public.wrapped_yearly_window(p_period_year);
    ELSE
        RETURN jsonb_build_object('has_match', false);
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

    WITH my_a AS (
        SELECT DISTINCT lower(trim(artist_name)) AS a_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
    ),
    shared_a AS (
        SELECT MAX(e.artist_name) AS artist_name, SUM(e.listened_ms) AS ms
        FROM public.listening_events e
        JOIN my_a ON my_a.a_key = lower(trim(e.artist_name))
        WHERE e.user_id = v_matched_uid AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
        GROUP BY lower(trim(e.artist_name))
        ORDER BY ms DESC
        LIMIT 5
    )
    SELECT COALESCE(jsonb_agg(artist_name), '[]'::jsonb)
    INTO v_shared_artists
    FROM shared_a;

    WITH my_g AS (
        SELECT DISTINCT lower(trim(genre)) AS g_key
        FROM public.listening_events
        WHERE user_id = p_user_id AND played_at >= v_win.window_start AND played_at < v_win.window_end AND is_qualified_play = true
          AND lower(trim(genre)) NOT IN ('', 'unknown', 'other')
    ),
    shared_g AS (
        SELECT MAX(e.genre) AS genre_name, SUM(e.listened_ms) AS ms
        FROM public.listening_events e
        JOIN my_g ON my_g.g_key = lower(trim(e.genre))
        WHERE e.user_id = v_matched_uid AND e.played_at >= v_win.window_start AND e.played_at < v_win.window_end
        GROUP BY lower(trim(e.genre))
        ORDER BY ms DESC
        LIMIT 4
    )
    SELECT COALESCE(jsonb_agg(genre_name), '[]'::jsonb)
    INTO v_shared_genres
    FROM shared_g;

    SELECT jsonb_build_object(
        'song_id', s.id::text,
        'title', COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title),
        'artist_name', COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name),
        'album_name', COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name),
        'genre', COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre),
        'artwork_url', COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url),
        'audio_url', COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), ''),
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
    GROUP BY s.id, COALESCE(NULLIF(to_jsonb(s)->>'title', ''), e.song_title),
             COALESCE(NULLIF(to_jsonb(s)->>'artist', ''), e.artist_name),
             COALESCE(NULLIF(to_jsonb(s)->>'album', ''), e.album_name),
             COALESCE(NULLIF(to_jsonb(s)->>'genre', ''), e.genre),
             COALESCE(NULLIF(to_jsonb(s)->>'cover_url', ''), e.artwork_url),
             COALESCE(NULLIF(to_jsonb(s)->>'audio_url', ''), '')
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
    v_q INTEGER;
    v_q_win RECORD;
    v_y_win RECORD;
    v_uid RECORD;
    v_user_count INTEGER := 0;
    v_archived_count INTEGER := 0;
    v_quarterly_generated TEXT := NULL;
    v_yearly_generated BOOLEAN := false;
BEGIN
    -- Archive any published snapshot whose Asia/Dhaka expiration timestamp has passed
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

    -- Publish Quarterly Wrapped ONLY during Q1 (Apr 1-7), Q2 (Jul 1-7), Q3 (Oct 1-7)
    FOREACH v_q IN ARRAY ARRAY[1, 2, 3]
    LOOP
        SELECT * INTO v_q_win FROM public.wrapped_quarterly_window(v_year, v_q);
        IF p_now >= v_q_win.published_at AND p_now < v_q_win.expires_at THEN
            PERFORM public.generate_global_wrapped('quarterly', v_q_win.period_year, v_q, false);
            FOR v_uid IN
                SELECT DISTINCT user_id FROM public.listening_events
                WHERE played_at >= v_q_win.window_start AND played_at < v_q_win.window_end
            LOOP
                PERFORM public.generate_personal_wrapped(v_uid.user_id, 'quarterly', v_q_win.period_year, v_q, false);
                v_user_count := v_user_count + 1;
            END LOOP;
            v_quarterly_generated := v_q_win.period_key;
            INSERT INTO public.wrapped_job_runs (job_name, period_type, period_key, triggered_by, status, processed_users, completed_at)
            VALUES ('quarterly_due_publish', 'quarterly', v_q_win.period_key, p_triggered_by, 'succeeded', v_user_count, NOW());
        END IF;
    END LOOP;

    -- Publish Yearly Wrapped ONLY during Jan 1-10 for previous calendar year (v_year - 1)
    SELECT * INTO v_y_win FROM public.wrapped_yearly_window(v_year - 1);
    IF p_now >= v_y_win.published_at AND p_now < v_y_win.expires_at THEN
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
        'quarterly_due_run', v_quarterly_generated,
        'yearly_checked', v_y_win.period_key,
        'yearly_due_run', v_yearly_generated,
        'processed_user_snapshots', v_user_count
    );
END;
$$;

-- 8. Continuous 365-Day Batch Ingestion (Never Fails Outside Wrapped Windows)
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
    v_event_id TEXT;
    v_session_id TEXT;
    v_song_id TEXT;
    v_catalog_uuid UUID;
    v_played_at TIMESTAMPTZ;
    v_ended_at TIMESTAMPTZ;
    v_listened_ms BIGINT;
    v_duration_ms BIGINT;
    v_pos_ms BIGINT;
    v_delta_ms BIGINT;
    v_last_pos_ms BIGINT;
    v_pause_cnt INTEGER;
    v_seek_cnt INTEGER;
    v_buffer_cnt INTEGER;
    v_interruption_cnt INTEGER;
    v_error_cnt INTEGER;
    v_error_reason TEXT;
    v_is_online BOOLEAN;
    v_playback_source TEXT;
    v_is_bg BOOLEAN;
    v_release_year INTEGER;
    v_event_type TEXT;
    v_meta JSONB;
    v_log JSONB;
    v_log_id TEXT;
    v_log_type TEXT;
    v_log_pos_ms BIGINT;
    v_log_delta_ms BIGINT;
    v_log_occurred_at TIMESTAMPTZ;
    v_inserted INTEGER := 0;
    v_skipped INTEGER := 0;
    v_refreshed_snapshots INTEGER := 0;
    v_song_stats_cnt INTEGER := 0;
    v_artist_stats_cnt INTEGER := 0;
    v_album_stats_cnt INTEGER := 0;
    v_genre_stats_cnt INTEGER := 0;
    v_daily_stats_cnt INTEGER := 0;
    v_hourly_stats_cnt INTEGER := 0;
    v_is_qual BOOLEAN;
    v_needs_backfill_refresh BOOLEAN := false;
    v_now_dhaka TIMESTAMP := NOW() AT TIME ZONE 'Asia/Dhaka';
    v_cur_year INTEGER := EXTRACT(YEAR FROM v_now_dhaka)::integer;
    v_q INTEGER;
    v_q_win RECORD;
    v_y_win RECORD;
BEGIN
    IF COALESCE(trim(p_user_id), '') = '' THEN
        RAISE EXCEPTION 'user_id is required';
    END IF;

    INSERT INTO public.wrapped_user_profiles (user_id, display_name, is_admin)
    VALUES (
        p_user_id,
        COALESCE(NULLIF(trim(p_display_name), ''), 'Glass Listener'),
        COALESCE(p_is_admin, false)
    )
    ON CONFLICT (user_id) DO UPDATE SET
        display_name = COALESCE(NULLIF(trim(EXCLUDED.display_name), ''), public.wrapped_user_profiles.display_name),
        is_admin = (public.wrapped_user_profiles.is_admin OR EXCLUDED.is_admin),
        updated_at = NOW();

    IF p_events IS NULL OR jsonb_typeof(p_events) <> 'array' THEN
        RETURN jsonb_build_object('inserted', 0, 'skipped', 0, 'refreshed_snapshots', 0);
    END IF;

    FOR v_item IN SELECT value FROM jsonb_array_elements(p_events)
    LOOP
        v_event_id := NULLIF(trim(COALESCE(v_item->>'event_id', '')), '');
        v_session_id := COALESCE(NULLIF(trim(COALESCE(v_item->>'session_id', '')), ''), v_event_id || '_sess');
        v_song_id := NULLIF(trim(COALESCE(v_item->>'song_id', '')), '');
        v_listened_ms := GREATEST(0, COALESCE((v_item->>'listened_ms')::bigint, 0));
        v_duration_ms := GREATEST(0, COALESCE((v_item->>'track_duration_ms')::bigint, 0));
        v_pos_ms := GREATEST(0, COALESCE((v_item->>'playback_position_ms')::bigint, (v_item->>'last_position_ms')::bigint, v_listened_ms));
        v_delta_ms := GREATEST(0, COALESCE((v_item->>'listened_delta_ms')::bigint, v_listened_ms));
        v_last_pos_ms := GREATEST(0, COALESCE((v_item->>'last_position_ms')::bigint, v_pos_ms));
        v_pause_cnt := GREATEST(0, COALESCE((v_item->>'pause_count')::integer, 0));
        v_seek_cnt := GREATEST(0, COALESCE((v_item->>'seek_count')::integer, 0));
        v_buffer_cnt := GREATEST(0, COALESCE((v_item->>'buffer_count')::integer, 0));
        v_interruption_cnt := GREATEST(0, COALESCE((v_item->>'interruption_count')::integer, 0));
        v_error_cnt := GREATEST(0, COALESCE((v_item->>'error_count')::integer, 0));
        v_error_reason := NULLIF(trim(COALESCE(v_item->>'error_reason', '')), '');
        v_is_online := COALESCE((v_item->>'is_online_track')::boolean, false);
        v_playback_source := lower(trim(COALESCE(v_item->>'playback_source', CASE WHEN v_is_online THEN 'online' ELSE 'local' END)));
        v_is_bg := COALESCE((v_item->>'is_background')::boolean, false);
        v_release_year := GREATEST(0, COALESCE((v_item->>'track_release_year')::integer, 0));
        v_event_type := COALESCE(NULLIF(lower(trim(v_item->>'event_type')), ''), 'session_summary');
        v_meta := COALESCE(v_item->'metadata', '{}'::jsonb);

        IF v_event_id IS NULL OR v_song_id IS NULL OR v_listened_ms <= 0 THEN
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
            playback_context, playback_source, is_background,
            context_playlist_id, context_playlist_name,
            pause_count, seek_count, buffer_count, interruption_count,
            error_count, error_reason, migrated_from_guest_id, sync_status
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
            v_playback_source,
            v_is_bg,
            NULLIF(v_item->>'context_playlist_id', ''),
            NULLIF(v_item->>'context_playlist_name', ''),
            v_pause_cnt,
            v_seek_cnt,
            v_buffer_cnt,
            v_interruption_cnt,
            v_error_cnt,
            v_error_reason,
            NULLIF(trim(COALESCE(v_item->>'migrated_from_guest_id', '')), ''),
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
            is_background = (public.listening_sessions.is_background OR EXCLUDED.is_background),
            pause_count = GREATEST(public.listening_sessions.pause_count, EXCLUDED.pause_count),
            seek_count = GREATEST(public.listening_sessions.seek_count, EXCLUDED.seek_count),
            buffer_count = GREATEST(public.listening_sessions.buffer_count, EXCLUDED.buffer_count),
            interruption_count = GREATEST(public.listening_sessions.interruption_count, EXCLUDED.interruption_count),
            error_count = GREATEST(public.listening_sessions.error_count, EXCLUDED.error_count),
            error_reason = COALESCE(EXCLUDED.error_reason, public.listening_sessions.error_reason),
            migrated_from_guest_id = COALESCE(public.listening_sessions.migrated_from_guest_id, EXCLUDED.migrated_from_guest_id),
            sync_status = 'synced';

        INSERT INTO public.listening_events (
            event_id, session_id, user_id, device_id, event_type, song_id, catalog_song_id,
            song_title, artist_id, artist_name, album_id, album_name, genre, artwork_url,
            is_online_track, playback_source, is_background, track_release_year, track_duration_ms, listened_ms,
            playback_position_ms, listened_delta_ms, last_position_ms,
            pause_count, seek_count, buffer_count, interruption_count, error_count, error_reason,
            migrated_from_guest_id, is_qualified_play, completed, playback_context, context_playlist_id, context_playlist_name,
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
            v_is_online,
            v_playback_source,
            v_is_bg,
            v_release_year,
            v_duration_ms,
            v_listened_ms,
            v_pos_ms,
            v_delta_ms,
            v_last_pos_ms,
            v_pause_cnt,
            v_seek_cnt,
            v_buffer_cnt,
            v_interruption_cnt,
            v_error_cnt,
            v_error_reason,
            NULLIF(trim(COALESCE(v_item->>'migrated_from_guest_id', '')), ''),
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

            UPDATE public.listening_sessions s
            SET qualified_play = (
                s.qualified_play OR COALESCE((
                    SELECT e.is_qualified_play FROM public.listening_events e WHERE e.event_id = v_event_id LIMIT 1
                ), false)
            )
            WHERE s.session_id = v_session_id;

            IF jsonb_typeof(v_meta->'lifecycle') = 'array' THEN
                FOR v_log IN SELECT value FROM jsonb_array_elements(v_meta->'lifecycle')
                LOOP
                    v_log_type := lower(trim(COALESCE(v_log->>'event_type', '')));
                    v_log_type := CASE v_log_type
                        WHEN 'song_started' THEN 'start'
                        WHEN 'song_paused' THEN 'pause'
                        WHEN 'song_resumed' THEN 'resume'
                        WHEN 'song_seeked' THEN 'seek'
                        WHEN 'song_skipped' THEN 'skip'
                        WHEN 'song_completed' THEN 'complete'
                        WHEN 'song_stopped' THEN 'stop'
                        WHEN 'song_replayed' THEN 'replay'
                        WHEN 'offline_song_played' THEN 'offline_play'
                        WHEN 'online_song_played' THEN 'online_play'
                        WHEN 'listening_session_started' THEN 'session_start'
                        WHEN 'listening_session_ended' THEN 'session_end'
                        ELSE v_log_type
                    END;
                    IF v_log_type IN (
                        'start', 'pause', 'resume', 'seek', 'skip', 'complete',
                        'replay', 'queue_next', 'queue_previous',
                        'offline_play', 'online_play', 'session_start', 'session_end',
                        'buffer_start', 'buffer_end', 'checkpoint', 'stop',
                        'interrupted', 'resume_after_interruption', 'error', 'track_change'
                    ) THEN
                        v_log_id := COALESCE(NULLIF(v_log->>'log_id', ''), v_event_id || '_' || v_log_type || '_' || COALESCE(v_log->>'seq', '0'));
                        v_log_pos_ms := GREATEST(0, COALESCE((v_log->>'playback_position_ms')::bigint, (v_log->>'position_ms')::bigint, 0));
                        v_log_delta_ms := GREATEST(0, COALESCE((v_log->>'listened_delta_ms')::bigint, (v_log->>'delta_ms')::bigint, 0));
                        v_log_occurred_at := COALESCE(
                            NULLIF(v_log->>'occurred_at', '')::timestamptz,
                            CASE WHEN NULLIF(v_log->>'occurred_at_ms', '') IS NOT NULL
                                THEN to_timestamp((v_log->>'occurred_at_ms')::double precision / 1000.0)
                                ELSE NULL END,
                            v_played_at
                        );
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
                            v_log_pos_ms,
                            v_log_delta_ms,
                            COALESCE(v_log, '{}'::jsonb),
                            v_log_occurred_at
                        )
                        ON CONFLICT (log_id) DO NOTHING;
                    END IF;
                END LOOP;
            END IF;
        ELSE
            v_skipped := v_skipped + 1;
        END IF;
    END LOOP;

    SELECT EXISTS (SELECT 1 FROM public.listening_events WHERE user_id = p_user_id)
       AND NOT EXISTS (SELECT 1 FROM public.user_song_statistics WHERE user_id = p_user_id)
    INTO v_needs_backfill_refresh;

    IF v_inserted > 0 OR v_needs_backfill_refresh THEN
        -- Always keep all 6 continuous analytics summary tables updated 365 days/year
        PERFORM public.refresh_user_listening_statistics(p_user_id);

        -- Refresh only a currently active Quarterly (Q1..Q3) or Yearly Wrapped snapshot if due right now
        FOREACH v_q IN ARRAY ARRAY[1, 2, 3]
        LOOP
            SELECT * INTO v_q_win FROM public.wrapped_quarterly_window(v_cur_year, v_q);
            IF NOW() >= v_q_win.published_at AND NOW() < v_q_win.expires_at THEN
                PERFORM public.generate_personal_wrapped(p_user_id, 'quarterly', v_q_win.period_year, v_q, true);
                v_refreshed_snapshots := v_refreshed_snapshots + 1;
            END IF;
        END LOOP;

        SELECT * INTO v_y_win FROM public.wrapped_yearly_window(v_cur_year - 1);
        IF NOW() >= v_y_win.published_at AND NOW() < v_y_win.expires_at THEN
            PERFORM public.generate_personal_wrapped(p_user_id, 'yearly', v_y_win.period_year, NULL, true);
            v_refreshed_snapshots := v_refreshed_snapshots + 1;
        END IF;
    END IF;

    SELECT COUNT(*)::integer INTO v_song_stats_cnt FROM public.user_song_statistics WHERE user_id = p_user_id;
    SELECT COUNT(*)::integer INTO v_artist_stats_cnt FROM public.user_artist_statistics WHERE user_id = p_user_id;
    SELECT COUNT(*)::integer INTO v_album_stats_cnt FROM public.user_album_statistics WHERE user_id = p_user_id;
    SELECT COUNT(*)::integer INTO v_genre_stats_cnt FROM public.user_genre_statistics WHERE user_id = p_user_id;
    SELECT COUNT(*)::integer INTO v_daily_stats_cnt FROM public.user_daily_statistics WHERE user_id = p_user_id;
    SELECT COUNT(*)::integer INTO v_hourly_stats_cnt FROM public.user_hourly_statistics WHERE user_id = p_user_id;

    RETURN jsonb_build_object(
        'inserted', v_inserted,
        'skipped', v_skipped,
        'refreshed_snapshots', v_refreshed_snapshots,
        'user_song_stats_count', v_song_stats_cnt,
        'user_artist_stats_count', v_artist_stats_cnt,
        'user_album_stats_count', v_album_stats_cnt,
        'user_genre_stats_count', v_genre_stats_cnt,
        'user_daily_stats_count', v_daily_stats_cnt,
        'user_hourly_stats_count', v_hourly_stats_cnt
    );
END;
$$;

REVOKE ALL ON FUNCTION public.wrapped_quarterly_window(INTEGER, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.wrapped_quarterly_window(INTEGER, INTEGER) TO service_role;

REVOKE ALL ON FUNCTION public.wrapped_yearly_window(INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.wrapped_yearly_window(INTEGER) TO service_role;

GRANT EXECUTE ON FUNCTION public.wrapped_is_window_active(TEXT, INTEGER, INTEGER, TIMESTAMPTZ) TO anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.wrapped_get_publication_status(TIMESTAMPTZ) TO anon, authenticated, service_role;

REVOKE ALL ON FUNCTION public.generate_personal_wrapped(TEXT, TEXT, INTEGER, INTEGER, BOOLEAN) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.generate_personal_wrapped(TEXT, TEXT, INTEGER, INTEGER, BOOLEAN) TO service_role;

REVOKE ALL ON FUNCTION public.generate_global_wrapped(TEXT, INTEGER, INTEGER, BOOLEAN) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.generate_global_wrapped(TEXT, INTEGER, INTEGER, BOOLEAN) TO service_role;

REVOKE ALL ON FUNCTION public.get_anonymous_audio_twin(TEXT, TEXT, INTEGER, INTEGER) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_anonymous_audio_twin(TEXT, TEXT, INTEGER, INTEGER) TO service_role;

REVOKE ALL ON FUNCTION public.run_due_wrapped_jobs(TEXT, TIMESTAMPTZ) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.run_due_wrapped_jobs(TEXT, TIMESTAMPTZ) TO service_role;

REVOKE ALL ON FUNCTION public.record_listening_events_batch(TEXT, TEXT, BOOLEAN, JSONB) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.record_listening_events_batch(TEXT, TEXT, BOOLEAN, JSONB) TO service_role;

INSERT INTO public.wrapped_job_runs (job_name, period_type, period_key, triggered_by, status, processed_users, details, completed_at)
VALUES (
    'strict_wrapped_availability_quarterly_migration',
    'maintenance',
    to_char(NOW() AT TIME ZONE 'Asia/Dhaka', 'YYYY-MM-DD'),
    'sql_migration_20261211000001',
    'succeeded',
    0,
    jsonb_build_object('schema_version', 5, 'schedule', 'yearly_jan_1_to_10_and_quarterly_q1_q2_q3_first_7_days'),
    NOW()
);

NOTIFY pgrst, 'reload schema';
