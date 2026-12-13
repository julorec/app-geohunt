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
| `DEBUG_KEYSTORE_BASE64` | Oui | Clé de signature fixe unique en base64 (garantit que chaque nouvelle version met à jour l'app sans jamais désinstaller) |

> **Compatibilité des clés Supabase** : le workflow détecte automatiquement si votre `SUPABASE_SERVICE_ROLE_KEY` est une nouvelle clé `sb_secret_...` (envoyée uniquement dans l'en-tête `apikey`) ou une clé legacy JWT `eyJ...` (`apikey` + `Authorization: Bearer`).

> **Garantie mise à jour sans désinstallation** : le workflow utilise **un seul mode de compilation et une seule signature fixe** (`DEBUG_KEYSTORE_BASE64`), vérifie son empreinte SHA-256 à chaque build et bloque volontairement la publication si ce secret venait à manquer après la première version. Aucun mot de passe supplémentaire (`STORE_PASSWORD` / `KEY_PASSWORD`) n'est requis.

## 3. Publication automatique et manuelle
- **Automatique (`push`)** : chaque `push` sur la branche `main` (ou `master`) lance automatiquement le workflow, incrémente la version, publie le nouvel APK sur Supabase et supprime les anciennes versions. Le titre du dernier commit est utilisé comme note de mise à jour.
- **Manuelle (en 1 clic)** :
  1. Allez dans l'onglet **Actions** de votre dépôt GitHub.
  2. Sélectionnez **Build & Publish APK to Supabase** puis cliquez sur **Run workflow**.
  3. Renseignez si besoin :
     - `version_code` : numéro de build logique (ex. `0` pour réinitialiser la numérotation à 0). Laissez vide pour incrémenter automatiquement.
     - `version_name` : ex. `1.5` ou `0.0` (auto-généré sinon)
     - `min_supported_version_code` : vide pour une MAJ facultative (bandeau), ou `latest` pour forcer une MAJ obligatoire (écran bloquant)
     - `release_notes` : texte affiché aux joueurs
  4. Cliquez sur **Run workflow** : une fois terminé, le nouvel APK est hébergé sur Supabase, la table `app_releases` est mise à jour et **toutes les anciennes versions APK sont automatiquement supprimées du bucket `app-releases`** pour économiser votre stockage. Même si vous réinitialisez `version_code` à `0`, l'horodatage serveur `updated_at` et le code système Android monotone garantissent que toutes les anciennes apps détectent et installent la mise à jour sans désinstallation.

