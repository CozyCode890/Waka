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
  `ShellFrame` between the segmented bar and the placeholder. 40px row, 28px controls, G-013's
  Apply/Stop pair swapping the accent, G-008's mono editable option string, both inert — no
  `onAction` at all, because a handler that silently does nothing reads as wired. 40/40 green.
- The test measures the SWAP, not the style classes: it records both buttons' bounds in each
  state, since "the control never moves or appears" IS the verdict. Pictures written for both
  themes AND both states — one picture cannot show a state swap.
- FOUND, and bigger than T17: JavaFX 27 loads NO variable font. `Cascadia Mono` and `Segoe UI
  Variable` are installed here and neither is among the 236 families JavaFX lists. No warning —
  the family is dropped, the SIZE still applies, so every string in this shell, the T14-T16
  pictures included, has rendered in JavaFX's "System" face, not §Type's Segoe UI Variable.
  `.waka-mono` now names Consolas, which is §Type's OWN second choice, so nothing LOCKED moved.
  A family list does not rescue it; that was tried. The body face is NOT changed — §Type is
  LOCKED and that row is the user's.
- WAITING ON THE USER, both ask-first: a FACTS `[gotcha]` for that finding, which needs a drop
  (FACTS is 90/90), candidate the `[proj]` "S03 is deliberately not split" line (frozen PLAN.md
  holds it); and the evictions below, since PROFILE.md is 40/40 and every landing costs one.
- Step 5½ batch, written here BEFORE asking, per the s16 loss. No s18 quote exists — the user
  never spoke in this session, which was started by s17 — so the two NEW lines cite D-lines, the
  evidence form D-043 admits. P-020 is re-proposed unchanged from s17, where the user judged it
  RIGHT; it was HELD for cap, never retracted.
  P-020 | 2026-11-10 | memory/ is overhead to be spent down, not a product — the M-track is pushed to close so the main app can resume, which ranks §RULES 8's collapse trigger above keeping the directory alive | evidence: s17 "cần bạn đẩy M track cảng nhanh càng tốt để tôi chuyển sang app chính" | conf: low
  P-021 | 2026-11-10 | A rule only counts once a mechanism enforces it — offered a README gate that would lapse at a milestone they refused it and took the gate on EVERY change rather than one they would have to remember, and the same reading bought the SessionStart hook over resting the system on compliance | evidence: D-037, D-005 | conf: med
  P-022 | 2026-11-10 | The expensive proof is pulled into the cheapest stage before it can compound — weka-stable declared in S01 though S01 makes no Weka call, jpackage rehearsed in S01 not S06, the hidden-test harness built before the layout, the UI graded before it is built | evidence: D-033, D-021 | conf: med
- NEXT: grade exit test 2 off the user's answers. A rejected line goes to §Retracted UNCHANGED
  with its reason, then M02-T04 closes M02. No rejection means M02 stays CURRENT — say so, never
  reinterpret an approval. M03 is s19's, and is blocked until M02 is DONE.

## 2026-11-10 — s17 · S01-T16 committed; M02 exit test 1 PASSED, test 2 still open
- S01-T16 was never committed by s16: `SegmentedBar`, `ExplorerTask`, `SegmentedBarTest`,
  `ShellFrame`, `waka.css` sat uncommitted for 26 days. Verified, not trusted: clean build,
  34/34 green, snapshots regenerated. Commit 8053647. NOT graded — the user has the pictures.
- The suite FAILED first for an environmental reason, now one FACTS `[env]` line: the 2026-10-20
  Temurin update moved JAVA_HOME to jdk-21 at BOTH scopes. Fixed per build process; the machine's
  environment variables were NOT touched.
- s16's step-5½ batch is GONE: proposed in chat only, nothing recorded it. Root cause — the
  `/wrap` command file in `.claude/` had NO step 5½; only CLAUDE.md §RULES did, so a session
  following the command skipped it silently. FIXED on the user's OWN yes: `.claude/commands/
  wrap.md` now carries 5½, orders the batch WRITTEN into SESSION.md BEFORE the user is asked, and
  states the evict-is-not-retract rule plus the ban on drafting a line in order to have it
  rejected. §AUTHORITY's `.claude/hooks/` row is widened to all of `.claude/`. STILL WRONG, and
  not s17's to touch: §RULES' own 5½ line still reads "propose 1-3 new P-lines in chat".
- §CAPS' count command does NOT count blank lines: PROFILE.md is 40/40 by it, 46 physical lines.
  s17's parent read the physical count and asked for 7 evictions when 1 was needed.
- Exit test 1 PASSED: three lines proposed with s17 ids and verbatim quotes; the user judged all
  three CORRECT, so exit test 2 gained nothing and M02 stays CURRENT. P-018 and P-019 landed
  (40/40); P-013 EVICTED for cap, not retracted (FACTS 46+47, D-011/D-026 hold it); P-007
  sharpened to high. P-020 was HELD for cap — its full text now sits in s18's block above.
