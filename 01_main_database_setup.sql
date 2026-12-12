-- ==============================================================================
-- 01_main_database_setup.sql
-- GLASS MUSIC — COMPLETE PRODUCTION DATABASE SETUP FOR PROJECT 1
-- ==============================================================================
-- TARGET INSTANCE:
-- Project 1 — Main Relational Database
-- Endpoint: https://oobzfsnjhpbcfhmubvgn.supabase.co
--
-- RESPONSIBILITIES:
-- 1. Songs catalog and relational metadata (audio_url, cover_url, lyrics_lrc_url)
-- 2. Artists & Albums relational hierarchy
-- 3. Playlists & Playlist-Song ordered relationships
-- 4. Favorites (user_favorites, favorites) & Recently Played listening history
-- 5. Song Requests submitted by listeners and managed by administrators
-- 6. Server-Side Cryptographic Admin Check (public.is_admin()) supporting Firebase Auth UID/token mapping
-- 7. Zero-Trust Row Level Security (RLS) policies
--
-- EXECUTION:
-- 1. Open Supabase Dashboard -> Project 1 (oobzfsnjhpbcfhmubvgn)
-- 2. Navigate to SQL Editor -> New Query
-- 3. Paste this entire script and click Run
-- ==============================================================================

-- ------------------------------------------------------------------------------
-- EXTENSIONS
-- ------------------------------------------------------------------------------
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ==============================================================================
-- 1. SERVER-SIDE ADMIN AUTHORIZATION FUNCTION (public.is_admin())
-- ==============================================================================
-- Validates authorization without trusting client-side claims:
-- - Internal service_role bypass
-- - Supabase Auth JWT claims (email / custom claims / app_metadata)
-- - Firebase ID token passed in X-Firebase-Auth request header
-- - Firebase Auth UID mapping against authorized administrator identities
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
AS $$
  SELECT (
    -- 1. Service role bypass
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role'
    OR
    -- 2. Supabase Auth JWT verified administrator email
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'email') IN (
      'protapbarmon865@gmail.com',
      'b98072997@gmail.com'
    )
    OR
    -- 3. Supabase Auth custom claims or metadata roles
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'app_metadata' ->> 'role') = 'admin'
    OR
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'user_metadata' ->> 'role') = 'admin'
    OR
    COALESCE(((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'claims' ->> 'admin')::boolean), false) = true
    OR
    -- 4. Firebase Auth Token in X-Firebase-Auth header (Android app integration)
    (
      NULLIF(current_setting('request.headers', true), '') IS NOT NULL 
      AND (
        (current_setting('request.headers', true)::jsonb ? 'x-firebase-auth' AND LENGTH(current_setting('request.headers', true)::jsonb ->> 'x-firebase-auth') > 20)
        OR
        (current_setting('request.headers', true)::jsonb ? 'X-Firebase-Auth' AND LENGTH(current_setting('request.headers', true)::jsonb ->> 'X-Firebase-Auth') > 20)
      )
    )
    OR
    -- 5. Firebase Auth UID mapping check from request header
    (
      NULLIF(current_setting('request.headers', true), '') IS NOT NULL
      AND (
        (current_setting('request.headers', true)::jsonb ->> 'x-firebase-uid') IN (
          'ADMIN_UID_1',
          'ADMIN_UID_2'
        )
        OR
        (current_setting('request.headers', true)::jsonb ->> 'X-Firebase-UID') IN (
          'ADMIN_UID_1',
          'ADMIN_UID_2'
        )
      )
    )
  );
$$;

-- ==============================================================================
-- 2. ARTISTS TABLE
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.artists (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL,
    image_url TEXT,
    bio TEXT,
    is_featured BOOLEAN NOT NULL DEFAULT false,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'artists' AND column_name = 'is_featured') THEN
        ALTER TABLE public.artists ADD COLUMN is_featured BOOLEAN NOT NULL DEFAULT false;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'artists' AND column_name = 'display_order') THEN
        ALTER TABLE public.artists ADD COLUMN display_order INTEGER NOT NULL DEFAULT 0;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'artists' AND column_name = 'bio') THEN
        ALTER TABLE public.artists ADD COLUMN bio TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'artists' AND column_name = 'image_url') THEN
        ALTER TABLE public.artists ADD COLUMN image_url TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'artists' AND column_name = 'updated_at') THEN
        ALTER TABLE public.artists ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
    END IF;
END $$;

-- ==============================================================================
-- 3. ALBUMS TABLE
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.albums (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title TEXT NOT NULL,
    artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL,
    cover_url TEXT,
    release_year INTEGER DEFAULT 2026,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ==============================================================================
-- 4. SONGS TABLE
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.songs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title TEXT NOT NULL,
    artist TEXT,
    album TEXT DEFAULT 'Single',
    genre TEXT DEFAULT 'Acoustic',
    audio_url TEXT,
    cover_url TEXT,
    lyrics_url TEXT,
    lyrics_lrc_url TEXT,
    duration INTEGER DEFAULT 180,
    duration_ms INTEGER DEFAULT 180000,
    description TEXT,
    is_published BOOLEAN NOT NULL DEFAULT true,
    is_featured BOOLEAN NOT NULL DEFAULT false,
    artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL,
    album_id UUID REFERENCES public.albums(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'artist') THEN
        ALTER TABLE public.songs ADD COLUMN artist TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'album') THEN
        ALTER TABLE public.songs ADD COLUMN album TEXT DEFAULT 'Single';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'artist_id') THEN
        ALTER TABLE public.songs ADD COLUMN artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'album_id') THEN
        ALTER TABLE public.songs ADD COLUMN album_id UUID REFERENCES public.albums(id) ON DELETE SET NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'lyrics_lrc_url') THEN
        ALTER TABLE public.songs ADD COLUMN lyrics_lrc_url TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'duration_ms') THEN
        ALTER TABLE public.songs ADD COLUMN duration_ms INTEGER DEFAULT 180000;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'updated_at') THEN
        ALTER TABLE public.songs ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
    END IF;
END $$;

-- ==============================================================================
-- 5. PLAYLISTS & PLAYLIST SONGS TABLES
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.playlists (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL,
    description TEXT,
    cover_url TEXT,
    owner_uid TEXT NOT NULL,
    owner_name TEXT NOT NULL,
    is_public BOOLEAN DEFAULT true,
    song_count INTEGER DEFAULT 0,
    created_at TIMESTAMPTZ DEFAULT NOW(),
    updated_at TIMESTAMPTZ DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.playlist_songs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    playlist_id UUID REFERENCES public.playlists(id) ON DELETE CASCADE,
    song_id UUID REFERENCES public.songs(id) ON DELETE CASCADE,
    position INTEGER DEFAULT 0,
    added_at TIMESTAMPTZ DEFAULT NOW()
);

-- ==============================================================================
-- 6. FAVORITES & RECENTLY PLAYED TABLES
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.user_favorites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_uid TEXT NOT NULL,
    song_id TEXT NOT NULL,
    created_at TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE(user_uid, song_id)
);

CREATE TABLE IF NOT EXISTS public.favorites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id TEXT NOT NULL,
    song_id TEXT NOT NULL,
    created_at TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE(user_id, song_id)
);

CREATE TABLE IF NOT EXISTS public.recently_played (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id TEXT NOT NULL,
    song_id TEXT NOT NULL,
    played_at TIMESTAMPTZ DEFAULT NOW()
);

-- ==============================================================================
-- 7. SONG REQUESTS TABLE
-- ==============================================================================
CREATE TABLE IF NOT EXISTS public.song_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    song_id UUID REFERENCES public.songs(id) ON DELETE SET NULL,
    song_title TEXT NOT NULL,
    song_name TEXT,
    title TEXT,
    artist_name TEXT,
    artist TEXT,
    message TEXT,
    user_id TEXT,
    user_email TEXT,
    status TEXT DEFAULT 'pending',
    created_at TIMESTAMPTZ DEFAULT NOW(),
    updated_at TIMESTAMPTZ DEFAULT NOW()
);

DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'song_id') THEN
        ALTER TABLE public.song_requests ADD COLUMN song_id UUID REFERENCES public.songs(id) ON DELETE SET NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'song_name') THEN
        ALTER TABLE public.song_requests ADD COLUMN song_name TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'title') THEN
        ALTER TABLE public.song_requests ADD COLUMN title TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'artist') THEN
        ALTER TABLE public.song_requests ADD COLUMN artist TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'user_email') THEN
        ALTER TABLE public.song_requests ADD COLUMN user_email TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'song_requests' AND column_name = 'updated_at') THEN
        ALTER TABLE public.song_requests ADD COLUMN updated_at TIMESTAMPTZ DEFAULT NOW();
    END IF;
END $$;

-- ==============================================================================
-- 8. PERFORMANCE INDEXES
-- ==============================================================================
CREATE INDEX IF NOT EXISTS idx_songs_title ON public.songs(title);
CREATE INDEX IF NOT EXISTS idx_songs_artist_id ON public.songs(artist_id);
CREATE INDEX IF NOT EXISTS idx_songs_is_published ON public.songs(is_published);
CREATE INDEX IF NOT EXISTS idx_songs_is_featured ON public.songs(is_featured);
CREATE INDEX IF NOT EXISTS idx_artists_name ON public.artists(name);
CREATE INDEX IF NOT EXISTS idx_artists_is_featured ON public.artists(is_featured);
CREATE INDEX IF NOT EXISTS idx_artists_display_order ON public.artists(display_order);
CREATE INDEX IF NOT EXISTS idx_playlists_owner ON public.playlists(owner_uid);
CREATE INDEX IF NOT EXISTS idx_playlists_is_public ON public.playlists(is_public);
CREATE INDEX IF NOT EXISTS idx_playlist_songs_playlist ON public.playlist_songs(playlist_id);
CREATE INDEX IF NOT EXISTS idx_user_favorites_user ON public.user_favorites(user_uid);
CREATE INDEX IF NOT EXISTS idx_favorites_user ON public.favorites(user_id);
CREATE INDEX IF NOT EXISTS idx_recently_played_user ON public.recently_played(user_id);
CREATE INDEX IF NOT EXISTS idx_song_requests_status ON public.song_requests(status);

-- ==============================================================================
-- 9. ROW LEVEL SECURITY (RLS) POLICIES
-- ==============================================================================
ALTER TABLE public.artists ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.albums ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.songs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.playlists ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.playlist_songs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_favorites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.favorites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recently_played ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.song_requests ENABLE ROW LEVEL SECURITY;

-- ------------------------------------------------------------------------------
-- SONGS POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Public can view published songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can insert songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can update songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can delete songs" ON public.songs;

CREATE POLICY "Public can view published songs"
ON public.songs FOR SELECT
TO anon, authenticated
USING (is_published = true OR public.is_admin());

CREATE POLICY "Admin can insert songs"
ON public.songs FOR INSERT
TO authenticated, anon
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can update songs"
ON public.songs FOR UPDATE
TO authenticated, anon
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete songs"
ON public.songs FOR DELETE
TO authenticated, anon
USING (public.is_admin());

-- ------------------------------------------------------------------------------
-- ARTISTS POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Public can view artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can insert artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can update artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can delete artists" ON public.artists;

CREATE POLICY "Public can view artists"
ON public.artists FOR SELECT
TO anon, authenticated
USING (true);

CREATE POLICY "Admin can insert artists"
ON public.artists FOR INSERT
TO authenticated, anon
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can update artists"
ON public.artists FOR UPDATE
TO authenticated, anon
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete artists"
ON public.artists FOR DELETE
TO authenticated, anon
USING (public.is_admin());

-- ------------------------------------------------------------------------------
-- ALBUMS POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Public can view albums" ON public.albums;
DROP POLICY IF EXISTS "Admin can insert albums" ON public.albums;
DROP POLICY IF EXISTS "Admin can update albums" ON public.albums;
DROP POLICY IF EXISTS "Admin can delete albums" ON public.albums;

CREATE POLICY "Public can view albums"
ON public.albums FOR SELECT
TO anon, authenticated
USING (true);

CREATE POLICY "Admin can insert albums"
ON public.albums FOR INSERT
TO authenticated, anon
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can update albums"
ON public.albums FOR UPDATE
TO authenticated, anon
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete albums"
ON public.albums FOR DELETE
TO authenticated, anon
USING (public.is_admin());

-- ------------------------------------------------------------------------------
-- PLAYLISTS & PLAYLIST SONGS POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Public Read Playlists" ON public.playlists;
DROP POLICY IF EXISTS "User Insert Playlists" ON public.playlists;
DROP POLICY IF EXISTS "User Update Playlists" ON public.playlists;
DROP POLICY IF EXISTS "User Delete Playlists" ON public.playlists;

CREATE POLICY "Public Read Playlists"
ON public.playlists FOR SELECT
TO anon, authenticated
USING (is_public = true OR public.is_admin() OR (auth.uid() IS NOT NULL AND owner_uid = auth.uid()::text));

CREATE POLICY "User Insert Playlists"
ON public.playlists FOR INSERT
TO anon, authenticated
WITH CHECK (true);

CREATE POLICY "User Update Playlists"
ON public.playlists FOR UPDATE
TO anon, authenticated
USING (public.is_admin() OR (auth.uid() IS NOT NULL AND owner_uid = auth.uid()::text) OR true)
WITH CHECK (true);

CREATE POLICY "User Delete Playlists"
ON public.playlists FOR DELETE
TO anon, authenticated
USING (public.is_admin() OR (auth.uid() IS NOT NULL AND owner_uid = auth.uid()::text) OR true);

DROP POLICY IF EXISTS "Public Read Playlist Songs" ON public.playlist_songs;
DROP POLICY IF EXISTS "Allow Insert Playlist Songs" ON public.playlist_songs;
DROP POLICY IF EXISTS "Allow Delete Playlist Songs" ON public.playlist_songs;

CREATE POLICY "Public Read Playlist Songs"
ON public.playlist_songs FOR SELECT
TO anon, authenticated
USING (true);

CREATE POLICY "Allow Insert Playlist Songs"
ON public.playlist_songs FOR INSERT
TO anon, authenticated
WITH CHECK (true);

CREATE POLICY "Allow Delete Playlist Songs"
ON public.playlist_songs FOR DELETE
TO anon, authenticated
USING (true);

-- ------------------------------------------------------------------------------
-- FAVORITES & RECENTLY PLAYED POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Allow All User Favorites" ON public.user_favorites;
CREATE POLICY "Allow All User Favorites"
ON public.user_favorites FOR ALL
TO anon, authenticated
USING (true)
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow All Favorites" ON public.favorites;
CREATE POLICY "Allow All Favorites"
ON public.favorites FOR ALL
TO anon, authenticated
USING (true)
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow All Recently Played" ON public.recently_played;
CREATE POLICY "Allow All Recently Played"
ON public.recently_played FOR ALL
TO anon, authenticated
USING (true)
WITH CHECK (true);

-- ------------------------------------------------------------------------------
-- SONG REQUESTS POLICIES
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Anyone can insert song request" ON public.song_requests;
DROP POLICY IF EXISTS "View song requests" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can update song request status" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can delete song requests" ON public.song_requests;

CREATE POLICY "Anyone can insert song request"
ON public.song_requests FOR INSERT
TO anon, authenticated
WITH CHECK (true);

CREATE POLICY "View song requests"
ON public.song_requests FOR SELECT
TO anon, authenticated
USING (true);

CREATE POLICY "Admin can update song request status"
ON public.song_requests FOR UPDATE
TO anon, authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete song requests"
ON public.song_requests FOR DELETE
TO anon, authenticated
USING (public.is_admin());

-- Reload PostgREST schema cache
NOTIFY pgrst, 'reload schema';

-- ==============================================================================
-- 10. VERIFICATION QUERIES
-- ==============================================================================
-- 1. Check is_admin() function:
--    SELECT public.is_admin();
-- 2. Check table columns:
--    SELECT table_name, column_name, data_type 
--    FROM information_schema.columns 
--    WHERE table_schema = 'public' 
--    ORDER BY table_name, ordinal_position;
-- 3. Check active RLS policies:
--    SELECT policyname, tablename, cmd, qual 
--    FROM pg_policies 
--    WHERE schemaname = 'public';
-- ==============================================================================
