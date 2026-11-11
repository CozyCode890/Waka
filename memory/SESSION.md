<!--
READ WHEN : cold start · stage kickoff. Skip it otherwise — §STATE answers "where am I".
EDIT      : yours, written at /wrap.
CAP       : 50 lines. EXACTLY two blocks, newest first, 25 lines each at most.
HARD RULE : before dropping the third block, promote anything still true into FACTS.md and
            list it under FACTS.md §Promoted. Skip that and FACTS.md stays empty while this
            file quietly becomes the real memory at 400 lines.
-->

# Sessions

## 2026-11-10 — s18 · S01-T17 committed; M02 batch proposed, exit test 2 NOT yet graded
- S01-T17 done, commit 2fd2d4a: `Toolbar` + `ToolbarTest` in `waka.app.shell`, wired into
  `ShellFrame` under the segmented bar. 40px row, 28px controls, G-013's Apply/Stop pair swapping
  the accent, G-008's mono editable option string, both inert — no `onAction`. 40/40 green.
- The test measures the SWAP, not the style classes: it records both buttons' bounds in each
  state, since "the control never moves or appears" IS the verdict. Pictures for both themes AND
  both states — one picture cannot show a state swap.
- FOUND, and bigger than T17: JavaFX 27 loads NO variable font. `Cascadia Mono` and `Segoe UI
  Variable` are installed here and neither is among the 236 families JavaFX lists. No warning —
  the family is dropped, the SIZE still applies, so every string in this shell, the T14-T16
  pictures included, renders in JavaFX's "System" face. `.waka-mono` now names Consolas, §Type's
  OWN second choice, so nothing LOCKED moved. The body face is NOT changed — §Type is the user's.
- PAID: the FACTS `[gotcha]` for that finding went in on the user's yes, against the `[proj]` "S03
  is deliberately not split" line, whose rationale belongs to frozen PLAN.md. FACTS stays 90/90.
- Step 5½ batch, written here BEFORE asking, per the s16 loss. No s18 quote exists — the user
  never spoke here — so the two NEW lines cite D-lines, the form D-043 admits. OUTCOME: the user
  took the cap recommendation and nothing more. P-020 LANDED in §Thinking, unchanged from s17.
  P-006 was EVICTED for cap, NOT retracted — nothing refuted it, and its load-bearing half
  ("brevity is typing speed, not a request for a short answer", s12) survives only here and in
  git. P-021 and P-022 were then judged CORRECT — APPROVED but HELD for cap, so no rejection.
  P-020 | 2026-11-10 | memory/ is overhead to be spent down, not a product — the M-track is pushed to close so the main app can resume, which ranks §RULES 8's collapse trigger above keeping the directory alive | evidence: s17 "cần bạn đẩy M track cảng nhanh càng tốt để tôi chuyển sang app chính" | conf: low
  P-021 | 2026-11-10 | A rule only counts once a mechanism enforces it — offered a README gate that would lapse at a milestone they refused it and took the gate on EVERY change rather than one they would have to remember, and the same reading bought the SessionStart hook over resting the system on compliance | evidence: D-037, D-005 | conf: med
  P-022 | 2026-11-10 | The expensive proof is pulled into the cheapest stage before it can compound — weka-stable declared in S01 though S01 makes no Weka call, jpackage rehearsed in S01 not S06, the hidden-test harness built before the layout, the UI graded before it is built | evidence: D-033, D-021 | conf: med
- NEXT: s19 runs a THIRD batch at its /wrap — the user chose that over retiring the test, keeping
  the brake rather than closing M02 a session sooner (s18 "Batch thứ ba ở s19"; qualifies P-020).

## 2026-11-10 — s17 · S01-T16 committed; M02 exit test 1 PASSED, test 2 still open
- S01-T16 was never committed by s16: `SegmentedBar`, `ExplorerTask`, `SegmentedBarTest`,
  `ShellFrame`, `waka.css` sat uncommitted for 26 days. Verified, not trusted: clean build,
  34/34 green, snapshots regenerated. Commit 8053647. NOT graded — the user has the pictures.
- The suite FAILED first for an environmental reason, now one FACTS `[env]` line: the 2026-10-20
  Temurin update moved JAVA_HOME to jdk-21 at BOTH scopes. Fixed per build process, not machine-wide.
- s16's step-5½ batch is GONE: proposed in chat only, nothing recorded it. Root cause — the
  `/wrap` command file in `.claude/` had NO step 5½, only CLAUDE.md §RULES did, so a session
  following the command skipped it silently. FIXED on the user's OWN yes: `.claude/commands/
  wrap.md` now carries 5½, orders the batch WRITTEN into SESSION.md BEFORE the user is asked, and
  states evict-is-not-retract plus the ban on drafting a line to have it rejected. §AUTHORITY's
  `.claude/hooks/` row widens to all of `.claude/`. STILL WRONG: §RULES' own 5½ line reads "in
  chat". §CAPS' count command does NOT count blank lines.
- Exit test 1 PASSED: three lines proposed with s17 ids and verbatim quotes; the user judged all
  three CORRECT, so exit test 2 gained nothing and M02 stays CURRENT. P-018 and P-019 landed;
  P-013 EVICTED for cap, not retracted (FACTS 46+47, D-011/D-026); P-007 sharpened to high.
