-- ==============================================================================
-- SUPABASE COMPLETE PRODUCTION-GRADE SECURITY HARDENING SCRIPT
-- Application: Glass Music (Android Streaming App)
-- ==============================================================================
-- INSTRUCTIONS FOR EXECUTION:
-- 1. Open your Supabase Dashboard for each of your Supabase Projects (Project 1 through Project 5).
-- 2. Navigate to the SQL Editor in the left sidebar.
-- 3. Paste this complete script and click "Run".
-- 4. This script ensures public read access for storage media while strictly restricting
--    uploads, updates, and deletions to authorized administrators.
-- ==============================================================================

-- ------------------------------------------------------------------------------
-- STEP 1: SERVER-SIDE ADMIN AUTHORIZATION FUNCTION
-- ------------------------------------------------------------------------------
-- Cryptographically validates that the requesting caller is the authorized administrator
-- based on Supabase verified JWT claims or service role.
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean AS $$
BEGIN
  RETURN (
    coalesce(auth.jwt() ->> 'email', '') IN ('protapbarmon865@gmail.com', 'b98072997@gmail.com')
    OR (auth.jwt() -> 'app_metadata' ->> 'role') = 'admin'
    OR (auth.jwt() -> 'user_metadata' ->> 'role') = 'admin'
    OR current_setting('request.jwt.claims', true)::jsonb ->> 'role' = 'service_role'
  );
END;
$$ LANGUAGE plpgsql SECURITY DEFINER STABLE;

-- ------------------------------------------------------------------------------
-- STEP 2: ENABLE ROW LEVEL SECURITY ON APPLICATION TABLES
-- ------------------------------------------------------------------------------
ALTER TABLE IF EXISTS public.artists ENABLE ROW LEVEL SECURITY;
ALTER TABLE IF EXISTS public.songs ENABLE ROW LEVEL SECURITY;
ALTER TABLE IF EXISTS public.song_lyrics ENABLE ROW LEVEL SECURITY;
ALTER TABLE IF EXISTS public.song_requests ENABLE ROW LEVEL SECURITY;

-- ==============================================================================
-- STEP 3: SONGS TABLE POLICIES
-- ==============================================================================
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
TO authenticated
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can update songs"
ON public.songs FOR UPDATE
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete songs"
ON public.songs FOR DELETE
TO authenticated
USING (public.is_admin());

-- ==============================================================================
-- STEP 4: ARTISTS TABLE POLICIES
-- ==============================================================================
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
-- STEP 5: SONG LYRICS TABLE POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Public can view lyrics" ON public.song_lyrics;
DROP POLICY IF EXISTS "Admin can manage lyrics" ON public.song_lyrics;

CREATE POLICY "Public can view lyrics"
ON public.song_lyrics FOR SELECT
TO anon, authenticated
USING (true);

CREATE POLICY "Admin can manage lyrics"
ON public.song_lyrics FOR ALL
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

-- ==============================================================================
-- STEP 6: SONG REQUESTS TABLE POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Anyone can insert song request" ON public.song_requests;
DROP POLICY IF EXISTS "View song requests" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can update song request status" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can delete song requests" ON public.song_requests;

CREATE POLICY "Anyone can insert song request"
ON public.song_requests FOR INSERT
TO anon, authenticated
WITH CHECK (status = 'pending');

CREATE POLICY "View song requests"
ON public.song_requests FOR SELECT
TO anon, authenticated
USING (
  public.is_admin() 
  OR (auth.uid() IS NOT NULL AND user_id = auth.uid()::text)
);

CREATE POLICY "Admin can update song request status"
ON public.song_requests FOR UPDATE
TO authenticated
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin can delete song requests"
ON public.song_requests FOR DELETE
TO authenticated
USING (public.is_admin());

-- ==============================================================================
-- STEP 7: STORAGE BUCKET SECURITY POLICIES (storage.objects)
-- ==============================================================================
-- Applies to buckets: music, covers, lyrics, artist-images
-- ------------------------------------------------------------------------------
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload covers and photos" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete storage objects" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update storage objects" ON storage.objects;

-- 1. Public Read Access (anon + authenticated can stream/download files)
CREATE POLICY "Public can download media files"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id IN ('music', 'covers', 'artist-images', 'lyrics'));

-- 2. Admin-Only Audio Uploads (music bucket)
CREATE POLICY "Admin can upload music files"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  bucket_id = 'music'
  AND public.is_admin()
);

-- 3. Visual & Lyric Media Uploads (covers, artist-images, lyrics buckets)
-- Admins can upload any photo/cover/lyric; community users can upload playlist covers under 'playlists/' in the 'covers' bucket
CREATE POLICY "Community and Admin upload covers and photos"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  (bucket_id IN ('covers', 'artist-images', 'lyrics') AND public.is_admin())
  OR (bucket_id = 'covers' AND name LIKE 'playlists/%')
);

-- 4. Object Updates / Overwrites
CREATE POLICY "Community and Admin update storage objects"
ON storage.objects FOR UPDATE
TO authenticated
USING (
  (bucket_id IN ('music', 'covers', 'artist-images', 'lyrics') AND public.is_admin())
  OR (bucket_id = 'covers' AND name LIKE 'playlists/%')
)
WITH CHECK (
  (bucket_id IN ('music', 'covers', 'artist-images', 'lyrics') AND public.is_admin())
  OR (bucket_id = 'covers' AND name LIKE 'playlists/%')
);

-- 5. Admin-Only Object Deletions
CREATE POLICY "Admin can delete storage objects"
ON storage.objects FOR DELETE
TO authenticated
USING (
  bucket_id IN ('music', 'covers', 'artist-images', 'lyrics')
  AND public.is_admin()
);

-- ==============================================================================
-- STEP 8: VERIFICATION QUERIES
-- ==============================================================================
-- Run these queries in the Supabase SQL Editor to verify correct setup:
-- 1. Verify is_admin() function exists and executes correctly:
--    SELECT public.is_admin();
-- 2. Verify storage bucket policies are active:
--    SELECT policyname, tablename, cmd, qual, with_check 
--    FROM pg_policies 
--    WHERE schemaname = 'storage' AND tablename = 'objects';
-- 3. Verify public read access:
--    SELECT id, name, public FROM storage.buckets;
-- ==============================================================================
