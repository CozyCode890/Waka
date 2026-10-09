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
status    : CURRENT

### M01 — The harvest
goal      : §Language, §Character and §Thinking are filled from evidence that already exists in this repo and its transcripts
exit test : a session that has read only PROFILE.md predicts the user's pick on 10 of DECISIONS.md's 37 D-lines, field `why` masked, above chance
exit test : three A/B pairs — the same answer with and without §Language, control written first in a session that has not read it — and the user picks the §Language version
depends   : M00
status    : TODO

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

## M00 — tasks
T01 | DONE 2026-10-09 | append D-038..D-041 to DECISIONS.md
T02 | DONE 2026-10-09 | CLAUDE.md §AUTHORITY: rows for PROFILE.md, PROFILE-PLAN.md, .claude/hooks/
T03 | DONE 2026-10-09 | CLAUDE.md §CAPS: `PROFILE 40 · PROFILE-PLAN 90`, block now three lines
T04 | DONE 2026-10-09 | CLAUDE.md §ROUTER: a `profile` row, and PROFILE into decide, feature-new, docs, kickoff
T05 | DONE 2026-10-09 | CLAUDE.md §STATE: S01 -> PAUSED, an `mtrack:` line, NEXT -> M00. 78/85 lines
T06 | DONE 2026-10-09 | create memory/PROFILE.md — 34/40 lines, §Always seeded with three bullets
T07 | DONE 2026-10-09 | move this file from the scratchpad into memory/PROFILE-PLAN.md
T08 | DONE 2026-10-09 | print-state.ps1: a Get-Section helper now prints §Always under §STATE, HTML comments stripped; run by hand and verified
T09 | exit test 1 — a FRESH session's boot output carries §Always. T08's hand-run is not this test
T10 | exit test 2 — a `trivial` reply that follows an §Always line, graded by the user

## Found while building M00
A §Always bullet must be absent from CLAUDE.md and RULES.md, or the session pays for it twice.
The first draft's second bullet was §RULES 5 restated, caught only on re-reading. Now a rule in
PROFILE.md's §Always comment.
