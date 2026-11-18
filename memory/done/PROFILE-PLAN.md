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


### M03 — Graduation and the collapse check
goal      : proven lines become stated rules, and the whole dimension is measured against §RULES 8
exit test : PASSED 2026-11-18 — P-010 (3 independent sightings, the most of any line) stands in RULES.md §User -> Claude and is gone from PROFILE.md §Character, which drops to 39/40. Not a retraction: §Retracted is untouched, as the graduation path in this file's own header requires. The user typed it? No — they granted Claude a one-line exception to §AUTHORITY's `RULES.md | nothing, ever`, recorded with its scope in D-045, after the line was quoted verbatim in chat
exit test : PASSED 2026-11-18 — memory/ measures 123,439 chars against the 84,106 baseline (+46.8%), of which this dimension is 13,396 (34.1% of the growth; the other six added 25,937 without it) and PROFILE.md's live cost is 5,331 = 4.3%. JUSTIFIED on the user's yes, in one line: §Always is the only memory content that reaches `trivial` and `where`, the two rows that read no file, and the other six dimensions cannot reach them by construction. FOLD was offered with its own numbers and refused — folding whole saves 5,331 but drops "Reply in Vietnamese" from 12 router rows to 2
depends   : M02
status    : DONE (2026-11-18)

#### Tasks
- [x] M03-T01 Measure every P-line — sightings, `conf`, whether it is already an §Always bullet,
      and what graduating it frees against PROFILE.md's 40/40 — and put 2-3 candidates to the
      user carrying those numbers. §AUTHORITY makes RULES.md read-only to Claude, so the
      deliverable is the exact line for the user to paste, never an edit.
- [x] M03-T02 Once the user confirms the line is in RULES.md, delete it from PROFILE.md. A
      graduation is NOT a retraction, so nothing goes to §Retracted. Exit test 1 graded here.
- [x] M03-T03 Re-measure memory/ in chars against the 84,106 baseline, per file and per
      dimension, and put justify-or-fold to the user with numbers on both sides. §RULES 8's
      collapse trigger is the fold path and a fold is a PASS. Exit test 2 graded here.
- [x] M03-T04 Archive this file into memory/done/ (D-041), flip M03 to DONE, and rewrite §STATE
      to drop the mtrack line and point NEXT at S01-T18.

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

## M02 — closed 2026-11-11, task detail retired per D-004
T01 put step 5½ in CLAUDE.md §RULES and, after s16's batch died unrecorded in chat, in
`.claude/commands/wrap.md` too — defect and fix are 83feaa8, which is why s18 wrote its batch into
SESSION.md BEFORE asking. T02-T04: SIX proposals over s17 and s18 (five distinct), THREE landed,
ZERO written unilaterally. P-006 and P-013 were EVICTED for cap — not a rejection, not a
retraction, nothing refuted either, and that distinction is why exit test 2 never had a candidate.
