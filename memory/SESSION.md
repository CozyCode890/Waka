<!--
READ WHEN : cold start · stage kickoff. Skip it otherwise — §STATE answers "where am I".
EDIT      : yours, written at /wrap.
CAP       : 50 lines. EXACTLY two blocks, newest first, 25 lines each at most.
HARD RULE : before dropping the third block, promote anything still true into FACTS.md and
            list it under FACTS.md §Promoted. Skip that and FACTS.md stays empty while this
            file quietly becomes the real memory at 400 lines.
-->

# Sessions

## 2026-11-10 — s17 · S01-T16 committed; M02 exit test 1 PASSED, test 2 still open
- S01-T16 was never committed by s16: `SegmentedBar`, `ExplorerTask`, `SegmentedBarTest`,
  `ShellFrame`, `waka.css` sat uncommitted for 26 days. Verified, not trusted: clean build,
  34/34 green, snapshots regenerated. Commit 8053647. NOT graded — the user has the pictures.
- The suite FAILED first for an environmental reason: the 2026-10-20 Temurin update moved
  JAVA_HOME to jdk-21.0.13.9 at BOTH scopes, so surefire forked a 21 runtime against class
  file version 69.0. Fix is JAVA_HOME per build process; the machine's env vars were NOT
  touched. FACTS 50+66 were stale on this, now ONE line, which freed §Promoted's at 90/90.
- s16's step-5½ batch is GONE: proposed in chat only, nothing recorded it. Root cause — the
  `/wrap` command file in `.claude/` had NO step 5½; only CLAUDE.md §RULES did, so a session
  following the command skipped it silently. FIXED on the user's OWN yes, after a peer session's
  relay of that yes was refused: `.claude/commands/wrap.md` now carries 5½ and orders the batch
  WRITTEN into the step-4 SESSION.md block BEFORE the user is asked, plus the evict/hold-is-not-
  retract rule and the ban on drafting a line in order to have it rejected. §AUTHORITY's
  `.claude/hooks/` row is widened to all of `.claude/`. STILL WRONG, and not s17's to touch:
  §RULES' own 5½ line still reads "propose 1-3 new P-lines in chat".
- §CAPS' count command does NOT count blank lines: PROFILE.md is 39/40 by it, 46 physical
  lines. s17's parent read the physical count and asked for 7 evictions when 1 was needed.
- Exit test 1 PASSED: three lines proposed with s17 ids and verbatim quotes; the user judged
  all three CORRECT, so exit test 2 gained nothing and M02 stays CURRENT. P-018 and P-019
  landed (40/40); P-013 EVICTED for cap, not retracted (FACTS 46+47, D-011/D-026 hold it);
  P-007 sharpened to high. P-020 is HELD FOR CAP — right, per the user, but there was no
  room, so its text survives here per the P-011 held precedent: "P-020 | 2026-11-10 |
  memory/ is overhead to be spent down, not a product — the M-track is pushed to close so
  the main app can resume, which ranks §RULES 8's collapse trigger above keeping the
  directory alive | evidence: s17 "cần bạn đẩy M track cảng nhanh càng tốt để tôi chuyển
  sang app chính" | conf: low". Which 2 of 3 landed was s17's call, forced by cap.
- NEXT: M02-T03 — the next /wrap proposes a FRESH batch and needs ONE rejection to close M02.

## 2026-10-15 — s16 · M02-T01 done (/wrap step 5½); S01-T16 Segmented bar built (exit test 1)
- Completed M02-T01: added step 5½ to /wrap in CLAUDE.md per Option 1 approved by user.
- Executed real S01 work for M02-T02: built `SegmentedBar` and `ExplorerTask` in `waka.app.shell`.
  32px height (Geometry.SEGMENTED_BAR_HEIGHT), six Explorer words in exact Weka order,
  never shortened/translated (G-007, D-024), horizontal scroll on narrow width via ScrollPane.
- Integrated into `ShellFrame`; styled in `waka.css` with `--ctl`, `--stroke-ctl`, `--accent-sub`.
- 5 new tests in `SegmentedBarTest`, 34/34 tests green across reactor.
- Snapshot PNGs written to `app\target\shell-review\s01-t16-segbar-*.png` (whole-window & 4x).
- Ticked S01-T16 in CURRENT.md.
- Exercised step 5½ of /wrap: proposed P-lines in chat for user approval.
- NEXT: M02-T03 (rejection of a proposed line) / M02-T04 (close M02).
