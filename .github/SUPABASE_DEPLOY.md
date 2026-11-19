# Publication automatique d'APK vers Supabase (GitHub Actions)

Ce workflow compile automatiquement l'APK Android de **Manhunt GPS**, l'envoie dans votre bucket public Supabase Storage (`app-releases`), puis met à jour la table `public.app_releases` pour déclencher le bandeau ou l'écran de mise à jour dans l'application.

## 1. Prérequis côté Supabase
1. Exécutez `supabase/schema.sql` dans **Supabase Dashboard → SQL Editor → Run** (crée la table `app_releases` et le bucket public `app-releases`).
2. Récupérez dans **Project Settings → API** :
   - **Project URL** (`SUPABASE_URL`)
   - **anon public key** (`SUPABASE_ANON_KEY`)
   - **service_role secret key** (`SUPABASE_SERVICE_ROLE_KEY`) — *utilisée uniquement côté GitHub Actions, jamais dans l'APK*.

## 2. Configurer les Secrets GitHub (une seule fois)
Sur votre dépôt GitHub, ouvrez **Settings → Secrets and variables → Actions → New repository secret** et ajoutez :

| Secret | Obligatoire | Description |
| :--- | :---: | :--- |
| `SUPABASE_URL` | Oui | URL de votre projet (`https://xxxx.supabase.co`) |
| `SUPABASE_ANON_KEY` | Oui | Clé publique `anon` (injectée dans l'APK) |
| `SUPABASE_SERVICE_ROLE_KEY` | Oui | Clé `service_role` (upload Storage + mise à jour `app_releases`) |
| `RELEASE_KEYSTORE_BASE64` | Optionnel | Uniquement si vous choisissez `build_type = release` (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Optionnel | Mot de passe du keystore release |
| `KEY_PASSWORD` | Optionnel | Mot de passe de la clé `upload` |

> **Astuce** : en laissant `build_type = debug` (valeur par défaut), le workflow utilise automatiquement la clé `debug.keystore.base64` du projet — la même signature que les APK exportés depuis AI Studio. Vos joueurs peuvent ainsi installer les mises à jour par-dessus l'app existante sans désinstaller.

## 3. Publier une nouvelle version en 1 clic
1. Allez dans l'onglet **Actions** de votre dépôt GitHub.
2. Sélectionnez **Build & Publish APK to Supabase** puis cliquez sur **Run workflow**.
3. Renseignez si besoin :
   - `version_name` : ex. `1.2` (sinon auto-généré `1.<code >`)
   - `min_supported_version_code` : vide pour une MAJ facultative (bandeau), ou `latest` pour forcer une MAJ obligatoire (écran bloquant)
   - `release_notes` : texte affiché aux joueurs
4. Cliquez sur **Run workflow** : une fois terminé, l'APK est hébergé sur Supabase et tous les joueurs voient la mise à jour directement dans l'application.
