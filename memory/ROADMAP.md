# Waka Roadmap

## Goal & Scope
A VS Code-shaped desktop shell over Weka's own algorithms (`weka-stable` 3.8.7 in-process) solving four Explorer pain points: non-modal hosted options panels instead of `GenericObjectEditor`, true subprocess Cancel, persistent comparable run history, and multi-dataset document tabs. Target users: the author first, then students and teachers familiar with Explorer vocabulary.

- **NON-goals (v1)**: KnowledgeFlow, Experimenter, Boundary Visualizer, Cost-Benefit Analysis; embedding legacy Swing Explorer package tabs; reimplementing any Weka algorithm/filter/metric; database connection UI; macOS/Linux builds; custom-drawn title bar (waits for JavaFX 28); theming beyond 1 accent + auto/light/dark; second language pack; self-hosted package mirror; auto-update beyond GitHub release notice; closed-source licensing; pixel-identical WinUI 3 cloning.
- **Later (post-v1)**: `winget` publishing, repeated random resampling distributions (Classify/Cluster), hand-editable `settings.json` features beyond UI persistence, ARM64, Vietnamese language pack, JediTermFX VT emulator.

## Stages

- **S00 — Prove the stack** *(DONE 2026-10-08)*: Confirmed Mica on `StageStyle.UNIFIED` + D3D9Ex, 100k-row scroll at ~60fps (avg 17.07ms), 2,000-attribute row view (avg 6.38ms), TableView 500-col scroll / 200-col drag ceilings, and `weka-stable` 3.8.7 + `commons-compress`.

- **S01 — The shell** *(DONE 2026-12-06 — packaged Waka.exe run on screen and approved by the user)*
  - **Exit test**: All shell regions work (rail, side panel, document tabs with X close, bottom panel 4 providers, status bar with real heap, undo toast, command palette, Settings hosted panel), user keymap removes default bindings, all UI strings use `ResourceBundle`, zero `weka.*` in `app`, and `jpackage app-image` launches outside IDE looking finished with Mica off.
  - [x] `S01-T01..T04` Maven reactor (`core`, `app`, `dist`), `only-script` wrapper, `core` UI-free with `weka-stable` + `commons-compress`.
  - [x] `S01-T05..T12` `StageStyle.UNIFIED` + Mica (`FindWindowW`), `ThemeService` (`AUTO`/`LIGHT`/`DARK`), `waka.css` (4 combos), off-screen TestFX harness (`HiddenWindowTest`).
  - [x] `S01-T13..T17` `ShellFrame` (right rail), `Rail` (4 modes + Settings), `DocumentTabs` (tabs + dot/X), `SegmentedBar` (6 Explorer labels), `Toolbar` (Apply/Stop + mono option string); 40 tests green.
  - [x] `S01-T15b` Wire `closeIcon` click in `DocumentTab` to `DocumentTabs.close(tab)` and add close/hover tests.
  - [x] `S01-T18` `BottomPanel` (224px / 34px tab strip, collapsible) with 4 providers (`Weka Output` with 1 sample collapsible run-block, `Terminal` UI-only until S03, `Package Log`, `Problems`) in `ShellFrame`.
  - [x] `S01-T19` `StatusBar` (22px, `--accent-sub`): left app status, right dataset + live JVM heap meter.
  - [x] `S01-T20` `UndoToast` (bottom-right above status bar, auto-dismiss, no confirmation dialogs).
  - [x] `S01-T20b` `SidePanel` (260px, header per `RailMode` + empty state, toggleable) replacing placeholder `Region`.
  - [x] `S01-T21` `CommandRegistry` in `waka.core.commands` (id + `ResourceBundle` label) shared by palette and keymap.
  - [x] `S01-T22` `CommandPalette` (600px wide, 76px from top) with fuzzy filter and current keybinding display.
  - [x] `S01-T23` `Keymap` in `waka.core.keymap`: load defaults from resource, overlay `%APPDATA%\Waka\keymap.json` supporting VS Code unbind `{"key":"ctrl+b","command":"-view.toggleSidePanel"}`.
  - [x] `S01-T24` `SettingsStore` in `waka.core.settings` saving `%APPDATA%\Waka\settings.json` (theme, accent, rail side, Mica, panel heights).
  - [x] `S01-T25` Reparentable hosted panel container (close / pop-out / open-as-tab) and `Settings` view wired to rail bottom pin.
  - [x] `S01-T26` English `ResourceBundle` (`strings.properties`), migrate all hard-coded UI strings, and test for missing/duplicate keys.
  - [x] `S01-T27` Configure `dist/` (`jlink` JDK + `javafx.*` incl. `javafx.media`, app + Weka on classpath) and `jpackage --type app-image`; verify no `weka.*` in `app`, test Weka jars, and visually check Mica-off build outside IDE (ask before showing window).

- **S02 — The options editor** *(DONE 2026-12-06)*
  - **Exit test**: `J48`, `RandomForest`, `SMO`, and 1 filter render editable forms (including flag+synopsis-only schemes), and output option strings match Weka Explorer.
  - [x] `S02-T01` Parser for `OptionHandler.listOptions()` + `@OptionMetadata` + flag/synopsis heuristics in `waka.core` with hand-written overrides.
  - [x] `S02-T02` Two-way sync between form model and CLI option string matching `Utils.joinOptions`/`splitOptions`.
  - [x] `S02-T03` Non-modal `OptionsEditor` in hosted panel + scheme picker button in `Toolbar`.
  - [x] `S02-T04` Tests comparing generated option strings against Weka Explorer for `J48`, `RandomForest`, `SMO`, and 1 filter.

- **S03 — Preprocess & Classify (vertical slice)** *(DONE 2026-12-07)*
  - **Exit test**: `iris.arff` to J48 tree in <5 clicks; 100k-row ARFF loads async & scrolls 60fps; 2,000-attribute ARFF opens smoothly as rows; Cancel stops CV in ~1s; metrics match Explorer; run history survives restart with side-by-side comparison.
  - [x] `S03-T01` `WekaEngine` abstraction with in-process (load/filter/preview/short fits) and subprocess (long runs, real process-kill Cancel) + real `Terminal` command execution.
  - [x] `S03-T02` Async ARFF/CSV/`.arff.gz`/`.arff.bz2` loader (`commons-compress`, dataset fingerprint) wired to `DocumentTabs`.
  - [x] `S03-T03` `Preprocess` view: 26px row-based attribute table (never column-per-attribute), stats/histograms (`--cls1..3`), filters + `UndoToast` undo.
  - [x] `S03-T04` `Classify` view: scheme + evaluation mode, `WekaEngine` execution, live `Apply`/`Stop`, collapsible `Weka Output` run-blocks + verbatim text.
  - [x] `S03-T05` Persistent `RunHistoryStore` keyed by `(optionString, datasetFingerprint)`, `Runs` sidebar, and side-by-side comparison in hosted panel.
  - [x] `S03-T05b` Dropped-option warning (decided 2026-12-06): when Weka silently drops or changes something the user typed (J48 `-C` under `-U`/`-R`; RemoveUseless `-M 50.5` -> `50.0`), show an inline warning under the option string and on the field, naming what changed. No dialog; the run still uses Weka's string.
  - [x] `S03-T06` Visible-window verification (ask user first): 100k-row 60fps, 2,000-attr smoothness, wide-table scrollbar drag throttle (>200 cols), Explorer parity. *(2026-12-07: `VisibleWindowBenchmarkTest` with `-Dwaka.visible=true`; parity: J48 CV block and tree, SimpleKMeans clusters, CfsSubsetEval selection and Apriori rules are identical to Weka's own entry points, run on the packaged runtime together with subprocess Cancel and Terminal; Explorer GUI itself not opened.)*

- **S04 — Remaining task tabs** *(DONE 2026-12-07, off-screen)*
  - **Exit test**: `Cluster`, `Associate`, `Select attributes`, `Visualize` run end-to-end on `iris.arff` with Cancel, History, and verbatim Weka text.
  - [x] `S04-T01` `Cluster` tab reusing `OptionsEditor`, `WekaEngine`, Cancel, History, and verbatim output.
  - [x] `S04-T02` `Associate` tab on the same run/history/verbatim framework.
  - [x] `S04-T03` `Select attributes` tab (evaluator + search method) on the same framework.
  - [x] `S04-T04` `Visualize` tab (`--cls1..3` palette) and verify verbatim Weka text across all result views.

- **S05 — Package manager & About** *(DONE 2026-12-07; on screen: packaged Waka.exe installed `alternatingDecisionTrees` 1.0.7 from the real repository and ran LADTree 10-fold CV on iris (94.00%) without restart)*
  - **Exit test**: Install a package from UI and use its classifier without restart; 3 states + version pinning + dependency preview visible; About shows Weka attribution, GPLv3 notice, and audio player.
  - [x] `S05-T01` Wrap `WekaPackageManager` in `waka.core` using `loadPackages(false, false, false)` and `WekaPackageClassLoaderManager` (shared `%USERPROFILE%\wekafiles`, log to `Package Log`).
  - [x] `S05-T02` `Packages` UI (installed / installed-but-not-loaded / available, pin version, dependency preview, hot-load) and surface effective `WEKA_HOME`/props in `Settings`.
  - [x] `S05-T03` `About` screen: University of Waikato ML Group credit, Maven `weka-stable 3.8.7` (never `Version.VERSION`), GPLv3 notice, `javafx.media` player for `assets/audio/` (fallback to official video).

- **S06 — Ship it** *(released v1.0.0 on 2026-12-07: GitHub release with `Waka-Setup-1.0.0.exe`, CI on GitHub Actions; clean Windows 10 VM check still pending)*
  - **Exit test**: Installer runs on clean Windows 10 without admin (bundled JRE, finished look without Mica/rounded corners), zero "are you sure?" dialogs.
  - [x] `S06-T01` Inno Setup 7 script in `installer/` (per-user, LZMA2, dark mode, separate user data, GitHub release update notice).
  - [ ] `S06-T02` Audit for zero confirmation dialogs (undo everywhere), test on clean Windows 10 non-admin, and update `README.md` for v1 release. *(2026-12-07: `NoConfirmationDialogAuditTest` and v1 README done; installer silently installed/uninstalled per-user without admin on Win11 26100 with `%APPDATA%\Waka` kept. Remaining: run `Waka-Setup-1.0.0.exe` on a clean Windows 10 VM as a non-admin user.)*

## Open choices
*(None)*
