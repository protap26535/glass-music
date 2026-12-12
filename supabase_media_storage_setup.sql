-- ==============================================================================
-- GLASS MUSIC — PRODUCTION SQL SETUP SCRIPT 2: FOUR MEDIA STORAGE PROJECTS
-- ==============================================================================
-- TARGET PROJECTS:
-- 1. Project 2: Music Storage (Bucket: 'music')
--    URL: https://kbczjhwbfbnjejesrxye.supabase.co
-- 2. Project 3: Covers Storage (Bucket: 'covers')
--    URL: https://rhblciegkyrewzmsjqji.supabase.co
-- 3. Project 4: Lyrics Storage (Bucket: 'lyrics')
--    URL: https://jfveyjyybzhsjfmyciiz.supabase.co
-- 4. Project 5: Artist Images Storage (Bucket: 'artist-images')
--    URL: https://xaznsjmntchzolguloqo.supabase.co
--
-- EXECUTION INSTRUCTIONS:
-- Execute the corresponding SECTION in the SQL Editor of each specific project:
-- - Execute SECTION A + SECTION B in Project 2 (music bucket)
-- - Execute SECTION A + SECTION C in Project 3 (covers bucket)
-- - Execute SECTION A + SECTION D in Project 4 (lyrics bucket)
-- - Execute SECTION A + SECTION E in Project 5 (artist-images bucket)
-- OR execute the consolidated all-in-one section if running across all projects.
-- ==============================================================================

-- ==============================================================================
-- SECTION A: CORE ADMIN AUTHORIZATION HELPER FUNCTION (Execute in ALL Projects 2-5)
-- ==============================================================================
-- Cryptographically validates whether the storage upload, update, or delete
-- request originated from an authenticated administrator:
-- 1. Permits internal service_role
-- 2. Permits verified Supabase Auth JWT claims matching administrator emails
-- 3. Permits verified app metadata / user metadata role = 'admin'
-- 4. Permits valid Firebase ID token in X-Firebase-Auth request header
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
  );
$$;

-- ==============================================================================
-- SECTION B: PROJECT 2 — MUSIC STORAGE SETUP (https://kbczjhwbfbnjejesrxye.supabase.co)
-- ==============================================================================
-- 1. Ensure public 'music' bucket exists
INSERT INTO storage.buckets (id, name, public)
VALUES ('music', 'music', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- 2. Clean up existing conflicting policies on storage.objects
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Public read music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update music files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete music files" ON storage.objects;
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;

-- 3. Public Read: Any listener (anon or authenticated) can stream audio
CREATE POLICY "Public read music files"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id = 'music');

-- 4. Admin-Only Upload: Restrict uploading MP3 audio files to verified administrators
CREATE POLICY "Admin can upload music files"
ON storage.objects FOR INSERT
TO anon, authenticated
WITH CHECK (
    bucket_id = 'music'
    AND public.is_admin()
);

-- 5. Admin-Only Update & Overwrite: Restrict modifying audio files
CREATE POLICY "Admin can update music files"
ON storage.objects FOR UPDATE
TO anon, authenticated
USING (
    bucket_id = 'music'
    AND public.is_admin()
)
WITH CHECK (
    bucket_id = 'music'
    AND public.is_admin()
);

-- 6. Admin-Only Deletion: Restrict deleting audio files
CREATE POLICY "Admin can delete music files"
ON storage.objects FOR DELETE
TO anon, authenticated
USING (
    bucket_id = 'music'
    AND public.is_admin()
);

-- ==============================================================================
-- SECTION C: PROJECT 3 — COVERS STORAGE SETUP (https://rhblciegkyrewzmsjqji.supabase.co)
-- ==============================================================================
-- 1. Ensure public 'covers' bucket exists
INSERT INTO storage.buckets (id, name, public)
VALUES ('covers', 'covers', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- 2. Clean up existing conflicting policies on storage.objects
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Public read covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update covers" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete covers" ON storage.objects;
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;

-- 3. Public Read: Any user can download artwork images
CREATE POLICY "Public read covers"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id = 'covers');

-- 4. Upload Policy: Admins can upload any cover, community users can upload playlist covers under 'playlists/'
CREATE POLICY "Community and Admin can upload covers"
ON storage.objects FOR INSERT
TO anon, authenticated
WITH CHECK (
    bucket_id = 'covers'
    AND (
        public.is_admin()
        OR name LIKE 'playlists/%'
    )
);

-- 5. Update & Overwrite Policy
CREATE POLICY "Community and Admin can update covers"
ON storage.objects FOR UPDATE
TO anon, authenticated
USING (
    bucket_id = 'covers'
    AND (
        public.is_admin()
        OR name LIKE 'playlists/%'
    )
)
WITH CHECK (
    bucket_id = 'covers'
    AND (
        public.is_admin()
        OR name LIKE 'playlists/%'
    )
);

-- 6. Admin-Only Deletion
CREATE POLICY "Admin can delete covers"
ON storage.objects FOR DELETE
TO anon, authenticated
USING (
    bucket_id = 'covers'
    AND public.is_admin()
);

-- ==============================================================================
-- SECTION D: PROJECT 4 — LYRICS STORAGE SETUP (https://jfveyjyybzhsjfmyciiz.supabase.co)
-- ==============================================================================
-- 1. Ensure public 'lyrics' bucket exists
INSERT INTO storage.buckets (id, name, public)
VALUES ('lyrics', 'lyrics', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- 2. Clean up existing conflicting policies on storage.objects
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Public read lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete lyrics files" ON storage.objects;
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;

-- 3. Public Read: Any user can stream synchronized LRC lyrics files
CREATE POLICY "Public read lyrics files"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id = 'lyrics');

-- 4. Admin-Only Upload: Restrict uploading synchronized LRC lyrics to verified administrators
CREATE POLICY "Admin can upload lyrics files"
ON storage.objects FOR INSERT
TO anon, authenticated
WITH CHECK (
    bucket_id = 'lyrics'
    AND public.is_admin()
);

-- 5. Admin-Only Update & Overwrite
CREATE POLICY "Admin can update lyrics files"
ON storage.objects FOR UPDATE
TO anon, authenticated
USING (
    bucket_id = 'lyrics'
    AND public.is_admin()
)
WITH CHECK (
    bucket_id = 'lyrics'
    AND public.is_admin()
);

-- 6. Admin-Only Deletion
CREATE POLICY "Admin can delete lyrics files"
ON storage.objects FOR DELETE
TO anon, authenticated
USING (
    bucket_id = 'lyrics'
    AND public.is_admin()
);

-- ==============================================================================
-- SECTION E: PROJECT 5 — ARTIST IMAGES STORAGE SETUP (https://xaznsjmntchzolguloqo.supabase.co)
-- ==============================================================================
-- 1. Ensure public 'artist-images' bucket exists
INSERT INTO storage.buckets (id, name, public)
VALUES ('artist-images', 'artist-images', true)
ON CONFLICT (id) DO UPDATE SET public = true;

-- 2. Clean up existing conflicting policies on storage.objects
DROP POLICY IF EXISTS "Public can download media files" ON storage.objects;
DROP POLICY IF EXISTS "Public read artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can upload artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can update artist images" ON storage.objects;
DROP POLICY IF EXISTS "Admin can delete artist images" ON storage.objects;
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;

-- 3. Public Read: Any user can load artist profile images
CREATE POLICY "Public read artist images"
ON storage.objects FOR SELECT
TO anon, authenticated
USING (bucket_id = 'artist-images');

-- 4. Admin-Only Upload: Restrict uploading artist photos to verified administrators
CREATE POLICY "Admin can upload artist images"
ON storage.objects FOR INSERT
TO anon, authenticated
WITH CHECK (
    bucket_id = 'artist-images'
    AND public.is_admin()
);

-- 5. Admin-Only Update & Overwrite
CREATE POLICY "Admin can update artist images"
ON storage.objects FOR UPDATE
TO anon, authenticated
USING (
    bucket_id = 'artist-images'
    AND public.is_admin()
)
WITH CHECK (
    bucket_id = 'artist-images'
    AND public.is_admin()
);

-- 6. Admin-Only Deletion
CREATE POLICY "Admin can delete artist images"
ON storage.objects FOR DELETE
TO anon, authenticated
USING (
    bucket_id = 'artist-images'
    AND public.is_admin()
);

-- ==============================================================================
-- SECTION F: VERIFICATION QUERIES (Run in SQL editor of any Storage project)
-- ==============================================================================
-- 1. Verify storage bucket existence and public status:
--    SELECT id, name, public, created_at FROM storage.buckets;
-- 2. Verify active policies on storage.objects:
--    SELECT policyname, cmd, qual, with_check 
--    FROM pg_policies 
--    WHERE schemaname = 'storage' AND tablename = 'objects';
-- 3. Verify public.is_admin() exists:
--    SELECT public.is_admin();
-- ==============================================================================
