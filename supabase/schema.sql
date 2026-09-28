-- ============================================================================
-- GLASS MUSIC - PRODUCTION SUPABASE DATABASE SCHEMA & MIGRATION
-- Compatible with PostgreSQL 14+ and Supabase PostgREST
-- Enforces strict UUID data integrity for Artists, Songs, and Storage
-- ============================================================================

-- Enable UUID extension if not already enabled
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 1. ARTISTS TABLE
-- ============================================================================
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

-- Ensure missing columns exist if table was previously created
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

-- ============================================================================
-- 2. SONGS TABLE (Core metadata & storage pointers)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.songs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title TEXT NOT NULL,
    artist TEXT,
    album TEXT,
    genre TEXT DEFAULT 'Acoustic',
    audio_url TEXT,
    cover_url TEXT,
    lyrics_url TEXT,
    lyrics_lrc_url TEXT,
    duration INTEGER DEFAULT 0,
    duration_ms INTEGER DEFAULT 0,
    description TEXT,
    is_published BOOLEAN NOT NULL DEFAULT true,
    is_featured BOOLEAN NOT NULL DEFAULT false,
    artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Ensure songs.artist_id column and foreign key exist
DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'artist_id') THEN
        ALTER TABLE public.songs ADD COLUMN artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'lyrics_lrc_url') THEN
        ALTER TABLE public.songs ADD COLUMN lyrics_lrc_url TEXT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'songs' AND column_name = 'duration_ms') THEN
        ALTER TABLE public.songs ADD COLUMN duration_ms INTEGER DEFAULT 0;
    END IF;
END $$;

-- ============================================================================
-- 3. STORAGE BUCKETS
-- (artist-images, music, covers, lyrics)
-- ============================================================================
INSERT INTO storage.buckets (id, name, public)
VALUES 
    ('artist-images', 'artist-images', true),
    ('music', 'music', true),
    ('covers', 'covers', true),
    ('lyrics', 'lyrics', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- ============================================================================
-- 4. PERFORMANCE INDEXES
-- ============================================================================
CREATE INDEX IF NOT EXISTS idx_artists_name ON public.artists(name);
CREATE INDEX IF NOT EXISTS idx_artists_is_featured ON public.artists(is_featured);
CREATE INDEX IF NOT EXISTS idx_artists_display_order ON public.artists(display_order);
CREATE INDEX IF NOT EXISTS idx_songs_title ON public.songs(title);
CREATE INDEX IF NOT EXISTS idx_songs_artist_id ON public.songs(artist_id);
CREATE INDEX IF NOT EXISTS idx_songs_is_published ON public.songs(is_published);
CREATE INDEX IF NOT EXISTS idx_songs_is_featured ON public.songs(is_featured);

-- ============================================================================
-- 5. ROW LEVEL SECURITY (RLS) POLICIES
-- NOTE: Never execute 'ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY'
-- as storage.objects is managed by Supabase internal migrations.
-- ============================================================================

-- Enable RLS on public application tables
ALTER TABLE public.artists ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.songs ENABLE ROW LEVEL SECURITY;

-- ARTISTS: Public read for all users; admin authenticated write
DROP POLICY IF EXISTS "Allow public read on artists" ON public.artists;
CREATE POLICY "Allow public read on artists"
ON public.artists FOR SELECT
USING (true);

DROP POLICY IF EXISTS "Allow authenticated insert on artists" ON public.artists;
CREATE POLICY "Allow authenticated insert on artists"
ON public.artists FOR INSERT
TO authenticated
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow authenticated update on artists" ON public.artists;
CREATE POLICY "Allow authenticated update on artists"
ON public.artists FOR UPDATE
TO authenticated
USING (true)
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow authenticated delete on artists" ON public.artists;
CREATE POLICY "Allow authenticated delete on artists"
ON public.artists FOR DELETE
TO authenticated
USING (true);

-- SONGS: Public read for published songs; admin authenticated full access
DROP POLICY IF EXISTS "Allow public read on published songs" ON public.songs;
CREATE POLICY "Allow public read on published songs"
ON public.songs FOR SELECT
USING (is_published = true OR auth.role() = 'authenticated');

DROP POLICY IF EXISTS "Allow authenticated insert on songs" ON public.songs;
CREATE POLICY "Allow authenticated insert on songs"
ON public.songs FOR INSERT
TO authenticated
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow authenticated update on songs" ON public.songs;
CREATE POLICY "Allow authenticated update on songs"
ON public.songs FOR UPDATE
TO authenticated
USING (true)
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow authenticated delete on songs" ON public.songs;
CREATE POLICY "Allow authenticated delete on songs"
ON public.songs FOR DELETE
TO authenticated
USING (true);

-- STORAGE POLICIES:
-- Public can read images from artist-images bucket
DROP POLICY IF EXISTS "Public read artist images" ON storage.objects;
CREATE POLICY "Public read artist images"
ON storage.objects FOR SELECT
USING (bucket_id = 'artist-images');

-- Authenticated users can upload to artist-images bucket
DROP POLICY IF EXISTS "Authenticated upload artist images" ON storage.objects;
CREATE POLICY "Authenticated upload artist images"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (bucket_id = 'artist-images');

-- Authenticated users can update artist images
DROP POLICY IF EXISTS "Authenticated update artist images" ON storage.objects;
CREATE POLICY "Authenticated update artist images"
ON storage.objects FOR UPDATE
TO authenticated
USING (bucket_id = 'artist-images');

-- Authenticated users can delete artist images
DROP POLICY IF EXISTS "Authenticated delete artist images" ON storage.objects;
CREATE POLICY "Authenticated delete artist images"
ON storage.objects FOR DELETE
TO authenticated
USING (bucket_id = 'artist-images');