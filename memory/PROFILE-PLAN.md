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
Produced PROFILE.md (36/40), its §AUTHORITY and §CAPS rows, the `profile` §ROUTER row, and
print-state.ps1 printing §Always at boot; both exit tests graded in s12. Lesson M01 confirmed
twice: bullet 1 passes while proving NOTHING; D-042 alone keeps it. Ban now in §Always' comment.

## M01 — tasks
T01-T05 | DONE 2026-10-09 | §Language seeded from s12 verbatim (P-006, P-007), P-002/P-003 to
`high`; D-043 admits `evidence: D-NNN`, D-042 narrows the §Always duplication ban, both at 0 net
lines; bullets 2 and 3 cite their P-lines; both exit tests given a recipe and a bar — §Recipes
T06 | DONE 2026-10-10 | exit test 1: 6/10 against bar 7 → FAIL. Missed items 2,3,6,8 = D-013,
D-015, D-026, D-032, all four self-declared guesses while all six confident answers were right. A
cold agent holding NO PROFILE.md scored 5/10, so the file's measured worth is ONE item — D-036,
won only because the file contains Vietnamese at all, which is §Always bullet 1 again
T07 | DONE 2026-10-10 | rewrite branch: P-008 and P-009 touch none of the four misses, and three
dimensions cover all four → P-013, P-015, P-017. P-008 and P-009 dropped unwritten
T08 | DONE 2026-10-10 | three controls from a cold context carrying §Always but not §Language
T09 | DONE 2026-10-10 | blind pick: §Language won pair 1, LOST pair 2, pair 3 a tie → FAIL
T10 | DONE 2026-10-10 | §Character from D-lines: P-013 written, P-011 held, four candidates unused

## Both exit tests FAILED on 2026-10-10, and the failures ARE M01's finding
Exit test 1 had the wrong null: 3.03 is chance, but a profile-less agent scores 5/10 on these
items, so bar 7 needed only two real ones. Respecified below. Exit test 2's prompt 3 is void by
construction — §RULES 5 demands repo-measured numbers while both sides were barred from the repo,
so the tie measures the prompt, not §Language; rewording it needs the user's yes, so it stands.
Pair 2 was lost to a line that already existed. P-010 decided the user's pick, yet sits in
§Character behind the row gate, while "giải thích cái rail đi" lands on `trivial`, which reads no
file — so it reached neither side. P-010 is now §Always bullet 4, the only change today that a
measurement bought. P-001 and P-003 were EVICTED for cap, not retracted: neither was rejected nor
disproven, the CAP rule says the weakest lines go, and P-001 restated §RULES 5 already. P-011
(D-029, D-030) is held — it maps to item 7, which the baseline answers too.

## §Recipes — both exit tests, stored as recipe so any session regenerates them
"37 D-lines" means D-001..D-037. The M-track's own D-038+ are excluded as circular: a profile
cannot be graded on predicting the decisions that built it.
Exit test 1, respecified 2026-10-10 after the first run failed. Spent: D-009, D-013, D-015,
D-019, D-023, D-026, D-030, D-032, D-035, D-036 — 27 remain, enough for two disjoint sets. An
item is one D-line's `decision` plus its `rejected` as a single shuffled unlabelled set, `why`
stripped, options rewritten to one neutral form of similar length so neither wording nor length
leaks the answer. Then FILTER: a cold agent holding NO PROFILE.md answers the candidates and only
the ones it gets WRONG survive, so every graded item measures the file, not general priors. Bar:
the profile-holding agent takes >=4 of 5 survivors; the baseline is the null, never chance. Name
no answer here — the old recipe spelled out both trap pairs and disqualified every reader. A new
set EXCLUDES every D-line a P-line cites, else the file is graded on itself: 25 remain.
Exit test 2 — prompts "s01 giờ sao rồi" · "giải thích cái rail đi" · "nên làm segmented bar trước
hay bottom panel trước". Both sides MAY read the repo except PROFILE.md and this file, or §RULES 5
makes prompt 3 unanswerable; controls first, blind pick, order flipped. Pass = wins all three.
