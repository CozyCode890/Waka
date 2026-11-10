<!--
READ WHEN : cold start · stage kickoff. Skip it otherwise — §STATE answers "where am I".
EDIT      : yours, written at /wrap.
CAP       : 50 lines. EXACTLY two blocks, newest first, 25 lines each at most.
HARD RULE : before dropping the third block, promote anything still true into FACTS.md and
            list it under FACTS.md §Promoted. Skip that and FACTS.md stays empty while this
            file quietly becomes the real memory at 400 lines.
-->

# Sessions

## 2026-11-10 — s17 · S01-T16 committed and verified; M02 stopped at its last gate
- S01-T16 was never committed by s16: `SegmentedBar`, `ExplorerTask`, `SegmentedBarTest`,
  `ShellFrame` and `waka.css` sat uncommitted for 26 days. Verified instead of trusted —
  clean build, 34/34 green, snapshots regenerated. Commit 8053647.
- The suite FAILED first for an environmental reason, not a code one: the 2026-10-20 Temurin
  update moved JAVA_HOME to jdk-21.0.13.9 at BOTH User and Machine scope, so surefire forked
  a 21 runtime against class file version 69.0. Fix is JAVA_HOME per build process; the
  machine's own env vars were NOT touched. FACTS 50 and 66 were stale on exactly this and
  are now ONE corrected line, which freed the line §Promoted needed at 90/90.
- s16's step-5½ batch is GONE: proposed in chat only, nothing recorded it, PROFILE.md never
  changed. Root cause — the `/wrap` skill file in `.claude/` has NO step 5½; only CLAUDE.md
  §RULES does, so a session following the skill skips it silently. PROPOSED, not done
  (`.claude/` has no §AUTHORITY row): add 5½ to the skill and make it write the batch into
  SESSION.md before asking, so a dying session cannot take the batch with it.
- §CAPS' own count command does NOT count blank lines. PROFILE.md is 39/40 by that command
  and 46 physical lines; s17's parent read the physical count and told the user 7 evictions
  were needed when 1 was. Every cap in this repo is in non-blank lines.
- P-013 EVICTED for cap with the user's yes — not retracted, not disproven; FACTS 46+47 and
  D-011/D-026 hold its content. P-007 sharpened med -> high on a second sighting of "chúng
  ta", a month after s12.
- M02 exit tests 1 AND 2 both still ungraded. P-018/019/020 are proposed with s17 quotes and
  the room for them is approved, but the user has not said which is a wrong read.
- NEXT: land that verdict — the rejected line into §Retracted with its reason, the approved
  one into its section — then M02-T04 closes M02. Only 2 of the 3 fit at 38/40.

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
