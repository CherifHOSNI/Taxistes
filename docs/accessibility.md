# Accessibility

Target: **WCAG 2.2 level AA** on the web, and the platform equivalents on Android and iOS. Started in
Phase 8.

## Automated checks

| Client | Tool | Where | Run |
|---|---|---|---|
| Web | axe-core (`@axe-core/playwright`), WCAG 2.0 → 2.2 A/AA rules | `web/e2e/a11y.spec.ts`: every public page in French and Tunisian (RTL), including `/emergency`, `/rights` (Phase 9) and `/stats` (Phase 10), the report form with its errors, the confirmation | `npm run e2e` against a backend (see `web/README.md`) |
| Android | Accessibility Test Framework through `enableAccessibilityChecks()`; contrast warnings count as failures | `android/app/src/androidTest/.../AccessibilityTest.kt`: every tab, the emergency and rights screens and the statistics, in French and Tunisian | `./gradlew :app:connectedDebugAndroidTest` on an emulator |
| iOS | `XCUIApplication.performAccessibilityAudit()` | `ios/TaxistesUITests/AccessibilityAuditUITests.swift`: every tab, every step of the report flow, the emergency and rights screens, the statistics and the places layer, French and Tunisian | `TEST_RUNNER_TAXISTES_IT_BASE_URL=… xcodebuild … test` |

What the checks deliberately ignore, and why:
- the base map drawn by MapLibre (its tiles, logo, attribution and compass);
- on Android, disabled controls (WCAG exempts inactive components) and an element scrolled almost out of
  view (a few pixels give no contrast estimate).

Automated tools find about a third of the problems. They are not a substitute for the manual checks below.

## Palette

The shared colours were darkened in Phase 8 because they failed 4.5:1. The secondary grey was first set to
`#646B78` (5.3:1, enough for WCAG AA), then darkened again because Xcode's audit refuses small text at that
ratio (user decision, 2026-10-30):

| Token | Before | After | Contrast now |
|---|---|---|---|
| muted / secondary text | `#6B7280` (4.47:1 on the page background) | `#4B5563` | 6.99:1 on `#F5F6F8`, 7.56:1 on white |
| good (praise) | `#0284C7` (4.1:1) | `#0369A1` | 5.9:1 both ways with white |

Green, orange and red stay as they are for icons, bars and large shapes (3:1 is enough there). Red text on the
grey page background uses `#B91C1C` (Android `Tokens.DangerText`, iOS `Theme.errorText`, Phase 9): `#DC2626` gives
4.47:1 there. Text on a light tint of them uses a darker variant (Android `Tokens.textOn`, web `.alert-*`
colours), and severity badges put dark text on every level but the red one. On iOS, the "contact data removed"
notice keeps the ink colour, with the orange in its icon only.

## Manual checks (each release)

- [ ] TalkBack and VoiceOver: send a report from start to end without looking at the screen.
- [ ] The map is not usable with a screen reader: the same information must stay reachable as lists (home
      ranking, taxi search, a taxi's report list).
- [ ] Largest text size (Android 200 %, iOS AX5): nothing cut off, every button still reachable.
- [ ] Right to left (Tunisian): order of fields, icons that point a direction, numbers kept left to right
      (plates).
- [ ] Keyboard only on the web: focus visible everywhere, no trap in the map or the dialogs.
- [ ] Dark mode on Android and iOS: the audits run in light mode only.

## iOS audit: what it ignores, and why

`AccessibilityAuditUITests` passes since Phase 8 (part 2). Each exception below was checked on a screenshot:

| Ignored | Why |
|---|---|
| Contrast on the map tab | Measured wrong over the MapLibre view: ink on white fails there, and the grey measured in the pixels was 5.3:1. The floating controls have opaque backgrounds. |
| Text with no element on map screens | The street names drawn in the tiles. |
| "Text clipped" and "Dynamic Type partially unsupported" on the profile `List` | At the largest size (AX5) every row wraps and nothing is cut. |
| The Cancel/Back button | System navigation bar button (iOS 26 glass). |
| Text cut by the bottom of the report flow's scrolling area | Hidden under the floating "Continue" bar until scrolled. |
| Contrast of text sliding under the tab bar | Partly hidden until scrolled (emergency and rights screens, Phase 9). |
| Contrast of statistics grid text outside its visible part | The 7 × 8 grid scrolls sideways: cut cells and headers are hidden until scrolled (Phase 10). |
| Contrast on the map with the places layer | Same MapLibre measurement problem as the map tab. |
| The map filters sheet (not audited) | A system half-height sheet over the map (iOS 26 glass): the audit measures its rows against the map behind and reports its system Done button. To check by hand with VoiceOver and AX5. |
| The system date and time picker | Dark text on light grey, readable; reported in Arabic only. |
| "Text clipped" on the plate fields | "4567" fits with room to spare. |

Found and fixed thanks to the audit: severity badges, hit areas of the segmented choices and of "use my
position", fixed heights and font sizes, the segmented choice overflowing at large sizes (it now stacks), plate
placeholders in the system's 2:1 grey, rank numbers and the profile section header; in Phase 9, the emergency
numbers in a fixed font size (now `.largeTitle`), their hint cut beside the digits, and the help links of the
report confirmation under 44 pt.

## Known gaps

- Dark mode is not covered by any automated check.
- The manual checks above have not been done yet.
- iOS shows the "choose an incident type" error before the user has tried to continue (seen on the
  screenshots); not an accessibility rule, but confusing, especially read aloud.
