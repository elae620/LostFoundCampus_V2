# LostFound Campus — Version 2

Application Android (Java, Material 3) d'objets perdus et trouvés sur le campus.
Même application que la version 1 (mêmes écrans, même design, même base Supabase, même IA),
réorganisée en **10 Activities** reliées par des **Intent**.

## 1. Les 10 Activities

| # | Activity | Rôle | Volets (ViewFlipper) |
|---|---|---|---|
| 1 | `AuthActivity` (lanceur) | Accès au compte | Connexion · Inscription · Mot de passe oublié |
| 2 | `HomeActivity` | Fil des annonces, filtres, recherche, pagination | — |
| 3 | `PublishActivity` | Publier / modifier une annonce (Spinner des catégories) | — |
| 4 | `PhotoActivity` | Traitement d'une photo | Aperçu · Cadrage · Analyse IA |
| 5 | `LocationPickerActivity` | Choisir un point sur la carte (renvoie le lieu) | — |
| 6 | `DetailActivity` | Détail d'une annonce | — |
| 7 | `MatchesActivity` | Correspondances (score ≥ 60 %) | — |
| 8 | `MessagesActivity` | Liste des conversations | — |
| 9 | `ChatActivity` | Discussion | — |
| 10 | `ProfileActivity` | Mon compte | Mon profil · Modifier le profil |

Les 15 écrans de la V1 tiennent dans 10 Activities : les écrans d'un même parcours
(compte, photo, profil) sont des volets d'un `ViewFlipper`, chacun gardant le layout de la V1.

## 2. Navigation par Intent

```
AuthActivity ──(connexion)──▶ HomeActivity ◀── barre basse ──▶ PublishActivity / MessagesActivity / ProfileActivity
HomeActivity ──▶ DetailActivity ──▶ MatchesActivity ──▶ ChatActivity
                      │                                    ▲
                      └──────────── Contacter ─────────────┘
PublishActivity ──▶ PhotoActivity (résultat) ──▶ retour au formulaire
PublishActivity / DetailActivity ──▶ LocationPickerActivity (résultat : lieu choisi)
```

- **Intent explicite + extras** : chaque Activity fournit `newIntent(...)`
  (ex. `DetailActivity.newIntent(context, id)` → `putExtra("announcement_id", id)`).
- **Résultat** : `registerForActivityResult` + `setResult(RESULT_OK, intent)`
  (lieu choisi sur la carte, fin de l'analyse IA).
- **Intent implicites** : appareil photo (`TakePicture` + `FileProvider`) et sélecteur de photos.
- **Barre basse** : l'Accueil reste en bas de la pile ; « Retour » depuis un onglet ramène à l'Accueil.
- **Déconnexion / session expirée** : `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK` vers `AuthActivity`.

## 3. Organisation du code

| Dossier | Contenu |
|---|---|
| `activities/` | Les 10 Activities |
| `adapters/` | Adapters + ViewHolders des RecyclerView (annonces, mes annonces, correspondances, conversations, messages, miniatures, galerie) |
| `models/` | Données (lues directement depuis le JSON Supabase par Gson) et `Draft`, le brouillon de publication |
| `config/` | `SupabaseConfig` (URL, clé, client Retrofit, jeton) et `SessionStore` (session) |
| `database/` | `SupabaseApi` (toutes les routes) et les dépôts : comptes, annonces, profils, messages, photos |
| `ai/` | IA sur l'appareil : MediaPipe (`efficientdet_lite2`, `efficientnet_lite2`), ML Kit (étiquettes, texte), Palette (couleurs) |
| `views/` | Vues personnalisées : `CropView` (cadrage), `AiScanView` (animation d'analyse) |
| `utils/` | Fonctions réutilisables : dates, couleurs, carte, position, compression, barre basse… |
| `res/layout/` | `activity_*.xml` (Activities), `content_*.xml` (volets), `item_*.xml` (lignes de listes) |

Notions de cours : LinearLayout, RelativeLayout / ConstraintLayout, RecyclerView (Adapter, ViewHolder,
LayoutManager vertical et horizontal), Spinner (catégories), Intent explicites et implicites.

## 4. Configurer et lancer

1. Base Supabase : la même que la version 1 (`supabase/lostfound_schema.sql`, données de démo `supabase/seed_demo.sql`).
2. Copier `local.properties.example` dans `local.properties` et remplir `SUPABASE_URL` et `SUPABASE_PUBLISHABLE_KEY`
   (mêmes valeurs que la V1 ; fichier non versionné).
3. Android Studio : **Sync Project with Gradle Files**, puis **Run**. En ligne de commande : `./gradlew assembleDebug`.

La V2 a son propre identifiant (`com.example.lostfoundcampus_v2`) : elle s'installe à côté de la V1.
