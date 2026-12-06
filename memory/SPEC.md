# Waka Technical & UX Specification

*Update in place as the codebase evolves. Do not duplicate constants already defined in [Geometry.java](../app/src/main/java/waka/app/Geometry.java) or [waka.css](../app/src/main/resources/waka/app/waka.css).*

## Legal & Licensing
- **GPL-3.0-or-later** (public repository): required because Waka links `weka-stable` 3.8.7 in-process (no linking exception). `commons-compress` must be declared explicitly in `core/pom.xml` (optional in Weka).
- **About screen**: mandatory compliance surface crediting University of Waikato ML Group, authors, distributor, GPLv3 notice, and exact Maven coordinate `weka-stable 3.8.7` (never `weka.core.Version.VERSION`).
- **Audio player**: `javafx.media` plays a user-supplied "Waka Waka" file from `assets/audio/`. Never commit copyrighted audio; ship `assets/audio/` empty with a README, and open the official video in the browser when empty.
- **Icons**: Ikonli Feather pack (MIT, GPLv3-compatible).

## Architecture & Packaging
- **Three Maven modules**: `core` (UI-free, only module importing `weka.*`) -> `app` (pure JavaFX + AtlantaFX 3.0.0, no FXML, one view class per region for runtime reparenting) -> `dist` (packaging only) + non-Maven `installer/`.
- **Packaging**: `jlink` images JDK 25 + `javafx.*` (including `javafx.media`) only; app and Weka jars ride the classpath. `jpackage --type app-image` feeds Inno Setup 7 (per-user, no admin, LZMA2, user data outside install dir). `--jlink-options "--strip-debug --no-man-pages --no-header-files"` keeps `runtime/bin/java.exe`/`javaw.exe` (default strips them), which the subprocess engine and Terminal `weka ...` need; app image is ~131 MB.
- **Two `WekaEngine` backends** behind one interface (`waka.core.engine`): in-process (load, filter, preview, short fits) and subprocess (child JVM from `java.home` + `@argfile` classpath, `WekaSubprocessMain`; IPC = request/result JSON files + `@@WAKA_EVT@@` framed stdout lines; Cancel kills the process tree, <1.5s in tests).
- **Datasets** stay in `core` as `weka.core.Instances` behind an opaque `DatasetId`; `app` reads them only through immutable DTOs and `DatasetTableModel` (row, col).
- **No modal dialogs & no confirmations**: hosted panels (OptionsEditor, Settings, tree/comparison views) reparent at runtime between in-window panel, own window, or document tab, with `close` / `pop-out` / `open-as-tab` header controls. Destructive actions use `UndoToast`, never "are you sure?".
- **Shared `WEKA_HOME`**: share `%USERPROFILE%\wekafiles` so existing user packages stay visible; surface effective `WEKA_HOME`/props in Settings.
- **User config (`%APPDATA%\Waka\`)**: `keymap.json` (user-editable, supports VS Code unbind `{"key":"ctrl+b","command":"-view.toggleSidePanel"}`) and `settings.json` (JSON persisted for Settings UI), plus `history/` (`index.json` written atomically + `outputs/<runId>.txt` verbatim Weka text) for `RunHistoryStore`.
- **i18n**: all visible UI strings come from `ResourceBundle` (`strings.properties`); v1 ships English only.

## UX & UI Conventions
- **Window & Theme**: `StageStyle.UNIFIED` + Mica (native caption recoloured via `DWMWA_CAPTION_COLOR`; custom header waits for JavaFX 28). Mica-off uses solid Layer fills, not just dropped blur. Theme defaults to `AUTO` (Windows `AppsUseLightTheme`). Fixed accent `#4CC2FF` dark / `#005FB8` light (max 1 primary `--accent` action per surface; charts/histograms use `--cls1..3`).
- **Typography**: no webfonts; static `"Segoe UI"` (14/13/12/11-semibold-caps/20-semibold; no letter-spacing) and `"Consolas"` 12/1.55 for mono output and option strings.
- **Implemented shell**: `Rail` (default right edge, swappable to left; 4 modes + `Settings` pinned bottom), `DocumentTabs` (1 dataset per tab; unsaved dot -> close X on hover), `SegmentedBar` (6 full Explorer labels, horizontal scroll), `Toolbar` (editable mono option string + fixed `Apply`/`Stop` pair swapping state without moving).
- **Unbuilt shell & task views**:
  - `SidePanel`: mode header + empty state, toggleable.
  - `BottomPanel`: 4 providers (`Weka Output`, `Terminal` plain console in S03, `Package Log`, `Problems`); `Weka Output` uses collapsible run blocks (`dataset · scheme · optionString · startTime`).
  - `StatusBar`: tinted `--accent-sub`; left = app activity, right = dataset + live JVM heap meter (no run controls).
  - `CommandPalette`: 600px wide, 76px from top, fuzzy filter, shows current keybinding.
  - `UndoToast`: bottom-right above status bar, auto-dismissing.
  - **Attributes & Results**: attributes are always 26px rows (never 1 TableView column per attribute); every result screen can show Weka's verbatim monospace output.
  - **Classify output** follows Explorer's Classify panel: run information, model built on the full training set (also in percentage-split mode), `Time taken to build model`, `Time taken to test model on ...` (not for CV), the mode header (`=== Stratified cross-validation ===` / `=== Cross-validation ===` for numeric class / `=== Evaluation on test split|training set|test set ===`), then `=== Summary ===`. Split mode label has no seed, as in Explorer.
  - **Toolbar** is hidden on tasks without schemes (Visualize).
  - **Packaged-runtime check**: `.agy/tools/PackagedSmoke.java` (local, untracked) runs engine Cancel, Terminal and Weka-parity checks with `runtime\bin\java.exe` and `app\*`.

## S00 Benchmarks & Technical Gotchas
*`spike/` has a standalone `pom.xml` outside the reactor for JavaFX 28 re-runs (see `spike/README.md`).*
- **S03 visible benchmarks** (`VisibleWindowBenchmarkTest`, run only with `-Dwaka.visible=true`, results in `app/target/visible-benchmark.txt`): 100k×10 Data Preview avg 10.0ms / p95 16.2ms, 2,000-attribute table avg 10.0ms / p95 16.5ms, 300×300 wide preview drag avg 10.2ms / p95 16.6ms with 3 frames >25ms. Pulses run at ~100Hz, so ~10ms is this meter's floor. Wide-table throttle blanks cells mid-drag and must re-fill them after the next layout pulse (`Scene.addPostLayoutPulseListener`) and always on release; `TableView.refresh()` alone only marks cells dirty.
- **Benchmarks (Win11 26100, D3D9Ex, 144Hz)**: 100k×10 rows scroll avg 17.07ms (58.6fps, zero headroom — keep row path lean); 2,000×5 attrs avg 6.38ms; TableView ceiling is 500 cols (wheel) / 200 cols (vertical scrollbar drag — throttle drag on wide tables).
- **JavaFX / Windows**: `DwmExtendFrameIntoClientArea` with MARGINS `-1` must precede `DwmSetWindowAttribute` (`FindWindowW` on title `"Waka"`, no `--add-exports`); off-screen windows are DWM-throttled (31.64ms vs 16.35ms); JavaFX 27 loads no variable fonts (`Segoe UI Variable`, `Cascadia Mono` fall back to `System`); `FontIcon` size must be set in CSS (`-fx-icon-size`), not `setIconSize()`; 125% DPI snaps regions to a 0.8px grid; add root theme classes before `Stage.show()`; TestFX must call `FxToolkit.registerStage(Stage::new)` (never `registerPrimaryStage()`).
- **Weka / Build**: Weka 3.8.7 barely validates options: `RemoveUseless.setOptions` truncates `-M 50.5` to `50.0`, J48 silently drops `-C` under `-U` or `-R` (prints a warning only) — Waka always shows the string Weka will actually run; call `WekaPackageManager.loadPackages(false, false, false)` (avoids booting Swing); load package classes via `WekaPackageClassLoaderManager.forName` + `SerializationHelper.getObjectInputStream`; `weka.Run` blocks on ambiguous names (always pass FQCN); `DataSource` holds file handles on Windows (`deleteOnExit`); `weka-stable` brings 17 jars with illegal automatic module names (keep on classpath); `--enable-native-access` must name `javafx.graphics` as well as `ALL-UNNAMED`; Maven wrapper must use `only-script` because `.gitignore` ignores `*.jar`; pass `JAVA_HOME` JDK 25 per process; jpackage marks `Waka.exe` read-only, so `-Ppackage clean` fails on a second build until the flag is cleared.
- **S03/S04 JavaFX gotchas**: `ScrollBar` has no `valueChangingProperty()` (detect drags with mouse pressed/released filters); `Node.snapshot` takes 2 args but `Scene.snapshot` 1; a docked hosted panel hides the whole task view slot, so test visibility inside the view only; synthetic `MouseEvent`s need real scene coordinates (dispatch recomputes local x/y); `I18nAuditTest` only sees literal `Strings.get("key")` calls; Weka prints "Best first." (lower-case f).
