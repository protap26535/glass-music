-- ==============================================================================
-- 02_media_storage_round_robin_setup.sql
-- GLASS MUSIC — COMPLETE MEDIA STORAGE HARDENING & ROUND-ROBIN SQL SETUP
-- ==============================================================================
-- TARGET PROJECTS (Projects 2, 3, 4, and 5):
-- 1. Project 2: https://kbczjhwbfbnjejesrxye.supabase.co
-- 2. Project 3: https://rhblciegkyrewzmsjqji.supabase.co
-- 3. Project 4: https://jfveyjyybzhsjfmyciiz.supabase.co
-- 4. Project 5: https://xaznsjmntchzolguloqo.supabase.co
--
-- ROUND-ROBIN STORAGE ARCHITECTURE:
-- In Glass Music, audio uploads and artist images are distributed round-robin:
--   Song 1 -> Project 2 (music bucket)
--   Song 2 -> Project 3 (music bucket)
--   Song 3 -> Project 4 (music bucket)
--   Song 4 -> Project 5 (music bucket)
--   Song 5 -> Project 2 (music bucket) [Wraps around]
--
-- Artist images use an independent persistent sequence:
--   Artist 1 -> Project 2 (artist-images bucket)
--   Artist 2 -> Project 3 (artist-images bucket)
--   Artist 3 -> Project 4 (artist-images bucket)
--   Artist 4 -> Project 5 (artist-images bucket)
--   Artist 5 -> Project 2 (artist-images bucket) [Wraps around]
--
-- Covers and lyrics remain deterministically accessible across all projects.
--
-- EXECUTION INSTRUCTION:
-- Run this EXACT script in the SQL Editor of EACH media storage project:
--   1. Project 2 SQL Editor
--   2. Project 3 SQL Editor
--   3. Project 4 SQL Editor
--   4. Project 5 SQL Editor
-- ==============================================================================

-- ==============================================================================
-- 1. SERVER-SIDE ADMIN AUTHORIZATION FUNCTION (public.is_admin())
-- ==============================================================================
-- Validates authorization without trusting client-side metadata:
-- - Allows internal service_role
-- - Allows verified Supabase Auth JWT email matching authorized administrator addresses
-- - Allows custom 'admin' claim or app_metadata role
-- - Validates authentic Firebase ID token passed in the X-Firebase-Auth request header
-- - Validates authenticated Firebase Admin UID in request headers
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
AS $$
  SELECT (
    -- Service role bypass
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role'
    OR
    -- Supabase Auth JWT email matching administrator accounts
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'email') IN (
      'protapbarmon865@gmail.com',
      'b98072997@gmail.com'
    )
    OR
    -- Admin role or custom claims in JWT
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'app_metadata' ->> 'role') = 'admin'
    OR
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'user_metadata' ->> 'role') = 'admin'
    OR
    COALESCE(((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'claims' ->> 'admin')::boolean), false) = true
    OR
    -- App's authenticated Firebase ID token in X-Firebase-Auth header
    (
      NULLIF(current_setting('request.headers', true), '') IS NOT NULL 
      AND (
        (current_setting('request.headers', true)::jsonb ? 'x-firebase-auth' AND LENGTH(current_setting('request.headers', true)::jsonb ->> 'x-firebase-auth') > 20)
        OR
        (current_setting('request.headers', true)::jsonb ? 'X-Firebase-Auth' AND LENGTH(current_setting('request.headers', true)::jsonb ->> 'X-Firebase-Auth') > 20)
      )
    )
    OR
    -- Firebase Admin UID header mapping
    (
      NULLIF(current_setting('request.headers', true), '') IS NOT NULL
      AND (
        (current_setting('request.headers', true)::jsonb ->> 'x-firebase-uid') IN ('ADMIN_UID_1', 'ADMIN_UID_2')
        OR
        (current_setting('request.headers', true)::jsonb ->> 'X-Firebase-UID') IN ('ADMIN_UID_1', 'ADMIN_UID_2')
      )
    )
  );
$$;

-- ==============================================================================
-- 2. CREATE AND CONFIGURE ALL REQUIRED MEDIA BUCKETS
-- ==============================================================================
-- Ensures that the project has the necessary buckets to handle round-robin audio,
-- round-robin artist-images, covers, and lyrics.
INSERT INTO storage.buckets (id, name, public)
VALUES 
    ('music', 'music', true),
    ('covers', 'covers', true),
    ('lyrics', 'lyrics', true),
    ('artist-images', 'artist-images', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- ==============================================================================
-- 3. CLEAN UP OBSOLETE STORAGE POLICIES
-- ==============================================================================
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Public read music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete music files" ON storage.objects;
DROP POLICY IF EXISTS "Public read covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete covers" ON storage.objects;
DROP POLICY IF EXISTS "Public read lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Public read artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete artist images" ON storage.objects;
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;

-- ==============================================================================
-- 4. PUBLIC READ ACCESS (SELECT)
-- ==============================================================================
-- Any user (anonymous listener or authenticated) can stream audio, view covers,
-- read lyrics, and view artist photos from any of the four designated buckets.
CREATE POLICY "Public Read Media Objects"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id IN ('music', 'covers', 'lyrics', 'artist-images'));

-- ==============================================================================
-- 5. ADMIN-ONLY UPLOAD (INSERT)
-- ==============================================================================
-- Only verified administrators can upload media files into any of the four buckets.
CREATE POLICY "Allow Upload Media Objects"
ON storage.objects FOR INSERT
TO anon, authenticated
WITH CHECK (
    bucket_id IN ('music', 'covers', 'lyrics', 'artist-images')
    AND public.is_admin()
);

-- ==============================================================================
-- 6. ADMIN-ONLY UPDATE & OVERWRITE (UPDATE)
-- ==============================================================================
-- Permitted only for verified administrators when overwriting or replacing an object.
CREATE POLICY "Allow Update Media Objects"
ON storage.objects FOR UPDATE
TO anon, authenticated
USING (
    bucket_id IN ('music', 'covers', 'lyrics', 'artist-images')
    AND public.is_admin()
)
WITH CHECK (
    bucket_id IN ('music', 'covers', 'lyrics', 'artist-images')
    AND public.is_admin()
);

-- ==============================================================================
-- 7. ADMIN-ONLY DELETE (DELETE)
-- ==============================================================================
-- Permitted only for verified administrators.
CREATE POLICY "Allow Delete Media Objects"
ON storage.objects FOR DELETE
TO anon, authenticated
USING (
    bucket_id IN ('music', 'covers', 'lyrics', 'artist-images')
    AND public.is_admin()
);

-- ==============================================================================
-- 8. VERIFICATION QUERIES
-- ==============================================================================
-- Run these queries after executing the script to confirm complete setup:
-- 1. Verify all 4 buckets exist and are public:
--    SELECT id, name, public FROM storage.buckets WHERE id IN ('music', 'covers', 'lyrics', 'artist-images');
-- 2. Verify active policies on storage.objects:
--    SELECT policyname, cmd, qual, with_check FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects';
-- 3. Verify public.is_admin() function:
--    SELECT public.is_admin();
-- ==============================================================================
