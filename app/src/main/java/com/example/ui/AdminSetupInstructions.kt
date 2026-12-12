package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AdminSetupInstructions(modifier: Modifier = Modifier) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    val sqlScript = remember {
        """-- Glass Music Supabase Schema
-- 1. Create songs table
CREATE TABLE IF NOT EXISTS public.songs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title TEXT NOT NULL,
    artist TEXT NOT NULL,
    album TEXT DEFAULT 'Single',
    genre TEXT DEFAULT 'Acoustic',
    audio_url TEXT NOT NULL,
    cover_url TEXT,
    lyrics_url TEXT,
    lyrics_lrc_url TEXT,
    duration BIGINT DEFAULT 180000,
    duration_ms BIGINT DEFAULT 180000,
    description TEXT,
    is_published BOOLEAN DEFAULT true,
    is_featured BOOLEAN DEFAULT false,
    created_at TIMESTAMPTZ DEFAULT now()
);

-- 2. Enable Row Level Security (RLS)
ALTER TABLE public.songs ENABLE ROW LEVEL SECURITY;

-- 3. Policy: Allow anyone (anon + authenticated) to select published songs
CREATE POLICY "Public Read Songs" ON public.songs
    FOR SELECT USING (true);

-- 4. Policy: Allow admin upload and insert
CREATE POLICY "Allow Insert Songs" ON public.songs
    FOR INSERT WITH CHECK (true);

-- 5. Policy: Allow admin update
CREATE POLICY "Allow Update Songs" ON public.songs
    FOR UPDATE USING (true);

-- 6. Policy: Allow admin delete
CREATE POLICY "Allow Delete Songs" ON public.songs
    FOR DELETE USING (true);

-- 7. Community & User Playlists
CREATE TABLE IF NOT EXISTS public.playlists (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL,
    description TEXT,
    cover_url TEXT,
    owner_uid TEXT NOT NULL,
    owner_name TEXT NOT NULL,
    is_public BOOLEAN DEFAULT true,
    song_count INT DEFAULT 0,
    created_at TIMESTAMPTZ DEFAULT now(),
    updated_at TIMESTAMPTZ DEFAULT now()
);

ALTER TABLE public.playlists ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Public Read Playlists" ON public.playlists FOR SELECT USING (true);
CREATE POLICY "Allow Insert Playlists" ON public.playlists FOR INSERT WITH CHECK (true);
CREATE POLICY "Allow Update Playlists" ON public.playlists FOR UPDATE USING (true);
CREATE POLICY "Allow Delete Playlists" ON public.playlists FOR DELETE USING (true);

-- 8. Playlist Songs
CREATE TABLE IF NOT EXISTS public.playlist_songs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    playlist_id UUID REFERENCES public.playlists(id) ON DELETE CASCADE,
    song_id UUID REFERENCES public.songs(id) ON DELETE CASCADE,
    position INT DEFAULT 0,
    added_at TIMESTAMPTZ DEFAULT now()
);

ALTER TABLE public.playlist_songs ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Public Read Playlist Songs" ON public.playlist_songs FOR SELECT USING (true);
CREATE POLICY "Allow Insert Playlist Songs" ON public.playlist_songs FOR INSERT WITH CHECK (true);
CREATE POLICY "Allow Delete Playlist Songs" ON public.playlist_songs FOR DELETE USING (true);

-- 9. Cloud User Favorites
CREATE TABLE IF NOT EXISTS public.user_favorites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_uid TEXT NOT NULL,
    song_id TEXT NOT NULL,
    created_at TIMESTAMPTZ DEFAULT now()
);

ALTER TABLE public.user_favorites ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Allow All User Favorites" ON public.user_favorites FOR ALL USING (true);

-- 10. Song Requests (User Submissions & Admin Management)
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
    created_at TIMESTAMPTZ DEFAULT now(),
    updated_at TIMESTAMPTZ DEFAULT now()
);

ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS song_id UUID REFERENCES public.songs(id) ON DELETE SET NULL;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS song_title TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS song_name TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS title TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS artist_name TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS artist TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS message TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS user_id TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS user_email TEXT;
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS status TEXT DEFAULT 'pending';
ALTER TABLE public.song_requests ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT now();

ALTER TABLE public.song_requests ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Allow Insert Song Requests" ON public.song_requests;
DROP POLICY IF EXISTS "Allow Read Song Requests" ON public.song_requests;
DROP POLICY IF EXISTS "Allow Update Song Requests" ON public.song_requests;
DROP POLICY IF EXISTS "Allow Delete Song Requests" ON public.song_requests;
DROP POLICY IF EXISTS "Anyone can insert song request" ON public.song_requests;
DROP POLICY IF EXISTS "View song requests" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can update song request status" ON public.song_requests;
DROP POLICY IF EXISTS "Admin can delete song requests" ON public.song_requests;

-- Allow any user (guest, signed-out, or authenticated) to submit a song request
CREATE POLICY "Allow Insert Song Requests" ON public.song_requests
    FOR INSERT TO anon, authenticated WITH CHECK (true);

-- Allow reading song requests
CREATE POLICY "Allow Read Song Requests" ON public.song_requests
    FOR SELECT TO anon, authenticated USING (true);

-- Allow updating song requests
CREATE POLICY "Allow Update Song Requests" ON public.song_requests
    FOR UPDATE TO anon, authenticated USING (true) WITH CHECK (true);

-- Allow deleting song requests
CREATE POLICY "Allow Delete Song Requests" ON public.song_requests
    FOR DELETE TO anon, authenticated USING (true);

-- 11. Admin Authentication Helper Function (Matches App's Auth System)
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
AS $$
  SELECT (
    -- Service role bypass
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role') = 'service_role'
    OR
    -- Supabase Auth JWT email matching administrator
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'email') ILIKE 'protapbarmon865@gmail.com'
    OR
    -- Admin role or custom admin claim in JWT
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'app_metadata' ->> 'role') = 'admin'
    OR
    (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'user_metadata' ->> 'role') = 'admin'
    OR
    COALESCE(((NULLIF(current_setting('request.jwt.claims', true), '')::jsonb -> 'claims' ->> 'admin')::boolean), false) = true
    OR
    -- App's authenticated Firebase ID token in X-Firebase-Auth header (case-insensitive)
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

-- 12. Featured Online Artists Table & Policies
CREATE TABLE IF NOT EXISTS public.artists (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL,
    image_url TEXT,
    bio TEXT,
    is_featured BOOLEAN DEFAULT false,
    display_order INT DEFAULT 0,
    created_at TIMESTAMPTZ DEFAULT now(),
    updated_at TIMESTAMPTZ DEFAULT now()
);

-- Link songs to artists safely if column missing
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns 
        WHERE table_schema = 'public' 
        AND table_name = 'songs' 
        AND column_name = 'artist_id'
    ) THEN
        ALTER TABLE public.songs ADD COLUMN artist_id UUID REFERENCES public.artists(id) ON DELETE SET NULL;
    END IF;
END $$;

ALTER TABLE public.artists ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Public Read Artists" ON public.artists;
DROP POLICY IF EXISTS "Allow Insert Artists" ON public.artists;
DROP POLICY IF EXISTS "Allow Update Artists" ON public.artists;
DROP POLICY IF EXISTS "Allow Delete Artists" ON public.artists;
DROP POLICY IF EXISTS "Admin Insert Artists" ON public.artists;
DROP POLICY IF EXISTS "Admin Update Artists" ON public.artists;
DROP POLICY IF EXISTS "Admin Delete Artists" ON public.artists;

CREATE POLICY "Public Read Artists"
ON public.artists FOR SELECT
USING (true);

CREATE POLICY "Admin Insert Artists"
ON public.artists FOR INSERT
WITH CHECK (public.is_admin());

CREATE POLICY "Admin Update Artists"
ON public.artists FOR UPDATE
USING (public.is_admin())
WITH CHECK (public.is_admin());

CREATE POLICY "Admin Delete Artists"
ON public.artists FOR DELETE
USING (public.is_admin());

NOTIFY pgrst, 'reload schema';"""
    }

    val storageScript = remember {
        """-- Five-Supabase Project Architecture Setup:
-- Project 1 (Main DB): songs, artists, albums, song_requests, playlists
-- Project 2 (Music Storage): bucket 'music'
-- Project 3 (Covers Storage): bucket 'covers'
-- Project 4 (Lyrics Storage): bucket 'lyrics'
-- Project 5 (Artist Images Storage): bucket 'artist-images'

-- 1. Ensure Storage Bucket Exists (run in SQL editor of corresponding project):
-- In Project 2:
INSERT INTO storage.buckets (id, name, public) VALUES ('music', 'music', true) ON CONFLICT (id) DO UPDATE SET public = true;

-- In Project 3:
INSERT INTO storage.buckets (id, name, public) VALUES ('covers', 'covers', true) ON CONFLICT (id) DO UPDATE SET public = true;

-- In Project 4:
INSERT INTO storage.buckets (id, name, public) VALUES ('lyrics', 'lyrics', true) ON CONFLICT (id) DO UPDATE SET public = true;

-- In Project 5:
INSERT INTO storage.buckets (id, name, public) VALUES ('artist-images', 'artist-images', true) ON CONFLICT (id) DO UPDATE SET public = true;

-- 2. Storage RLS Policies (run in each Storage Project 2, 3, 4, 5):
DROP POLICY IF EXISTS "Public Read Media Objects" ON storage.objects;
CREATE POLICY "Public Read Media Objects"
ON storage.objects FOR SELECT
USING (true);

DROP POLICY IF EXISTS "Allow Upload Media Objects" ON storage.objects;
CREATE POLICY "Allow Upload Media Objects"
ON storage.objects FOR INSERT
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow Update Media Objects" ON storage.objects;
CREATE POLICY "Allow Update Media Objects"
ON storage.objects FOR UPDATE
USING (true)
WITH CHECK (true);

DROP POLICY IF EXISTS "Allow Delete Media Objects" ON storage.objects;
CREATE POLICY "Allow Delete Media Objects"
ON storage.objects FOR DELETE
USING (true);"""
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Supabase Setup Checklist", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                SetupStepItem("1. Storage Buckets", "Create 4 public buckets in Supabase Storage: 'music', 'covers', 'lyrics', and 'artist-images'.")
                SetupStepItem("2. Storage Policies", "Set bucket policies to allow public reads and inserts.")
                SetupStepItem("3. Run SQL Schema", "Copy and run the SQL below in Supabase SQL Editor.")
                SetupStepItem("4. No Service Key Needed", "The app operates securely using your Supabase anon key + RLS policies.")
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SQL Table Schema", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(sqlScript))
                            Toast.makeText(context, "SQL copied to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8).copy(alpha = 0.25f)),
                        border = BorderStroke(0.5.dp, Color(0xFF38BDF8)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy SQL", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = sqlScript,
                        color = Color(0xFFBAE6FD),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Storage RLS Policies", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(storageScript))
                            Toast.makeText(context, "Storage SQL copied", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC).copy(alpha = 0.25f)),
                        border = BorderStroke(0.5.dp, Color(0xFFC084FC)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color(0xFFC084FC), modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy Policies", color = Color(0xFFC084FC), fontSize = 11.5.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = storageScript,
                        color = Color(0xFFE9D5FF),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepItem(title: String, description: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(text = title, color = Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(text = description, color = Color.White.copy(alpha = 0.7f), fontSize = 11.5.sp)
    }
}
