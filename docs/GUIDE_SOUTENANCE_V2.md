# Guide de soutenance — LostFound Campus V2

Abréviations utilisées dans ce document :

- **J** = `app/src/main/java/com/example/lostfoundcampus_v2/`
- **R** = `app/src/main/res/`
- **SQL** = `supabase/lostfound_schema.sql`

---

## 1. Vue d'ensemble : qui appelle qui ?

```
            ┌──────────────┐   Intent    ┌──────────────┐
  Écran  →  │  activities/ │ ──────────▶ │  activities/ │   (une Activity ouvre la suivante)
            └──────┬───────┘             └──────────────┘
                   │ utilise
     ┌─────────────┼───────────────┬──────────────┬─────────────┐
     ▼             ▼               ▼              ▼             ▼
 adapters/     database/          ai/          views/        utils/
 (listes)   (dépôts Supabase)  (analyse photo) (vues dessinées) (outils)
     │             │
     ▼             ▼
  models/  ◀──  config/SupabaseConfig  ──▶  Internet  ──▶  Supabase (Auth, tables, Storage)
 (données)      (connexion, jeton)
```

**Règle à retenir** : une **Activity** affiche un écran (layout XML). Elle demande les données à un
**Repository** (`database/`). Le Repository appelle Supabase grâce à **SupabaseApi** et
**SupabaseConfig** (`config/`). Les réponses JSON deviennent des objets **models/**. Les listes sont
affichées par un **Adapter** (`adapters/`) dans une RecyclerView.

---

## 2. Les fichiers, dossier par dossier

### 2.1 Racine du code (J)

| Fichier | Contenu | Relations |
|---|---|---|
| `App.java` | S'exécute **avant** toutes les Activities. Initialise Supabase et prévoit le retour à la connexion si la session expire. | Appelle `SupabaseConfig.init()`. Ouvre `AuthActivity` si la session expire. Déclaré dans `AndroidManifest.xml` (`android:name=".App"`). |

### 2.2 `activities/` — les 10 écrans

| Fichier | Contenu | Layout | Relations |
|---|---|---|---|
| `AuthActivity` | **Lanceur.** 3 volets dans un ViewFlipper : connexion, inscription, mot de passe oublié. Si une session existe, ouvre directement l'accueil. | `activity_auth` (+ `content_login`, `content_register`, `content_forgot_password`) | `AuthRepository`, `Validators`, `UiUtils`. Ouvre `HomeActivity`. |
| `HomeActivity` | Accueil : fil des annonces, onglets Tous/Perdus/Trouvés, puces de catégories, recherche, pages de 20, bouton Publier. | `activity_home` (+ `content_home`) | `AnnouncementRepository`, `ProfileRepository`, `AnnouncementAdapter`, `BottomNav`. Ouvre `DetailActivity`, `PublishActivity`, `ProfileActivity`. |
| `PublishActivity` | Formulaire publier / modifier : photos, suggestions IA, **Spinner** catégorie, couleur, date, lieu, envoi. | `activity_publish` | `Draft`, `PhotoThumbAdapter`, `AnnouncementPublisher`, `MiniMapController`, `LocationHelper`. Ouvre `PhotoActivity`, `LocationPickerActivity` (avec résultat), puis `DetailActivity`. |
| `PhotoActivity` | 3 volets sur la même photo : aperçu, cadrage, **analyse IA** (animation). Renvoie le résultat au formulaire. | `activity_photo` (+ `content_photo_preview`, `content_crop`, `content_ai_analysis`) | `Draft`, `PhotoAnalyzer` (IA), `CropView`, `AiScanView`, `PhotoCompressor`, `CameraFiles`. |
| `LocationPickerActivity` | Carte plein écran : toucher la carte ou glisser le marqueur, puis « Confirmer ». Renvoie le lieu avec `setResult`. | `activity_location_picker` | `MapHelper`, `LocationHelper`, `CampusLocation`. Appelée par `PublishActivity` et `DetailActivity`. |
| `DetailActivity` | Détail d'une annonce : galerie, infos, mini-carte, auteur, Contacter ou Correspondances. | `activity_detail` | `AnnouncementRepository`, `ProfileRepository`, `PhotoPagerAdapter`, `MiniMapController`. Ouvre `MatchesActivity`, `ChatActivity`, `LocationPickerActivity`. |
| `MatchesActivity` | Correspondances d'une de mes annonces (score ≥ 60 %, calculé par la base). | `activity_matches` | `AnnouncementRepository` (fonction SQL `match_candidates`), `MatchAdapter`. Ouvre `DetailActivity`, `ChatActivity`. |
| `MessagesActivity` | Liste de mes conversations, actualisée toutes les 15 s, avec recherche. | `activity_messages` (+ `content_messages`) | `MessageRepository`, `ConversationAdapter`, `Poller`, `BottomNav`. Ouvre `ChatActivity`. |
| `ChatActivity` | Discussion : bulles, envoi, actualisation toutes les 4 s, brouillon d'introduction. | `activity_chat` | `MessageRepository`, `MessageAdapter`, `Poller`, `IntroMessageTemplate`. Ouvre `DetailActivity` (carte de l'annonce liée). |
| `ProfileActivity` | 2 volets : « Mon profil » (mes annonces, restituée, déconnexion) et « Modifier le profil » (nom, photo, mot de passe). | `activity_profile` (+ `content_profile`, `content_edit_profile`) | `AnnouncementRepository`, `ProfileRepository`, `AuthRepository`, `StorageRepository`, `MyAnnouncementAdapter`. Ouvre `DetailActivity`, `PublishActivity`, `AuthActivity`. |

### 2.3 `adapters/` — les listes (RecyclerView)

Chaque Adapter contient un **ViewHolder** (classe `Holder`) qui garde les vues d'une ligne pour les réutiliser.

| Fichier | Liste affichée | Layout d'une ligne | Utilisé par |
|---|---|---|---|
| `AnnouncementAdapter` | Cartes du fil (photo, badge, date, titre) | `item_announcement` | `HomeActivity` |
| `MyAnnouncementAdapter` | Mes annonces, boutons Modifier / Restituée | `item_my_announcement` | `ProfileActivity` |
| `MatchAdapter` | Correspondances avec barre de score | `item_match` | `MatchesActivity` |
| `ConversationAdapter` | Conversations (avatar, aperçu, point non lu) | `item_conversation` | `MessagesActivity` |
| `MessageAdapter` | Bulles : **2 types de lignes** (`getItemViewType`) | `item_message_sent`, `item_message_received` | `ChatActivity` |
| `PhotoThumbAdapter` | Miniatures horizontales + tuile « Ajouter » | `item_photo_thumb`, `item_add_photo` | `PublishActivity` |
| `PhotoPagerAdapter` | Pages de la galerie (ViewPager2) | `item_photo_page` | `DetailActivity` |

### 2.4 `models/` — les données

| Fichier | Contenu | Relations |
|---|---|---|
| `Announcement` | Une annonce (table `announcements`). Gson remplit les champs grâce à `@SerializedName`. Méthodes `location()`, `eventTime()`… | Utilise `CampusLocation`, `Category`, `AnnouncementType`, `AnnouncementStatus`, `DateUtil`. |
| `AnnouncementType` | Enum LOST / FOUND (Perdu / Trouvé). | `Announcement`, `Draft` |
| `AnnouncementStatus` | Enum ACTIVE / RETURNED / ARCHIVED. | `Announcement`, `UiUtils` (badges) |
| `Category` | Enum des 8 catégories (Téléphones, Clés…). | Spinner de `PublishActivity`, puces de `HomeActivity` |
| `CampusLocation` | Un point (latitude, longitude, précision). **Serializable** : passe dans un Intent. | `LocationPickerActivity` ↔ `PublishActivity` / `DetailActivity` |
| `User` | Un profil (table `profiles`). | `ProfileRepository`, `UiUtils` (avatar) |
| `Conversation` | Une ligne de la liste Messages (fonction `my_conversations`). | `ConversationAdapter` |
| `Message` | Un message (table `messages`) + état d'envoi (en cours, envoyé, échec). | `MessageAdapter`, `ChatActivity` |
| `Match` | Résultat de `match_candidates` : id + score. | `MatchesActivity`, `MatchAdapter` |
| `PhotoAnalysis` | Analyse enregistrée d'une photo (table `photo_analyses`). | `Draft.loadForEdit()` |
| `AuthSession` | Réponse de Supabase Auth (jetons + utilisateur). | `AuthRepository`, `SessionStore` |
| `ImageAnalysis` | Résultat de l'IA pour une photo : étiquettes, texte, couleurs, titre et catégorie proposés. | Créé par `PhotoAnalyzer`, gardé dans `Draft` |
| `DetectedColor` | Une couleur trouvée sur la photo (nom + teinte). | `ImageAnalysis`, puces de couleur |
| `Draft` | **Brouillon unique** de l'annonce en cours (`Draft.current`) : photos, champs, suggestions IA. | Partagé par `PublishActivity` et `PhotoActivity` ; lu par `AnnouncementPublisher` |

### 2.5 `config/` — la configuration Supabase

| Fichier | Contenu | Relations |
|---|---|---|
| `SupabaseConfig` | URL et clé (lues dans `BuildConfig`, venant de `local.properties`), client OkHttp + Retrofit, ajout des en-têtes `apikey` et `Authorization`, rafraîchissement du jeton. | Crée `SupabaseApi`. Contient `SessionStore`. Initialisé par `App`. |
| `SessionStore` | Garde les jetons de connexion dans les SharedPreferences (privées à l'app). | `SupabaseConfig`, `AuthRepository` |

### 2.6 `database/` — l'accès à la base

| Fichier | Contenu | Relations |
|---|---|---|
| `SupabaseApi` | **Interface Retrofit** : toutes les routes (`auth/v1/…`, `rest/v1/…`, `storage/v1/…`). | Créée par `SupabaseConfig`, utilisée par les Repositories |
| `Calls` | Lance un appel en arrière-plan, puis traduit les erreurs en français (« Réseau indisponible »…). | Utilisé par tous les Repositories |
| `ResultCallback` | Interface `onSuccess` / `onError` : la réponse revient à l'Activity. | Toutes les Activities |
| `AuthRepository` | Inscription, connexion, code de mot de passe oublié, changement de mot de passe, déconnexion. | `AuthActivity`, `ProfileActivity` |
| `AnnouncementRepository` | Fil (filtres, recherche, pages), détail, mes annonces, insertion, modification, restituée, lieu, analyses, correspondances. | `HomeActivity`, `DetailActivity`, `MatchesActivity`, `ProfileActivity`, `PublishActivity` |
| `ProfileRepository` | Lire / modifier un profil, avec un petit cache. | `HomeActivity`, `DetailActivity`, `ChatActivity`, `ProfileActivity` |
| `MessageRepository` | Conversations, ouvrir une conversation, messages, envoi, « lu ». | `MessagesActivity`, `ChatActivity` |
| `StorageRepository` | Envoi / suppression des photos (buckets `announcement-photos`, `avatars`), adresse pour Glide. | `AnnouncementPublisher`, `ProfileActivity`, `ImageLoader` |
| `AnnouncementPublisher` | Publication en 3 étapes : 1) compresser et envoyer les photos, 2) enregistrer l'annonce, 3) enregistrer les analyses IA. | Lit `Draft`. Appelle `StorageRepository`, `AnnouncementRepository`. Lancé par `PublishActivity`. |

### 2.7 `ai/` — l'intelligence artificielle (même modèle que la V1)

| Fichier | Contenu | Relations |
|---|---|---|
| `PhotoAnalyzer` | **Chef d'orchestre** de l'analyse. Il appelle MediaPipe, puis ML Kit (étiquettes + texte OCR), puis Palette (couleurs). Il produit un `ImageAnalysis`. | Appelé par `PhotoActivity`. Utilise `ObjectVision`, `ObjectClassifier`, `ColorMatcher`. |
| `ObjectVision` | Modèles **MediaPipe** dans `assets/` : `efficientdet_lite2.tflite` localise l'objet, `efficientnet_lite2.tflite` le classe. | `PhotoAnalyzer`, `VisionLabels` |
| `VisionLabels` | Garde seulement les classes utiles (téléphone, sac…) et leur donne un nom commun. | `ObjectVision` |
| `ObjectClassifier` | Choisit la **catégorie** à partir des étiquettes et du texte lu. Java pur, testé par JUnit. | `PhotoAnalyzer`, test `ObjectClassifierTest` |
| `ColorMatcher` | Couleurs présentes sur la photo (Palette), nommées en français. | `PhotoAnalyzer`, `ColorNames` |

### 2.8 `views/` — vues personnalisées

| Fichier | Contenu | Relations |
|---|---|---|
| `CropView` | Hérite de `View`. Dessine la photo et un cadre (`onDraw`) que l'on déplace au doigt (`onTouchEvent`). | Volet cadrage de `PhotoActivity` (`content_crop`) |
| `AiScanView` | Hérite de `View`. Animation de l'analyse : cadre lumineux et bande de balayage. | Volet analyse de `PhotoActivity` (`content_ai_analysis`) |

### 2.9 `utils/` — outils réutilisables

| Fichier | Rôle |
|---|---|
| `BottomNav` | Barre basse (Accueil, Publier, Messages, Profil) : ouvre l'Activity de l'onglet avec un Intent. |
| `UiUtils` | Badges, avatars, lecture des champs, messages Snackbar, affichage plein écran. |
| `Validators` | Vérifie l'e-mail `@universite.tn` et la longueur du mot de passe. |
| `DateUtil` | Dates en français (« Il y a 3 j », « 24 novembre 2026 ») et conversion des dates SQL. |
| `ColorNames` | Noms de couleurs en français, comparaison et mise en forme. |
| `ImageLoader` | Affiche les photos avec **Glide** (photos Supabase ou locales). |
| `PhotoCompressor` | Redimensionne, redresse et compresse les photos avant l'envoi ou l'analyse. |
| `CameraFiles` | Crée le fichier où l'appareil photo enregistre la photo (FileProvider). |
| `LocationHelper` | Position GPS actuelle. |
| `MapHelper` | Crée les cartes OpenStreetMap (osmdroid). |
| `MiniMapController` | Pilote la petite carte du formulaire et du détail. |
| `Poller` | Interroge le serveur régulièrement (messagerie), avec un délai plus long si le réseau échoue. |
| `IntroMessageTemplate` | Prépare le brouillon du premier message d'une conversation. |
| `AppExecutors` | Fait un travail lourd en arrière-plan, puis revient au fil principal. |
| `InsetsUtil` | Évite que le contenu passe sous la barre d'état ou la barre de navigation. |
| `MotionUtil` | Respecte l'option système « Supprimer les animations ». |

### 2.10 Ressources (R) et autres fichiers

| Fichier / dossier | Contenu |
|---|---|
| `layout/activity_*.xml` | Layout principal de chaque Activity (10 fichiers). |
| `layout/content_*.xml` | Volets inclus avec `<include>` dans un ViewFlipper ou sous la barre basse. |
| `layout/item_*.xml` | Une ligne de liste (RecyclerView) ou du Spinner (`item_spinner_category`). |
| `layout/view_*.xml`, `layout_screen_header.xml` | Morceaux réutilisés : état vide, ligne d'info, mini-carte, en-tête (RelativeLayout). |
| `values/colors.xml`, `styles.xml`, `type.xml`, `dimens.xml` | Design : couleurs, styles, polices, tailles (identiques à la V1). |
| `values/strings.xml` | Tous les textes en français. |
| `values/integers.xml` | Réglages : 5 photos max, seuil de 60 %, délais de la messagerie. |
| `menu/bottom_nav_menu.xml` | Les 4 onglets de la barre basse. |
| `drawable/` | Icônes et fonds (dont `bg_spinner_field.xml` pour le Spinner). |
| `xml/file_paths.xml` | Dossier partagé avec l'appareil photo. |
| `assets/*.tflite` | Les 2 modèles d'IA MediaPipe. |
| `AndroidManifest.xml` | Déclare les 10 Activities, le lanceur, les permissions (Internet, position) et le FileProvider. |
| `app/build.gradle.kts` | Bibliothèques (Retrofit, Glide, osmdroid, ML Kit, MediaPipe…) et copie des clés Supabase dans `BuildConfig`. |
| `local.properties` | URL et clé Supabase (non envoyé sur GitHub). |
| `supabase/lostfound_schema.sql` | Tables, sécurité RLS, triggers et fonctions SQL. |

---

## 3. Scénario d'exécution pour la soutenance

### Étape 1 — Lancer l'application

**À l'écran :** toucher l'icône. La connexion s'affiche (ou l'accueil si une session existe).

| Fichier | Rôle |
|---|---|
| `AndroidManifest.xml` | `intent-filter` MAIN + LAUNCHER : désigne `AuthActivity` |
| J `App.java` | S'exécute en premier : `SupabaseConfig.init()` |
| J `config/SupabaseConfig.java` | Prépare Retrofit avec l'URL et la clé |
| J `config/SessionStore.java` | Cherche une session enregistrée |
| J `activities/AuthActivity.java` | `onCreate()` : session ? → `HomeActivity`, sinon volet connexion |
| R `layout/activity_auth.xml` + `content_login.xml` | ViewFlipper, volet connexion |

**À dire :** « Le lanceur Android démarre AuthActivity grâce à l'intent-filter du Manifest. »

### Étape 2 — Créer un compte / mot de passe oublié (facultatif)

**À l'écran :** « Créer un compte » ou « Mot de passe oublié ? ». Retour revient à la connexion.

| Fichier | Rôle |
|---|---|
| J `activities/AuthActivity.java` | `showPage()` change de volet ; `submitRegister()`, `sendCode()`, `resetPassword()` |
| R `content_register.xml`, `content_forgot_password.xml` | Les volets |
| J `utils/Validators.java` | Vérifie `@universite.tn` et 8 caractères |
| J `database/AuthRepository.java` | `signUp()`, `sendRecoveryCode()`, `resetPassword()` |
| J `database/SupabaseApi.java` | `auth/v1/signup`, `recover`, `verify` |
| SQL trigger `on_auth_user_created` | Crée la ligne `profiles` à l'inscription |

### Étape 3 — Se connecter

**À l'écran :** e-mail + mot de passe → « Se connecter ».

| Fichier | Rôle |
|---|---|
| J `activities/AuthActivity.java` | `attemptLogin()` lit et vérifie les champs |
| J `database/AuthRepository.java` | `signIn()` |
| J `database/SupabaseApi.java` | `POST auth/v1/token?grant_type=password` |
| J `database/Calls.java` | Appel en arrière-plan, erreurs en français |
| J `config/SessionStore.java` | `save()` garde les jetons |
| J `utils/BottomNav.java` | `homeIntent()` : Intent vers `HomeActivity`, pile vidée |

**À dire :** « Après la connexion, un Intent explicite ouvre HomeActivity. Les flags CLEAR_TASK retirent la connexion de la pile. »

### Étape 4 — Consulter l'accueil

**À l'écran :** défiler, choisir « Perdus », une catégorie, rechercher.

| Fichier | Rôle |
|---|---|
| J `activities/HomeActivity.java` | Onglets, puces, recherche, pagination (`loadPage()`) |
| R `activity_home.xml` + `content_home.xml` | LinearLayout : contenu + barre basse |
| J `adapters/AnnouncementAdapter.java` + R `item_announcement.xml` | Une carte par annonce (ViewHolder) |
| J `database/AnnouncementRepository.java` | `feed()` : filtres, recherche, pages de 20 |
| J `models/Announcement.java` | JSON → objet Java (Gson) |
| J `utils/ImageLoader.java` + `database/StorageRepository.java` | Photos avec Glide |

**BDD :** `GET rest/v1/announcements?status=eq.ACTIVE&…` (table `announcements`, politique `announcements_select`).

### Étape 5 — Ouvrir le détail

**À l'écran :** toucher une annonce, faire glisser les photos.

| Fichier | Rôle |
|---|---|
| J `activities/HomeActivity.java` | `openDetail()` → `DetailActivity.newIntent(this, id)` |
| J `activities/DetailActivity.java` | `getIntent().getStringExtra("announcement_id")`, `load()`, `bind()` |
| J `adapters/PhotoPagerAdapter.java` | Galerie ViewPager2 |
| J `utils/MiniMapController.java`, `MapHelper.java` | Mini-carte |
| J `database/ProfileRepository.java` | Carte de l'auteur |

**À dire (question fréquente) :**

```java
Intent intent = new Intent(context, DetailActivity.class);
intent.putExtra("announcement_id", id);   // envoi
startActivity(intent);
// dans DetailActivity :
String id = getIntent().getStringExtra("announcement_id");   // réception
```

### Étape 6 — Publier : ajouter une photo

**À l'écran :** Publier → « Ajouter une photo » → appareil photo ou galerie.

| Fichier | Rôle |
|---|---|
| J `utils/BottomNav.java` | Onglet Publier → `PublishActivity.newIntent(…, LOST)` |
| J `activities/PublishActivity.java` | `launchCamera()`, `launchGallery()` (**Intent implicites**) |
| J `utils/CameraFiles.java` + R `xml/file_paths.xml` + Manifest `FileProvider` | Fichier pour l'appareil photo |
| J `models/Draft.java` | Garde les photos du brouillon |
| J `adapters/PhotoThumbAdapter.java` | Miniatures (RecyclerView horizontal) |

### Étape 7 — Aperçu, cadrage et analyse IA

**À l'écran :** Aperçu → « Cadrer l'objet » → « Analyser cette zone » → animation → retour au formulaire avec les suggestions.

| Fichier | Rôle |
|---|---|
| J `activities/PublishActivity.java` | `photoScreen.launch(PhotoActivity.newIntent(…))` |
| J `activities/PhotoActivity.java` | `open()` change de volet ; `startAnalysis()` ; `setResult(RESULT_OK)` |
| R `activity_photo.xml` + 3 `content_*` | ViewFlipper : aperçu, cadrage, analyse |
| J `views/CropView.java` | Cadre réglable (`onDraw`, `onTouchEvent`) |
| J `views/AiScanView.java` | Animation de l'analyse |
| J `ai/PhotoAnalyzer.java` | Lance toute l'analyse |
| J `ai/ObjectVision.java` + `assets/*.tflite` | MediaPipe : localise et classe l'objet |
| J `ai/ObjectClassifier.java`, `ColorMatcher.java` | Catégorie et couleurs |
| J `models/ImageAnalysis.java`, `Draft.java` | `applyBestSuggestions()` remplit titre, catégorie, couleur |

**À dire :** « L'IA tourne sur le téléphone, sans Internet. Ses résultats sont des suggestions, marquées "Suggestion IA : à vérifier". »

### Étape 8 — Remplir le formulaire et publier

**À l'écran :** catégorie (Spinner), couleur, date, lieu sur la carte → « Publier l'annonce ».

| Fichier | Rôle |
|---|---|
| J `activities/PublishActivity.java` | `setUpFields()` (Spinner + ArrayAdapter), `openDatePicker()`, `submit()` |
| R `item_spinner_category.xml`, `drawable/bg_spinner_field.xml` | Apparence du Spinner |
| J `activities/LocationPickerActivity.java` | Carte ; renvoie `CampusLocation` avec `setResult()` |
| J `database/AnnouncementPublisher.java` | Photos → annonce → analyses |
| J `utils/PhotoCompressor.java` | Compression JPEG |
| J `database/StorageRepository.java` | Bucket `announcement-photos` |
| J `database/AnnouncementRepository.java` | `insert()`, `replaceAnalyses()` |

**BDD :** Storage, puis `announcements`, puis `photo_analyses`. Contrôles : trigger `announcements_guard`, politique `announcements_insert_own`.
Ensuite, `DetailActivity` remplace le formulaire (`startActivity` + `finish()`).

### Étape 9 — Voir les correspondances

**À l'écran :** Profil → une annonce → « Voir les correspondances ».

| Fichier | Rôle |
|---|---|
| J `activities/ProfileActivity.java` + `adapters/MyAnnouncementAdapter.java` | Mes annonces |
| J `activities/DetailActivity.java` | Bouton réservé à l'auteur → `MatchesActivity.newIntent()` |
| J `activities/MatchesActivity.java` + `adapters/MatchAdapter.java` | Liste et barre de score |
| J `database/AnnouncementRepository.java` | `matches()` puis `byIds()` |
| SQL fonction `match_candidates` | Calcule le score sur 100 |

### Étape 10 — Contacter et discuter

**À l'écran :** « Contacter » → écrire un message → envoyer.

| Fichier | Rôle |
|---|---|
| J `activities/ChatActivity.java` | `openWithAuthor()`, `send()`, `poll()` |
| J `adapters/MessageAdapter.java` | Bulles envoyées / reçues (2 types de lignes) |
| J `utils/Poller.java` | Actualisation toutes les 4 s |
| J `utils/IntroMessageTemplate.java` | Brouillon du premier message |
| J `database/MessageRepository.java` | `open()`, `messagesAfter()`, `send()`, `markRead()` |
| J `activities/MessagesActivity.java` + `adapters/ConversationAdapter.java` | Liste des conversations |

**BDD :** fonctions `open_conversation`, `my_conversations`, `mark_conversation_read` ; tables `conversations`, `messages` ; trigger `messages_after_insert`.

### Étape 11 — Modifier le profil, marquer « restituée »

| Fichier | Rôle |
|---|---|
| J `activities/ProfileActivity.java` | Volets profil / modification ; `confirmReturned()`, `saveProfile()`, `changePassword()` |
| R `content_profile.xml`, `content_edit_profile.xml` | Les 2 volets |
| J `database/AnnouncementRepository.java` | `markReturned()` : statut RETURNED (l'annonce sort du fil) |
| J `database/ProfileRepository.java`, `StorageRepository.java` | Nom et photo (bucket `avatars`) |

### Étape 12 — Se déconnecter

| Fichier | Rôle |
|---|---|
| J `activities/ProfileActivity.java` | `confirmLogout()` |
| J `database/AuthRepository.java` | `signOut()` efface la session |
| Intent + `FLAG_ACTIVITY_CLEAR_TASK` | Retour à `AuthActivity`, pile vide |

---

## 4. Questions probables et réponses courtes

| Question | Réponse |
|---|---|
| Combien d'Activities ? | 10, toutes déclarées dans `AndroidManifest.xml`. |
| Comment tenir 15 écrans dans 10 Activities ? | Les écrans d'un même parcours sont des **volets d'un ViewFlipper** : compte (3), photo (3), profil (2). Chaque volet garde son layout de la V1. |
| Intent explicite ou implicite ? | Explicite : on nomme la classe (`new Intent(this, DetailActivity.class)`). Implicite : on demande une action (prendre une photo, choisir une image). |
| Comment passer des données ? | `putExtra()` / `getStringExtra()`. Un objet comme `CampusLocation` est **Serializable**. |
| Comment récupérer un résultat ? | `registerForActivityResult()` dans l'appelant, puis `setResult(RESULT_OK, intent)` et `finish()` dans l'Activity ouverte. |
| Pourquoi `Draft` ? | Le brouillon est partagé entre `PublishActivity` et `PhotoActivity`, et contient des photos et des analyses. Un objet unique est plus simple que de tout mettre dans des Intent. |
| Rôle de l'Adapter, du ViewHolder, du LayoutManager ? | L'Adapter relie les données aux lignes. Le ViewHolder garde les vues d'une ligne pour les réutiliser. Le LayoutManager dispose les lignes (vertical, ou horizontal pour les miniatures). |
| Où est le Spinner ? | Catégorie dans `PublishActivity` : `ArrayAdapter` + `item_spinner_category.xml`. |
| Quels layouts ? | LinearLayout (`activity_home`, `content_crop`), RelativeLayout (`layout_screen_header`), ConstraintLayout (`activity_publish`, `activity_chat`), plus FrameLayout et ViewFlipper. |
| Où est la configuration de la base ? | `config/SupabaseConfig.java` (URL et clé lues dans `local.properties` via `BuildConfig`). |
| Comment JSON devient objet Java ? | Gson, avec `@SerializedName("author_id")` sur les champs des `models/`. |
| Pourquoi Supabase et pas SQLite ? | Les annonces doivent être partagées entre tous les téléphones. |
| Qu'est-ce que la RLS ? | Des règles par ligne dans la base : seul l'auteur peut modifier son annonce. |
| Quelle IA ? | La même que la V1 : MediaPipe (EfficientDet-Lite2, EfficientNet-Lite2), ML Kit (étiquettes, texte), Palette (couleurs), tout sur le téléphone. |
| Vue personnalisée ? | `CropView` et `AiScanView` héritent de `View` et redéfinissent `onDraw()`. |
