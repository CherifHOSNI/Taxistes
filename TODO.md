# TODO — remarques et points d'attention

Liste tenue à jour au fil des phases. Cocher une ligne quand elle est traitée, avec le commit qui la règle.
Référence des sections (§) : le plan d'architecture (`~/.claude/plans/we-arge-going-to-wild-forest.md`).

## 🔴 À traiter avant toute mise en ligne publique

- [ ] **Seuil d'affichage des taxis (§9.12) désactivé pour l'instant** (décision du 2026-10-30) : le code est en
      place (SQL dans `TaxiStatsRepository`, recherche et classement), mais les valeurs par défaut sont 1 signalement
      et 0 appareil. À réactiver plus tard avec `TAXISTES_TAXIS_MIN_REPORTS=3` et
      `TAXISTES_TAXIS_MIN_DISTINCT_DEVICES=2`, puis remettre la phrase de méthode de l'accueil (`home.method`). Les
      tests d'intégration tournent déjà avec 3 et 2.
- [x] **Effacement de compte incomplet côté vie privée** (Phase 12) : `DELETE /me` met aussi `anon_install_hash` à
      NULL sur les signalements du compte (`ReportRepository.forgetInstallHashes`), qui ne sont plus reliables entre eux.
- [x] **Durées de conservation** (Phase 7, `ReportRetentionJob`, chaque nuit) : `WITHDRAWN` et `REMOVED` effacés
      30 jours après la décision ; après 12 mois, `anon_install_hash` et texte libre effacés. Les taxis ne sont
      jamais supprimés. `HIDDEN` reste conservé (décision réversible). Effet de bord : un vieux signalement anonyme ne
      compte plus comme appareil distinct pour le seuil §9.12.
- [ ] **Classement public des « plus signalés »** (accueil) : on garde l'affichage public des plaques (décision du
      2026-10-30), le risque juridique sera traité plus tard. Nommer publiquement les pires plaques, surtout sans le
      seuil §9.12, augmente le risque de diffamation : à faire valider par le juriste avec le reste (ci-dessous).
- [x] **Attestation des appareils (§9.10)** : fait en Phase 6 (paquet `attestation`) sur `POST /reports`,
      `POST /auth/device/register` et `POST /reports/{id}/flag`. Reste avant la mise en ligne :
  - créer le projet Google Cloud lié à Play Console, son compte de service (`TAXISTES_PLAY_SERVICE_ACCOUNT_JSON`),
    et demander l'augmentation du quota (~10 000 appels/jour par défaut) ;
  - renseigner `TAXISTES_APPLE_APP_ID` (`<team id>.tn.taxistes.app`) une fois l'équipe de signature créée ;
  - créer le site Turnstile (`TAXISTES_TURNSTILE_SECRET`, `TURNSTILE_SITE_KEY` côté web) ;
  - le profil `prod` refuse de démarrer sans `required=true` et sans ces trois vérificateurs.
- [ ] **Juridique** :
  - relecture par un juriste de l'exposition publique des plaques (loi organique 2004-63, diffamation) ;
  - déclaration INPDP ;
  - formulaire de droit de réponse et de contestation (§9.13) ;
  - note publique sur ce que l'attestation Play Integrity révèle à Google.
  - texte « Vos droits » (Phase 9, brouillon du 2026-10-31) : le faire relire, corriger
    `backend/src/main/resources/content/rights.{fr,en,ar-TN}.json`, y passer `provisional` à `false`, puis
    publier la page en production avec `TAXISTES_RIGHTS_PUBLISHED=true` (elle y répond 404 d'ici là).
- [ ] **Relire la liste d'insultes des pseudonymes, surtout le derja** (`backend/src/main/resources/moderation/insults.txt`) :
      les pseudonymes sont publics (affichés sur les signalements depuis le 2026-10-30). Compléter les insultes en
      derja (arabizi et écriture arabe), retirer les mots trop larges qui bloqueraient des noms innocents, et ajouter
      un exemple au test `PseudonymsTest` pour chaque cas. Une ligne `=mot` ne bloque que le mot isolé. Les noms déjà
      enregistrés sont revérifiés au redémarrage (`CustomPseudonymCleanup`).
- [ ] **Pseudonyme public sur les signalements** (décision du 2026-10-30) : n'importe qui peut relier tous les
      signalements d'un même compte, et donc ses trajets habituels. Le dire clairement sur la page
      « Confidentialité », et décider s'il faut proposer de signaler sans afficher son pseudonyme.
- [x] **Licence** (Phase 12) : fichier `LICENSE` (texte officiel AGPL v3), comme l'annonce l'OpenAPI.
- [x] **Tuiles de carte auto-hébergées (§4)** (Phase 12) : servies par `infra/prod` (`/tiles/` du nginx web), lues
      par les builds release Android et iOS (`https://taxistes.tn/tiles/styles/{lang}.json`, `pmtiles://` vérifié sur
      émulateur et simulateur), texte « Pas de pisteurs » mis à jour. Les builds debug gardent OpenFreeMap. Reste :
      construire les tuiles avec `TILES_URL=https://<domaine>/tiles` sur le serveur.
- [x] **Secrets de production** : depuis la revue du 2026-10-30 (`docs/security-review.md`), le profil `prod` refuse
      de démarrer sans `TAXISTES_PEPPER`, `TAXISTES_JWT_JWK`, `TAXISTES_EMAIL_KEY`, un vrai mot de passe de base, des
      origines CORS en https et `TAXISTES_TRUST_PROXY=true` ; Swagger est coupé.
- [x] **Frontal TLS (déploiement VPS)** (Phase 12, `infra/prod`, essayé en local le 2026-11-03) : Caddy (HSTS, aucune
      adresse ni en-tête ni query string dans ses logs), `set_real_ip_from` dans le nginx du web, `ADMIN_ALLOW` pour
      `/api/v1/admin/**`, sauvegardes `age` + `rclone` (`backup.sh`), test k6 des limites (`infra/load`). Reste :
      louer le VPS, les DNS, et choisir où copier les sauvegardes.

- [ ] **Preuves (Phase 14)** : avant la mise en ligne,
  - louer le stockage S3 à part (Garage sur un autre serveur, ou un fournisseur compatible S3), créer le bucket et une
    clé limitée à ce bucket, renseigner `TAXISTES_EVIDENCE_S3_*` et `TAXISTES_EVIDENCE_KEY`. Sans eux l'API démarre,
    mais les preuves sont désactivées (aucun droit d'envoi, 503 `evidence.disabled`). Prévoir la sauvegarde du
    bucket chez le fournisseur (`backup.sh` ne copie que la base, qui contient les clés des fichiers) ;
  - les fichiers sont gardés tels quels avec leurs métadonnées (date, position GPS, appareil) et leur empreinte
    SHA-256 (décision du 2026-11-03) : la position peut être celle du passager, plus précise que le point du
    signalement. Faire valider par le juriste qui peut obtenir un compte « vérifié », ce qu'il voit (métadonnées
    comprises), la durée de conservation (12 mois) et la mention dans la page « Confidentialité » ;
  - la validation de chaque fichier par un modérateur est coupée en développement
    (`TAXISTES_EVIDENCE_REQUIRE_REVIEW=false`) et active en production (`application-prod.yml`) ;
  - les photos et vidéos peuvent montrer d'autres personnes : les modérateurs refusent ces fichiers (pas de floutage
    automatique) ;
  - aucun fichier n'est modifié, donc les PDF gardent leurs scripts éventuels : ils sont servis en téléchargement
    avec `Content-Security-Policy: sandbox`. Ajouter ClamAV si des comptes vérifiés externes les ouvrent souvent ;
  - le sélecteur de photos d'Android peut retirer la position GPS des photos : l'app demande l'accès à la position
    des médias, mais ce n'est pas garanti sur toutes les versions ;
  - aucun quota global d'espace : les envois sont bornés par les limites de signalements (20/h par adresse) × 3 fichiers.

## 🟠 Évolutions déjà décidées, pas encore codées

- [x] **Trois modes de localisation (§9.1–9.8)** : fait en Phase 4 (backend V5/V5_1/V5_2, web, Android).
- [ ] **Carte par zone sur le web** (§9.5) : Android ombre les zones avec `/stats/areas`, le web n'affiche que
      les points et la densité. Le web n'a pas le bundle (2,6 Mo) : prévoir un endpoint GeoJSON simplifié, ou
      charger le bundle à la demande.
- [ ] **Gazetteer incomplet** : 338 municipalités sur ~350 et ~310 quartiers seulement (OSM, surtout le Grand
      Tunis). Compléter dans OSM ou avec data.gov.tn, puis relancer `infra/gazetteer/build.sh`.
- [x] **Outbox hors ligne Android** (§9.10) : fait (`data/Outbox.kt`, WorkManager, jeton demandé à l'envoi).
      Reste : l'outbox n'est pas visible dans l'app (pas de liste « en attente d'envoi »).
- [ ] **`GET /taxis/{id}/reports`** (§9.12) : liste paginée et anonymisée (type, jour, zone).
- [ ] **Profils de chauffeur (§9.13)** : descripteurs uniquement, file de modération. Prochaine migration libre :
      `V13` (V11 = types de véhicule, V12 = bagages, course gratuite, PMR).
- [x] **Louages et taxis collectifs, étape 1** (Phase 12, V11) : chaque signalement porte un type de véhicule (taxi,
      taxi collectif, louage), celui d'un véhicule est celui que donnent la plupart de ses signalements, et trois
      problèmes propres (prix au-dessus du tarif, surnombre, déposé avant la destination). Le compteur et le refus
      de destination ne valent que pour le taxi. `/incident-types` répond TAXI par défaut pour les anciennes apps.
      Reste (étape 2, seulement s'il y a de la demande) : lignes et stations de louage, filtre par véhicule sur la
      carte et dans le classement.
- [x] **Apps natives alignées sur la Phase 7** (2026-10-30, Android et iOS) : accueil sur le classement, mode
      « saluer un bon taxi » (plaque ou numéro obligatoire), types `polarity=ALL`, équilibre positif / négatif sur la
      fiche taxi, bouton « retirer » masqué après 30 jours. Le toucher d'un point ouvre déjà la fiche du signalement.
      Les builds release lisent les tuiles auto-hébergées depuis la Phase 12.
- [x] **Signalement de contenus par les utilisateurs** (`POST /reports/{id}/flag`) : fait en Phase 6 (backend et
      web). Trois comptes distincts masquent un signalement jusqu'à décision (`TAXISTES_MODERATION_AUTO_HIDE_FLAGS`),
      sauf si un modérateur l'a déjà gardé. Apps Android et iOS faites en Phase 12 (formulaire sur la fiche d'un
      signalement, comptes connectés seulement, chemin attesté comme un signalement).
- [x] **Comptes staff et modération** : faits en Phase 6 (paquet `moderation`, web `/admin`). Reste :
  - CRUD des types d'incident (`/admin/incident-types`) et file des profils de chauffeur (avec §9.13) ;
  - pas de jeton de rafraîchissement staff (2 h, puis reconnexion) : à revoir si c'est gênant à l'usage ;
  - le premier admin se crée avec `TAXISTES_BOOTSTRAP_ADMIN_EMAIL` ; son lien d'activation apparaît une fois dans les logs.

- [x] **Fiabilité des signalements** (2026-10-30) : niveau LOW / MEDIUM / HIGH (vue `report_reliability`, V9) à
      partir d'un e-mail vérifié, d'une pièce d'identité déclarée (CIN ou carte étudiant, numéro haché seulement) et du
      recoupement (même taxi, même type, 30 jours). Badge sur la fiche, pondération 1/2/3 de la fiche taxi et du
      classement. Web, Android (avec ajout de l'e-mail vérifié, absent jusqu'ici) et iOS. Reste :
  - **téléphone vérifié par SMS** (phase suivante) : fournisseur SMS à choisir, stocker seulement un hash ;
  - la pièce d'identité est **déclarée, pas vérifiée** : n'importe quel numéro à 8 chiffres passe ;
  - recalcul à la lecture : la vue coûte ~2 s sur 100 000 signalements pour le classement (fait en tâche de fond),
    quelques ms pour une fiche. Matérialiser si le volume grossit ;
  - le profil iOS connecté (section fiabilité) n'a pas été vu sur simulateur, seulement compilé et testé en unitaire.

- [x] **Phase 8, coordonnées dans le texte libre** (2026-10-30) : numéros (téléphone, CIN), e-mails, liens et
      `@comptes` sont remplacés avant l'enregistrement (`privacy/PersonalData`, descriptions et commentaires de flag),
      l'app prévient son utilisateur (`maskedData`), et les textes déjà enregistrés sont masqués au démarrage
      (`PersonalDataBackfill`). Les prénoms sont seulement surlignés pour les modérateurs. Reste :
  - faire relire et compléter `moderation/first-names.txt` (prénoms tunisiens, graphies arabizi et arabes) ;
  - le comptage `maskedData` n'est pas affiché pour un signalement envoyé plus tard par l'outbox (Android, iOS).
- [x] **Phase 8, accessibilité** (2026-10-30) : audits automatiques sur les trois clients (`docs/accessibility.md`),
      palette assombrie (`muted` `#4B5563`, `good` `#0369A1`). Web (axe), Android (ATF strict) et iOS passent. Reste :
  - iOS : l'audit passe depuis la partie 2, avec des exceptions vérifiées sur capture (`docs/accessibility.md`).
    Le gris secondaire est passé à `#4B5563` sur les trois clients (décision du 2026-10-30) ;
  - iOS : le message « Choisissez un type d'incident » s'affiche avant que l'utilisateur ait essayé de continuer ;
  - iOS (constaté le 2026-11-03, déjà présent en Phase 11) : l'audit dépend des données. Avec une base vide, contraste
    insuffisant sur « Saluer un bon taxi » (accueil) et sur le bouton « Rechercher » désactivé ; avec les 100 000
    signalements de démo, « texte coupé » sur l'onglet carte (bandeau « Plus de 500 signalements », recherche,
    « Incidents récents »). À corriger, puis fixer le jeu de données des tests UI ;
  - le mode sombre n'est audité nulle part ;
  - les vérifications manuelles (TalkBack, VoiceOver, clavier) n'ont pas encore été faites ;
  - les audits web, Android et iOS ne tournent pas en CI (même cause que les autres tests e2e).

## 🟡 Dette technique et robustesse

- [ ] **Carte avec beaucoup de données** : `GET /reports` renvoie au plus 500 points (les plus récents). Avec le jeu
      de démonstration (100 000), la vue Tunisie entière ne montre donc qu'un échantillon et les nombres des
      groupes sont faux. Regrouper côté serveur (par case de grille selon le zoom), ou passer en densité au-dessous
      d'un zoom donné.
- [ ] **Classement : premier calcul lent** (~2 s sur 100 000 signalements, puis 5 min de cache). Le recalculer en
      tâche de fond plutôt qu'à la première requête.
- [ ] **Tests e2e sensibles au délai** avec la base de démonstration : sur une machine chargée, une réponse dépasse
      parfois les 5 s d'attente de Playwright (`rtl.spec.ts`). Rejouer sur une base plus petite ou allonger l'attente.

- [ ] **Compteur `taxi.report_count`** : il compte les signalements `PENDING` et `PUBLISHED`. Depuis la Phase 6,
      les décisions de modération le tiennent à jour, mais les lignes antérieures n'ont jamais été recalculées.
      Le recalculer une fois, ou le supprimer puisqu'il ne sert qu'au tri.
- [ ] **Course possible sur le pseudonyme** : `AppUserRepository.allocatePseudonym` vérifie puis insère. Deux
      inscriptions simultanées tirant le même pseudonyme donnent un 500 (très rare). Rattraper la violation
      d'unicité et réessayer.
- [ ] **Jeton expiré envoyé sur `/auth/*`** : si un client envoie un `Authorization` expiré sur
      `/auth/refresh` ou `/auth/device/login`, il reçoit un 401. Soit ignorer le bearer sur ces routes, soit le
      documenter pour les clients.
- [ ] **Rate limiting en mémoire** (`RateLimitFilter`) : il ne fonctionne que sur une seule instance. Passer à
      Bucket4j avec un backend partagé avant de lancer plusieurs instances.
- [ ] **Abus de `/auth/recover/email`** : la seule protection est le plafond par IP, plus 60 s entre deux
      envois pour une même adresse. Envisager un plafond quotidien par adresse.
- [ ] **Rotation des clés impossible** :
  - JWT : une seule clé, pas de `kid` multiple ni de JWKS ;
  - e-mail : pas de version de clé dans le chiffré ;
  - pepper : le changer invalide tous les hashes (codes de récupération, e-mails, installations).
  Prévoir un identifiant de version.
- [ ] **`ActiveDeviceTokenValidator`** fait une requête SQL par appel authentifié. Ajouter un cache court si
      la charge le justifie.
- [ ] **`api/openapi.yaml` est copié à la main** depuis `backend/target/`. Ajouter à la CI une vérification
      qui échoue si les deux fichiers diffèrent. (Côté web, la CI vérifie déjà que `schema.d.ts` correspond
      à `api/openapi.yaml`.)
- [x] **Réponses 200 absentes du contrat** (réglé en Phase 4 par `ContractCustomizer` : erreurs typées
      `Problem`, 200 ajoutées, 204/304 sans corps) : les endpoints qui déclarent seulement leurs erreurs
      (`/reports/{id}`, `/auth/refresh`, `/auth/device/login`, `/auth/recover`, `/me/recovery/email/confirm`)
      n'ont pas de réponse 200 typée dans l'OpenAPI, et les réponses d'erreur y sont typées avec le schéma de
      succès. Le web contourne en utilisant `components.schemas` ; les clients natifs générés en souffriront.
- [ ] **Tests e2e web absents de la CI** : `npm run e2e` (Playwright) ne tourne qu'en local, contre un
      backend lancé avec `TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP=1000`. Ajouter un job avec PostGIS + backend.
- [x] **Web, signalements toujours `PENDING`** (Phase 6) : seuls les signalements attestés par une app sont publiés
      directement. Un signalement web (ou sans attestation hors production) attend un modérateur.
- [ ] **Web, plusieurs onglets** : la rotation du jeton de rafraîchissement relit IndexedDB avant chaque
      renouvellement, mais deux onglets qui renouvellent exactement en même temps peuvent déclencher la
      détection de réutilisation. Le client retombe alors sur une signature de challenge (pas de perte de
      session), au prix d'une requête de plus. Un `BroadcastChannel` ou un verrou Web Locks réglerait ça.
- [ ] **iOS, App Attest** : vérifié côté serveur depuis la Phase 6. Reste côté app :
  - sur un 403 `attestation.unknownKey`, oublier la clé (`AppAttestor`) pour en attester une nouvelle. Aujourd'hui
    l'app ne le fait que sur `DCError.invalidKey` : si la première écriture échoue avant vérification (400), l'app
    se croit attestée et reste bloquée ;
  - équipe de signature et entitlement `production` avant TestFlight.
- [ ] **Clés App Attest jamais purgées** (`app_attest_key`) : ajouter une purge des clés inutilisées depuis longtemps.
- [ ] **Turnstile est un tiers** : le widget charge un script Cloudflare sur les pages qui écrivent (CSP mise à jour).
      Le dire sur la page « Confidentialité » et dans la note publique sur l'attestation.
- [ ] **Champs de réponse tous optionnels dans le contrat** : les records Java ne déclarent pas `required`,
      donc les modèles Kotlin générés sont tous nullables (`code: String?`). Marquer les champs toujours
      présents (`@Schema(requiredMode = REQUIRED)` ou un `ContractCustomizer`).
- [ ] **Android, tests instrumentés hors CI** : ils demandent un émulateur et un backend. Ajouter un job avec
      émulateur (`reactivecircus/android-emulator-runner`) et le backend en service.
- [ ] **iOS, tests UI et d'intégration hors CI** : ils demandent un backend (`TEST_RUNNER_TAXISTES_IT_BASE_URL`)
      et un runner macOS avec Xcode. Ajouter un job macOS.
- [x] **`HEAD /api/v1/areas/bundle` répond 401** (autorisé en Phase 4) alors que `GET` est public (constaté depuis l'app iOS) :
      autoriser `HEAD` dans `SecurityConfig`, ou l'ignorer.
- [ ] **CI** :
  - passer `actions/checkout`, `actions/setup-java` et `actions/upload-artifact` en v5 (Node 20 déprécié) ;
  - `ubuntu-latest` bascule vers Ubuntu 26.

- [ ] **SMTP vide** : Compose passe `SPRING_MAIL_HOST=` quand le réglage est vide. Depuis la Phase 12 le backend le
      traite comme absent (`MailConfig`) et le health check ne dépend plus du SMTP. Toute autre variable
      optionnelle lue par Spring Boot lui-même pourrait avoir le même piège.

## 🔵 Pièges connus (à garder en tête en codant)

- **Jackson 3 / Spring Boot 4** : un champ JSON absent pour un type primitif (`boolean`, `int`) dans un record
  de requête donne un 400. Utiliser les wrappers (`Boolean`, `Integer`).
- **Messages i18n** : `spring.messages.always-use-message-format=true`. Toute apostrophe doit être doublée
  (`''`) dans **les trois** fichiers `messages*.properties`, anglais compris (`can''t`).
- **Tests d'intégration en local** : sans Docker ils sont ignorés sans échouer, donc « BUILD SUCCESS » seul
  ne prouve rien. Avec Colima :
  `export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock" TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.
  Envisager un `~/.testcontainers.properties` ou un script pour ne plus avoir à l'exporter.
- **Flyway** : ne jamais modifier une migration déjà poussée (V1 à V4). Toujours en ajouter une nouvelle.
- **CSP du web** (`web/nginx/security-headers.inc.template`) : `script-src 'self'` sans `unsafe-inline`.
  C'est pour ça que `inlineCritical` est désactivé dans `angular.json` (Beasties ajoute un script inline).
  Les `add_header` nginx ne s'héritent pas dans une `location` qui en déclare : toujours inclure le fichier.
- **MapLibre 6** cherche son worker à côté de son module, ce que le bundler casse : il est copié dans
  `maplibre/` (`angular.json`) et fixé par `setWorkerUrl`. nginx doit le servir en `text/javascript`.
- **Proxy `/api`** : nginx efface l'en-tête `Origin`, sinon Spring compare l'origine à l'hôte relayé et
  refuse les écritures en 403.
- **Locales Angular** : toute nouvelle langue doit être enregistrée dans `web/src/main.ts`
  (`registerLocaleData`), sinon le `DatePipe` lève une erreur et casse le rendu.
- **iOS** : le `.xcodeproj` est généré par XcodeGen (`ios/project.yml`), ne jamais le modifier à la main.
  Swift 6 avec isolation `MainActor` par défaut : les modèles et la géométrie sont marqués `nonisolated`.
  L'app embarque `api/gazetteer-bundle.json`, et ses tests rejouent `api/area-lookup-fixture.json` : régénérer les
  deux avec `GazetteerExportIT` à chaque nouvelle version des données.
- **Android** : Gradle/AGP ne tournent pas sur le JDK 27, utiliser `openjdk@21` (`JAVA_HOME`). Le client API
  est régénéré à chaque build depuis `api/openapi.yaml` : un champ `Map<String, Object>` dans un DTO casse le
  plugin kotlinx.serialization (d'où `ReportFeatureProperties`). Dans un commentaire KDoc, `/*` ouvre un
  commentaire imbriqué en Kotlin.
- **Gazetteer** : COD-AB utilise les codes INS, pas l'ISO (INS `TN15` = Nabeul = ISO `TN-21`) ; `build.sql`
  fait la correspondance. `ST_DistanceSphere` utilise R = 6 371 008,8 m : les apps doivent prendre le même rayon.
- **Liste des pseudonymes** (`Pseudonyms`) : on peut ajouter des mots, jamais en retirer, sinon les pseudonymes
  déjà attribués ne s'affichent plus.

## ⚪ Décisions encore ouvertes

- [ ] Hébergement (tout est conteneurisé et 12-factor en attendant).
- [ ] Fournisseur SMTP pour la récupération par e-mail. Sans SMTP, l'endpoint répond 503.
- [ ] Remontée des crashs dans les apps (sans tracker tiers ?).
- [ ] Derja : écriture arabe seulement, ou aussi l'arabizi ?
- [ ] Visibilité du dépôt GitHub (privé aujourd'hui).
- [ ] Faire relire par un locuteur natif les textes en dialecte tunisien : `messages_ar_TN.properties`, les types
      d'incidents dans `V2__seed_incident_types.sql`, les mots de `Pseudonyms`, et `web/public/i18n/ar-TN.json`
      (écrit en Phase 3, jamais relu), ainsi que `ios/Taxistes/Resources/Localizable.xcstrings` (Phase 5) et
      `android/app/src/main/res/values-ar/strings.xml` (Phase 4).
