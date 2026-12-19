-- ============================================================================
-- Manhunt GPS - Schéma PostgreSQL, RPC sécurisées, RLS & Realtime (Supabase)
-- À exécuter dans : Supabase Dashboard -> SQL Editor -> New query -> Run
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Table des joueurs (profil persistant + stats globales)
CREATE TABLE IF NOT EXISTS public.players (
    id UUID PRIMARY KEY,
    callsign TEXT NOT NULL CHECK (char_length(callsign) BETWEEN 1 AND 24),
    avatar_data TEXT,
    favorite_role TEXT NOT NULL DEFAULT 'Fuyard',
    total_points INTEGER NOT NULL DEFAULT 0,
    wins INTEGER NOT NULL DEFAULT 0,
    matches_played INTEGER NOT NULL DEFAULT 0,
    captures INTEGER NOT NULL DEFAULT 0,
    evasions INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_players_total_points ON public.players (total_points DESC, wins DESC);

-- 2. Table des parties / salons multijoueurs
CREATE TABLE IF NOT EXISTS public.matches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_code TEXT NOT NULL UNIQUE,
    host_player_id UUID NOT NULL REFERENCES public.players(id) ON DELETE CASCADE,
    host_callsign TEXT NOT NULL,
    arena_name TEXT NOT NULL DEFAULT 'Secteur libre',
    status TEXT NOT NULL DEFAULT 'LOBBY' CHECK (status IN ('LOBBY', 'PREPARATION', 'HUNTING', 'FINISHED', 'ABORTED')),
    outcome TEXT CHECK (outcome IS NULL OR outcome IN ('HUNTERS_WIN', 'RUNNERS_WIN', 'ABORTED')),
    center_lat DOUBLE PRECISION NOT NULL,
    center_lon DOUBLE PRECISION NOT NULL,
    boundary_mode TEXT NOT NULL DEFAULT 'NONE' CHECK (boundary_mode IN ('NONE', 'CIRCLE', 'POLYGON')),
    initial_radius_meters DOUBLE PRECISION NOT NULL DEFAULT 500,
    boundary_polygon JSONB NOT NULL DEFAULT '[]'::jsonb,
    duration_seconds INTEGER NOT NULL DEFAULT 600,
    head_start_seconds INTEGER NOT NULL DEFAULT 20,
    ping_interval_seconds INTEGER NOT NULL DEFAULT 30,
    shrinking_zone_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    storm_shrink_mode TEXT NOT NULL DEFAULT 'WAVES',
    storm_wave_interval_seconds INTEGER NOT NULL DEFAULT 120,
    storm_shrink_percent INTEGER NOT NULL DEFAULT 15,
    storm_min_radius_meters DOUBLE PRECISION NOT NULL DEFAULT 100,
    captured_becomes_hunter BOOLEAN NOT NULL DEFAULT FALSE,
    game_mode TEXT NOT NULL DEFAULT 'CLASSIC',
    mode_seed INTEGER NOT NULL DEFAULT 433454,
    mode_options JSONB NOT NULL DEFAULT '{}'::jsonb,
    last_captured_player_id TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    last_ping_wave_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

DROP INDEX IF EXISTS public.idx_matches_session_code;
DROP INDEX IF EXISTS public.idx_matches_status;
CREATE INDEX IF NOT EXISTS idx_matches_status_updated_at ON public.matches (status, updated_at);

-- 3. Table des participants d'une partie (rôles, positions GPS, dernier ping, code secret)
CREATE TABLE IF NOT EXISTS public.match_players (
    match_id UUID NOT NULL REFERENCES public.matches(id) ON DELETE CASCADE,
    player_id TEXT NOT NULL,
    callsign TEXT NOT NULL,
    avatar_data TEXT,
    role TEXT NOT NULL DEFAULT 'RUNNER' CHECK (role IN ('HUNTER', 'RUNNER')),
    is_human BOOLEAN NOT NULL DEFAULT TRUE,
    is_host BOOLEAN NOT NULL DEFAULT FALSE,
    is_ready BOOLEAN NOT NULL DEFAULT FALSE,
    secret_code TEXT NOT NULL DEFAULT '',
    captured BOOLEAN NOT NULL DEFAULT FALSE,
    extracted BOOLEAN NOT NULL DEFAULT FALSE,
    out_of_zone BOOLEAN NOT NULL DEFAULT FALSE,
    lat DOUBLE PRECISION NOT NULL DEFAULT 0,
    lon DOUBLE PRECISION NOT NULL DEFAULT 0,
    bearing_deg DOUBLE PRECISION NOT NULL DEFAULT 0,
    accuracy_meters REAL NOT NULL DEFAULT 0,
    last_ping_lat DOUBLE PRECISION,
    last_ping_lon DOUBLE PRECISION,
    last_ping_at_sec INTEGER,
    score_recorded BOOLEAN NOT NULL DEFAULT FALSE,
    failed_capture_attempts INTEGER NOT NULL DEFAULT 0,
    last_failed_capture_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (match_id, player_id)
);

-- Migrations idempotentes si les tables existaient déjà
ALTER TABLE public.players ADD COLUMN IF NOT EXISTS avatar_data TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS last_captured_player_id TEXT;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS storm_shrink_mode TEXT NOT NULL DEFAULT 'WAVES';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS storm_wave_interval_seconds INTEGER NOT NULL DEFAULT 120;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS storm_shrink_percent INTEGER NOT NULL DEFAULT 15;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS storm_min_radius_meters DOUBLE PRECISION NOT NULL DEFAULT 100;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS game_mode TEXT NOT NULL DEFAULT 'CLASSIC';
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS mode_seed INTEGER NOT NULL DEFAULT 433454;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS mode_options JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS finished_at TIMESTAMPTZ;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS avatar_data TEXT;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS is_ready BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS extracted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS score_recorded BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS failed_capture_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS last_failed_capture_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_match_players_match_role ON public.match_players (match_id, role);
CREATE INDEX IF NOT EXISTS idx_match_players_match_updated ON public.match_players (match_id, updated_at);

-- 4. L'historique détaillé des matchs est stocké localement sur chaque appareil (10 derniers max).
DROP TABLE IF EXISTS public.match_history CASCADE;

-- 5. Table de gestion des mises à jour de l'application (1 ligne active pour Android)
CREATE TABLE IF NOT EXISTS public.app_releases (
    id TEXT PRIMARY KEY DEFAULT 'android',
    latest_version_code INTEGER NOT NULL DEFAULT 1,
    min_supported_version_code INTEGER NOT NULL DEFAULT 1,
    latest_version_name TEXT NOT NULL DEFAULT '1.0',
    release_notes TEXT NOT NULL DEFAULT '',
    storage_bucket TEXT NOT NULL DEFAULT 'app-releases',
    storage_path TEXT NOT NULL DEFAULT '',
    download_url TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO public.app_releases (
    id, latest_version_code, min_supported_version_code, latest_version_name,
    release_notes, storage_bucket, storage_path, download_url
) VALUES (
    'android', 1, 1, '1.0',
    'Version initiale en ligne.',
    'app-releases', '', NULL
) ON CONFLICT (id) DO NOTHING;

-- 6. Table des administrateurs autorisés (accès console admin mobile/web, verrouillée côté serveur)
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.app_admins (
    email TEXT PRIMARY KEY,
    user_id UUID UNIQUE,
    role TEXT NOT NULL DEFAULT 'admin',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO public.app_admins (email, role)
VALUES ('juleslecouster@gmail.com', 'super_admin')
ON CONFLICT (email) DO NOTHING;

-- Lie automatiquement l'UUID Auth si le compte admin existe déjà
UPDATE public.app_admins a
SET user_id = u.id
FROM auth.users u
WHERE a.user_id IS NULL
  AND LOWER(u.email) = LOWER(a.email)
  AND COALESCE(u.is_anonymous, FALSE) = FALSE;

-- ============================================================================
-- Utilitaire serveur : distance Haversine en mètres (vérification de zone)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.haversine_meters(
    p_lat1 DOUBLE PRECISION,
    p_lon1 DOUBLE PRECISION,
    p_lat2 DOUBLE PRECISION,
    p_lon2 DOUBLE PRECISION
)
RETURNS DOUBLE PRECISION
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    v_r CONSTANT DOUBLE PRECISION := 6371000.0;
    v_dlat DOUBLE PRECISION := RADIANS(p_lat2 - p_lat1);
    v_dlon DOUBLE PRECISION := RADIANS(p_lon2 - p_lon1);
    v_a DOUBLE PRECISION;
BEGIN
    v_a := SIN(v_dlat / 2.0) * SIN(v_dlat / 2.0)
         + COS(RADIANS(p_lat1)) * COS(RADIANS(p_lat2))
         * SIN(v_dlon / 2.0) * SIN(v_dlon / 2.0);
    v_a := LEAST(1.0, GREATEST(0.0, v_a));
    RETURN 2.0 * v_r * ASIN(SQRT(v_a));
END;
$$;

-- ============================================================================
-- Utilitaire sécurité : Vérification stricte de l'identité JWT (auth.uid())
-- Empêche toute usurpation de player_id côté client.
-- ============================================================================
CREATE OR REPLACE FUNCTION public.assert_actor_matches_auth(
    p_actor_id TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
BEGIN
    IF v_uid IS NULL OR TRIM(COALESCE(p_actor_id, '')) <> v_uid::text THEN
        RAISE EXCEPTION 'Authentification requise ou identité non autorisée.'
            USING ERRCODE = '42501';
    END IF;
END;
$$;

-- ============================================================================
-- RPC Serveur 0 : Enregistrement / synchronisation unique par joueur
-- ============================================================================
CREATE OR REPLACE FUNCTION public.register_or_sync_player(
    p_player_id UUID,
    p_callsign TEXT,
    p_avatar_data TEXT DEFAULT NULL,
    p_is_default_callsign BOOLEAN DEFAULT FALSE
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_clean_callsign TEXT := LEFT(TRIM(COALESCE(p_callsign, '')), 24);
    v_clean_avatar TEXT := CASE
        WHEN p_avatar_data IS NULL THEN NULL
        WHEN char_length(p_avatar_data) > 65536 THEN NULL
        ELSE p_avatar_data
    END;
    v_row public.players%ROWTYPE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id::text);

    IF char_length(v_clean_callsign) = 0 THEN
        v_clean_callsign := 'Agent-' || LPAD(((FLOOR(RANDOM() * 900) + 100)::INTEGER)::TEXT, 3, '0');
    END IF;

    INSERT INTO public.players (id, callsign, avatar_data, updated_at)
    VALUES (p_player_id, v_clean_callsign, v_clean_avatar, NOW())
    ON CONFLICT (id) DO UPDATE SET
        callsign = CASE
            WHEN p_is_default_callsign THEN public.players.callsign
            ELSE EXCLUDED.callsign
        END,
        avatar_data = CASE
            WHEN p_is_default_callsign AND EXCLUDED.avatar_data IS NULL THEN public.players.avatar_data
            ELSE EXCLUDED.avatar_data
        END,
        updated_at = NOW()
    RETURNING * INTO v_row;

    RETURN jsonb_build_object(
        'id', v_row.id,
        'callsign', v_row.callsign,
        'avatar_data', v_row.avatar_data,
        'favorite_role', v_row.favorite_role,
        'total_points', v_row.total_points,
        'wins', v_row.wins,
        'matches_played', v_row.matches_played,
        'captures', v_row.captures,
        'evasions', v_row.evasions
    );
END;
$$;

-- ============================================================================
-- RPC Serveur 1 : Mise à jour atomique et bornée des stats globales du joueur
-- ============================================================================
DROP FUNCTION IF EXISTS public.record_match_result(UUID, TEXT, UUID, TEXT, TEXT, TEXT, BOOLEAN, INTEGER, DOUBLE PRECISION, INTEGER, INTEGER, INTEGER, INTEGER, DOUBLE PRECISION);
DROP FUNCTION IF EXISTS public.record_match_result(UUID, TEXT, BOOLEAN, INTEGER, INTEGER, INTEGER);
CREATE OR REPLACE FUNCTION public.record_match_result(
    p_player_id UUID,
    p_callsign TEXT,
    p_player_won BOOLEAN,
    p_captures_count INTEGER,
    p_evasions_count INTEGER,
    p_score_earned INTEGER,
    p_match_id UUID DEFAULT NULL
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_clean_callsign TEXT := COALESCE(NULLIF(LEFT(TRIM(COALESCE(p_callsign, '')), 24), ''), 'Agent');
    v_safe_score INTEGER := LEAST(GREATEST(0, COALESCE(p_score_earned, 0)), 2500);
    v_safe_captures INTEGER := LEAST(GREATEST(0, COALESCE(p_captures_count, 0)), 50);
    v_safe_evasions INTEGER := LEAST(GREATEST(0, COALESCE(p_evasions_count, 0)), 100);
    v_already_recorded BOOLEAN := FALSE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id::text);

    IF p_match_id IS NOT NULL THEN
        SELECT COALESCE(mp.score_recorded, FALSE) INTO v_already_recorded
        FROM public.match_players mp
        WHERE mp.match_id = p_match_id AND mp.player_id = p_player_id::text
        FOR UPDATE;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'Participation au match introuvable.' USING ERRCODE = '42501';
        END IF;
        IF v_already_recorded THEN
            RETURN;
        END IF;
        UPDATE public.match_players
        SET score_recorded = TRUE, updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = p_player_id::text;
    END IF;

    INSERT INTO public.players (id, callsign, total_points, wins, matches_played, captures, evasions, updated_at)
    VALUES (
        p_player_id,
        v_clean_callsign,
        v_safe_score,
        CASE WHEN COALESCE(p_player_won, FALSE) THEN 1 ELSE 0 END,
        1,
        v_safe_captures,
        v_safe_evasions,
        NOW()
    )
    ON CONFLICT (id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        total_points = public.players.total_points + v_safe_score,
        wins = public.players.wins + CASE WHEN COALESCE(p_player_won, FALSE) THEN 1 ELSE 0 END,
        matches_played = public.players.matches_played + 1,
        captures = public.players.captures + v_safe_captures,
        evasions = public.players.evasions + v_safe_evasions,
        updated_at = NOW();
END;
$$;

-- ============================================================================
-- RPC Serveur 1b : Fermeture automatique des sessions vides & nettoyage
-- ============================================================================
CREATE OR REPLACE FUNCTION public.close_match_if_empty(
    p_match_id UUID
)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_remaining INTEGER;
BEGIN
    SELECT COUNT(*) INTO v_remaining
    FROM public.match_players
    WHERE match_id = p_match_id;

    IF v_remaining = 0 THEN
        DELETE FROM public.matches WHERE id = p_match_id;
        RETURN TRUE;
    END IF;
    RETURN FALSE;
END;
$$;

CREATE OR REPLACE FUNCTION public.trg_close_empty_match()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM public.match_players WHERE match_id = OLD.match_id
    ) THEN
        DELETE FROM public.matches WHERE id = OLD.match_id;
    END IF;
    RETURN OLD;
END;
$$;

DROP TRIGGER IF EXISTS trg_close_empty_match_after_player_delete ON public.match_players;
CREATE TRIGGER trg_close_empty_match_after_player_delete
AFTER DELETE ON public.match_players
FOR EACH ROW
EXECUTE FUNCTION public.trg_close_empty_match();

CREATE OR REPLACE FUNCTION public.cleanup_stale_matches()
RETURNS INTEGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_deleted INTEGER;
BEGIN
    DELETE FROM public.matches m
    WHERE (
              NOT EXISTS (SELECT 1 FROM public.match_players mp WHERE mp.match_id = m.id)
              AND m.created_at < NOW() - INTERVAL '10 seconds'
          )
       OR (m.status IN ('FINISHED', 'ABORTED') AND m.updated_at < NOW() - INTERVAL '15 minutes')
       OR (m.status = 'LOBBY' AND m.updated_at < NOW() - INTERVAL '45 minutes')
       OR (m.status IN ('PREPARATION', 'HUNTING') AND m.updated_at < NOW() - INTERVAL '7 hours');
    GET DIAGNOSTICS v_deleted = ROW_COUNT;
    RETURN v_deleted;
END;
$$;

-- ============================================================================
-- RPC Serveur 1c : Création / mise à jour sécurisée du salon par l'hôte
-- ============================================================================
DO $$
DECLARE
    v_fn RECORD;
BEGIN
    FOR v_fn IN
        SELECT pg_get_function_identity_arguments(p.oid) AS func_args
        FROM pg_proc p
        JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname = 'public' AND p.proname = 'upsert_host_match'
    LOOP
        EXECUTE format('DROP FUNCTION IF EXISTS public.upsert_host_match(%s)', v_fn.func_args);
    END LOOP;
END $$;
CREATE OR REPLACE FUNCTION public.upsert_host_match(
    p_host_player_id UUID,
    p_session_code TEXT,
    p_host_callsign TEXT,
    p_host_avatar_data TEXT,
    p_host_role TEXT,
    p_arena_name TEXT,
    p_center_lat DOUBLE PRECISION,
    p_center_lon DOUBLE PRECISION,
    p_boundary_mode TEXT,
    p_initial_radius_meters DOUBLE PRECISION,
    p_boundary_polygon JSONB,
    p_duration_seconds INTEGER,
    p_head_start_seconds INTEGER,
    p_ping_interval_seconds INTEGER,
    p_shrinking_zone_enabled BOOLEAN,
    p_storm_shrink_mode TEXT,
    p_storm_wave_interval_seconds INTEGER,
    p_storm_shrink_percent INTEGER,
    p_storm_min_radius_meters DOUBLE PRECISION,
    p_captured_becomes_hunter BOOLEAN,
    p_game_mode TEXT DEFAULT NULL,
    p_mode_seed INTEGER DEFAULT NULL,
    p_mode_options JSONB DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_code TEXT := UPPER(TRIM(COALESCE(p_session_code, '')));
    v_callsign TEXT := COALESCE(NULLIF(LEFT(TRIM(COALESCE(p_host_callsign, '')), 24), ''), 'Hôte');
    v_role TEXT := CASE WHEN p_host_role IN ('HUNTER', 'RUNNER') THEN p_host_role ELSE 'HUNTER' END;
    v_mode TEXT := CASE WHEN p_boundary_mode IN ('NONE', 'CIRCLE', 'POLYGON') THEN p_boundary_mode ELSE 'NONE' END;
    v_storm_mode TEXT := CASE WHEN p_storm_shrink_mode IN ('WAVES', 'CONTINUOUS') THEN p_storm_shrink_mode ELSE 'WAVES' END;
    v_game_mode TEXT := CASE
        WHEN p_game_mode IN ('CLASSIC', 'ZOMBIE', 'STORM', 'EXTRACTION', 'GRAND_HUNT') THEN p_game_mode
        WHEN COALESCE(p_shrinking_zone_enabled, FALSE) THEN 'STORM'
        WHEN COALESCE(p_captured_becomes_hunter, FALSE) THEN 'ZOMBIE'
        ELSE 'CLASSIC'
    END;
    v_mode_seed INTEGER := COALESCE(p_mode_seed, 433454);
    v_mode_options JSONB := COALESCE(p_mode_options, '{}'::jsonb);
    v_existing public.matches%ROWTYPE;
    v_match_id UUID;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_host_player_id::text);

    IF v_code !~ '^[A-Z0-9-]{4,12}$' THEN
        RAISE EXCEPTION 'Code de salon invalide.';
    END IF;
    IF p_center_lat IS NULL OR p_center_lon IS NULL
       OR p_center_lat < -90 OR p_center_lat > 90
       OR p_center_lon < -180 OR p_center_lon > 180 THEN
        RAISE EXCEPTION 'Coordonnées de centre invalides.';
    END IF;

    PERFORM public.register_or_sync_player(p_host_player_id, v_callsign, p_host_avatar_data, FALSE);
    PERFORM public.cleanup_stale_matches();

    SELECT * INTO v_existing FROM public.matches WHERE session_code = v_code FOR UPDATE;
    IF FOUND THEN
        IF v_existing.host_player_id <> p_host_player_id THEN
            RAISE EXCEPTION 'Ce code de salon appartient déjà à un autre hôte.';
        END IF;
        UPDATE public.matches
        SET host_callsign = v_callsign,
            arena_name = LEFT(COALESCE(NULLIF(TRIM(p_arena_name), ''), 'Secteur libre'), 60),
            center_lat = p_center_lat,
            center_lon = p_center_lon,
            boundary_mode = v_mode,
            initial_radius_meters = LEAST(GREATEST(50.0, COALESCE(p_initial_radius_meters, 500.0)), 50000.0),
            boundary_polygon = COALESCE(p_boundary_polygon, '[]'::jsonb),
            duration_seconds = LEAST(GREATEST(60, COALESCE(p_duration_seconds, 600)), 21600),
            head_start_seconds = LEAST(GREATEST(0, COALESCE(p_head_start_seconds, 20)), 900),
            ping_interval_seconds = LEAST(GREATEST(10, COALESCE(p_ping_interval_seconds, 30)), 900),
            shrinking_zone_enabled = COALESCE(p_shrinking_zone_enabled, FALSE),
            storm_shrink_mode = v_storm_mode,
            storm_wave_interval_seconds = LEAST(GREATEST(30, COALESCE(p_storm_wave_interval_seconds, 120)), 900),
            storm_shrink_percent = LEAST(GREATEST(5, COALESCE(p_storm_shrink_percent, 15)), 30),
            storm_min_radius_meters = LEAST(GREATEST(30.0, COALESCE(p_storm_min_radius_meters, 100.0)), 10000.0),
            captured_becomes_hunter = COALESCE(p_captured_becomes_hunter, FALSE),
            game_mode = v_game_mode,
            mode_seed = v_mode_seed,
            mode_options = v_mode_options,
            updated_at = NOW()
        WHERE id = v_existing.id
        RETURNING id INTO v_match_id;
    ELSE
        INSERT INTO public.matches (
            session_code, host_player_id, host_callsign, arena_name, status,
            center_lat, center_lon, boundary_mode, initial_radius_meters, boundary_polygon,
            duration_seconds, head_start_seconds, ping_interval_seconds,
            shrinking_zone_enabled, storm_shrink_mode, storm_wave_interval_seconds,
            storm_shrink_percent, storm_min_radius_meters, captured_becomes_hunter,
            game_mode, mode_seed, mode_options, updated_at
        ) VALUES (
            v_code, p_host_player_id, v_callsign,
            LEFT(COALESCE(NULLIF(TRIM(p_arena_name), ''), 'Secteur libre'), 60),
            'LOBBY', p_center_lat, p_center_lon, v_mode,
            LEAST(GREATEST(50.0, COALESCE(p_initial_radius_meters, 500.0)), 50000.0),
            COALESCE(p_boundary_polygon, '[]'::jsonb),
            LEAST(GREATEST(60, COALESCE(p_duration_seconds, 600)), 21600),
            LEAST(GREATEST(0, COALESCE(p_head_start_seconds, 20)), 900),
            LEAST(GREATEST(10, COALESCE(p_ping_interval_seconds, 30)), 900),
            COALESCE(p_shrinking_zone_enabled, FALSE),
            v_storm_mode,
            LEAST(GREATEST(30, COALESCE(p_storm_wave_interval_seconds, 120)), 900),
            LEAST(GREATEST(5, COALESCE(p_storm_shrink_percent, 15)), 30),
            LEAST(GREATEST(30.0, COALESCE(p_storm_min_radius_meters, 100.0)), 10000.0),
            COALESCE(p_captured_becomes_hunter, FALSE),
            v_game_mode,
            v_mode_seed,
            v_mode_options,
            NOW()
        )
        RETURNING id INTO v_match_id;
    END IF;

    INSERT INTO public.match_players (
        match_id, player_id, callsign, avatar_data, role, is_human, is_host, is_ready, lat, lon, updated_at
    ) VALUES (
        v_match_id, p_host_player_id::text, v_callsign, p_host_avatar_data, v_role, TRUE, TRUE, TRUE,
        p_center_lat, p_center_lon, NOW()
    )
    ON CONFLICT (match_id, player_id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        avatar_data = EXCLUDED.avatar_data,
        role = EXCLUDED.role,
        is_host = TRUE,
        is_ready = TRUE,
        updated_at = NOW();

    RETURN public.get_match_state(v_match_id, p_host_player_id::text);
END;
$$;

-- ============================================================================
-- RPC Serveur 1d : Rejoindre un salon par code (préserve is_host, role, is_ready)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.join_match_by_code(
    p_session_code TEXT,
    p_player_id UUID,
    p_callsign TEXT,
    p_avatar_data TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_code TEXT := UPPER(TRIM(COALESCE(p_session_code, '')));
    v_callsign TEXT := COALESCE(NULLIF(LEFT(TRIM(COALESCE(p_callsign, '')), 24), ''), 'Agent');
    v_match public.matches%ROWTYPE;
    v_existing public.match_players%ROWTYPE;
    v_is_host BOOLEAN;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id::text);
    PERFORM public.register_or_sync_player(p_player_id, v_callsign, p_avatar_data, FALSE);

    SELECT * INTO v_match FROM public.matches WHERE session_code = v_code FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Aucun salon trouvé pour ce code (%).', v_code;
    END IF;
    IF v_match.status IN ('FINISHED', 'ABORTED') THEN
        RAISE EXCEPTION 'Cette partie est déjà terminée.';
    END IF;

    SELECT * INTO v_existing
    FROM public.match_players
    WHERE match_id = v_match.id AND player_id = p_player_id::text;

    IF v_match.status <> 'LOBBY' AND NOT FOUND THEN
        RAISE EXCEPTION 'La partie a déjà commencé.';
    END IF;

    v_is_host := (v_match.host_player_id = p_player_id) OR COALESCE(v_existing.is_host, FALSE);

    INSERT INTO public.match_players (
        match_id, player_id, callsign, avatar_data, role, is_human, is_host, is_ready, lat, lon, updated_at
    ) VALUES (
        v_match.id,
        p_player_id::text,
        v_callsign,
        p_avatar_data,
        COALESCE(v_existing.role, 'RUNNER'),
        TRUE,
        v_is_host,
        CASE WHEN v_is_host THEN TRUE ELSE COALESCE(v_existing.is_ready, FALSE) END,
        v_match.center_lat,
        v_match.center_lon,
        NOW()
    )
    ON CONFLICT (match_id, player_id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        avatar_data = EXCLUDED.avatar_data,
        is_host = v_is_host,
        is_ready = CASE WHEN v_is_host THEN TRUE ELSE public.match_players.is_ready END,
        updated_at = NOW();

    RETURN public.get_match_state(v_match.id, p_player_id::text);
END;
$$;

-- ============================================================================
-- RPC Serveur 1e : Rôle, statut prêt et expulsion dans le salon (avec contrôle hôte)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.update_lobby_player_role(
    p_match_id UUID,
    p_actor_player_id TEXT,
    p_target_player_id TEXT,
    p_role TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_actor_player_id);

    IF p_role NOT IN ('HUNTER', 'RUNNER') THEN
        RAISE EXCEPTION 'Rôle invalide.';
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id;
    IF NOT FOUND OR v_match.status <> 'LOBBY' THEN
        RETURN;
    END IF;

    IF v_match.host_player_id::text <> p_actor_player_id THEN
        RAISE EXCEPTION 'Seul l''hôte peut modifier les rôles dans le salon.';
    END IF;

    UPDATE public.match_players
    SET role = p_role, updated_at = NOW()
    WHERE match_id = p_match_id AND player_id = p_target_player_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.update_player_ready(
    p_match_id UUID,
    p_player_id TEXT,
    p_is_ready BOOLEAN
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    UPDATE public.match_players mp
    SET is_ready = CASE WHEN mp.is_host THEN TRUE ELSE COALESCE(p_is_ready, FALSE) END,
        updated_at = NOW()
    FROM public.matches m
    WHERE mp.match_id = m.id
      AND mp.match_id = p_match_id
      AND mp.player_id = p_player_id
      AND m.status = 'LOBBY';
END;
$$;

CREATE OR REPLACE FUNCTION public.remove_lobby_player(
    p_match_id UUID,
    p_actor_player_id TEXT,
    p_target_player_id TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_actor_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    IF v_match.host_player_id::text <> p_actor_player_id AND p_actor_player_id <> p_target_player_id THEN
        RAISE EXCEPTION 'Action réservée à l''hôte du salon.';
    END IF;

    DELETE FROM public.match_players
    WHERE match_id = p_match_id
      AND player_id = p_target_player_id
      AND (is_host = FALSE OR p_actor_player_id = p_target_player_id);
END;
$$;

-- ============================================================================
-- RPC Serveur 1f : Mise à jour position GPS sécurisée + vérification zone cercle
-- ============================================================================
CREATE OR REPLACE FUNCTION public.push_player_position(
    p_match_id UUID,
    p_player_id TEXT,
    p_lat DOUBLE PRECISION,
    p_lon DOUBLE PRECISION,
    p_bearing_deg DOUBLE PRECISION,
    p_accuracy_meters REAL,
    p_out_of_zone BOOLEAN
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_player public.match_players%ROWTYPE;
    v_effective_ooz BOOLEAN := FALSE;
    v_dist DOUBLE PRECISION;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    IF p_lat IS NULL OR p_lon IS NULL
       OR p_lat < -90 OR p_lat > 90
       OR p_lon < -180 OR p_lon > 180 THEN
        RETURN;
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id;
    IF NOT FOUND OR v_match.status NOT IN ('PREPARATION', 'HUNTING') THEN
        RETURN;
    END IF;

    SELECT * INTO v_player
    FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    IF v_player.role = 'RUNNER' AND NOT v_player.captured AND NOT COALESCE(v_player.extracted, FALSE) THEN
        v_effective_ooz := COALESCE(p_out_of_zone, FALSE);
        IF v_match.boundary_mode = 'CIRCLE' AND NOT v_match.shrinking_zone_enabled AND COALESCE(v_match.game_mode, 'CLASSIC') <> 'EXTRACTION' THEN
            v_dist := public.haversine_meters(v_match.center_lat, v_match.center_lon, p_lat, p_lon);
            v_effective_ooz := v_dist > (v_match.initial_radius_meters + 4.0);
        END IF;
    END IF;

    UPDATE public.match_players
    SET lat = p_lat,
        lon = p_lon,
        bearing_deg = COALESCE(p_bearing_deg, 0.0),
        accuracy_meters = LEAST(GREATEST(0.0, COALESCE(p_accuracy_meters, 0.0)), 5000.0),
        out_of_zone = v_effective_ooz,
        updated_at = NOW()
    WHERE match_id = p_match_id AND player_id = p_player_id;
END;
$$;

-- ============================================================================
-- RPC Serveur 1g : Transition de phase & fin de partie contrôlées côté serveur
-- ============================================================================
CREATE OR REPLACE FUNCTION public.update_match_phase(
    p_match_id UUID,
    p_actor_player_id TEXT,
    p_status TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    PERFORM public.assert_actor_matches_auth(p_actor_player_id);

    IF p_status NOT IN ('PREPARATION', 'HUNTING') THEN
        RETURN;
    END IF;

    UPDATE public.matches
    SET status = p_status,
        updated_at = NOW()
    WHERE id = p_match_id
      AND host_player_id::text = p_actor_player_id
      AND status IN ('PREPARATION', 'HUNTING');
END;
$$;

CREATE OR REPLACE FUNCTION public.finish_match_on_server(
    p_match_id UUID,
    p_actor_player_id TEXT,
    p_outcome TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_elapsed INTEGER := 0;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_actor_player_id);

    IF p_outcome NOT IN ('HUNTERS_WIN', 'RUNNERS_WIN', 'ABORTED') THEN
        RAISE EXCEPTION 'Issue de partie invalide.';
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM public.match_players
        WHERE match_id = p_match_id AND player_id = p_actor_player_id
    ) THEN
        RAISE EXCEPTION 'Seul un participant peut clôturer la partie.';
    END IF;

    IF v_match.started_at IS NOT NULL THEN
        v_elapsed := GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (NOW() - v_match.started_at)))::INTEGER);
    END IF;

    IF v_match.host_player_id::text <> p_actor_player_id AND v_elapsed < v_match.duration_seconds THEN
        RAISE EXCEPTION 'Seul l''hôte peut clôturer la partie avant la fin du chrono.'
            USING ERRCODE = '42501';
    END IF;

    UPDATE public.matches
    SET status = 'FINISHED',
        outcome = p_outcome,
        finished_at = COALESCE(finished_at, NOW()),
        updated_at = NOW()
    WHERE id = p_match_id
      AND status IN ('PREPARATION', 'HUNTING');
END;
$$;

-- ============================================================================
-- RPC Serveur 2 : Capture à tout moment par code secret à 4 chiffres
-- ============================================================================
CREATE OR REPLACE FUNCTION public.submit_capture_by_code(
    p_match_id UUID,
    p_hunter_player_id TEXT,
    p_secret_code TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_hunter public.match_players%ROWTYPE;
    v_target public.match_players%ROWTYPE;
    v_remaining_runners INTEGER;
    v_extracted_runners INTEGER;
    v_clean_code TEXT := TRIM(COALESCE(p_secret_code, ''));
BEGIN
    PERFORM public.assert_actor_matches_auth(p_hunter_player_id);

    IF v_clean_code !~ '^[0-9]{4}$' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Le code secret doit contenir exactement 4 chiffres.');
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Partie introuvable sur le serveur.');
    END IF;
    IF v_match.status IN ('FINISHED', 'ABORTED') THEN
        RETURN jsonb_build_object('ok', false, 'error', 'La partie est déjà terminée.');
    END IF;
    IF v_match.status = 'PREPARATION' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Attendez la fin du temps d''avance pour attraper un fuyard.');
    END IF;
    IF v_match.status <> 'HUNTING' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'La chasse n''a pas encore commencé.');
    END IF;

    SELECT * INTO v_hunter FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_hunter_player_id
    FOR UPDATE;
    IF NOT FOUND OR v_hunter.role <> 'HUNTER' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Seuls les chasseurs peuvent attraper un fuyard.');
    END IF;

    IF COALESCE(v_hunter.failed_capture_attempts, 0) >= 5
       AND v_hunter.last_failed_capture_at IS NOT NULL
       AND v_hunter.last_failed_capture_at > NOW() - INTERVAL '15 seconds' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Trop de codes erronés. Patientez 15 secondes avant de réessayer.');
    END IF;

    SELECT * INTO v_target FROM public.match_players
    WHERE match_id = p_match_id
      AND player_id <> p_hunter_player_id
      AND role = 'RUNNER'
      AND captured = FALSE
      AND COALESCE(extracted, FALSE) = FALSE
      AND secret_code <> ''
      AND secret_code = v_clean_code
    LIMIT 1
    FOR UPDATE;

    IF NOT FOUND THEN
        UPDATE public.match_players
        SET failed_capture_attempts = CASE
                WHEN last_failed_capture_at IS NULL OR last_failed_capture_at <= NOW() - INTERVAL '15 seconds' THEN 1
                ELSE COALESCE(failed_capture_attempts, 0) + 1
            END,
            last_failed_capture_at = NOW(),
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = p_hunter_player_id;
        RETURN jsonb_build_object('ok', false, 'error', 'Code secret incorrect ou fuyard déjà attrapé/extrait.');
    END IF;

    -- Réinitialise le compteur d'échecs du chasseur après capture réussie
    UPDATE public.match_players
    SET failed_capture_attempts = 0,
        last_failed_capture_at = NULL,
        updated_at = NOW()
    WHERE match_id = p_match_id AND player_id = p_hunter_player_id;

    IF v_match.captured_becomes_hunter THEN
        UPDATE public.match_players
        SET role = 'HUNTER',
            captured = FALSE,
            out_of_zone = FALSE,
            secret_code = '',
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = v_target.player_id;
    ELSE
        UPDATE public.match_players
        SET captured = TRUE,
            out_of_zone = FALSE,
            secret_code = '',
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = v_target.player_id;
    END IF;

    SELECT COUNT(*) INTO v_remaining_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE AND COALESCE(extracted, FALSE) = FALSE;

    SELECT COUNT(*) INTO v_extracted_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND COALESCE(extracted, FALSE) = TRUE;

    IF v_remaining_runners = 0 THEN
        UPDATE public.matches
        SET status = 'FINISHED',
            outcome = CASE WHEN v_extracted_runners > 0 THEN 'RUNNERS_WIN' ELSE 'HUNTERS_WIN' END,
            last_captured_player_id = v_target.player_id,
            finished_at = COALESCE(finished_at, NOW()),
            updated_at = NOW()
        WHERE id = p_match_id;
    ELSE
        UPDATE public.matches
        SET last_captured_player_id = v_target.player_id,
            updated_at = NOW()
        WHERE id = p_match_id;
    END IF;

    RETURN jsonb_build_object(
        'ok', true,
        'error', NULL,
        'target_player_id', v_target.player_id,
        'target_callsign', v_target.callsign,
        'converted_to_hunter', v_match.captured_becomes_hunter,
        'match_finished', (v_remaining_runners = 0)
    );
END;
$$;

-- ============================================================================
-- RPC Serveur 3 : Actualisation des pings fuyards toutes les N secondes
-- ============================================================================
CREATE OR REPLACE FUNCTION public.refresh_runner_pings(
    p_match_id UUID,
    p_elapsed_sec INTEGER
)
RETURNS INTEGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_updated INTEGER;
    v_min_gap_sec INTEGER;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'Authentification requise.' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN 0;
    END IF;

    IF v_match.host_player_id <> auth.uid() THEN
        RAISE EXCEPTION 'Seul l''hôte peut déclencher une vague de pings.' USING ERRCODE = '42501';
    END IF;

    IF v_match.status <> 'HUNTING' THEN
        RETURN 0;
    END IF;

    v_min_gap_sec := GREATEST(1, LEAST(8, COALESCE(v_match.ping_interval_seconds, 30) - 2));
    IF v_match.last_ping_wave_at IS NOT NULL
       AND v_match.last_ping_wave_at > NOW() - make_interval(secs => v_min_gap_sec) THEN
        RETURN 0;
    END IF;

    UPDATE public.match_players
    SET last_ping_lat = lat,
        last_ping_lon = lon,
        last_ping_at_sec = GREATEST(0, COALESCE(p_elapsed_sec, 0)),
        updated_at = NOW()
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE AND COALESCE(extracted, FALSE) = FALSE;

    GET DIAGNOSTICS v_updated = ROW_COUNT;

    UPDATE public.matches
    SET last_ping_wave_at = NOW(), updated_at = NOW()
    WHERE id = p_match_id;

    RETURN v_updated;
END;
$$;

-- ============================================================================
-- RPC Serveur 3b : Extraction réussie & pénalité de transition (Mode Extraction)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.complete_runner_extraction(
    p_match_id UUID,
    p_player_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_player public.match_players%ROWTYPE;
    v_remaining_runners INTEGER;
    v_zones JSONB;
    v_final_zone JSONB;
    v_final_lat DOUBLE PRECISION;
    v_final_lon DOUBLE PRECISION;
    v_zone_radius DOUBLE PRECISION;
    v_gps_tol DOUBLE PRECISION;
    v_dist DOUBLE PRECISION;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND OR v_match.status <> 'HUNTING' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'La partie n''est pas active.');
    END IF;

    IF COALESCE(v_match.game_mode, 'CLASSIC') <> 'EXTRACTION' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'L''extraction est réservée au mode Extraction.');
    END IF;

    SELECT * INTO v_player
    FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id
    FOR UPDATE;
    IF NOT FOUND OR v_player.role <> 'RUNNER' OR v_player.captured THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Joueur non éligible à l''extraction.');
    END IF;

    v_zones := v_match.mode_options->'extraction_zones';
    IF v_zones IS NOT NULL AND jsonb_typeof(v_zones) = 'array' AND jsonb_array_length(v_zones) > 0 THEN
        v_final_zone := v_zones -> (jsonb_array_length(v_zones) - 1);
        v_final_lat := (v_final_zone->>'lat')::DOUBLE PRECISION;
        v_final_lon := (v_final_zone->>'lon')::DOUBLE PRECISION;
        v_zone_radius := LEAST(GREATEST(50.0, COALESCE((v_match.mode_options->>'extraction_zone_radius_meters')::DOUBLE PRECISION, v_match.initial_radius_meters)), 500.0);
        v_gps_tol := LEAST(50.0, GREATEST(0.0, COALESCE(v_player.accuracy_meters::DOUBLE PRECISION, 0.0)));
        IF v_final_lat IS NOT NULL AND v_final_lon IS NOT NULL THEN
            v_dist := public.haversine_meters(v_final_lat, v_final_lon, v_player.lat, v_player.lon);
            IF v_dist > (v_zone_radius + v_gps_tol) THEN
                RETURN jsonb_build_object('ok', false, 'error', 'Vous devez être dans la zone d''extraction finale.');
            END IF;
        END IF;
    END IF;

    UPDATE public.match_players
    SET extracted = TRUE,
        out_of_zone = FALSE,
        secret_code = '',
        last_ping_lat = NULL,
        last_ping_lon = NULL,
        last_ping_at_sec = NULL,
        updated_at = NOW()
    WHERE match_id = p_match_id AND player_id = p_player_id;

    SELECT COUNT(*) INTO v_remaining_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE AND COALESCE(extracted, FALSE) = FALSE;

    IF v_remaining_runners = 0 THEN
        UPDATE public.matches
        SET status = 'FINISHED',
            outcome = 'RUNNERS_WIN',
            finished_at = COALESCE(finished_at, NOW()),
            updated_at = NOW()
        WHERE id = p_match_id;
    END IF;

    RETURN jsonb_build_object(
        'ok', true,
        'extracted', true,
        'match_finished', (v_remaining_runners = 0)
    );
END;
$$;

CREATE OR REPLACE FUNCTION public.apply_extraction_phase_penalty(
    p_match_id UUID,
    p_player_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_player public.match_players%ROWTYPE;
    v_penalty_mode TEXT;
    v_convert BOOLEAN := FALSE;
    v_remaining_runners INTEGER;
    v_extracted_runners INTEGER;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND OR v_match.status NOT IN ('HUNTING') THEN
        RETURN jsonb_build_object('ok', false, 'error', 'La partie n''est pas active.');
    END IF;

    SELECT * INTO v_player
    FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id
    FOR UPDATE;
    IF NOT FOUND OR v_player.role <> 'RUNNER' OR v_player.captured OR COALESCE(v_player.extracted, FALSE) THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Joueur non concerné.');
    END IF;

    v_penalty_mode := COALESCE(v_match.mode_options->>'extraction_penalty_mode', 'ELIMINATE');
    v_convert := (v_penalty_mode = 'CONVERT_TO_HUNTER') OR v_match.captured_becomes_hunter;

    IF v_convert THEN
        UPDATE public.match_players
        SET role = 'HUNTER',
            captured = FALSE,
            out_of_zone = FALSE,
            secret_code = '',
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = p_player_id;
    ELSE
        UPDATE public.match_players
        SET captured = TRUE,
            out_of_zone = FALSE,
            secret_code = '',
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = p_player_id;
    END IF;

    SELECT COUNT(*) INTO v_remaining_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE AND COALESCE(extracted, FALSE) = FALSE;

    SELECT COUNT(*) INTO v_extracted_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND COALESCE(extracted, FALSE) = TRUE;

    IF v_remaining_runners = 0 THEN
        UPDATE public.matches
        SET status = 'FINISHED',
            outcome = CASE WHEN v_extracted_runners > 0 THEN 'RUNNERS_WIN' ELSE 'HUNTERS_WIN' END,
            last_captured_player_id = p_player_id,
            finished_at = COALESCE(finished_at, NOW()),
            updated_at = NOW()
        WHERE id = p_match_id;
    END IF;

    RETURN jsonb_build_object(
        'ok', true,
        'converted_to_hunter', v_convert,
        'match_finished', (v_remaining_runners = 0)
    );
END;
$$;

-- ============================================================================
-- RPC Serveur 4 : Filtrage strict de visibilité côté serveur (anti-triche)
-- - Refuse tout lecteur inconnu hors LOBBY.
-- - Masque lat, lon, bearing_deg et accuracy_meters quand le joueur est caché.
-- - En mode GRAND_HUNT, révèle la position LIVE des fuyards aux chasseurs
--   uniquement pendant les 5 dernières minutes (secret_code reste masqué).
-- ============================================================================
DROP FUNCTION IF EXISTS public.get_visible_match_players(UUID, TEXT);
DROP FUNCTION IF EXISTS public.get_visible_match_players(UUID, TEXT, BOOLEAN);
CREATE OR REPLACE FUNCTION public.get_visible_match_players(
    p_match_id UUID,
    p_viewer_player_id TEXT,
    p_include_avatars BOOLEAN DEFAULT TRUE
)
RETURNS TABLE (
    player_id TEXT,
    callsign TEXT,
    avatar_data TEXT,
    role TEXT,
    is_human BOOLEAN,
    is_host BOOLEAN,
    is_ready BOOLEAN,
    secret_code TEXT,
    captured BOOLEAN,
    extracted BOOLEAN,
    out_of_zone BOOLEAN,
    lat DOUBLE PRECISION,
    lon DOUBLE PRECISION,
    bearing_deg DOUBLE PRECISION,
    accuracy_meters REAL,
    last_ping_lat DOUBLE PRECISION,
    last_ping_lon DOUBLE PRECISION,
    last_ping_at_sec INTEGER
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_viewer_role TEXT;
    v_match public.matches%ROWTYPE;
    v_elapsed INTEGER := 0;
    v_final_live_sec INTEGER := 300;
    v_grand_hunt_final_live BOOLEAN := FALSE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_viewer_player_id);

    SELECT * INTO v_match
    FROM public.matches m
    WHERE m.id = p_match_id;

    IF NOT FOUND THEN
        RETURN;
    END IF;

    SELECT mp.role INTO v_viewer_role
    FROM public.match_players mp
    WHERE mp.match_id = p_match_id AND mp.player_id = p_viewer_player_id;

    IF v_viewer_role IS NULL AND v_match.status <> 'LOBBY' THEN
        RETURN;
    END IF;

    IF v_match.started_at IS NOT NULL AND v_match.status = 'HUNTING' THEN
        v_elapsed := GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (NOW() - v_match.started_at)))::INTEGER);
        IF COALESCE(v_match.game_mode, 'CLASSIC') = 'GRAND_HUNT' THEN
            v_final_live_sec := GREATEST(60, COALESCE((v_match.mode_options->>'grand_hunt_final_live_seconds')::INTEGER, 300));
            v_grand_hunt_final_live := (v_match.duration_seconds - v_elapsed) <= v_final_live_sec;
        END IF;
    END IF;

    RETURN QUERY
    SELECT
        mp.player_id,
        mp.callsign,
        CASE WHEN COALESCE(p_include_avatars, TRUE) THEN mp.avatar_data ELSE NULL::TEXT END AS avatar_data,
        mp.role,
        mp.is_human,
        mp.is_host,
        mp.is_ready,
        CASE
            WHEN mp.player_id = p_viewer_player_id AND v_match.status IN ('PREPARATION', 'HUNTING')
                THEN mp.secret_code
            ELSE ''
        END AS secret_code,
        mp.captured,
        COALESCE(mp.extracted, FALSE) AS extracted,
        CASE
            WHEN v_match.status IN ('PREPARATION', 'HUNTING') AND mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE)
                THEN mp.out_of_zone
            ELSE FALSE
        END AS out_of_zone,
        CASE
            WHEN v_match.status IN ('LOBBY', 'FINISHED', 'ABORTED') THEN 0.0
            WHEN mp.player_id = p_viewer_player_id THEN mp.lat
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.lat
            WHEN v_viewer_role = 'HUNTER' AND (
                mp.role = 'HUNTER'
                OR (mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE) AND (mp.out_of_zone OR v_grand_hunt_final_live))
            ) THEN mp.lat
            ELSE 0.0
        END AS lat,
        CASE
            WHEN v_match.status IN ('LOBBY', 'FINISHED', 'ABORTED') THEN 0.0
            WHEN mp.player_id = p_viewer_player_id THEN mp.lon
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.lon
            WHEN v_viewer_role = 'HUNTER' AND (
                mp.role = 'HUNTER'
                OR (mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE) AND (mp.out_of_zone OR v_grand_hunt_final_live))
            ) THEN mp.lon
            ELSE 0.0
        END AS lon,
        CASE
            WHEN v_match.status IN ('LOBBY', 'FINISHED', 'ABORTED') THEN 0.0
            WHEN mp.player_id = p_viewer_player_id THEN mp.bearing_deg
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.bearing_deg
            WHEN v_viewer_role = 'HUNTER' AND (
                mp.role = 'HUNTER'
                OR (mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE) AND (mp.out_of_zone OR v_grand_hunt_final_live))
            ) THEN mp.bearing_deg
            ELSE 0.0
        END AS bearing_deg,
        CASE
            WHEN v_match.status IN ('LOBBY', 'FINISHED', 'ABORTED') THEN 0.0::REAL
            WHEN mp.player_id = p_viewer_player_id THEN mp.accuracy_meters
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.accuracy_meters
            WHEN v_viewer_role = 'HUNTER' AND (
                mp.role = 'HUNTER'
                OR (mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE) AND (mp.out_of_zone OR v_grand_hunt_final_live))
            ) THEN mp.accuracy_meters
            ELSE 0.0::REAL
        END AS accuracy_meters,
        CASE
            WHEN v_match.status IN ('PREPARATION', 'HUNTING') AND v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE)
                THEN mp.last_ping_lat
            ELSE NULL
        END AS last_ping_lat,
        CASE
            WHEN v_match.status IN ('PREPARATION', 'HUNTING') AND v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE)
                THEN mp.last_ping_lon
            ELSE NULL
        END AS last_ping_lon,
        CASE
            WHEN v_match.status IN ('PREPARATION', 'HUNTING') AND v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured AND NOT COALESCE(mp.extracted, FALSE)
                THEN mp.last_ping_at_sec
            ELSE NULL
        END AS last_ping_at_sec
    FROM public.match_players mp
    WHERE mp.match_id = p_match_id
      AND (
          v_match.status IN ('LOBBY', 'FINISHED', 'ABORTED')
          OR mp.player_id = p_viewer_player_id
          OR v_viewer_role = 'HUNTER'
          OR (v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER')
      );
END;
$$;

-- ============================================================================
-- RPC Serveur 5 : Départ du salon & transfert automatique de l'hôte
-- ============================================================================
CREATE OR REPLACE FUNCTION public.leave_lobby_and_transfer_host(
    p_match_id UUID,
    p_player_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_next public.match_players%ROWTYPE;
    v_remaining INTEGER;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN jsonb_build_object(
            'left', true,
            'transferred', false,
            'new_host_id', NULL,
            'new_host_callsign', NULL,
            'aborted', false,
            'closed', true
        );
    END IF;

    DELETE FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id;

    SELECT COUNT(*) INTO v_remaining
    FROM public.match_players
    WHERE match_id = p_match_id;

    IF v_remaining = 0 THEN
        DELETE FROM public.matches WHERE id = p_match_id;
        PERFORM public.cleanup_stale_matches();

        RETURN jsonb_build_object(
            'left', true,
            'transferred', false,
            'new_host_id', NULL,
            'new_host_callsign', NULL,
            'aborted', true,
            'closed', true
        );
    END IF;

    IF v_match.status = 'LOBBY' AND v_match.host_player_id::text = p_player_id THEN
        SELECT * INTO v_next
        FROM public.match_players
        WHERE match_id = p_match_id
        ORDER BY updated_at ASC, player_id ASC
        LIMIT 1;

        IF FOUND THEN
            UPDATE public.matches
            SET host_player_id = v_next.player_id::uuid,
                host_callsign = v_next.callsign,
                updated_at = NOW()
            WHERE id = p_match_id;

            UPDATE public.match_players
            SET is_host = (player_id = v_next.player_id),
                is_ready = CASE WHEN player_id = v_next.player_id THEN TRUE ELSE is_ready END,
                updated_at = NOW()
            WHERE match_id = p_match_id;

            RETURN jsonb_build_object(
                'left', true,
                'transferred', true,
                'new_host_id', v_next.player_id,
                'new_host_callsign', v_next.callsign,
                'aborted', false,
                'closed', false
            );
        END IF;
    END IF;

    RETURN jsonb_build_object(
        'left', true,
        'transferred', false,
        'new_host_id', NULL,
        'new_host_callsign', NULL,
        'aborted', false,
        'closed', false
    );
END;
$$;

-- ============================================================================
-- RPC Serveur 6 : Lancement atomique et sécurisé par l'hôte (horloge serveur)
-- ============================================================================
DROP FUNCTION IF EXISTS public.start_match_on_server(UUID, TEXT);
CREATE OR REPLACE FUNCTION public.start_match_on_server(
    p_match_id UUID,
    p_status TEXT,
    p_host_player_id UUID DEFAULT NULL,
    p_match_config JSONB DEFAULT NULL,
    p_agents JSONB DEFAULT NULL
)
RETURNS TIMESTAMPTZ
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_now TIMESTAMPTZ := NOW();
    v_match public.matches%ROWTYPE;
    v_agent JSONB;
    v_role TEXT;
    v_runner RECORD;
    v_used_codes TEXT[] := ARRAY[]::TEXT[];
    v_gen_code TEXT;
    v_attempts INTEGER;
BEGIN
    IF p_host_player_id IS NOT NULL THEN
        PERFORM public.assert_actor_matches_auth(p_host_player_id::text);
    ELSE
        IF auth.uid() IS NULL THEN
            RAISE EXCEPTION 'Authentification requise.' USING ERRCODE = '42501';
        END IF;
    END IF;

    IF p_status NOT IN ('PREPARATION', 'HUNTING') THEN
        RAISE EXCEPTION 'Statut de démarrage invalide.';
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Salon introuvable.';
    END IF;

    IF v_match.host_player_id <> COALESCE(p_host_player_id, auth.uid()) THEN
        RAISE EXCEPTION 'Seul l''hôte peut lancer la partie.';
    END IF;

    IF p_agents IS NOT NULL AND jsonb_typeof(p_agents) = 'array' THEN
        FOR v_agent IN SELECT * FROM jsonb_array_elements(p_agents)
        LOOP
            v_role := CASE
                WHEN (v_agent->>'role') IN ('HUNTER', 'RUNNER') THEN v_agent->>'role'
                ELSE 'RUNNER'
            END;
            INSERT INTO public.match_players (
                match_id, player_id, callsign, avatar_data, role,
                is_human, is_host, is_ready, secret_code, captured, out_of_zone,
                lat, lon, bearing_deg, last_ping_lat, last_ping_lon, last_ping_at_sec,
                score_recorded, failed_capture_attempts, last_failed_capture_at, updated_at
            ) VALUES (
                p_match_id,
                v_agent->>'player_id',
                COALESCE(NULLIF(LEFT(TRIM(COALESCE(v_agent->>'callsign', '')), 24), ''), 'Agent'),
                NULLIF(v_agent->>'avatar_data', ''),
                v_role,
                TRUE,
                (v_agent->>'player_id') = v_match.host_player_id::text,
                TRUE,
                '',
                FALSE,
                FALSE,
                COALESCE((v_agent->>'lat')::DOUBLE PRECISION, v_match.center_lat),
                COALESCE((v_agent->>'lon')::DOUBLE PRECISION, v_match.center_lon),
                COALESCE((v_agent->>'bearing_deg')::DOUBLE PRECISION, 0.0),
                NULL, NULL, NULL,
                FALSE, 0, NULL, v_now
            )
            ON CONFLICT (match_id, player_id) DO UPDATE SET
                callsign = EXCLUDED.callsign,
                avatar_data = COALESCE(EXCLUDED.avatar_data, public.match_players.avatar_data),
                role = EXCLUDED.role,
                secret_code = '',
                captured = FALSE,
                extracted = FALSE,
                out_of_zone = FALSE,
                lat = EXCLUDED.lat,
                lon = EXCLUDED.lon,
                bearing_deg = EXCLUDED.bearing_deg,
                last_ping_lat = NULL,
                last_ping_lon = NULL,
                last_ping_at_sec = NULL,
                score_recorded = FALSE,
                failed_capture_attempts = 0,
                last_failed_capture_at = NULL,
                updated_at = v_now;
        END LOOP;
    ELSE
        UPDATE public.match_players
        SET captured = FALSE,
            extracted = FALSE,
            out_of_zone = FALSE,
            secret_code = '',
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            score_recorded = FALSE,
            failed_capture_attempts = 0,
            last_failed_capture_at = NULL,
            updated_at = v_now
        WHERE match_id = p_match_id;
    END IF;

    -- Génération côté serveur de codes secrets uniques à 4 chiffres pour chaque fuyard
    FOR v_runner IN
        SELECT player_id FROM public.match_players
        WHERE match_id = p_match_id AND role = 'RUNNER'
        ORDER BY player_id
    LOOP
        v_attempts := 0;
        LOOP
            v_gen_code := LPAD((1000 + FLOOR(RANDOM() * 9000)::INTEGER)::TEXT, 4, '0');
            v_attempts := v_attempts + 1;
            EXIT WHEN NOT (v_gen_code = ANY(v_used_codes)) OR v_attempts > 100;
        END LOOP;
        v_used_codes := array_append(v_used_codes, v_gen_code);
        UPDATE public.match_players
        SET secret_code = v_gen_code, updated_at = v_now
        WHERE match_id = p_match_id AND player_id = v_runner.player_id;
    END LOOP;

    UPDATE public.matches
    SET status = p_status,
        outcome = NULL,
        last_captured_player_id = NULL,
        started_at = v_now,
        finished_at = NULL,
        last_ping_wave_at = v_now,
        arena_name = COALESCE(NULLIF(TRIM(p_match_config->>'arena_name'), ''), arena_name),
        center_lat = COALESCE((p_match_config->>'center_lat')::DOUBLE PRECISION, center_lat),
        center_lon = COALESCE((p_match_config->>'center_lon')::DOUBLE PRECISION, center_lon),
        boundary_mode = CASE
            WHEN (p_match_config->>'boundary_mode') IN ('NONE', 'CIRCLE', 'POLYGON') THEN p_match_config->>'boundary_mode'
            ELSE boundary_mode
        END,
        initial_radius_meters = LEAST(GREATEST(50.0, COALESCE((p_match_config->>'initial_radius_meters')::DOUBLE PRECISION, initial_radius_meters)), 50000.0),
        boundary_polygon = COALESCE(p_match_config->'boundary_polygon', boundary_polygon),
        duration_seconds = LEAST(GREATEST(60, COALESCE((p_match_config->>'duration_seconds')::INTEGER, duration_seconds)), 21600),
        head_start_seconds = LEAST(GREATEST(0, COALESCE((p_match_config->>'head_start_seconds')::INTEGER, head_start_seconds)), 900),
        ping_interval_seconds = LEAST(GREATEST(10, COALESCE((p_match_config->>'ping_interval_seconds')::INTEGER, ping_interval_seconds)), 900),
        shrinking_zone_enabled = COALESCE((p_match_config->>'shrinking_zone_enabled')::BOOLEAN, shrinking_zone_enabled),
        storm_shrink_mode = COALESCE(NULLIF(p_match_config->>'storm_shrink_mode', ''), storm_shrink_mode),
        storm_wave_interval_seconds = LEAST(GREATEST(30, COALESCE((p_match_config->>'storm_wave_interval_seconds')::INTEGER, storm_wave_interval_seconds)), 900),
        storm_shrink_percent = LEAST(GREATEST(5, COALESCE((p_match_config->>'storm_shrink_percent')::INTEGER, storm_shrink_percent)), 30),
        storm_min_radius_meters = LEAST(GREATEST(30.0, COALESCE((p_match_config->>'storm_min_radius_meters')::DOUBLE PRECISION, storm_min_radius_meters)), 10000.0),
        captured_becomes_hunter = COALESCE((p_match_config->>'captured_becomes_hunter')::BOOLEAN, captured_becomes_hunter),
        game_mode = CASE
            WHEN (p_match_config->>'game_mode') IN ('CLASSIC', 'ZOMBIE', 'STORM', 'EXTRACTION', 'GRAND_HUNT') THEN p_match_config->>'game_mode'
            ELSE game_mode
        END,
        mode_seed = COALESCE((p_match_config->>'mode_seed')::INTEGER, mode_seed),
        mode_options = COALESCE(p_match_config->'mode_options', mode_options),
        updated_at = v_now
    WHERE id = p_match_id;

    PERFORM public.cleanup_stale_matches();

    RETURN v_now;
END;
$$;

-- ============================================================================
-- RPC Serveur 7 : Réouverture sécurisée du salon après une partie
-- ============================================================================
DROP FUNCTION IF EXISTS public.reopen_match_lobby(UUID);
CREATE OR REPLACE FUNCTION public.reopen_match_lobby(
    p_match_id UUID,
    p_actor_player_id TEXT DEFAULT NULL
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
BEGIN
    IF p_actor_player_id IS NOT NULL THEN
        PERFORM public.assert_actor_matches_auth(p_actor_player_id);
    ELSIF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'Authentification requise.' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN;
    END IF;

    IF v_match.host_player_id <> COALESCE(NULLIF(p_actor_player_id, '')::uuid, auth.uid()) THEN
        RAISE EXCEPTION 'Seul l''hôte peut rouvrir le salon.';
    END IF;

    UPDATE public.match_players
    SET is_ready = is_host,
        captured = FALSE,
        extracted = FALSE,
        out_of_zone = FALSE,
        secret_code = '',
        last_ping_lat = NULL,
        last_ping_lon = NULL,
        last_ping_at_sec = NULL,
        score_recorded = FALSE,
        failed_capture_attempts = 0,
        last_failed_capture_at = NULL,
        updated_at = NOW()
    WHERE match_id = p_match_id;

    UPDATE public.matches
    SET status = 'LOBBY',
        outcome = NULL,
        last_captured_player_id = NULL,
        started_at = NULL,
        finished_at = NULL,
        last_ping_wave_at = NULL,
        updated_at = NOW()
    WHERE id = p_match_id;
END;
$$;

-- ============================================================================
-- RPC Serveur 8 : Quitter une partie active + fermeture automatique si vide
-- ============================================================================
CREATE OR REPLACE FUNCTION public.leave_active_match(
    p_match_id UUID,
    p_player_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_remaining_total INTEGER;
    v_runners INTEGER;
    v_extracted INTEGER;
    v_hunters INTEGER;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', true, 'outcome', NULL);
    END IF;

    DELETE FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id;

    SELECT COUNT(*) INTO v_remaining_total
    FROM public.match_players
    WHERE match_id = p_match_id;

    IF v_remaining_total = 0 THEN
        DELETE FROM public.matches WHERE id = p_match_id;
        PERFORM public.cleanup_stale_matches();
        RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', true, 'outcome', 'ABORTED');
    END IF;

    IF v_match.status IN ('PREPARATION', 'HUNTING') THEN
        IF v_match.host_player_id::text = p_player_id THEN
            UPDATE public.matches
            SET status = 'FINISHED', outcome = 'ABORTED', finished_at = COALESCE(finished_at, NOW()), updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', false, 'outcome', 'ABORTED');
        END IF;

        SELECT COUNT(*) INTO v_runners
        FROM public.match_players
        WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE AND COALESCE(extracted, FALSE) = FALSE;

        SELECT COUNT(*) INTO v_extracted
        FROM public.match_players
        WHERE match_id = p_match_id AND COALESCE(extracted, FALSE) = TRUE;

        SELECT COUNT(*) INTO v_hunters
        FROM public.match_players
        WHERE match_id = p_match_id AND role = 'HUNTER';

        IF v_runners = 0 THEN
            UPDATE public.matches
            SET status = 'FINISHED',
                outcome = CASE WHEN v_extracted > 0 THEN 'RUNNERS_WIN' ELSE 'HUNTERS_WIN' END,
                finished_at = COALESCE(finished_at, NOW()),
                updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object(
                'ok', true,
                'finished', true,
                'closed', false,
                'outcome', CASE WHEN v_extracted > 0 THEN 'RUNNERS_WIN' ELSE 'HUNTERS_WIN' END
            );
        ELSIF v_hunters = 0 THEN
            UPDATE public.matches
            SET status = 'FINISHED', outcome = 'RUNNERS_WIN', finished_at = COALESCE(finished_at, NOW()), updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', false, 'outcome', 'RUNNERS_WIN');
        END IF;
    END IF;

    RETURN jsonb_build_object('ok', true, 'finished', false, 'closed', false, 'outcome', NULL);
END;
$$;

-- ============================================================================
-- RPC Serveur 9 : Snapshot atomique + horloge serveur synchronisée
-- ============================================================================
DROP FUNCTION IF EXISTS public.get_match_state(UUID, TEXT);
DROP FUNCTION IF EXISTS public.get_match_state(UUID, TEXT, BOOLEAN, BOOLEAN);
CREATE OR REPLACE FUNCTION public.get_match_state(
    p_match_id UUID,
    p_viewer_player_id TEXT,
    p_include_avatars BOOLEAN DEFAULT TRUE,
    p_include_match_row BOOLEAN DEFAULT TRUE
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_match public.matches%ROWTYPE;
    v_elapsed INTEGER := 0;
    v_players JSONB;
    v_total_players INTEGER := 0;
    v_send_match_row BOOLEAN;
    v_final_live_sec INTEGER := 300;
    v_is_grand_hunt_final_live BOOLEAN := FALSE;
BEGIN
    PERFORM public.assert_actor_matches_auth(p_viewer_player_id);

    SELECT * INTO v_match FROM public.matches WHERE id = p_match_id;
    IF NOT FOUND THEN
        RETURN jsonb_build_object('found', false, 'closed', true);
    END IF;

    SELECT COUNT(*) INTO v_total_players
    FROM public.match_players
    WHERE match_id = p_match_id;

    IF v_total_players = 0 AND v_match.created_at < NOW() - INTERVAL '10 seconds' THEN
        DELETE FROM public.matches WHERE id = p_match_id;
        RETURN jsonb_build_object('found', false, 'closed', true);
    END IF;

    IF v_match.started_at IS NOT NULL AND v_match.status IN ('PREPARATION', 'HUNTING', 'FINISHED', 'ABORTED') THEN
        v_elapsed := GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (COALESCE(v_match.finished_at, NOW()) - v_match.started_at)))::INTEGER);
        IF v_match.status = 'HUNTING' AND COALESCE(v_match.game_mode, 'CLASSIC') = 'GRAND_HUNT' THEN
            v_final_live_sec := GREATEST(60, COALESCE((v_match.mode_options->>'grand_hunt_final_live_seconds')::INTEGER, 300));
            v_is_grand_hunt_final_live := (v_match.duration_seconds - v_elapsed) <= v_final_live_sec;
        END IF;
    END IF;

    v_send_match_row := COALESCE(p_include_match_row, TRUE) OR v_match.status = 'LOBBY';

    SELECT COALESCE(jsonb_agg(to_jsonb(p)), '[]'::jsonb)
    INTO v_players
    FROM public.get_visible_match_players(
        p_match_id,
        p_viewer_player_id,
        COALESCE(p_include_avatars, TRUE)
    ) AS p;

    RETURN jsonb_build_object(
        'found', true,
        'closed', false,
        'match_id', v_match.id,
        'status', v_match.status,
        'outcome', v_match.outcome,
        'last_captured_player_id', v_match.last_captured_player_id,
        'server_elapsed_sec', v_elapsed,
        'is_grand_hunt_final_live', v_is_grand_hunt_final_live,
        'match_row', CASE WHEN v_send_match_row THEN to_jsonb(v_match) ELSE NULL END,
        'players', v_players
    );
END;
$$;

-- ============================================================================
-- RPC Serveur 10 : Suppression complète du compte utilisateur authentifié
-- ============================================================================
CREATE OR REPLACE FUNCTION public.delete_my_account()
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_match_id UUID;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentification requise pour supprimer ce compte.'
            USING ERRCODE = '42501';
    END IF;

    FOR v_match_id IN
        SELECT match_id FROM public.match_players WHERE player_id = v_uid::text
    LOOP
        BEGIN
            PERFORM public.leave_active_match(v_match_id, v_uid::text);
        EXCEPTION
            WHEN OTHERS THEN
                DELETE FROM public.match_players
                WHERE match_id = v_match_id AND player_id = v_uid::text;
        END;
    END LOOP;

    DELETE FROM public.match_players WHERE player_id = v_uid::text;
    DELETE FROM public.matches WHERE host_player_id = v_uid;
    DELETE FROM public.players WHERE id = v_uid;

    BEGIN
        DELETE FROM auth.users WHERE id = v_uid;
    EXCEPTION
        WHEN insufficient_privilege THEN
            RAISE NOTICE 'Données joueur supprimées. Activez la suppression auth.users côté Supabase si besoin.';
    END;
END;
$$;

-- ============================================================================
-- CONSOLE ADMIN SÉCURISÉE (vérification stricte côté serveur via auth.uid())
-- ============================================================================
CREATE OR REPLACE FUNCTION public.assert_is_admin()
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_email TEXT;
    v_is_anon BOOLEAN := TRUE;
    v_confirmed_at TIMESTAMPTZ;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentification requise.'
            USING ERRCODE = '42501';
    END IF;

    IF EXISTS (SELECT 1 FROM public.app_admins WHERE user_id = v_uid) THEN
        RETURN v_uid;
    END IF;

    SELECT LOWER(email), COALESCE(is_anonymous, FALSE), email_confirmed_at
    INTO v_email, v_is_anon, v_confirmed_at
    FROM auth.users
    WHERE id = v_uid;

    IF v_email IS NOT NULL AND NOT v_is_anon AND v_confirmed_at IS NOT NULL AND EXISTS (
        SELECT 1 FROM public.app_admins
        WHERE LOWER(email) = v_email AND (user_id IS NULL OR user_id = v_uid)
    ) THEN
        UPDATE public.app_admins
        SET user_id = v_uid
        WHERE LOWER(email) = v_email AND user_id IS NULL;
        RETURN v_uid;
    END IF;

    RAISE EXCEPTION 'Accès administrateur refusé.'
        USING ERRCODE = '42501';
END;
$$;

-- Vérifie silencieusement si l'utilisateur connecté est administrateur (jamais d'erreur)
CREATE OR REPLACE FUNCTION public.admin_check_status()
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
    PERFORM public.assert_is_admin();
    RETURN TRUE;
EXCEPTION
    WHEN OTHERS THEN
        RETURN FALSE;
END;
$$;

-- Vue globale de la base de données pour le tableau de bord admin
CREATE OR REPLACE FUNCTION public.admin_get_overview()
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_total_users INTEGER;
    v_confirmed_users INTEGER;
    v_guest_users INTEGER;
    v_admin_count INTEGER;
    v_active_matches INTEGER;
    v_total_matches INTEGER;
    v_release JSONB;
BEGIN
    PERFORM public.assert_is_admin();

    SELECT
        COUNT(*),
        COUNT(*) FILTER (WHERE COALESCE(is_anonymous, FALSE) = FALSE AND email IS NOT NULL),
        COUNT(*) FILTER (WHERE COALESCE(is_anonymous, FALSE) = TRUE OR email IS NULL)
    INTO v_total_users, v_confirmed_users, v_guest_users
    FROM auth.users;

    SELECT COUNT(*) INTO v_admin_count FROM public.app_admins;
    SELECT
        COUNT(*) FILTER (WHERE status IN ('LOBBY', 'PREPARATION', 'HUNTING')),
        COUNT(*)
    INTO v_active_matches, v_total_matches
    FROM public.matches;

    SELECT to_jsonb(r) INTO v_release
    FROM public.app_releases r
    WHERE r.id = 'android'
    LIMIT 1;

    RETURN jsonb_build_object(
        'total_users', COALESCE(v_total_users, 0),
        'confirmed_users', COALESCE(v_confirmed_users, 0),
        'guest_users', COALESCE(v_guest_users, 0),
        'admin_count', COALESCE(v_admin_count, 0),
        'active_matches', COALESCE(v_active_matches, 0),
        'total_matches', COALESCE(v_total_matches, 0),
        'app_release', v_release
    );
END;
$$;

-- Liste complète des utilisateurs (auth.users + public.players + rôle admin)
CREATE OR REPLACE FUNCTION public.admin_list_users(
    p_search TEXT DEFAULT '',
    p_limit INTEGER DEFAULT 150
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_query TEXT := LOWER(TRIM(COALESCE(p_search, '')));
    v_lim INTEGER := LEAST(GREATEST(COALESCE(p_limit, 150), 1), 300);
    v_rows JSONB;
BEGIN
    PERFORM public.assert_is_admin();

    SELECT COALESCE(jsonb_agg(item), '[]'::jsonb)
    INTO v_rows
    FROM (
        SELECT jsonb_build_object(
            'id', u.id::text,
            'email', COALESCE(u.email, ''),
            'callsign', COALESCE(p.callsign, u.raw_user_meta_data->>'callsign', 'Sans pseudo'),
            'is_anonymous', COALESCE(u.is_anonymous, u.email IS NULL),
            'email_confirmed', (u.email_confirmed_at IS NOT NULL),
            'is_admin', (a.email IS NOT NULL),
            'total_points', COALESCE(p.total_points, 0),
            'matches_played', COALESCE(p.matches_played, 0),
            'wins', COALESCE(p.wins, 0),
            'total_captures', COALESCE(p.captures, 0),
            'total_escapes', COALESCE(p.evasions, 0),
            'created_at', COALESCE(u.created_at, NOW()),
            'last_sign_in_at', u.last_sign_in_at
        ) AS item
        FROM auth.users u
        LEFT JOIN public.players p ON p.id = u.id
        LEFT JOIN public.app_admins a ON a.user_id = u.id OR (u.email IS NOT NULL AND LOWER(a.email) = LOWER(u.email))
        WHERE v_query = ''
           OR POSITION(v_query IN LOWER(COALESCE(u.email, ''))) > 0
           OR POSITION(v_query IN LOWER(COALESCE(p.callsign, u.raw_user_meta_data->>'callsign', ''))) > 0
           OR POSITION(v_query IN LOWER(u.id::text)) > 0
        ORDER BY (a.email IS NOT NULL) DESC, COALESCE(p.total_points, 0) DESC, u.created_at DESC
        LIMIT v_lim
    ) sub;

    RETURN v_rows;
END;
$$;

-- Crée un compte utilisateur Supabase Auth + profil public.players (prêt à se connecter)
CREATE OR REPLACE FUNCTION public.admin_create_user(
    p_email TEXT,
    p_password TEXT,
    p_callsign TEXT DEFAULT '',
    p_auto_confirm BOOLEAN DEFAULT TRUE
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth, extensions
AS $$
DECLARE
    v_email TEXT := LOWER(TRIM(COALESCE(p_email, '')));
    v_password TEXT := COALESCE(p_password, '');
    v_callsign TEXT := LEFT(TRIM(COALESCE(p_callsign, '')), 24);
    v_new_uid UUID := gen_random_uuid();
    v_instance_id UUID;
    v_now TIMESTAMPTZ := NOW();
    v_encrypted_pw TEXT;
BEGIN
    PERFORM public.assert_is_admin();

    IF v_email = '' OR v_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' THEN
        RAISE EXCEPTION 'Adresse email invalide.' USING ERRCODE = '22023';
    END IF;

    IF LENGTH(v_password) < 8 THEN
        RAISE EXCEPTION 'Le mot de passe doit contenir au moins 8 caractères.' USING ERRCODE = '22023';
    END IF;

    IF EXISTS (SELECT 1 FROM auth.users WHERE LOWER(email) = v_email) THEN
        RAISE EXCEPTION 'Un compte existe déjà avec cet email.' USING ERRCODE = '23505';
    END IF;

    IF v_callsign = '' THEN
        v_callsign := LEFT(SPLIT_PART(v_email, '@', 1), 20);
        IF v_callsign = '' THEN
            v_callsign := 'Joueur';
        END IF;
    END IF;

    SELECT COALESCE(
        (SELECT instance_id FROM auth.users WHERE instance_id IS NOT NULL LIMIT 1),
        '00000000-0000-0000-0000-000000000000'::uuid
    ) INTO v_instance_id;

    v_encrypted_pw := crypt(v_password, gen_salt('bf'));

    INSERT INTO auth.users (
        instance_id,
        id,
        aud,
        role,
        email,
        encrypted_password,
        email_confirmed_at,
        raw_app_meta_data,
        raw_user_meta_data,
        created_at,
        updated_at,
        confirmation_token,
        email_change,
        email_change_token_new,
        recovery_token,
        is_sso_user,
        is_anonymous
    ) VALUES (
        v_instance_id,
        v_new_uid,
        'authenticated',
        'authenticated',
        v_email,
        v_encrypted_pw,
        CASE WHEN COALESCE(p_auto_confirm, TRUE) THEN v_now ELSE NULL END,
        '{"provider":"email","providers":["email"]}'::jsonb,
        jsonb_build_object('callsign', v_callsign),
        v_now,
        v_now,
        '',
        '',
        '',
        '',
        FALSE,
        FALSE
    );

    INSERT INTO auth.identities (
        id,
        user_id,
        provider_id,
        identity_data,
        provider,
        last_sign_in_at,
        created_at,
        updated_at
    ) VALUES (
        gen_random_uuid(),
        v_new_uid,
        v_new_uid::text,
        jsonb_build_object(
            'sub', v_new_uid::text,
            'email', v_email,
            'email_verified', COALESCE(p_auto_confirm, TRUE),
            'phone_verified', FALSE
        ),
        'email',
        v_now,
        v_now,
        v_now
    );

    INSERT INTO public.players (
        id, callsign, total_points, matches_played, wins, captures, evasions, updated_at
    ) VALUES (
        v_new_uid, v_callsign, 0, 0, 0, 0, 0, v_now
    ) ON CONFLICT (id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        updated_at = v_now;

    RETURN jsonb_build_object(
        'id', v_new_uid::text,
        'email', v_email,
        'callsign', v_callsign,
        'email_confirmed', COALESCE(p_auto_confirm, TRUE)
    );
END;
$$;

-- Met à jour le profil, les stats, le mot de passe (optionnel) et/ou le rôle admin d'un joueur
CREATE OR REPLACE FUNCTION public.admin_update_user(
    p_target_user_id UUID,
    p_callsign TEXT,
    p_total_points INTEGER,
    p_matches_played INTEGER,
    p_wins INTEGER,
    p_total_captures INTEGER,
    p_total_escapes INTEGER,
    p_new_password TEXT DEFAULT NULL,
    p_is_admin BOOLEAN DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth, extensions
AS $$
DECLARE
    v_admin_uid UUID;
    v_actor_role TEXT;
    v_target_admin_role TEXT;
    v_callsign TEXT := LEFT(NULLIF(TRIM(COALESCE(p_callsign, '')), ''), 24);
    v_target_email TEXT;
    v_target_anon BOOLEAN := TRUE;
BEGIN
    v_admin_uid := public.assert_is_admin();

    SELECT role INTO v_actor_role FROM public.app_admins WHERE user_id = v_admin_uid LIMIT 1;
    SELECT LOWER(email), COALESCE(is_anonymous, email IS NULL)
    INTO v_target_email, v_target_anon
    FROM auth.users
    WHERE id = p_target_user_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Utilisateur introuvable.' USING ERRCODE = 'P0002';
    END IF;

    SELECT role INTO v_target_admin_role
    FROM public.app_admins
    WHERE user_id = p_target_user_id OR (v_target_email IS NOT NULL AND LOWER(email) = v_target_email)
    LIMIT 1;

    IF v_target_admin_role = 'super_admin' AND COALESCE(v_actor_role, 'admin') <> 'super_admin' THEN
        RAISE EXCEPTION 'Seul un super_admin peut modifier un compte super_admin.' USING ERRCODE = '42501';
    END IF;

    IF v_callsign IS NULL THEN
        v_callsign := 'Joueur';
    END IF;

    INSERT INTO public.players (
        id, callsign, total_points, matches_played, wins, captures, evasions, updated_at
    ) VALUES (
        p_target_user_id,
        v_callsign,
        GREATEST(0, COALESCE(p_total_points, 0)),
        GREATEST(0, COALESCE(p_matches_played, 0)),
        GREATEST(0, COALESCE(p_wins, 0)),
        GREATEST(0, COALESCE(p_total_captures, 0)),
        GREATEST(0, COALESCE(p_total_escapes, 0)),
        NOW()
    )
    ON CONFLICT (id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        total_points = EXCLUDED.total_points,
        matches_played = EXCLUDED.matches_played,
        wins = EXCLUDED.wins,
        captures = EXCLUDED.captures,
        evasions = EXCLUDED.evasions,
        updated_at = NOW();

    UPDATE auth.users
    SET raw_user_meta_data = COALESCE(raw_user_meta_data, '{}'::jsonb) || jsonb_build_object('callsign', v_callsign),
        updated_at = NOW()
    WHERE id = p_target_user_id;

    IF p_new_password IS NOT NULL AND TRIM(p_new_password) <> '' THEN
        IF LENGTH(p_new_password) < 8 THEN
            RAISE EXCEPTION 'Le nouveau mot de passe doit contenir au moins 8 caractères.' USING ERRCODE = '22023';
        END IF;
        UPDATE auth.users
        SET encrypted_password = crypt(p_new_password, gen_salt('bf')),
            updated_at = NOW()
        WHERE id = p_target_user_id;
    END IF;

    IF p_is_admin IS NOT NULL THEN
        IF p_target_user_id = v_admin_uid AND p_is_admin = FALSE THEN
            RAISE EXCEPTION 'Impossible de retirer vos propres droits administrateur.' USING ERRCODE = '42501';
        END IF;

        IF p_is_admin THEN
            IF v_target_anon OR v_target_email IS NULL OR v_target_email = '' THEN
                RAISE EXCEPTION 'Un compte invité sans email ne peut pas être administrateur.' USING ERRCODE = '22023';
            END IF;
            INSERT INTO public.app_admins (email, user_id, role)
            VALUES (v_target_email, p_target_user_id, 'admin')
            ON CONFLICT (email) DO UPDATE SET user_id = EXCLUDED.user_id;
        ELSE
            DELETE FROM public.app_admins
            WHERE user_id = p_target_user_id
               OR (v_target_email IS NOT NULL AND LOWER(email) = v_target_email);
        END IF;
    END IF;

    RETURN jsonb_build_object('updated', TRUE, 'id', p_target_user_id::text);
END;
$$;

-- Suppression complète en cascade d'un utilisateur (parties, stats, profil, auth.identities, auth.users)
CREATE OR REPLACE FUNCTION public.admin_delete_user(p_target_user_id UUID)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_admin_uid UUID;
    v_actor_role TEXT;
    v_target_email TEXT;
    v_target_admin_role TEXT;
    v_match_id UUID;
BEGIN
    v_admin_uid := public.assert_is_admin();

    IF p_target_user_id IS NULL THEN
        RAISE EXCEPTION 'Identifiant utilisateur manquant.' USING ERRCODE = '22023';
    END IF;

    IF p_target_user_id = v_admin_uid THEN
        RAISE EXCEPTION 'Impossible de supprimer votre propre compte administrateur.' USING ERRCODE = '42501';
    END IF;

    SELECT role INTO v_actor_role FROM public.app_admins WHERE user_id = v_admin_uid LIMIT 1;
    SELECT LOWER(email) INTO v_target_email FROM auth.users WHERE id = p_target_user_id;
    SELECT role INTO v_target_admin_role
    FROM public.app_admins
    WHERE user_id = p_target_user_id OR (v_target_email IS NOT NULL AND LOWER(email) = v_target_email)
    LIMIT 1;

    IF v_target_admin_role = 'super_admin' AND COALESCE(v_actor_role, 'admin') <> 'super_admin' THEN
        RAISE EXCEPTION 'Seul un super_admin peut supprimer un compte super_admin.' USING ERRCODE = '42501';
    END IF;

    FOR v_match_id IN
        SELECT match_id FROM public.match_players WHERE player_id = p_target_user_id::text
    LOOP
        BEGIN
            DELETE FROM public.match_players
            WHERE match_id = v_match_id AND player_id = p_target_user_id::text;
            PERFORM public.close_match_if_empty(v_match_id);
        EXCEPTION
            WHEN OTHERS THEN
                NULL;
        END;
    END LOOP;

    DELETE FROM public.match_players WHERE player_id = p_target_user_id::text;
    DELETE FROM public.matches WHERE host_player_id = p_target_user_id;
    DELETE FROM public.app_admins
    WHERE user_id = p_target_user_id OR (v_target_email IS NOT NULL AND LOWER(email) = v_target_email);
    DELETE FROM public.players WHERE id = p_target_user_id;
    DELETE FROM auth.identities WHERE user_id = p_target_user_id;
    DELETE FROM auth.users WHERE id = p_target_user_id;
END;
$$;

-- Liste des salons et parties actives/récentes avec joueurs embarqués
CREATE OR REPLACE FUNCTION public.admin_list_matches(p_limit INTEGER DEFAULT 50)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_lim INTEGER := LEAST(GREATEST(COALESCE(p_limit, 50), 1), 150);
    v_rows JSONB;
BEGIN
    PERFORM public.assert_is_admin();

    SELECT COALESCE(jsonb_agg(item), '[]'::jsonb)
    INTO v_rows
    FROM (
        SELECT jsonb_build_object(
            'id', m.id::text,
            'session_code', m.session_code,
            'arena_name', COALESCE(m.arena_name, 'Zone'),
            'status', m.status,
            'game_mode', COALESCE(m.game_mode, 'CLASSIC'),
            'host_player_id', COALESCE(m.host_player_id::text, ''),
            'host_callsign', COALESCE(hp.callsign, 'Hôte'),
            'updated_at', m.updated_at,
            'created_at', m.created_at,
            'players', COALESCE((
                SELECT jsonb_agg(jsonb_build_object(
                    'player_id', mp.player_id,
                    'callsign', mp.callsign,
                    'role', mp.role,
                    'captured', COALESCE(mp.captured, FALSE),
                    'extracted', COALESCE(mp.extracted, FALSE),
                    'is_host', COALESCE(mp.is_host, FALSE)
                ) ORDER BY mp.is_host DESC, mp.callsign ASC)
                FROM public.match_players mp
                WHERE mp.match_id = m.id
            ), '[]'::jsonb)
        ) AS item
        FROM public.matches m
        LEFT JOIN public.players hp ON hp.id = m.host_player_id
        ORDER BY (m.status <> 'FINISHED') DESC, m.updated_at DESC
        LIMIT v_lim
    ) sub;

    RETURN v_rows;
END;
$$;

-- Ferme ou supprime définitivement une partie/salon
CREATE OR REPLACE FUNCTION public.admin_close_match(
    p_match_id UUID,
    p_delete_row BOOLEAN DEFAULT FALSE
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
    PERFORM public.assert_is_admin();

    IF COALESCE(p_delete_row, FALSE) THEN
        DELETE FROM public.match_players WHERE match_id = p_match_id;
        DELETE FROM public.matches WHERE id = p_match_id;
    ELSE
        UPDATE public.matches
        SET status = 'FINISHED',
            outcome = COALESCE(outcome, 'ABORTED'),
            finished_at = COALESCE(finished_at, NOW()),
            updated_at = NOW()
        WHERE id = p_match_id;
    END IF;
END;
$$;

-- Expulse un joueur d'un salon ou d'une partie
CREATE OR REPLACE FUNCTION public.admin_kick_match_player(
    p_match_id UUID,
    p_player_id TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
    PERFORM public.assert_is_admin();

    DELETE FROM public.match_players
    WHERE match_id = p_match_id AND player_id = p_player_id;

    PERFORM public.close_match_if_empty(p_match_id);
END;
$$;

-- Maintenance DB : nettoie les salons expirés et (optionnel) les comptes invités inactifs > 30 jours
CREATE OR REPLACE FUNCTION public.admin_cleanup_database(
    p_delete_stale_matches BOOLEAN DEFAULT TRUE,
    p_delete_orphan_guests BOOLEAN DEFAULT FALSE
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_matches_removed INTEGER := 0;
    v_guests_removed INTEGER := 0;
    v_guest_id UUID;
BEGIN
    PERFORM public.assert_is_admin();

    IF COALESCE(p_delete_stale_matches, TRUE) THEN
        WITH deleted_matches AS (
            DELETE FROM public.matches
            WHERE (status = 'FINISHED' AND updated_at < NOW() - INTERVAL '1 hour')
               OR (status = 'LOBBY' AND updated_at < NOW() - INTERVAL '4 hours')
               OR (updated_at < NOW() - INTERVAL '12 hours')
            RETURNING id
        )
        SELECT COUNT(*) INTO v_matches_removed FROM deleted_matches;
    END IF;

    IF COALESCE(p_delete_orphan_guests, FALSE) THEN
        FOR v_guest_id IN
            SELECT u.id
            FROM auth.users u
            LEFT JOIN public.players p ON p.id = u.id
            WHERE (COALESCE(u.is_anonymous, FALSE) = TRUE OR u.email IS NULL)
              AND u.id <> auth.uid()
              AND COALESCE(p.matches_played, 0) = 0
              AND COALESCE(u.last_sign_in_at, u.created_at) < NOW() - INTERVAL '30 days'
            LIMIT 100
        LOOP
            DELETE FROM public.match_players WHERE player_id = v_guest_id::text;
            DELETE FROM public.matches WHERE host_player_id = v_guest_id;
            DELETE FROM public.players WHERE id = v_guest_id;
            DELETE FROM auth.identities WHERE user_id = v_guest_id;
            DELETE FROM auth.users WHERE id = v_guest_id;
            v_guests_removed := v_guests_removed + 1;
        END LOOP;
    END IF;

    RETURN jsonb_build_object(
        'matches_removed', v_matches_removed,
        'guests_removed', v_guests_removed
    );
END;
$$;

-- Met à jour les métadonnées de version APK dans public.app_releases
CREATE OR REPLACE FUNCTION public.admin_update_app_release(
    p_latest_version_code INTEGER,
    p_min_supported_version_code INTEGER,
    p_latest_version_name TEXT,
    p_release_notes TEXT,
    p_download_url TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_url TEXT := NULLIF(TRIM(COALESCE(p_download_url, '')), '');
    v_name TEXT := LEFT(COALESCE(NULLIF(TRIM(p_latest_version_name), ''), '1.0'), 32);
    v_notes TEXT := LEFT(TRIM(COALESCE(p_release_notes, '')), 500);
    v_latest INTEGER := GREATEST(0, COALESCE(p_latest_version_code, 1));
    v_min INTEGER := LEAST(v_latest, GREATEST(-1, COALESCE(p_min_supported_version_code, -1)));
    v_row JSONB;
BEGIN
    PERFORM public.assert_is_admin();

    IF v_url IS NOT NULL AND v_url !~* '^https://' THEN
        RAISE EXCEPTION 'L''URL de téléchargement doit commencer par https://' USING ERRCODE = '22023';
    END IF;

    INSERT INTO public.app_releases (
        id, latest_version_code, min_supported_version_code, latest_version_name,
        release_notes, download_url, updated_at
    ) VALUES (
        'android', v_latest, v_min, v_name, v_notes, v_url, NOW()
    )
    ON CONFLICT (id) DO UPDATE SET
        latest_version_code = EXCLUDED.latest_version_code,
        min_supported_version_code = EXCLUDED.min_supported_version_code,
        latest_version_name = EXCLUDED.latest_version_name,
        release_notes = EXCLUDED.release_notes,
        download_url = EXCLUDED.download_url,
        updated_at = NOW();

    SELECT to_jsonb(r) INTO v_row FROM public.app_releases r WHERE r.id = 'android';
    RETURN v_row;
END;
$$;

-- ============================================================================
-- Row Level Security (RLS) durci — Authentification obligatoire pour le jeu
-- ============================================================================
ALTER TABLE public.players ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.match_players ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_releases ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_admins ENABLE ROW LEVEL SECURITY;

-- Suppression des anciennes politiques permissives
DROP POLICY IF EXISTS "players_public_read" ON public.players;
DROP POLICY IF EXISTS "players_public_insert" ON public.players;
DROP POLICY IF EXISTS "players_public_update" ON public.players;
DROP POLICY IF EXISTS "matches_public_all" ON public.matches;
DROP POLICY IF EXISTS "matches_public_read" ON public.matches;
DROP POLICY IF EXISTS "match_players_public_all" ON public.match_players;
DROP POLICY IF EXISTS "app_releases_public_read" ON public.app_releases;

-- Lecture contrôlée : app_releases public (MAJ avant connexion), jeu réservé aux comptes authentifiés
CREATE POLICY "players_public_read" ON public.players FOR SELECT TO authenticated USING (true);
CREATE POLICY "matches_public_read" ON public.matches FOR SELECT TO authenticated
    USING (EXISTS (SELECT 1 FROM public.match_players mp WHERE mp.match_id = matches.id AND mp.player_id = auth.uid()::text));
CREATE POLICY "app_releases_public_read" ON public.app_releases FOR SELECT TO anon, authenticated USING (true);
-- Aucune politique ouverte sur public.match_players ni public.app_admins : accès exclusif via RPC SECURITY DEFINER !

REVOKE ALL ON TABLE public.players FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.matches FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.match_players FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.app_releases FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.app_admins FROM PUBLIC, anon, authenticated;

GRANT USAGE ON SCHEMA public TO anon, authenticated;
GRANT SELECT ON TABLE public.players TO authenticated;
GRANT SELECT ON TABLE public.matches TO authenticated;
GRANT SELECT ON TABLE public.app_releases TO anon, authenticated;

-- Permissions RPC appliquées dynamiquement sur toutes les surcharges existantes (évite l'erreur 42725)
DO $$
DECLARE
    v_fn RECORD;
BEGIN
    FOR v_fn IN
        SELECT
            n.nspname AS schema_name,
            p.proname AS func_name,
            pg_get_function_identity_arguments(p.oid) AS func_args
        FROM pg_proc p
        JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname = 'public'
          AND p.proname IN ('assert_actor_matches_auth', 'assert_is_admin')
    LOOP
        EXECUTE format(
            'REVOKE ALL ON FUNCTION %I.%I(%s) FROM PUBLIC, anon, authenticated',
            v_fn.schema_name, v_fn.func_name, v_fn.func_args
        );
    END LOOP;

    FOR v_fn IN
        SELECT
            n.nspname AS schema_name,
            p.proname AS func_name,
            pg_get_function_identity_arguments(p.oid) AS func_args
        FROM pg_proc p
        JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname = 'public'
          AND p.proname IN (
              'register_or_sync_player',
              'record_match_result',
              'close_match_if_empty',
              'cleanup_stale_matches',
              'upsert_host_match',
              'join_match_by_code',
              'update_lobby_player_role',
              'update_player_ready',
              'remove_lobby_player',
              'push_player_position',
              'update_match_phase',
              'finish_match_on_server',
              'submit_capture_by_code',
              'refresh_runner_pings',
              'complete_runner_extraction',
              'apply_extraction_phase_penalty',
              'get_visible_match_players',
              'leave_lobby_and_transfer_host',
              'start_match_on_server',
              'reopen_match_lobby',
              'leave_active_match',
              'get_match_state',
              'delete_my_account',
              'admin_check_status',
              'admin_get_overview',
              'admin_list_users',
              'admin_create_user',
              'admin_update_user',
              'admin_delete_user',
              'admin_list_matches',
              'admin_close_match',
              'admin_kick_match_player',
              'admin_cleanup_database',
              'admin_update_app_release'
          )
    LOOP
        EXECUTE format(
            'REVOKE ALL ON FUNCTION %I.%I(%s) FROM PUBLIC, anon',
            v_fn.schema_name, v_fn.func_name, v_fn.func_args
        );
        EXECUTE format(
            'GRANT EXECUTE ON FUNCTION %I.%I(%s) TO authenticated',
            v_fn.schema_name, v_fn.func_name, v_fn.func_args
        );
    END LOOP;
END $$;

-- Bucket public Supabase Storage pour héberger les fichiers APK
DO $$
BEGIN
    INSERT INTO storage.buckets (id, name, public)
    VALUES ('app-releases', 'app-releases', TRUE)
    ON CONFLICT (id) DO UPDATE SET public = TRUE;

    DROP POLICY IF EXISTS "app_releases_storage_public_read" ON storage.objects;
    CREATE POLICY "app_releases_storage_public_read"
        ON storage.objects FOR SELECT
        TO anon, authenticated
        USING (bucket_id = 'app-releases');
EXCEPTION
    WHEN insufficient_privilege THEN
        RAISE NOTICE 'Créez manuellement le bucket public app-releases dans Supabase Storage si nécessaire.';
END $$;

-- Activer Supabase Realtime UNIQUEMENT sur public.matches (JAMAIS sur match_players !)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'matches'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.matches;
    END IF;
    IF EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'match_players'
    ) THEN
        ALTER PUBLICATION supabase_realtime DROP TABLE public.match_players;
    END IF;
END $$;

-- Force PostgREST à recharger immédiatement le cache des fonctions RPC (dont delete_my_account)
NOTIFY pgrst, 'reload schema';
