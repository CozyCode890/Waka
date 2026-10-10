<!--
READ WHEN : any coding request · debugging · stage kickoff · refactor.
EDIT      : adding a line is yours. Editing or deleting an existing line needs the user's yes.
CAP       : 90 lines. Over cap: propose which lines to drop, do not drop them yourself.
HARD RULE : one durable fact per LINE. If it will be false next month it is not a fact —
            it belongs in CURRENT.md.
-->

# Facts

Format: `[tag] fact — yyyy-mm-dd`

| tag | holds |
|---|---|
| `[env]` | machine, toolchain, paths — things about where this is built |
| `[pref]` | how the user wants to be worked with |
| `[proj]` | durable truth about this codebase |
| `[gotcha]` | a trap that already cost time once |

Every line about code must contain the English identifier it is about — the class, method or
file name — so a later session can grep for that name and actually find this line.

[env] Windows 11 IoT Enterprise LTSC, PowerShell 7 (pwsh), no WSL — 2026-10-06
[env] Project root is D:\Weka-GUI, git-tracked, initialised 2026-10-06 — 2026-10-06
[proj] PLAN.md was frozen 2026-10-06; stack is JDK 25 + JavaFX 27 + AtlantaFX 3.0.0 + weka-stable 3.8.7, GPLv3 — 2026-10-06
[env] This machine reports ProductName "Windows 10 IoT Enterprise LTSC 2024" but CurrentBuildNumber 26100, i.e. Windows 11 24H2 — 2026-10-06
[env] Weka 3-9-6 is installed at C:\Program Files\Weka-3-9-6; %USERPROFILE%\wekafiles holds repCache plus packages chiSquaredAttributeEval and userClassifier — 2026-10-06
[env] No Maven or Gradle on PATH (use the wrapper); winget and scoop are available; Inno Setup is not installed — 2026-10-06
[proj] Design reference is D:\Guzz — PySide6 + qfluentwidgets 1.11.3; its visual tokens live in the library's 68 compiled QSS resources, not in Guzz's own code, which holds only 3 colour constants — 2026-10-06
[proj] Fluent geometry baseline from the reference: nav rail 48px collapsed / 322px expanded, title bar 48px, workhorse corner radius 5px, content sheet radius 10px on the top-left corner only, selection indicator a 3x16 bar at radius 1.5 — 2026-10-06
[proj] Fluent surface alphas over Mica: content sheet rgba(255,255,255,0.5) light and 0.0314 dark, cards alpha 170 and 13, controls 0.7 and 0.0605 — nothing above the window is opaque — 2026-10-06
[gotcha] WekaPackageManager.loadPackages(boolean) calls refreshGOEProperties(), which boots KnowledgeFlowApp and Swing file choosers inside our process — always call loadPackages(false, false, false) — 2026-10-06
[gotcha] StageStyle.TRANSPARENT on Windows forces JavaFX's UploadingPainter unconditionally via WindowStage.needsUpdateWindow(), costing a full-frame GPU readback every frame — use StageStyle.UNIFIED for Mica — 2026-10-06
[gotcha] -Dprism.forceUploadingPainter caps JavaFX at 60fps and is not needed from JavaFX 27, where the D3DResourceManager BackBufferFormat fix landed — 2026-10-06
[gotcha] JavaFX TableView horizontal virtualization only engages when setFixedCellSize is set; measured 2026-10-08 at 10k rows it is fine to 500 columns, degraded at 1000 (opens in 4.2s), unusable at 2000 (opens in 10.6s) — 2026-10-08 supersedes the "50-100 columns" guess of 2026-10-06
[gotcha] Weka package classes are invisible to Class.forName — use WekaPackageClassLoaderManager.forName and SerializationHelper.getObjectInputStream for models built with package schemes — 2026-10-06
[gotcha] weka.Run prints a numbered menu and blocks on stdin for an ambiguous scheme name — always pass the fully-qualified class name from our side — 2026-10-06
[proj] weka-stable marks commons-compress optional so it is not inherited transitively; declare it explicitly or .arff.gz and .arff.bz2 loading fails at runtime — 2026-10-06
[proj] weka-stable 3.8.7 already depends on com.formdev:flatlaf:3.7.1 at runtime, so "Weka's GUI looks old" is no longer an accurate pitch — 2026-10-06
[proj] UI is graded before it is built: mockups in design\*.html, verdicts frozen in memory\DESIGN.md. W1 (shell) closed 2026-10-07; W2 is the options dialog at S02 kickoff — 2026-10-07
[gotcha] Nothing validates a memory write — the SessionStart hook only prints §STATE. Two parallel sessions can both rewrite §STATE, and /wrap step 1 (`git status --short memory/`) is the only detector — 2026-10-06
[gotcha] A session that dies without /wrap loses its SESSION.md block entirely; only what it wrote to PLAN/DECISIONS/FACTS as it went survives — tick CURRENT.md continuously, never in a batch at the end — 2026-10-06
[proj] memory\SOURCE.md is almost empty on purpose — it is a guess until src\ exists, and CLAUDE.md §RULES 8 folds it into CURRENT.md if no row ever reads it for real — 2026-10-06
[proj] App name is Waka — display name `Waka`, Maven artifactId `waka`, install dir `Waka`, GitHub repo `Waka`; the working copy stays D:\Weka-GUI (D-025) — 2026-10-07
[pref] All code is English — identifiers, comments, file and directory names, assets, config keys, console output — in plain words a student knows, no clipped abbreviations (D-023) — 2026-10-07
[pref] Code is written to be re-read, checked and inherited: where two forms do the same job, the clearer one wins over the shorter one (D-023) — 2026-10-07
[proj] Every UI string goes through a language pack from the first screen; English is the only pack in v1, Vietnamese is a separate later project (D-024) — 2026-10-07
[proj] No modal dialogs — the options editor and decision-tree views are reparentable hosted panels with close / pop-out / open-as-tab on their header (D-027) — 2026-10-07
[proj] The About screen carries the Weka attribution and the GPLv3 notice, so it is a licence obligation and not decoration (D-026) — 2026-10-07
[proj] The About music player needs javafx.media in the jlink image; audio is never committed — assets\audio\ ships empty with a README (D-026) — 2026-10-07
[proj] S00 is a risk spike the user added ahead of the shell; folding its three checks into S01's exit tests was offered and refused — they must be proven before anything rests on them — 2026-10-06
[proj] The jpackage app-image rehearsal sits in S01, not S06, so "it only runs from the IDE" is never true for long — 2026-10-06
[proj] S03 is deliberately not split despite carrying four proofs — one vertical slice must prove the engine split, run model, cancel and history at once — 2026-10-06
[env] Temurin JDK 25.0.4.1 lives at C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot and USER-scope JAVA_HOME points there; Machine JAVA_HOME and Machine PATH still point at jdk-21.0.12.101 (D-029) — 2026-10-07
[env] Maven 3.10.0 came from scoop and lives at %USERPROFILE%\scoop\apps\maven\current, whose bin is on User PATH; there is no mvn shim under scoop\shims — 2026-10-07
[gotcha] winget publishes no `Apache.Maven` package, and a User PATH entry is appended AFTER Machine PATH so it can never shadow a Machine-scope JDK — selecting a JDK without admin means JAVA_HOME, not PATH — 2026-10-07
[proj] JavaFX GA on the 27 line is the plain version string `27` (no 27.0.1 exists); AtlantaFX 3.x contains only 3.0.0; the `win`-classified jars needed at runtime resolve for javafx-base, -controls, -graphics and -media at 27 — 2026-10-07
[env] Display is 1920x1080 at 144Hz on an NVIDIA GeForce RTX 4050 Laptop GPU, driver nvldumdx.dll 32.0.16.1742, running JavaFX through D3D9Ex — 2026-10-08
[proj] Mica on StageStyle.UNIFIED is confirmed working on JavaFX 27 with com.sun.prism.d3d.D3DPipeline, so D-014 holds and no fallback is needed — 2026-10-08
[gotcha] DwmSetWindowAttribute(DWMWA_SYSTEMBACKDROP_TYPE) returns S_OK and still shows no Mica unless DwmExtendFrameIntoClientArea is called first with every MARGINS field at -1; without it only the caption recolours — 2026-10-08
[gotcha] A JavaFX window parked off the desktop is throttled by the window manager — identical work costs 16.35ms visible and 31.64ms hidden, so hidden-window frame times are junk; expect the same on an inactive Windows virtual desktop, which the shell cloaks — 2026-10-08
[gotcha] With nothing dirty JavaFX falls back to a 60Hz pulse timer, so an idle AnimationTimer baseline always reads ~16.00ms; that is not a floor, and on this 144Hz panel a fast TableView measures 4-9ms — 2026-10-08
[proj] 100,000 rows by 10 columns scrolls at avg 17.07ms (58.6fps), p95 28.64ms: it meets 60fps with no headroom left, so S03 must not add per-frame work to the row path — 2026-10-08
[gotcha] Dragging a TableView's vertical scrollbar rebuilds every visible cell in every visible column, so it collapses at 200 columns — far below the 500-column scrolling ceiling. Throttle the drag, do not just cap the columns — 2026-10-08
[gotcha] weka-stable drags 17 transitive jars whose automatic module names are illegal (netlib-native_* contain `native`, java-cup contains `11b`); javafx-maven-plugin drops them from the module path with a warning, and S01's jlink should expect the same fight — 2026-10-08
[gotcha] --enable-native-access=ALL-UNNAMED does not cover a named module; javafx.graphics loads its own natives and has to be listed by name as well — 2026-10-08
[pref] GUI tests run on a stage parked off the desktop at -4000,-4000; putting any window on the visible screen needs the user's permission asked first, every time, because they study on this machine while it is built (D-030) — 2026-10-08
[gotcha] weka.core.Version.VERSION reports 3.8.8-SNAPSHOT from inside the weka-stable:3.8.7 artifact, so the About screen must print the Maven coordinate and never that constant — 2026-10-08
[gotcha] weka.core.converters.ConverterUtils.DataSource keeps the file open after reading, so deleting a temp dataset right afterwards loses a race on Windows — use deleteOnExit — 2026-10-08
[proj] spike\ has its own standalone pom OUTSIDE the Maven reactor and outlives S00 on purpose — when JavaFX 28 lands, re-run its probes and compare against spike\README.md instead of arguing from memory — 2026-10-07
[gotcha] `java -version` on this machine answers 21 because Machine PATH wins; any check that a build really runs on JDK 25 must invoke `$env:JAVA_HOME\bin\java`, or it is a permanent false failure — 2026-10-07
[gotcha] TableView.scrollTo rebuilds cells to reach a row that may already be visible, a gesture no user performs, so it makes a scroll benchmark meaningless — drive sweeps with VirtualFlow.scrollPixels (wheel) and setPosition (thumb), and print how far each sweep actually moved — 2026-10-08
[gotcha] TestFX FxToolkit.registerPrimaryStage() SHOWS a stage of its own, so handing that stage to an Application whose start() calls Stage.initStyle throws "Cannot set style once stage has been set visible" — call FxToolkit.registerStage(Stage::new) before setupApplication, and park that TestFX stage too, because it is itself a visible window — 2026-10-08
[gotcha] JavaFX CSS looked-up values resolve COLOURS only — there is no numeric custom property, no letter-spacing and no text-transform — so DESIGN §Geometry lives in waka.app.Geometry as Java constants and §Type's .06em tracking cannot be expressed at all — 2026-10-08
[proj] testfx-junit5 declares no JUnit Jupiter dependency of its own, only testfx-core plus hamcrest and assertj, so Jupiter's version is ours to supply and a mismatch fails at class-load time instead of at resolve time — 2026-10-08
[gotcha] maven-wrapper-plugin 3.3.4 ignores -Dtype on the command line and warns "Parameter 'type' is unknown"; only-script must be set in pluginManagement, and .gitignore's *.jar rule would silently drop a classic wrapper jar from the commit — 2026-10-08
[gotcha] A JavaFX scene stylesheet is first applied at Stage.show(), so the style classes that select a palette must be on the root BEFORE show() — otherwise no looked-up colour is defined, every rule using one dies with "String cannot be cast to Paint", is logged and swallowed, and the first frame is unstyled; see WakaApplication.applyStylesheet and ColourTokenTest — 2026-10-08
[proj] memory\ is tracked inside the PUBLIC repo by the user's explicit intent, not by oversight — every automatic memory edit is meant to be a reviewable public diff (D-001) — 2026-10-08
[gotcha] .gitattributes pins eol (text LF, `*.cmd`/`*.bat` CRLF) because git's index ALWAYS stores LF — the variable is checkout, so without it each clone's core.autocrlf decides the line endings — 2026-10-08
[gotcha] This display is 120 DPI (125%), so JavaFX snaps every region UP to a whole device pixel on a 0.8px grid: DESIGN §Geometry's 35, 34, 26, 22 and the 2px accent bar each render up to 0.4px larger, while 48, 260, 40, 224, 32, 28 and 20 land exactly — compare through OffScreenApplicationTest.widthAsDrawn, never against the raw number — 2026-10-09
[gotcha] FontIcon.setIconSize() loses to any stylesheet and AtlantaFX sets -fx-icon-size on Ikonli's own style class, so every icon size lives in waka.css (.waka-rail-icon 20, .waka-document-tab-close 14); setting it in Java reads correctly and does nothing — 2026-10-09
[proj] waka-core declares no JavaFX dependency at all, so an `import javafx.*` inside it fails to COMPILE rather than failing review — D-016's module boundary is enforced by the build, not by discipline — 2026-10-08
[proj] The Windows light/dark theme is read through FFM `RegGetValueW` on `AppsUseLightTheme`, cross-checked in a test against `reg.exe`, so no AWT or JavaFX desktop property is involved — 2026-10-08
[gotcha] A file read can hand back a STALE snapshot — s09's first read of CURRENT.md was the version at commit 8c730b3, four commits behind — so in a long session re-read a memory file before trusting it, and settle "what changed" with `git status`/`git log`, never from memory — 2026-10-08
[gotcha] ShellSnapshot renders a region to a PNG with Scene.snapshot on the off-desktop stage, so grading a region never puts a window on the visible screen and D-030 is untouched — this is the mechanism §RULES 5 requires for every region built — 2026-10-09
[gotcha] Ikonli Feather's Java constant is Feather.DATABASE, not FTH_DATABASE — the `fth-*` form is the CSS name only, so a Java reference built from the CSS name does not compile — 2026-10-09

## §Promoted
2026-10-07/08 — s01+s02+s04: two `[gotcha]` lines, the `[proj]` SOURCE.md line, the three `[proj]` lines on why S00 is a spike, why jpackage rehearses in S01 and why S03 stays unsplit, and the `[pref]` process-vocabulary line. Everything else was already D-001..D-008, D-020, D-023..D-028, PLAN or CLAUDE.md. s03 promoted nothing: D-021, D-022, DESIGN §Ledger (G-002/010/013/016), §Mockups and the "draw first" `[pref]` line already held it. The unapproved §CAPS `DESIGN 110` that s04 and s06 both carried was settled on 2026-10-08 at 140.
2026-10-08 — s05+s07: the `[proj]` spike\ line, the `[gotcha]` `java -version` line, the `[pref]` test-hidden line (D-030) and the two `[gotcha]` lines on weka.core.Version and DataSource. The rest was D-029, the facts already above, the reworded STAGES exit test, or the `28-ea+11` sighting that goes stale the day 28 ships.
2026-10-08 — s08 dropped s06: only the `[gotcha]` on TableView.scrollTo; everything else was already a fact here (Mica's two DWM calls, off-desktop throttling, the idle pulse timer, 17.07ms, the 500-column ceiling, the 200-column drag, weka's 17 illegal module names), or D-034, or bookkeeping now in done\S00-prove-the-stack.md. s09 dropped s07: nothing promoted, every line of it already lived elsewhere; two stale lines were deleted with the user's approval — "No Weka GUI source exists yet" and "JDK 25 is not installed yet".
2026-10-09 — s10 dropped s08: the two lines above on memory\ being public by intent and on .gitattributes/eol. NOT promoted and deliberately so: D-036 already holds the Vietnamese README, D-037 the `docs` row and README's §AUTHORITY lock, D-026 the `assets/audio/*` ignore, and CLAUDE.md §CAPS the `README 200` line; the LICENSE hash-match against C:\Program Files\Weka-3-9-6\COPYING was a one-off check that will not be redone, and README's "no app yet" opening is the stale line §STATE already tracks. Also promoted here, from this session rather than from a dropped block: the two `[gotcha]` lines on DPI snapping and FontIcon.setIconSize, because both govern every region still to be built in S01 and all of S02.
2026-10-09 — s11 dropped s09: the two `[proj]` lines above on waka-core refusing JavaFX at compile time and on the FFM `RegGetValueW` theme read, and the `[gotcha]` on a stale file snapshot. Everything else in s09 was already held elsewhere — D-034 (FindWindowW, `--add-exports` dropped), D-016 (the reactor), DESIGN §Ledger plus ColourTokenTest (the thirteen AtlantaFX token names), and FACTS lines 80, 81, 82 and 84 (FxToolkit.registerPrimaryStage, waka.app.Geometry, testfx-junit5's missing Jupiter, the stylesheet applied at show()). The JUnit 5.14.4 / TestFX 4.0.18 pin lives in the root pom and is greppable there; "Central is at 6.1.3" goes stale by itself. s09's NEXT line is done. DELETED with the user's approval, because PROFILE.md now holds them or CLAUDE.md always did: the `[pref]` lines on Vietnamese replies (PROFILE §Always, and its "every memory file stays in English" half is now simply wrong — D-040 exempts PROFILE.md), on showing a plan and waiting (§AUTHORITY plus §RULES 6), and the two on multiple-choice questions and naming a recommendation (both §RULES 5, sentence one). The three remaining `[pref]` lines — 29, 45 and 73, on concreteness, on drawing UI before asking and on demonstrating process vocabulary — carry content no rule holds, so they migrate to PROFILE.md in M01 as proposed P-lines, not here.
2026-10-09 — s12 dropped s10: the two `[gotcha]` lines above on ShellSnapshot/Scene.snapshot and on Feather.DATABASE vs FTH_DATABASE. MIGRATED OUT, executing s11's plan in the line above, now that M01 is CURRENT: the three `[pref]` lines on concreteness, on drawing UI before asking and on demonstrating process vocabulary left here and became ONE line, PROFILE.md P-010 — they were three sightings of one trait, not three facts. That migration is what made room to promote at all; FACTS.md had been sitting at exactly 90/90. Considered and NOT promoted: the `[gotcha]` that a StackPane neither aligns unmanaged children nor centres two differently sized ones identically (0.6px is the floor) — real, but it lost the last free line to the two above and S01-T16 onward will meet it again; and `mvnw -pl app` failing on the uninstalled waka-core, which D-016 and the waka-core line already cover. Everything else in s10 was already held: D-030 and the off-desktop lines, the DPI-snapping and FontIcon.setIconSize lines s10 itself promoted, DESIGN §Ledger's `rail` and `doctabs` verdicts, and §RULES 5's own text. s10's NEXT (S01-T16) is still the S-track's next task, unchanged and still gated behind M03.
<!-- /wrap lists here which SESSION.md lines became facts, so nothing is dropped silently.
     Shape: 2026-10-06 — promoted from s01: [env] ..., [proj] ... -->
