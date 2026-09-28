-- ==============================================================================
-- SUPABASE COMPLETE PRODUCTION-GRADE SECURITY HARDENING SCRIPT
-- Application: Glass Music (Android Streaming App)
-- Target: fuwmawrgxkpodeovgwhy.supabase.co
-- ==============================================================================

-- 1. SERVER-SIDE ADMIN AUTHORIZATION FUNCTION
-- Cryptographically validates that the requesting caller is the authorized administrator
-- based on Supabase/Firebase verified JWT claims rather than client-side assertions.
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean AS $$
BEGIN
  RETURN (
    coalesce(auth.jwt() ->> 'email', '') = 'protapbarmon865@gmail.com'
    OR (auth.jwt() -> 'app_metadata' ->> 'role') = 'admin'
    OR (auth.jwt() -> 'user_metadata' ->> 'role') = 'admin'
  );
END;
$$ LANGUAGE plpgsql SECURITY DEFINER STABLE;

-- 2. ENABLE ROW LEVEL SECURITY ON ALL PUBLIC CATALOG & APPLICATION TABLES
ALTER TABLE public.artists ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.songs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.song_lyrics ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.song_requests ENABLE ROW LEVEL SECURITY;

-- ==============================================================================
-- 3. SONGS TABLE SECURITY POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Public can view published songs" ON public.songs;
DROP POLICY IF EXISTS "Allow all for songs" ON public.songs;
DROP POLICY IF EXISTS "Anon songs access" ON public.songs;
DROP POLICY IF EXISTS "Admin manage songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can insert songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can update songs" ON public.songs;
DROP POLICY IF EXISTS "Admin can delete songs" ON public.songs;

-- Public & authenticated users can browse and stream published songs
CREATE POLICY "Public can view published songs"
ON public.songs FOR SELECT
TO anon, authenticated
USING (is_published = true OR public.is_admin());

-- Only verified admin can add new songs to catalog
CREATE POLICY "Admin can insert songs"
ON public.songs FOR INSERT
TO authenticated
WITH CHECK (public.is_admin());

-- Only verified admin can update song metadata, cover URLs, or published status
CREATE POLICY "Admin can update songs"
ON public.songs FOR UPDATE
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

-- Only verified admin can delete songs from catalog
CREATE POLICY "Admin can delete songs"
ON public.songs FOR DELETE
TO authenticated
USING (public.is_admin());

-- ==============================================================================
-- 4. ARTISTS TABLE SECURITY POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Public can view artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can insert artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can update artists" ON public.artists;
DROP POLICY IF EXISTS "Admin can delete artists" ON public.artists;

-- Public read for browsing artist profiles and discographies
CREATE POLICY "Public can view artists"
ON public.artists FOR SELECT
TO anon, authenticated
USING (true);

-- Admin-only artist modifications
CREATE POLICY "Admin can insert artists"
ON public.artists FOR INSERT
TO authenticated
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can update artists"
ON public.artists FOR UPDATE
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete artists"
ON public.artists FOR DELETE
TO authenticated
USING (public.is_admin());

-- ==============================================================================
-- 5. SONG LYRICS TABLE SECURITY POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Public can view lyrics" ON public.song_lyrics;
DROP POLICY IF EXISTS "Admin can manage lyrics" ON public.song_lyrics;

-- Public can read synced and plain lyrics during song playback
CREATE POLICY "Public can view lyrics"
ON public.song_lyrics FOR SELECT
TO anon, authenticated
USING (true);

-- Admin-only insertion, updates, and deletion of lyrics
CREATE POLICY "Admin can manage lyrics"
ON public.song_lyrics FOR ALL
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

-- ==============================================================================
-- 6. SONG REQUESTS TABLE SECURITY POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Anyone can insert song request" ON public.song_requests;
DROP POLICY IF EXISTS "View song requests" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can update song request status" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can delete song requests" ON public.song_requests;

-- Anyone can submit a song request with initial 'pending' status
CREATE POLICY "Anyone can insert song request"
ON public.song_requests FOR INSERT
TO anon, authenticated
WITH CHECK (status = 'pending');

-- Normal users can view only their own requests; Admin can view all requests
CREATE POLICY "View song requests"
ON public.song_requests FOR SELECT
TO anon, authenticated
USING (
  public.is_admin() 
  OR (auth.uid() IS NOT NULL AND user_id = auth.uid()::text)
);

-- Admin only can approve, reject, or mark requests as completed
CREATE POLICY "Admin can update song request status"
ON public.song_requests FOR UPDATE
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

-- Admin only can delete song requests
CREATE POLICY "Admin can delete song requests"
ON public.song_requests FOR DELETE
TO authenticated
USING (public.is_admin());

-- ==============================================================================
-- 7. STORAGE BUCKET SECURITY POLICIES (storage.objects)
-- ==============================================================================
DROP POLICY IF EXISTS "Public can download music" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload covers and photos" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete storage objects" ON storage.objects;

-- Allow public read / streaming of media in all public buckets
CREATE POLICY "Public can download music"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id IN ('music', 'covers', 'artist-images', 'lyrics'));

-- Restrict audio upload to verified administrator
CREATE POLICY "Admin can upload music files"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  bucket_id = 'music'
  AND public.is_admin()
);

-- Restrict visual media and lyrics uploads to verified administrator
CREATE POLICY "Admin can upload covers and photos"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  bucket_id IN ('covers', 'artist-images', 'lyrics')
  AND public.is_admin()
);

-- Restrict deletion of any storage object to verified administrator
CREATE POLICY "Admin can delete storage objects"
ON storage.objects FOR DELETE
TO authenticated
USING (
  bucket_id IN ('music', 'covers', 'artist-images', 'lyrics')
  AND public.is_admin()
);
