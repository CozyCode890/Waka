<!--
READ WHEN : cold start · stage kickoff. Skip it otherwise — §STATE answers "where am I".
EDIT      : yours, written at /wrap.
CAP       : 50 lines. EXACTLY two blocks, newest first, 25 lines each at most.
HARD RULE : before dropping the third block, promote anything still true into FACTS.md and
            list it under FACTS.md §Promoted. Skip that and FACTS.md stays empty while this
            file quietly becomes the real memory at 400 lines.
-->

# Sessions

## 2026-10-09 — s11 · memory gains a seventh dimension: PROFILE.md, who the user is
- S01 paused at the user's word at 15/32; nothing under app\ touched. One commit, 1c9f757.
- Asked for a memory dimension holding language, character and thinking habits — planned, then
  staged, then split into tasks like the Java side. 16 questions asked, D-038..D-041 recorded.
- Why §Always rides the SessionStart hook (D-005 built it for state surviving compaction): every
  other memory file is row-gated — right for a fact, useless for a voice, since `trivial` reads none.
- Measurement killed the obvious option: a 12-line §VOICE block in CLAUDE.md plus its §AUTHORITY
  row and §CAPS entry is 14 lines against 13 of headroom. CLAUDE.md is now 78/85.
- No §RULES line spent — D-037 settled that a §ROUTER or §AUTHORITY row is not "ADD a rule"; and
  §RULES 5's CURRENT.md batching never bound, since all 16 were answered in-session, ASK still 0.
- PROFILE.md ships 34/40 with §Retracted ALREADY non-empty: P-004 was Claude's own read, "show
  the artifact INSTEAD of explaining", rejected the same hour and corrected by P-005 — both.
- Wrong twice: the P-lines were stamped s10, but s10 is the PREVIOUS session's uncommitted wrap
  — now s11; and §Always's second bullet was §RULES 5 restated, so paid for twice.
- NEXT: M00-T09, open a session and confirm the boot output carries §Always; then T10, a
  `trivial` reply graded against it. FACTS.md is OVER cap with a drop proposal pending.

## 2026-10-09 — s10 · S01-T13..T15, and a rule that changed how UI gets graded
- 15/32, 29 tests green, nothing ever on screen. Shell frame, rail, document tabs.
- The session's real output is a METHOD. Asked for numbers on every choice, then corrected:
  "visualize" meant render THE REGION, not a chart. §RULES 5 now says every region built is
  rendered to a picture to be graded, and a drawing of what you think the code does is not one.
  `ShellSnapshot` uses `Scene.snapshot` on the off-desktop window, so D-030 is never touched.
- That unblocked grading UI with no mockup at all: DESIGN §Ledger rows `rail` and `doctabs` are
  the first verdicts in this project taken off the running application. W1 only covered shape.
- Two `[gotcha]` lines promoted today govern everything still to be built: 125% DPI snapping,
  and `FontIcon.setIconSize()` losing to AtlantaFX's stylesheet.
- Verified rather than assumed, and both would have failed: Feather's Java constant is
  `DATABASE`, not `FTH_DATABASE` (`fth-*` is the CSS name); and 20px set in Java came out 18.
- Abandoned, each for a real reason: an unmanaged accent bar positioned by hand (a StackPane
  does not align unmanaged children) — now a VBox row that always reserves 2px and toggles
  `visible`, so no label ever shifts; a one-line expression picking the next active tab on
  close (wrong when closing the LAST of three) — now three written-out cases with a test;
  and asserting the unsaved dot and close X share an exact centre (a StackPane centres two
  differently sized children and snaps each, so 0.6px apart is the floor, not a defect).
- Wrong twice, corrected in place: §CAPS counts with `Measure-Object -Line`, which SKIPS blank
  lines; and CURRENT.md was not over cap before this session — my own T13 note pushed it over.
- Ikonli is in app\pom.xml. `mvnw -pl app` alone fails on the uninstalled waka-core, not on
  Ikonli — build the whole reactor.
- NEXT: S01-T16, the segmented bar. It is the first screen with a real UI string, so D-024
  forces T26's `ResourceBundle` to come forward with it — mechanism first, never hard-coded
  words with a promise to extract them. Then T17-T20, and the user looks at the whole layout.
