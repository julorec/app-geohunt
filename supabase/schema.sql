-- ============================================================================
-- Manhunt GPS - Schéma PostgreSQL, RPC & Realtime pour Supabase (Gratuit)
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
    last_captured_player_id TEXT,
    started_at TIMESTAMPTZ,
    last_ping_wave_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Optimisation des index sur matches :
-- session_code possède déjà un index UNIQUE automatique -> suppression de l'index redondant.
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
    out_of_zone BOOLEAN NOT NULL DEFAULT FALSE,
    lat DOUBLE PRECISION NOT NULL DEFAULT 0,
    lon DOUBLE PRECISION NOT NULL DEFAULT 0,
    bearing_deg DOUBLE PRECISION NOT NULL DEFAULT 0,
    accuracy_meters REAL NOT NULL DEFAULT 0,
    last_ping_lat DOUBLE PRECISION,
    last_ping_lon DOUBLE PRECISION,
    last_ping_at_sec INTEGER,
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
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS avatar_data TEXT;
ALTER TABLE public.match_players ADD COLUMN IF NOT EXISTS is_ready BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_match_players_match_role ON public.match_players (match_id, role);
CREATE INDEX IF NOT EXISTS idx_match_players_match_updated ON public.match_players (match_id, updated_at);

-- 4. L'historique détaillé des matchs est stocké localement sur chaque appareil (10 derniers max).
-- On supprime l'ancienne table serveur match_history pour économiser le stockage du Free Plan Supabase.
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

-- ============================================================================
-- RPC Serveur 0 : Enregistrement / synchronisation unique par joueur (anti-doublon)
-- - Utilise l'identifiant unique persistant (p_player_id) comme clé primaire.
-- - Si le joueur existe déjà et que l'app envoie un pseudo par défaut (ex. réinstallation),
--   le serveur conserve et renvoie le pseudo + avatar déjà enregistrés.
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
    v_row public.players%ROWTYPE;
BEGIN
    IF char_length(v_clean_callsign) = 0 THEN
        v_clean_callsign := 'Agent-' || LPAD(((FLOOR(RANDOM() * 900) + 100)::INTEGER)::TEXT, 3, '0');
    END IF;

    INSERT INTO public.players (id, callsign, avatar_data, updated_at)
    VALUES (p_player_id, v_clean_callsign, p_avatar_data, NOW())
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
-- RPC Serveur 1 : Mise à jour atomique des stats globales du joueur (sans historique serveur)
-- ============================================================================
DROP FUNCTION IF EXISTS public.record_match_result(UUID, TEXT, UUID, TEXT, TEXT, TEXT, BOOLEAN, INTEGER, DOUBLE PRECISION, INTEGER, INTEGER, INTEGER, INTEGER, DOUBLE PRECISION);
CREATE OR REPLACE FUNCTION public.record_match_result(
    p_player_id UUID,
    p_callsign TEXT,
    p_player_won BOOLEAN,
    p_captures_count INTEGER,
    p_evasions_count INTEGER,
    p_score_earned INTEGER
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    INSERT INTO public.players (id, callsign, total_points, wins, matches_played, captures, evasions, updated_at)
    VALUES (
        p_player_id,
        LEFT(TRIM(COALESCE(p_callsign, 'Agent')), 24),
        GREATEST(0, p_score_earned),
        CASE WHEN p_player_won THEN 1 ELSE 0 END,
        1,
        GREATEST(0, p_captures_count),
        GREATEST(0, p_evasions_count),
        NOW()
    )
    ON CONFLICT (id) DO UPDATE SET
        callsign = EXCLUDED.callsign,
        total_points = public.players.total_points + GREATEST(0, p_score_earned),
        wins = public.players.wins + CASE WHEN p_player_won THEN 1 ELSE 0 END,
        matches_played = public.players.matches_played + 1,
        captures = public.players.captures + GREATEST(0, p_captures_count),
        evasions = public.players.evasions + GREATEST(0, p_evasions_count),
        updated_at = NOW();
END;
$$;

-- ============================================================================
-- RPC Serveur 1b : Fermeture immédiate d'une session si plus aucun joueur n'est présent
-- + Trigger automatique AFTER DELETE sur match_players
-- + Nettoyage optimisé des sessions vides / expirées (Free Plan)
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
       OR (m.status IN ('PREPARATION', 'HUNTING') AND m.updated_at < NOW() - INTERVAL '2 hours');
    GET DIAGNOSTICS v_deleted = ROW_COUNT;
    RETURN v_deleted;
END;
$$;

-- ============================================================================
-- RPC Serveur 2 : Capture à tout moment par code secret à 4 chiffres (sans proximité)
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
BEGIN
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
    WHERE match_id = p_match_id AND player_id = p_hunter_player_id;
    IF NOT FOUND OR v_hunter.role <> 'HUNTER' THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Seuls les chasseurs peuvent attraper un fuyard.');
    END IF;

    SELECT * INTO v_target FROM public.match_players
    WHERE match_id = p_match_id
      AND role = 'RUNNER'
      AND captured = FALSE
      AND secret_code = p_secret_code
    LIMIT 1
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN jsonb_build_object('ok', false, 'error', 'Code secret incorrect ou fuyard déjà attrapé.');
    END IF;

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
            last_ping_lat = NULL,
            last_ping_lon = NULL,
            last_ping_at_sec = NULL,
            updated_at = NOW()
        WHERE match_id = p_match_id AND player_id = v_target.player_id;
    END IF;

    SELECT COUNT(*) INTO v_remaining_runners
    FROM public.match_players
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE;

    IF v_remaining_runners = 0 THEN
        UPDATE public.matches
        SET status = 'FINISHED',
            outcome = 'HUNTERS_WIN',
            last_captured_player_id = v_target.player_id,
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
-- RPC Serveur 3 : Actualisation des pings fuyards toutes les 30s (écrase les anciens pings)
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
    v_updated INTEGER;
BEGIN
    UPDATE public.match_players
    SET last_ping_lat = lat,
        last_ping_lon = lon,
        last_ping_at_sec = p_elapsed_sec,
        updated_at = NOW()
    WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE;

    GET DIAGNOSTICS v_updated = ROW_COUNT;

    UPDATE public.matches
    SET last_ping_wave_at = NOW(), updated_at = NOW()
    WHERE id = p_match_id;

    RETURN v_updated;
END;
$$;

-- ============================================================================
-- RPC Serveur 4 : Filtrage de visibilité côté serveur
-- - Les fuyards ne reçoivent JAMAIS les positions des chasseurs.
-- - Les chasseurs ne reçoivent les coordonnées temps réel d'un fuyard que s'il est hors zone,
--   sinon uniquement son dernier ping périodique (30s) et jamais son code secret.
-- ============================================================================
DROP FUNCTION IF EXISTS public.get_visible_match_players(UUID, TEXT);
CREATE OR REPLACE FUNCTION public.get_visible_match_players(
    p_match_id UUID,
    p_viewer_player_id TEXT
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
    v_match_status TEXT;
BEGIN
    SELECT m.status INTO v_match_status
    FROM public.matches m
    WHERE m.id = p_match_id;

    SELECT mp.role INTO v_viewer_role
    FROM public.match_players mp
    WHERE mp.match_id = p_match_id AND mp.player_id = p_viewer_player_id;

    RETURN QUERY
    SELECT
        mp.player_id,
        mp.callsign,
        mp.avatar_data,
        mp.role,
        mp.is_human,
        mp.is_host,
        mp.is_ready,
        CASE WHEN mp.player_id = p_viewer_player_id THEN mp.secret_code ELSE '' END AS secret_code,
        mp.captured,
        CASE WHEN mp.role = 'RUNNER' AND NOT mp.captured THEN mp.out_of_zone ELSE FALSE END AS out_of_zone,
        CASE
            WHEN mp.player_id = p_viewer_player_id THEN mp.lat
            WHEN v_match_status = 'LOBBY' THEN 0.0
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.lat
            WHEN v_viewer_role = 'HUNTER' AND (mp.role = 'HUNTER' OR (mp.role = 'RUNNER' AND NOT mp.captured AND mp.out_of_zone)) THEN mp.lat
            ELSE 0.0
        END AS lat,
        CASE
            WHEN mp.player_id = p_viewer_player_id THEN mp.lon
            WHEN v_match_status = 'LOBBY' THEN 0.0
            WHEN v_viewer_role = 'RUNNER' AND mp.role = 'RUNNER' THEN mp.lon
            WHEN v_viewer_role = 'HUNTER' AND (mp.role = 'HUNTER' OR (mp.role = 'RUNNER' AND NOT mp.captured AND mp.out_of_zone)) THEN mp.lon
            ELSE 0.0
        END AS lon,
        mp.bearing_deg,
        mp.accuracy_meters,
        CASE WHEN v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured THEN mp.last_ping_lat ELSE NULL END AS last_ping_lat,
        CASE WHEN v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured THEN mp.last_ping_lon ELSE NULL END AS last_ping_lon,
        CASE WHEN v_viewer_role = 'HUNTER' AND mp.role = 'RUNNER' AND NOT mp.captured THEN mp.last_ping_at_sec ELSE NULL END AS last_ping_at_sec
    FROM public.match_players mp
    WHERE mp.match_id = p_match_id
      AND (
          v_match_status = 'LOBBY'
          OR mp.player_id = p_viewer_player_id
          OR v_viewer_role IS NULL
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

    -- Vérifie s'il reste encore au moins un joueur dans la session (quel que soit son statut)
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
-- Row Level Security (RLS) & Realtime Publication
-- ============================================================================
ALTER TABLE public.players ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.match_players ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_releases ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "players_public_read" ON public.players;
CREATE POLICY "players_public_read" ON public.players FOR SELECT TO anon, authenticated USING (true);
DROP POLICY IF EXISTS "players_public_insert" ON public.players;
CREATE POLICY "players_public_insert" ON public.players FOR INSERT TO anon, authenticated WITH CHECK (true);
DROP POLICY IF EXISTS "players_public_update" ON public.players;
CREATE POLICY "players_public_update" ON public.players FOR UPDATE TO anon, authenticated USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "matches_public_all" ON public.matches;
CREATE POLICY "matches_public_all" ON public.matches FOR ALL TO anon, authenticated USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "match_players_public_all" ON public.match_players;
CREATE POLICY "match_players_public_all" ON public.match_players FOR ALL TO anon, authenticated USING (true) WITH CHECK (true);

DROP POLICY IF EXISTS "app_releases_public_read" ON public.app_releases;
CREATE POLICY "app_releases_public_read" ON public.app_releases FOR SELECT TO anon, authenticated USING (true);

GRANT USAGE ON SCHEMA public TO anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.players TO anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.matches TO anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.match_players TO anon, authenticated;
GRANT SELECT ON TABLE public.app_releases TO anon, authenticated;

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

-- ============================================================================
-- RPC Serveur 6 : Lancement synchronisé avec horloge serveur (started_at = NOW())
-- ============================================================================
CREATE OR REPLACE FUNCTION public.start_match_on_server(
    p_match_id UUID,
    p_status TEXT
)
RETURNS TIMESTAMPTZ
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_now TIMESTAMPTZ := NOW();
BEGIN
    UPDATE public.match_players
    SET captured = FALSE,
        out_of_zone = FALSE,
        last_ping_lat = NULL,
        last_ping_lon = NULL,
        last_ping_at_sec = NULL,
        updated_at = v_now
    WHERE match_id = p_match_id;

    UPDATE public.matches
    SET status = p_status,
        outcome = NULL,
        last_captured_player_id = NULL,
        started_at = v_now,
        last_ping_wave_at = v_now,
        updated_at = v_now
    WHERE id = p_match_id;

    PERFORM public.cleanup_stale_matches();

    RETURN v_now;
END;
$$;

-- ============================================================================
-- RPC Serveur 7 : Réouverture du salon après une partie (rejouer proprement)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.reopen_match_lobby(
    p_match_id UUID
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    UPDATE public.match_players
    SET is_ready = is_host,
        captured = FALSE,
        out_of_zone = FALSE,
        secret_code = '',
        last_ping_lat = NULL,
        last_ping_lon = NULL,
        last_ping_at_sec = NULL,
        updated_at = NOW()
    WHERE match_id = p_match_id;

    UPDATE public.matches
    SET status = 'LOBBY',
        outcome = NULL,
        last_captured_player_id = NULL,
        started_at = NULL,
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
    v_hunters INTEGER;
BEGIN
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
            SET status = 'FINISHED', outcome = 'ABORTED', updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', false, 'outcome', 'ABORTED');
        END IF;

        SELECT COUNT(*) INTO v_runners
        FROM public.match_players
        WHERE match_id = p_match_id AND role = 'RUNNER' AND captured = FALSE;

        SELECT COUNT(*) INTO v_hunters
        FROM public.match_players
        WHERE match_id = p_match_id AND role = 'HUNTER';

        IF v_runners = 0 THEN
            UPDATE public.matches
            SET status = 'FINISHED', outcome = 'HUNTERS_WIN', updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', false, 'outcome', 'HUNTERS_WIN');
        ELSIF v_hunters = 0 THEN
            UPDATE public.matches
            SET status = 'FINISHED', outcome = 'RUNNERS_WIN', updated_at = NOW()
            WHERE id = p_match_id;
            RETURN jsonb_build_object('ok', true, 'finished', true, 'closed', false, 'outcome', 'RUNNERS_WIN');
        END IF;
    END IF;

    RETURN jsonb_build_object('ok', true, 'finished', false, 'closed', false, 'outcome', NULL);
END;
$$;

-- ============================================================================
-- RPC Serveur 9 : Snapshot atomique + horloge serveur synchronisée (zéro décalage)
-- Ferme automatiquement la session si plus aucun joueur n'est présent.
-- ============================================================================
CREATE OR REPLACE FUNCTION public.get_match_state(
    p_match_id UUID,
    p_viewer_player_id TEXT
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
BEGIN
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

    IF v_match.started_at IS NOT NULL AND v_match.status IN ('PREPARATION', 'HUNTING', 'FINISHED') THEN
        v_elapsed := GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (NOW() - v_match.started_at)))::INTEGER);
    END IF;

    SELECT COALESCE(jsonb_agg(to_jsonb(p)), '[]'::jsonb)
    INTO v_players
    FROM public.get_visible_match_players(p_match_id, p_viewer_player_id) AS p;

    RETURN jsonb_build_object(
        'found', true,
        'closed', false,
        'match_id', v_match.id,
        'status', v_match.status,
        'outcome', v_match.outcome,
        'server_elapsed_sec', v_elapsed,
        'match_row', to_jsonb(v_match),
        'players', v_players
    );
END;
$$;

GRANT EXECUTE ON FUNCTION public.register_or_sync_player TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.record_match_result TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.close_match_if_empty TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.cleanup_stale_matches TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.submit_capture_by_code TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.refresh_runner_pings TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_visible_match_players TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.leave_lobby_and_transfer_host TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.start_match_on_server TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.reopen_match_lobby TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.leave_active_match TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_match_state TO anon, authenticated;

-- Activer Supabase Realtime sur matches et match_players
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'matches'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.matches;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'match_players'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.match_players;
    END IF;
END $$;
