# Publication automatique d'APK vers Supabase (GitHub Actions)

Ce workflow compile automatiquement l'APK Android de **Manhunt GPS**, l'envoie dans votre bucket public Supabase Storage (`app-releases`), puis met à jour la table `public.app_releases` pour déclencher le bandeau ou l'écran de mise à jour dans l'application.

## 1. Prérequis côté Supabase
1. Exécutez `supabase/schema.sql` dans **Supabase Dashboard → SQL Editor → Run** (crée la table `app_releases` et le bucket public `app-releases`).
2. Récupérez dans **Project Settings → Data API / API Keys** (ou via le bouton **Connect**) :
   - **Project URL** (`SUPABASE_URL`) : doit ressembler à `https://<project-ref>.supabase.co` (**pas** `https://supabase.com/dashboard/...` ni `api.supabase.com`).
   - **Publishable / anon key** (`SUPABASE_ANON_KEY`) : clé `sb_publishable_...` ou legacy `anon` (`eyJ...`).
   - **Secret / service_role key** (`SUPABASE_SERVICE_ROLE_KEY`) : clé `sb_secret_...` ou legacy `service_role` (`eyJ...`) — *utilisée uniquement côté GitHub Actions, jamais embarquée dans l'APK*.

## 2. Configurer les Secrets GitHub (une seule fois)
Sur votre dépôt GitHub, ouvrez **Settings → Secrets and variables → Actions → New repository secret** et ajoutez :

| Secret | Obligatoire | Description |
| :--- | :---: | :--- |
| `SUPABASE_URL` | Oui | URL API du projet (`https://<project-ref>.supabase.co`) |
| `SUPABASE_ANON_KEY` | Oui | Clé publique `sb_publishable_...` ou `anon` (injectée dans l'APK) |
| `SUPABASE_SERVICE_ROLE_KEY` | Oui | Clé secrète `sb_secret_...` ou `service_role` (upload Storage + mise à jour `app_releases`) |
| `DEBUG_KEYSTORE_BASE64` | Recommandé | Clé de signature debug en base64 (garde la même signature sur tous vos builds pour installer les MAJ sans désinstaller) |
| `RELEASE_KEYSTORE_BASE64` | Optionnel | Uniquement si vous choisissez `build_type = release` (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Optionnel | Mot de passe du keystore release |
| `KEY_PASSWORD` | Optionnel | Mot de passe de la clé `upload` |

> **Compatibilité des clés Supabase** : le workflow détecte automatiquement si votre `SUPABASE_SERVICE_ROLE_KEY` est une nouvelle clé `sb_secret_...` (envoyée uniquement dans l'en-tête `apikey`) ou une clé legacy JWT `eyJ...` (`apikey` + `Authorization: Bearer`).

> **Astuce signature (zéro outil requis)** :
> - En mode **`debug`** (par défaut) : sans `DEBUG_KEYSTORE_BASE64`, le workflow génère automatiquement un keystore debug et l'exporte dans l'artifact `debug-keystore-base64-for-secret` (conservé 1 jour). Copiez son contenu dans le secret GitHub `DEBUG_KEYSTORE_BASE64`.
> - En mode **`release`** : sans `RELEASE_KEYSTORE_BASE64`, le workflow génère automatiquement `my-upload-key.jks` et exporte l'artifact `release-keystore-for-secrets` (conservé 1 jour) contenant les 3 valeurs à copier dans les secrets GitHub (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`).
> Une fois le secret enregistré, toutes vos prochaines mises à jour auront exactement la même signature (installation par-dessus l'ancienne version sans désinstaller).

## 3. Publier une nouvelle version en 1 clic
1. Allez dans l'onglet **Actions** de votre dépôt GitHub.
2. Sélectionnez **Build & Publish APK to Supabase** puis cliquez sur **Run workflow**.
3. Renseignez si besoin :
   - `version_name` : ex. `1.2` (sinon auto-généré `1.<code>`)
   - `min_supported_version_code` : vide pour une MAJ facultative (bandeau), ou `latest` pour forcer une MAJ obligatoire (écran bloquant)
   - `release_notes` : texte affiché aux joueurs
4. Cliquez sur **Run workflow** : une fois terminé, le nouvel APK est hébergé sur Supabase, la table `app_releases` est mise à jour et **toutes les anciennes versions APK sont automatiquement supprimées du bucket `app-releases`** pour économiser votre stockage.
