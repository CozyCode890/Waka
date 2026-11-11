<!--
READ WHEN : the `profile` row, or the kickoff or close of an M-stage. NOT for a one-line edit.
EDIT      : status flips and done-dates are yours. Adding, removing or reordering an M-stage, or
            rewording a goal or an exit test, needs the user's yes. D-041.
CAP       : 90 lines. This file ARCHIVES into memory/done/ when M03 closes — it is scaffolding
            with a death date, not a seventh permanent file.
HARD RULE : task detail for the CURRENT M-stage only, per D-004. M01-M03 carry a goal and two
            exit tests and nothing else until their turn comes.
-->

# M-track — memory's seventh dimension

## Goal
memory/ records the project in six dimensions and the person in none. Language habits, working
habits and reasoning habits shape every reply — including the `trivial` row, which reads no file
at all — so the one thing that affects all output is the one thing memory does not hold. This
track adds PROFILE.md and the loop that fills it. Decided across D-038..D-041.

## Why it can fail, and what stops it
This is the first memory file the repo cannot refute. A wrong fact is killed by the code; "likes
dense answers" is killed by nothing, so the default failure is a file of agreeable guesses that
nobody can argue with. Three brakes: evidence on every line, a retraction trail that makes a
changed mind visible in the diff, and M02's exit test, which did not pass until the user had
rejected a line out loud — RETIRED 2026-11-11, so that third brake is GONE and two remain.

## Stages
Status: `TODO` | `CURRENT` | `DONE (yyyy-mm-dd)`. Exactly one may be `CURRENT`.

### M00 — The container
goal      : PROFILE.md exists, is governed by §AUTHORITY, and reaches every reply
exit test : the §AUTHORITY rows, the §CAPS entries and the `profile` §ROUTER row are all in place, and a fresh session's boot output carries §Always
exit test : a reply on the `trivial` row — which reads no file — demonstrably follows an §Always line
depends   : none
status    : DONE (2026-10-09)

### M01 — The harvest
goal      : §Language, §Character and §Thinking are filled from evidence that already exists in this repo and its transcripts
exit test : RETIRED 2026-10-10 on the user's yes — the instrument cannot discriminate: the profile-less baseline scored 15/20 over two sets and 10/10 on set 2, and all ~5 non-engineering-determined lines of the 37 went into set 1, leaving 0 items that could measure the file
exit test : RETIRED 2026-10-10 on the user's yes after failing TWICE — run 2 graded by the user: picks 1-A, 2-A, pair 3 indistinguishable against a key of 1-B, 2-A, 3-B, so §Language lost one, won one, and a tie is a FAIL by the test's own rule; over both runs it stands at 2 wins / 2 losses / 2 ties on six judgments with the direction FLIPPED on both prompts that had a winner, and the key's own figures — variant 11 tool calls against the control's 19 — mean read-depth predicts both outcomes without §Language doing anything
depends   : M00
status    : DONE (2026-10-10)

### M02 — The loop
goal      : /wrap grows the file by proposing lines the user approves, so Claude never writes one unilaterally
exit test : PASSED s17, 2026-11-10 — three lines proposed at /wrap, each carrying the s17 id and a verbatim Vietnamese quote; P-018 and P-019 approved and landed, P-020 held for cap and landed in s18
exit test : RETIRED 2026-11-11 on the user's yes — SIX proposals across s17 and s18 (five distinct; P-020 was re-proposed after being held for cap), each carrying a session id and a verbatim quote or the D-043 form, and the user judged all SIX RIGHT: §Retracted still holds only P-004, from s11, which Claude retracted itself. The test passes only when Claude is WRONG about the user — a variable neither side controls — while drafting a line Claude disbelieves is banned by the brake above, so it measures luck, not the loop
depends   : M01
status    : DONE (2026-11-11)

#### Tasks
- [x] M02-T01 Add step 5½ to /wrap in CLAUDE.md: after writing SESSION.md (step 4), scan the
      session for user-facing choices the user made and words they used, then propose 1-3 new
      P-lines in chat — each carrying this session's id and a verbatim Vietnamese quote. The
      user approves, edits or rejects each one before any line touches PROFILE.md.
- [x] M02-T02 Run a real S01 work session (T16 or later) that ends at /wrap, exercise the new
      step, and land 1-3 approved lines in PROFILE.md. Exit test 1 is graded here.
- [x] M02-T03 Among the proposed lines, at least one must be rejected by the user, and it must
      appear in §Retracted unchanged with its reason appended. If T02's batch has no rejection,
      a second session runs until one does. Exit test 2 is graded here.
- [x] M02-T04 Update CLAUDE.md §STATE to close M02, flip PROFILE-PLAN status to DONE, and
      confirm both exit tests passed with their session ids.

T02 PASSED in s17, 2026-11-10 — exit test 1 graded: three lines proposed at /wrap, each carrying the
s17 id and a verbatim Vietnamese quote; P-018 and P-019 approved by the user and landed, P-020 HELD
for cap. The S01 work in s17 was finishing, verifying and committing T16 (8053647), not writing it.
T03 is still OPEN: the user judged all three lines CORRECT, so nothing reached §Retracted and no
rejection exists to grade. M02 stays CURRENT.
s18, 2026-11-11 — a FRESH batch (P-020 re-proposed, P-021, P-022) was written to SESSION.md before the user was asked, per the s16 fix. The user answered the cap question only: P-020 LANDED and P-006 was EVICTED for cap. P-021 and P-022 were then judged CORRECT by the user: APPROVED but HELD for cap, so §Retracted is still empty of anything from this batch. T03 remains OPEN and exit test 2 UNGRADED. Across s17 and s18 SIX lines have now been proposed and SIX judged right, which is the finding this test has produced so far — the honest reading is that the test may not be reachable by proposals Claude believes, since drafting one it does not believe is banned by its own brake. DECIDED by the user at the end of s18: run a THIRD batch at s19's /wrap rather than retire the test, which costs no extra session because step 5½ proposes lines anyway — and if that batch is also 0-rejected there are nine judgments to retire on instead of six.

### M03 — Graduation and the collapse check
goal      : proven lines become stated rules, and the whole dimension is measured against §RULES 8
exit test : at least one P-line has graduated into RULES.md and been removed from PROFILE.md
exit test : memory/ is re-measured against its 84,106-char baseline and this dimension is either justified in one line or folded
depends   : M02
status    : TODO

## M00 — closed 2026-10-09, task detail retired per D-004
Produced PROFILE.md (36/40), its §AUTHORITY and §CAPS rows, the `profile` §ROUTER row, and
print-state.ps1 printing §Always at boot; both exit tests graded in s12. Lesson M01 confirmed
twice: bullet 1 passes while proving NOTHING; D-042 alone keeps it. Ban now in §Always' comment.

## M01 — closed 2026-10-10, task detail retired per D-004
T01-T05 seeded §Language from s12 (P-006, P-007) and bought D-042, D-043 at 0 net lines. T06 ran
exit test 1 at 6/10 against bar 7 while a profile-less baseline took 5/10 — measured worth, ONE
item, D-036, won only because the file holds Vietnamese at all. T07 and T10 turned the four misses
into P-013, P-015, P-017, leaving P-008, P-009, P-011 and four candidates unwritten. T08 built
three cold controls; T09's blind pick FAILED in both runs.

## Both exit tests FAILED on 2026-10-10, and the failures ARE M01's finding
Exit test 1 had the wrong null: 3.03 is chance, but a profile-less agent scores 5/10 on these
items, so bar 7 needed only two real ones. Both tests are RETIRED. Exit test 2's prompt 3 was void
by construction in run 1 — §RULES 5 demands repo-measured numbers while both sides were barred
from the repo, so that tie measured the prompt, not §Language; run 2 reworded it, and failed too.
Pair 2 was lost to a line that already existed. P-010 decided the user's pick, yet sits in
§Character behind the row gate, while "giải thích cái rail đi" lands on `trivial`, which reads no
file — so it reached neither side. P-010 is now §Always bullet 4, the only change today that a
measurement bought. P-001 and P-003 were EVICTED for cap, not retracted: neither was rejected nor
disproven, the CAP rule says the weakest lines go, and P-001 restated §RULES 5 already. P-011
(D-029, D-030) is held — it maps to item 7, which the baseline answers too.

## §Recipes — exit test 2's design only; exit test 1's recipe retired with the test, 2026-10-10
Exit test 2 — prompts "s01 giờ sao rồi" · "giải thích cái rail đi" · "nên làm segmented bar trước
hay bottom panel trước". Both sides MAY read the repo except PROFILE.md and this file, or §RULES 5
makes prompt 3 unanswerable; controls first, blind pick, order flipped. Pass = wins all three.
