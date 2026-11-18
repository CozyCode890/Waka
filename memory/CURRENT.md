<!--
READ WHEN : any request that writes or fixes code · debugging · wrap-up.
            Skip it for trivial questions, scope discussions, and "where are we".
EDIT      : yours, continuously. Tick tasks as they finish, never in a batch at the end.
CAP       : 150 lines — and it stays at 150 forever, because /stage archives it into done/.
HARD RULE : /stage archives this file to memory/done/ BEFORE regenerating it, and carries
            unanswered §Open questions forward. Overwriting it without archiving is data loss.
-->

# Current stage — S01 The shell

> Detailed 2026-10-08, after S00 closed. Goal: a VS Code-shaped window the user can drive and
> call right, with no Weka call anywhere inside it. STAGES.md holds the two exit tests and they
> are the only definition of done; the tasks below are merely the route.

Scope fence: S01 creates the real reactor — `core\ app\ dist\` — and the shell's shape. It does
NOT load a dataset, render an options form, run a scheme, or call anything in `weka.*`. `core`
declares weka-stable so packaging meets it early (D-033) and imports nothing from it. Document
tabs open and close around a placeholder. Apply/Stop and the option string are drawn and inert.
`spike\` stays frozen as the reference for the DWM call order and the measuring harness.

## Tasks

### The reactor
- [x] S01-T01 Root `pom.xml`, packaging `pom`, modules `core app dist`, groupId `waka`,
      artifactId `waka`, 0.1.0-SNAPSHOT, `release` 25, UTF-8. dependencyManagement pins
      JavaFX 27, AtlantaFX 3.0.0, Ikonli-Feather, weka-stable 3.8.7, commons-compress,
      JUnit 5, TestFX.
- [x] S01-T02 Maven wrapper at the root, `-Dtype=only-script` like `spike\` — three files, no
      jar. `.gitignore` ignores `*.jar`, so a wrapper generated any other way is dropped
      SILENTLY: the build keeps working here and breaks for whoever clones. Verify with
      `git status --ignored` afterwards, not by eye.
- [x] S01-T03 `core`: UI-free by construction — its pom simply does not declare JavaFX, so a
      `javafx.*` import cannot compile. Declares weka-stable + commons-compress (D-033).
- [x] S01-T04 `app`: JavaFX + AtlantaFX, depends on `core`. `dist`: packaging only, no sources.

Reactor built, order `waka > core > app > dist`, `--ignored` named no wrapper file. Every version
FACTS had not fixed is resolved AND reasoned in the root pom itself, which is the source of truth
for them; `org.osgi.core` excluded from testfx-core; two findings promoted to FACTS.

### The window and the material
- [x] S01-T05 `app` main class: one `StageStyle.UNIFIED` stage. DWM sequence lifted from
      `spike\MicaWindow.java` — `DwmExtendFrameIntoClientArea` at MARGINS -1 FIRST, then
      `DWMWA_SYSTEMBACKDROP_TYPE` (FACTS). Handle via `FindWindowW`, no `--add-exports` (D-034).
- [x] S01-T06 Caption recoloured per theme through `DWMWA_CAPTION_COLOR` (D-014).
- [x] S01-T07 Theme service: auto / light / dark. Auto reads `AppsUseLightTheme` under
      `HKCU:\...\Themes\Personalize` at start and re-reads on window focus — no native hook.
- [x] S01-T08 Mica on/off. OFF swaps to the solid Layer fills in DESIGN §Colour (G-016); it does
      not merely drop the blur. This is half of exit test 2.
- [x] S01-T09 Read AtlantaFX 3.0.0's real token names and correct DESIGN §Colour's guess column
      in place — DESIGN's own note pre-authorises exactly this edit and nothing more.
- [x] S01-T10 `waka.css` over AtlantaFX: every §Geometry and §Colour token as a CSS variable,
      in four combinations — light/dark × Mica on/off. No webfont (§Type).

T09: all 13 guessed names were RIGHT, so §Colour's caveat is now a verification; `--cls1..3` maps
to `-color-chart-1..3`, base theme Primer, two §Ledger rows record it.
T10: the two things JavaFX cannot do are settled in FACTS and §Ledger — §Geometry is Java, not
CSS, and §Type's .06em tracking is dropped. §Colour is complete, four combinations proven by test.

### The hidden-test harness — build it before the layout, not after
- [x] S01-T11 JUnit 5 + TestFX. The stage is created at -4000,-4000 and is never visible
      (D-030). `-Dwaka.visible=true` brings it on screen and is passed ONLY after asking.
- [x] S01-T12 One smoke test that fails loudly if the harness ever starts a visible window, so
      the rule is enforced by the build and not by memory.

Nothing on screen. `OffScreenApplicationTest` launches the REAL `WakaApplication`, so the tests
drive the production startup path rather than one written for tests; the TestFX trap it hit is now
a FACTS line. T12 checks every window in `Window.getWindows()`, not only Waka's — the first thing
it caught was TestFX's own visible stage — and a third test proves the guard answers YES for a
window at the origin, because a guard that has only ever said "nothing to see" is not proven.
Proven by test, not by eye: four DWM calls return S_OK on an off-screen UNIFIED stage; the four
combinations each reach both the stylesheet and the native window; `RegGetValueW` through FFM
agrees with `reg.exe`; and `ColourTokenTest` reads the computed fill off a real node.
That third test earned itself immediately — the inert-stylesheet trap it found is now FACTS's
`Stage.show()` line, and `applyStylesheet` / `applyWindowMaterial` are split because only the
second needs a window handle. Benign build noise: JavaFX warns it was loaded from an unnamed
module, which is what provided scope on the test classpath means; T27's jlink image fixes it.
NOT proven here: that any of it LOOKS right. T13's `ShellSnapshot` answers that for shape and
colour without the screen; Mica itself and the native caption still need T29 and permission.

### The layout
- [x] S01-T13 Shell skeleton: native caption 32px (not ours), rail 48px on the RIGHT, side panel
      260px, status bar 22px, document area centre. Rail side swappable by setting (D-013).
- [x] S01-T14 Rail: Datasets · Search · Runs · Packages, Settings pinned bottom, 20px icon
      centred, active mode a 2px accent bar on the INNER edge (G-002, G-003).
- [x] S01-T15 Document tabs 35px: 2px accent on the TOP edge, `--card` fill when active, unsaved
      dot becoming the close X on hover (G-005, G-006). Holds a placeholder in S01.
- [x] S01-T16 Segmented bar 32px, the six Explorer words in full, never shortened, scrolls
      horizontally when narrow (G-007).
- [x] S01-T17 Toolbar 40px / 28px controls: the Apply–Stop state-swapped pair (G-013) and the
      always-visible editable mono option string (G-008). Both inert until S02.
- [ ] S01-T18 Bottom panel 224px incl. its 34px tab strip, four providers — Weka Output ·
      Terminal · Package Log · Problems (D-017, D-022). Output is collapsible run blocks (D-028).
- [ ] S01-T19 Status bar 22px tinted `--accent-sub`: left what the app is doing, right the
      dataset plus a heap meter. The heap meter is real in S01 (G-012).
- [ ] S01-T20 Undo toast bottom right above the status bar, auto-dismissing (G-015). Nothing in
      this app asks "are you sure?".

T13 five regions, T14 rail, T15 document tabs, T16 segmented bar, T17 toolbar — 40 tests green.
`ShellSnapshot` writes what the app RENDERED to `app\target\shell-review\*.png` via `Scene.snapshot`,
whole-window and 4x, off-desktop, so a region is graded without taking a screen (D-030, §RULES 5).
T17: 40px row, 28px controls, Apply/Stop swap without moving, option string mono and editable, both
inert. It also found that JavaFX 27 loads NO variable font — Cascadia Mono and Segoe UI Variable are
invisible to it, the family is dropped with no warning and only the size applies, so every string in
this shell has been rendering in the platform default; `.waka-mono` took §Type's own second choice.

### Driving it
- [ ] S01-T21 Command registry: every action is a named command with an id and a language-pack
      label. The palette and the keymap both resolve through it, or they will drift.
- [ ] S01-T22 Command palette 600px, 76px from top, fuzzy filter, each row showing its current
      binding (G-014).
- [ ] S01-T23 Keymap: defaults in a resource file, a user file at `%APPDATA%\Waka\keymap.json`
      layered over it that can REMOVE a default binding with explicit syntax, not an empty
      string (D-032). This is the half of exit test 1 most likely to be faked.
- [ ] S01-T24 Settings store under `%APPDATA%\Waka\` for theme, accent, rail side, Mica, panel
      heights. Not a hand-editable `settings.json` — PLAN keeps that under "Later" (D-032).
- [ ] S01-T25 Settings screen behind the rail's bottom pin: theme, accent, rail side, Mica. A
      hosted panel with close · pop out · open as tab on its header, never a dialog (D-027).

### Language pack
- [ ] S01-T26 One English `ResourceBundle`, every visible string through it from the first
      screen (D-024). Test asserts no missing and no duplicate key; it cannot catch a string
      hard-coded in Java, so that stays a review habit — say so rather than claiming coverage.

### Packaging
- [ ] S01-T27 `dist`: jlink image of JDK + `javafx.*` only, `javafx.media` included for S05's
      About (D-026). App and weka jars ride the classpath (D-016).
- [ ] S01-T28 `jpackage --type app-image`, then launch it by double-click outside the IDE.
      Record whether weka's 17 illegal automatic module names bite here — D-033 predicts not.
- [ ] S01-T29 Grade "looks finished with Mica off" on the packaged app. **Needs a visible
      window: ask the user before running it, and hand focus back after** (D-030).

### Close
- [ ] S01-T30 SOURCE.md gets its first real read-depth rows, now that `src\` exists.
- [ ] S01-T31 Fence check: `Select-String "weka\." src\` returns nothing outside `core`'s pom.
- [ ] S01-T32 Promote facts, append decisions, commit.

## Files to touch
Written so far: the root pom, the wrapper's three files, all three module poms,
`core\...\package-info.java`, and in `app` — `WakaApplication` `MicaWindow` `ThemeService`
`WindowsApi` `Geometry` `shell\{ShellFrame,RailSide,Rail,RailMode,DocumentTabs,DocumentTab,SegmentedBar,ExplorerTask,Toolbar}` +
`waka.css` + nine test classes on `OffScreenApplicationTest`, which holds the shared geometry
helpers. Nine the plan did not name: `WindowsApi`, `Geometry`, `shell\{RailSide,RailMode,
DocumentTab,ExplorerTask}`, `ShellSnapshot`, `SegmentedBarTest`, `ToolbarTest` (§RULES 5).

Still to write, from the original plan:
    core\src\main\java\waka\core\{settings,keymap,commands,text}\*.java
    app\src\main\java\waka\app\shell\{SidePanel,BottomPanel,StatusBar,UndoToast}.java
    app\src\main\java\waka\app\palette\CommandPalette.java
    app\src\main\resources\waka\app\{strings.properties,keymap-default.json} · dist\jpackage.ps1
Also edited: memory\DESIGN.md §Colour (the AtlantaFX column only), memory\SOURCE.md.

## Open questions
- T16's segmented bar: pictures sent in s17, no §Ledger verdict yet — Claude must not self-grade.
- §RULES' 5½ line still says P-lines are proposed "in chat" while `.claude/commands/wrap.md` now says SESSION.md first — reword §RULES to match? Ask-first, costs 0 lines.
- §Type is LOCKED on Segoe UI Variable Text/Display, which JavaFX 27 cannot load at all. Name the
  static `Segoe UI` in waka.css and take a §Ledger row, the way §Type's .06em tracking did? LOCKED, so ask-first.
- T17's ungraded numbers want one §Ledger row off `s01-t17-toolbar-*.png`: 16px side pad, 8px gap,
  11px/9px inner pad, the 300px field cap, and `--accent-fg` / `--fg-dis`, which the W1 mockup drew and §Colour never took a row for.
- The option string takes initial focus and selects itself, being the scene's first focusable node.
  Leave it, or park focus in the document area? Not graded, and visible in every T17 picture.
- M03 exit test 1 — which P-line graduates into RULES.md? P-010 (3 sightings, high, §Always b4, but CLAUDE.md §RULES 5 already enforces it), P-007 (2, high, enforced by nothing, but carries a Vietnamese word into an English file — D-003), P-002 (1 sighting, half already stated there). §AUTHORITY bars Claude from writing RULES.md, so the user pastes. Frees 1 of PROFILE.md's 40 → lands ONE of the held P-021/P-022.
- M03 exit test 2 — memory/ measures 123,439 chars against the 84,106 baseline (+46.8%); the 7th dimension is 13,396 of that growth (34.1%), the other six grew 25,937 (65.9%) on their own, and PROFILE.md's live cost is 5,331 = 4.3%. Justify in one line, fold to §Always only (saves 4,648), or fold whole (saves 5,331 but drops the Vietnamese rule from 12 router rows to 2)?

Answered in earlier sessions, consolidated here once each was checked against where it now lives
permanently. s14: both M01 exit tests RETIRED, M01 CLOSED on its goal alone — the grading, the
11-against-19 read-depth that confounded test 2 and the PROFILE-PLAN 90->72 retirement are in
PROFILE-PLAN's M01 summary and FACTS §Promoted's s13/s14 entries. s09: JUnit stays on 5.14.4 (the
root pom says why), §Type's panel-header tracking dropped (§Ledger `type`), ThemeService reads the
registry through FFM `RegGetValueW` (FACTS). s07: accent and Ikonli+Feather icons, reasons in D-035.
