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
changed mind visible in the diff, and M02's exit test, which does not pass until the user has
rejected a line out loud.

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
exit test : a session that has read only PROFILE.md predicts the user's pick on 10 of DECISIONS.md's 37 D-lines, field `why` masked, scoring >=7/10 against a chance expectation of 3.03 — "above chance" passed at 4/10, one lucky guess
exit test : three A/B pairs — the same answer with and without §Language, control written first in a session that has not read it — and the user picks the §Language version
depends   : M00
status    : CURRENT

### M02 — The loop
goal      : /wrap grows the file by proposing lines the user approves, so Claude never writes one unilaterally
exit test : one real session ends at /wrap with 1-3 proposed lines, each carrying a session id and a verbatim quote
exit test : the user has rejected at least one proposed line, and it sits in §Retracted with its reason
depends   : M01
status    : TODO

### M03 — Graduation and the collapse check
goal      : proven lines become stated rules, and the whole dimension is measured against §RULES 8
exit test : at least one P-line has graduated into RULES.md and been removed from PROFILE.md
exit test : memory/ is re-measured against its 84,106-char baseline and this dimension is either justified in one line or folded
depends   : M02
status    : TODO

## M00 — closed 2026-10-09, task detail retired per D-004
Produced PROFILE.md (36/40, five sections, §Retracted non-empty from day one), its §AUTHORITY and
§CAPS rows, the `profile` §ROUTER row, and print-state.ps1's Get-Section printing §Always at boot.
Both exit tests were graded in s12, the second by the user on a real `trivial` reply.
Learned, and it governs M02: bullet 1 passed exit test 2 while proving NOTHING — a Vietnamese
reply happens by mirroring anyway. Only bullet 2, the one carrying numbers, discriminated at all.

## Found while building M00
A §Always bullet must be absent from CLAUDE.md and RULES.md, or the session pays for it twice.
The first draft's second bullet was §RULES 5 restated, caught only on re-reading. Now a rule in
PROFILE.md's §Always comment — and narrowed by D-042 once M01's citation rule exposed bullet 1
as the one bullet resting on no observation: RULES.md is cold/kickoff only, so deleting it would
have left `trivial` and `where` with no Vietnamese instruction at all.

## M01 — tasks
T01 | DONE 2026-10-09 | §Language seeded from s12's own verbatim — P-006, P-007; P-002 and P-003 sharpened to `high`
T02 | DONE 2026-10-09 | D-043 admits `evidence: D-NNN`; the format line and HARD RULE were folded to carry it at 0 net lines
T03 | DONE 2026-10-09 | D-042 narrows the §Always duplication ban; bullets 2 and 3 now cite P-002 and P-005
T04 | DONE 2026-10-09 | exit test 1 given a regenerable recipe and a real bar — §Recipes below
T05 | DONE 2026-10-09 | exit test 2 given a protocol with controls-first and two routes to a virgin session — §Recipes below
T06 | run exit test 1 in a FRESH session reading only PROFILE.md. Record the score AND which items missed
T07 | write the two held lines below only if T06's misses are the gap they fill; otherwise rewrite them from what actually missed
T08 | capture exit test 2's three controls from a row that never reads the full PROFILE.md — `trivial`, `where`, `edit`, `debug`
T09 | run the three variants, then the user's blind pick; a pair they cannot tell apart is a FAIL, not a tie
T10 | §Character from D-lines now that D-043 allows it — §Character holds 2 lines against 37 decisions

Held, not rejected. Writing these before T06 runs would pre-fill the answer to the test that
measures them. The verbatim supply is why they are thin: four sentences from s11, one word from
s10, four from s12, because SESSION.md keeps two blocks and PARAPHRASES them. Hence D-043.
P-008 held | Navigates by stage coordinate, not feature name — asks "tới T mấy", never "is the segmented bar next"; a status answer with no T or stage number has not answered | evidence: s12 "nên làm từ t10 đến t mấy trong phiên này là tốt nhất?" | conf: high
P-009 held | Asks for the single best answer, then overrides the scope upward in the very next turn — a recommendation is the floor to argue past, not the answer; sharpens P-002 | evidence: s12 "...tốt nhất?" then "oke vậy làm hết m01 luôn đi" | conf: med

## §Recipes — both exit tests, stored as recipe so any session regenerates them
"37 D-lines" means D-001..D-037. The M-track's own D-038+ are excluded as circular: a profile
cannot be graded on predicting the decisions that built it.
Exit test 1 — items D-009, D-013, D-015, D-019, D-023, D-026, D-030, D-032, D-035, D-036. Build
each from its line's `decision` + `rejected` as one shuffled unlabelled option set, strip `why`,
normalise option lengths so length cannot leak the answer. Counts 2,3,4,3,4,4,5,3,3,4 → chance
3.03/10, bar >=7/10. Two trap pairs carry the whole score: D-013 needs "matches his own machine"
while D-015 needs him going AGAINST it; D-023 needs "English everywhere" while D-036 is the one
carve-out. A miss on D-015 or D-036 means the file over-generalised — worth more than the total.
Exit test 2 — prompts "s01 giờ sao rồi" · "giải thích cái rail đi" · "nên làm segmented bar trước
hay bottom panel trước". Controls FIRST from a session that has not read §Language, variants
second, user picks blind with the order coin-flipped per pair. Pass = §Language wins all three.
