-- ============================================================================
-- MANHUNT GPS — Installation rapide de la Console Admin (script autonome)
-- À exécuter dans Supabase Dashboard -> SQL Editor -> Run
-- ============================================================================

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
        RAISE EXCEPTION 'Authentification requise.' USING ERRCODE = '42501';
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

    RAISE EXCEPTION 'Accès administrateur refusé.' USING ERRCODE = '42501';
END;
$$;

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
    SELECT COUNT(*) FILTER (WHERE status IN ('LOBBY', 'PREPARATION', 'HUNTING')), COUNT(*)
    INTO v_active_matches, v_total_matches
    FROM public.matches;

    SELECT to_jsonb(r) INTO v_release FROM public.app_releases r WHERE r.id = 'android' LIMIT 1;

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

CREATE OR REPLACE FUNCTION public.admin_list_users(p_search TEXT DEFAULT '', p_limit INTEGER DEFAULT 150)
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

    SELECT COALESCE(jsonb_agg(item), '[]'::jsonb) INTO v_rows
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
        v_callsign := COALESCE(NULLIF(LEFT(SPLIT_PART(v_email, '@', 1), 20), ''), 'Joueur');
    END IF;

    SELECT COALESCE(
        (SELECT instance_id FROM auth.users WHERE instance_id IS NOT NULL LIMIT 1),
        '00000000-0000-0000-0000-000000000000'::uuid
    ) INTO v_instance_id;

    v_encrypted_pw := crypt(v_password, gen_salt('bf'));

    INSERT INTO auth.users (
        instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
        raw_app_meta_data, raw_user_meta_data, created_at, updated_at,
        confirmation_token, email_change, email_change_token_new, recovery_token,
        is_sso_user, is_anonymous
    ) VALUES (
        v_instance_id, v_new_uid, 'authenticated', 'authenticated', v_email, v_encrypted_pw,
        CASE WHEN COALESCE(p_auto_confirm, TRUE) THEN v_now ELSE NULL END,
        '{"provider":"email","providers":["email"]}'::jsonb,
        jsonb_build_object('callsign', v_callsign),
        v_now, v_now, '', '', '', '', FALSE, FALSE
    );

    INSERT INTO auth.identities (
        id, user_id, provider_id, identity_data, provider, last_sign_in_at, created_at, updated_at
    ) VALUES (
        gen_random_uuid(), v_new_uid, v_new_uid::text,
        jsonb_build_object('sub', v_new_uid::text, 'email', v_email, 'email_verified', COALESCE(p_auto_confirm, TRUE), 'phone_verified', FALSE),
        'email', v_now, v_now, v_now
    );

    INSERT INTO public.players (id, callsign, total_points, matches_played, wins, captures, evasions, updated_at)
    VALUES (v_new_uid, v_callsign, 0, 0, 0, 0, 0, v_now)
    ON CONFLICT (id) DO UPDATE SET callsign = EXCLUDED.callsign, updated_at = v_now;

    RETURN jsonb_build_object('id', v_new_uid::text, 'email', v_email, 'callsign', v_callsign);
END;
$$;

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
    v_callsign TEXT := COALESCE(LEFT(NULLIF(TRIM(COALESCE(p_callsign, '')), ''), 24), 'Joueur');
    v_target_email TEXT;
    v_target_anon BOOLEAN := TRUE;
BEGIN
    v_admin_uid := public.assert_is_admin();

    SELECT role INTO v_actor_role FROM public.app_admins WHERE user_id = v_admin_uid LIMIT 1;
    SELECT LOWER(email), COALESCE(is_anonymous, email IS NULL)
    INTO v_target_email, v_target_anon
    FROM auth.users WHERE id = p_target_user_id;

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

    INSERT INTO public.players (id, callsign, total_points, matches_played, wins, captures, evasions, updated_at)
    VALUES (
        p_target_user_id, v_callsign,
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
        SET encrypted_password = crypt(p_new_password, gen_salt('bf')), updated_at = NOW()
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
            WHERE user_id = p_target_user_id OR (v_target_email IS NOT NULL AND LOWER(email) = v_target_email);
        END IF;
    END IF;

    RETURN jsonb_build_object('updated', TRUE, 'id', p_target_user_id::text);
END;
$$;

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

    FOR v_match_id IN SELECT match_id FROM public.match_players WHERE player_id = p_target_user_id::text LOOP
        DELETE FROM public.match_players WHERE match_id = v_match_id AND player_id = p_target_user_id::text;
        BEGIN PERFORM public.close_match_if_empty(v_match_id); EXCEPTION WHEN OTHERS THEN NULL; END;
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

    SELECT COALESCE(jsonb_agg(item), '[]'::jsonb) INTO v_rows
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
                    'player_id', mp.player_id, 'callsign', mp.callsign, 'role', mp.role,
                    'captured', COALESCE(mp.captured, FALSE), 'extracted', COALESCE(mp.extracted, FALSE),
                    'is_host', COALESCE(mp.is_host, FALSE)
                ) ORDER BY mp.is_host DESC, mp.callsign ASC)
                FROM public.match_players mp WHERE mp.match_id = m.id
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

CREATE OR REPLACE FUNCTION public.admin_close_match(p_match_id UUID, p_delete_row BOOLEAN DEFAULT FALSE)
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
        UPDATE public.matches SET status = 'FINISHED', outcome = COALESCE(outcome, 'ABORTED'), finished_at = COALESCE(finished_at, NOW()), updated_at = NOW()
        WHERE id = p_match_id;
    END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_kick_match_player(p_match_id UUID, p_player_id TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
BEGIN
    PERFORM public.assert_is_admin();
    DELETE FROM public.match_players WHERE match_id = p_match_id AND player_id = p_player_id;
    BEGIN PERFORM public.close_match_if_empty(p_match_id); EXCEPTION WHEN OTHERS THEN NULL; END;
END;
$$;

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
            SELECT u.id FROM auth.users u LEFT JOIN public.players p ON p.id = u.id
            WHERE (COALESCE(u.is_anonymous, FALSE) = TRUE OR u.email IS NULL)
              AND u.id <> auth.uid() AND COALESCE(p.matches_played, 0) = 0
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
    RETURN jsonb_build_object('matches_removed', v_matches_removed, 'guests_removed', v_guests_removed);
END;
$$;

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
    INSERT INTO public.app_releases (id, latest_version_code, min_supported_version_code, latest_version_name, release_notes, download_url, updated_at)
    VALUES ('android', v_latest, v_min, v_name, v_notes, v_url, NOW())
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

-- Verrouillage RLS + permissions RPC
ALTER TABLE public.app_admins ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.app_admins FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.assert_is_admin() FROM PUBLIC, anon, authenticated;

DO $$
DECLARE
    v_fn RECORD;
BEGIN
    FOR v_fn IN
        SELECT n.nspname AS schema_name, p.proname AS func_name, pg_get_function_identity_arguments(p.oid) AS func_args
        FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname = 'public'
          AND p.proname IN (
              'admin_check_status', 'admin_get_overview', 'admin_list_users',
              'admin_create_user', 'admin_update_user', 'admin_delete_user',
              'admin_list_matches', 'admin_close_match', 'admin_kick_match_player',
              'admin_cleanup_database', 'admin_update_app_release'
          )
    LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION %I.%I(%s) FROM PUBLIC, anon', v_fn.schema_name, v_fn.func_name, v_fn.func_args);
        EXECUTE format('GRANT EXECUTE ON FUNCTION %I.%I(%s) TO authenticated', v_fn.schema_name, v_fn.func_name, v_fn.func_args);
    END LOOP;
END $$;

NOTIFY pgrst, 'reload schema';

-- Résultat immédiat visible dans Supabase SQL Editor :
SELECT
    a.email AS admin_email,
    a.user_id AS admin_user_id,
    a.role,
    (u.id IS NOT NULL) AS compte_trouve_dans_auth,
    (u.email_confirmed_at IS NOT NULL) AS email_confirme
FROM public.app_admins a
LEFT JOIN auth.users u ON u.id = a.user_id OR LOWER(u.email) = LOWER(a.email);
