# Accessibility

Target: **WCAG 2.2 level AA** on the web, and the platform equivalents on Android and iOS. Started in
Phase 8.

## Automated checks

| Client | Tool | Where | Run |
|---|---|---|---|
| Web | axe-core (`@axe-core/playwright`), WCAG 2.0 → 2.2 A/AA rules | `web/e2e/a11y.spec.ts`: every public page in French and Tunisian (RTL), the report form with its errors, the confirmation | `npm run e2e` against a backend (see `web/README.md`) |
| Android | Accessibility Test Framework through `enableAccessibilityChecks()`; contrast warnings count as failures | `android/app/src/androidTest/.../AccessibilityTest.kt`: every tab in French and Tunisian | `./gradlew :app:connectedDebugAndroidTest` on an emulator |
| iOS | `XCUIApplication.performAccessibilityAudit()` | `ios/TaxistesUITests/AccessibilityAuditUITests.swift`: every tab and every step of the report flow, French and Tunisian | `TEST_RUNNER_TAXISTES_IT_BASE_URL=… xcodebuild … test` |

What the checks deliberately ignore, and why:
- the base map drawn by MapLibre (its tiles, logo, attribution and compass);
- on Android, disabled controls (WCAG exempts inactive components) and an element scrolled almost out of
  view (a few pixels give no contrast estimate).

Automated tools find about a third of the problems. They are not a substitute for the manual checks below.

## Palette

The shared colours were darkened in Phase 8 because they failed 4.5:1:

| Token | Before | After | Contrast now |
|---|---|---|---|
| muted / secondary text | `#6B7280` (4.47:1 on the page background) | `#646B78` | 4.96:1 on `#F5F6F8`, 5.36:1 on white |
| good (praise) | `#0284C7` (4.1:1) | `#0369A1` | 5.9:1 both ways with white |

Green, orange and red stay as they are for icons, bars and large shapes (3:1 is enough there). Text on a
light tint of them uses a darker variant (Android `Tokens.textOn`, web `.alert-*` colours), and severity
badges put dark text on every level but the red one. On iOS, the "contact data removed" notice keeps the ink
colour, with the orange in its icon only.

## Manual checks (each release)

- [ ] TalkBack and VoiceOver: send a report from start to end without looking at the screen.
- [ ] The map is not usable with a screen reader: the same information must stay reachable as lists (home
      ranking, taxi search, a taxi's report list).
- [ ] Largest text size (Android 200 %, iOS AX5): nothing cut off, every button still reachable.
- [ ] Right to left (Tunisian): order of fields, icons that point a direction, numbers kept left to right
      (plates).
- [ ] Keyboard only on the web: focus visible everywhere, no trap in the map or the dialogs.
- [ ] Dark mode on Android and iOS: the audits run in light mode only.

## Known gaps

The iOS audit (`AccessibilityAuditUITests`) **still fails** after Phase 8. What it reports, and what is known
about each item:

| Screen | Report | Status |
|---|---|---|
| Map tab | Contrast failed on the search pill, the "recent reports" header and its count, the report button | Not understood yet: the colours pass on paper (5.4:1 and more). Probably measured against the map behind the floating controls; to check on a screenshot. |
| Map tab, place step | "Potentially inaccessible text", no element | Most likely the street names drawn in the map tiles. |
| Account tab | Text clipped, Dynamic Type partially unsupported, on the `Form` texts and section headers | Not checked by hand yet. The texts use text styles (`.subheadline`, `.title3`), so it may be a `Form` false positive; to check at the largest size. |
| Report flow | Contrast and Dynamic Type on the toolbar's Cancel/Back button | System navigation bar button (iOS 26 glass). |
| Report, type step | Contrast on the last type card | The card is under the floating "Continue" bar. |
| Report, taxi step; Search tab | Text clipped on the "A problem" choice and on the plate number field | To check at the largest size. |

Also not covered: dark mode, on every client.
