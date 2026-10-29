# Maquettes Taxistes

Maquettes des écrans de l'application mobile et de la plateforme web (public + back-office modération).

- Format : SVG autonomes, ouvrables dans un navigateur ou un éditeur vectoriel.
- Mobile : 390 × 844 · Web : 1440 × 900.
- Design system : voir [`_shared/tokens.md`](_shared/tokens.md).
- Données d'exemple : plaques tunisiennes, gouvernorats et types issus de `backend/src/main/resources/db/migration/`.

## Mobile (`mobile/`)

| Fichier | Écran | Source backend |
|---|---|---|
| `01-splash-langue.svg` | Choix de la langue (fr / en / ar-TN) | `SupportedLocales` |
| `02-onboarding.svg` | 3 écrans : anonymat, signaler, carte | — |
| `03-accueil-carte.svg` | Carte et incidents récents | `report` (PUBLISHED) |
| `04-signaler-1-taxi.svg` | Signaler, étape 1 : plaque ou numéro | `report.raw_plate`, `report.raw_taxi_number`, `report.governorate_id` |
| `05-signaler-2-type.svg` | Signaler, étape 2 : type et gravité | `incident_type`, `incident_type_i18n` |
| `06-signaler-3-details.svg` | Signaler, étape 3 : date, lieu, description | `report.occurred_at`, `location_precision`, `other_description` |
| `07-signaler-4-confirmation.svg` | Récapitulatif et envoi | `POST` signalement, statut `PUBLISHED` |
| `08-recherche-taxi.svg` | Recherche par plaque ou numéro | `taxi.lookup.criteria`, `taxi.notFound` |
| `09-fiche-taxi.svg` | Fiche taxi agrégée | `taxi.report_count`, `taxi.first_seen_at` |
| `10-detail-signalement.svg` | Détail et signalement d'abus | `report_flag` |
| `11-mes-signalements.svg` | Historique du pseudonyme | `report.reporter_user_id` |
| `12-profil-parametres.svg` | Pseudonyme, récupération, suppression | `app_user`, `user_recovery` |
| `13-etats.svg` | Vide, erreur réseau, limite de débit | `ratelimit.exceeded` (HTTP 429) |
| `14-arabe-rtl.svg` | Variante RTL ar-TN de l'accueil | `messages_ar_TN.properties` |

## Plateforme web (`web/`)

### Public (`web/public/`)

| Fichier | Écran |
|---|---|
| `01-accueil.svg` | Accueil : recherche de plaque, CTA, carte |
| `02-carte-statistiques.svg` | Carte par gouvernorat, filtres, classement |
| `03-recherche-fiche-taxi.svg` | Fiche taxi et derniers signalements |
| `04-signaler.svg` | Formulaire de signalement sur une page |
| `05-detail-signalement.svg` | Détail, signalement d'abus |
| `06-a-propos-confidentialite.svg` | Engagements de confidentialité et droits |

### Back-office (`web/backoffice/`)

| Fichier | Écran | Rôle |
|---|---|---|
| `10-login-2fa.svg` | Connexion staff avec TOTP | MODERATOR, ADMIN |
| `11-tableau-de-bord.svg` | KPI, tendances, répartition | MODERATOR, ADMIN |
| `12-file-moderation.svg` | File triée par gravité | MODERATOR, ADMIN |
| `13-detail-moderation.svg` | Décision PUBLISH / HIDE / REMOVE / RESTORE | MODERATOR, ADMIN |
| `14-taxis.svg` | Taxis agrégés, fusion plaque et numéro | ADMIN |
| `15-types-incident.svg` | Taxonomie et traductions fr / en / ar-TN | ADMIN |
| `16-comptes-staff.svg` | Comptes, rôles, désactivation | ADMIN |
| `17-journal-actions.svg` | Journal `moderation_action` (lecture seule) | MODERATOR, ADMIN |

## Principes reflétés

- Anonymat : pseudonyme, pas de nom de passager ni de chauffeur, pas d'IP stockée.
- Un taxi est un véhicule, jamais une personne.
- Localisation : précision exacte, environ 100 m, ou zone seule.
- Trilingue fr / en / ar-TN, avec RTL pour l'arabe.

## Limites

- Les maquettes sont statiques : pas d'interactions réelles.
- La silhouette de la Tunisie est stylisée. La géométrie réelle est dans `backend/src/main/resources/geo/tun-adm1.geojson`.
- Les chiffres affichés sont fictifs.
