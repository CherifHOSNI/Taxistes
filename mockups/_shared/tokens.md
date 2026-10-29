# Design tokens — Taxistes

Référence commune à tous les SVG de `mockups/`. Chaque SVG est autonome : les valeurs ci-dessous y sont recopiées dans un `<style>`.

## Couleurs

| Rôle                | Hex       | Usage                                   |
|---------------------|-----------|-----------------------------------------|
| Primaire (jaune taxi) | `#FFC727` | boutons principaux, accents, « Signaler » |
| Encre               | `#1B1F2A` | titres, texte principal, barres d'app   |
| Texte secondaire    | `#6B7280` | libellés, métadonnées                   |
| Fond                | `#F5F6F8` | fond d'écran                            |
| Surface             | `#FFFFFF` | cartes, modales                         |
| Bordure             | `#E5E7EB` | séparateurs, contours de champs         |
| Succès / publié     | `#16A34A` | confirmation, état PUBLISHED            |
| Attention / en attente | `#D97706` | état PENDING                          |
| Erreur / masqué     | `#DC2626` | erreurs, état REMOVED / HIDDEN          |

### Gravité (`incident_type.severity`, 1 → 5)

| Niveau | Hex       | Libellé indicatif |
|--------|-----------|-------------------|
| 1      | `#22C55E` | faible (fumer)    |
| 2      | `#84CC16` | modérée           |
| 3      | `#F59E0B` | notable           |
| 4      | `#F97316` | élevée            |
| 5      | `#DC2626` | critique (harcèlement) |

## Typographie

- Famille : `Inter, system-ui, -apple-system, "Segoe UI", sans-serif`
- Arabe : `"Noto Sans Arabic", "Segoe UI", Tahoma, sans-serif`, texte en `direction="rtl"`
- Titre écran : 22 px / 600 · Titre section : 16 px / 600 · Corps : 14 px / 400 · Légende : 12 px / 400

## Formes et espacements

- Rayon cartes : 12 · Rayon boutons et champs : 10 · Pastilles : 999
- Marges latérales mobile : 20 px · Grille web : 12 colonnes, gouttière 24 px
- Cibles tactiles mobile : 44 px minimum

## Formats

- Mobile : 390 × 844 (iPhone 14)
- Web : 1440 × 900

## Icônes

Pictogrammes simples dessinés en `<path>` (pas de bibliothèque externe). Taille 24 px, trait 2 px, arrondis.

## Données d'exemple

- Plaques : `123 TUN 4567`, `245 TUN 1190` (format tunisien)
- Numéros de taxi : `T-0427`, `T-1183`
- Gouvernorats : issus de `V3__seed_governorates.sql`
- Types : issus de `V2__seed_incident_types.sql` (libellés fr)
- Pseudonymes : `Ombre-4821`, `Faris-0937` (jamais d'identité réelle)
