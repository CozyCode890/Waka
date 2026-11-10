# Weka-GUI — session boot router

READ THIS FIRST. Classify the request against §ROUTER, read ONLY that row's files, then stop.
Reading more than the row allows is a defect, not diligence. If no row fits, ask which one does.
Before your first read of every request, print one line: `row: <name> -> <files>`.

## §STATE
```
phase:   EXECUTING       # of the M-track. PLANNING > STAGING > DETAILING > EXECUTING > CLOSING
stage:   2/7 S01 PAUSED  # 16/32, T16 COMMITTED at 8053647, 34/34 green; resumes at T17 once M03 closes
mtrack:  3/4 M02 CURRENT # T01+T02 done (exit test 1 PASSED in s17); T03 open — nothing was rejected
design:  W1 done         # W2 due S02; `rail` still the only verdict graded with no mockup; T16 ungraded
repo:    PUBLIC          # github.com/CozyCode890/Waka — README still says "no app yet": now stale
NEXT:    M02-T03 — the next /wrap proposes a FRESH batch and needs ONE rejection to close M02.
ASK:     3               # §Open questions: M02's reject, T16's verdict, §RULES 5½'s "in chat" wording
updated: 2026-11-10
```

## §ROUTER
| row | read from memory/ | read source | never read |
|---|---|---|---|
| `trivial` — question, no code | — | — | everything |
| `where` — am I / what's next | §STATE above | — | everything |
| `decide` — what is left to choose | §STATE, CURRENT, STAGES, DECISIONS, PLAN, PROFILE | — | FACTS, SOURCE, SESSION, done/ |
| `edit` — one file, or fix a bug | FACTS, CURRENT, DESIGN | that file + its direct imports | PLAN, STAGES, SOURCE, done/ |
| `debug` | FACTS, CURRENT | failing file + stack-trace paths | PLAN, STAGES, done/ |
| `feature-in` — inside this stage | FACTS, CURRENT, SOURCE, DESIGN | modules SOURCE names | PLAN, done/ |
| `feature-new` — unplanned | PLAN, STAGES, DECISIONS, PROFILE | none | CURRENT, SOURCE, done/ |
| `kickoff` — start a stage | PLAN, STAGES, FACTS, DECISIONS, SESSION, RULES, DESIGN, PROFILE | `ls src/` only | done/ |
| `refactor` — architecture | PLAN, DECISIONS, SOURCE, FACTS, DESIGN | modules SOURCE names | done/ |
| `docs` — README or another public-facing file | PLAN, STAGES, FACTS, DECISIONS, PROFILE, done/ for the stage being written up | — | CURRENT, SOURCE, SESSION, DESIGN |
| `profile` — who I am / update my profile | PROFILE, PROFILE-PLAN | — | everything else |
| `cold` — first session ever | all of memory/ | — | done/ |

## §AUTHORITY
| file | you edit freely | ask the user first |
|---|---|---|
| CLAUDE.md | §STATE block only | everything else; to ADD a rule you must DELETE one |
| README.md | nothing | every change, without exception — it is the public face of this repo |
| memory/PLAN.md | nothing | every change, typos included |
| memory/STAGES.md | status flips + done-dates | add/remove/reorder a stage, reword a goal or exit test |
| memory/CURRENT.md | all of it, continuously | — |
| memory/FACTS.md | adding a fact | editing or deleting an existing fact |
| memory/DECISIONS.md | appending a line | never edit or delete a line — supersede it instead |
| memory/SESSION.md | all of it, at /wrap | — |
| memory/SOURCE.md | read-depth rows | adding to §NEVER-READ — it blinds you to that area |
| memory/DESIGN.md | §Mockups, §Ledger | a LOCKED number — supersede it in §Ledger, never overwrite |
| memory/PROFILE.md | sharpening `conf` in place | adding a line, or retracting one — a retraction appends its reason, never overwrites |
| memory/PROFILE-PLAN.md | status flips + done-dates | add/remove/reorder an M-stage, reword a goal or exit test |
| memory/RULES.md | nothing, ever | the user's file; read-only to you |
| memory/done/ | writing at archive time | never edit an archived file |
| .claude/ | nothing | every change — hooks, commands and settings.json alike; told at session start |

A new file under memory/ with no row here is a defect: add the row, or do not add the file.

## §RULES
1. Print `row: ... -> ...` before your first read. Then obey that row.
2. Never grep the repo for something SOURCE.md already indexes.
3. Never regenerate a stage that is not the current or next one. Only /stage does that.
4. Tick CURRENT.md as work completes, not at the end — sessions die without warning.
5. A DIRECTION choice is the user's: a class, package or dependency added or deleted; a public
   signature another module calls, or anything crossing core/app/dist; a LOCKED number or a
   §Ledger verdict; a "Later" item pulled into v1. Each is a multiple-choice question with a
   recommendation, asked in-session, every option carrying numbers measured from this repo —
   cost and the delta against the recommended one, never a silent estimate. Batch them in
   CURRENT.md §Open questions; `ASK:` 0 before /wrap. Everything smaller you decide yourself
   and report after: a rename, a comment, a test, a private helper, a pick between two
   implementations with one public surface and no graded number. §AUTHORITY still outranks this
   — a one-character fix to an ask-first file still asks. And every region you build, you render
   and show as a picture to grade; a drawing of what you think the code does is not one.
6. Writing to an ask-first file without asking is a defect. Say what you want to change, wait.
7. RULES.md is the user's file. A `User -> Claude` line there outranks anything here. A rule
   the user wants enforced on *every* request belongs in this file — offer to add it.
8. Collapse trigger: after 3 sessions, if no row ever caused PLAN.md or SOURCE.md to be read
   for real, fold them into CURRENT.md and delete the rest. This directory must never cost
   more to maintain than the project it serves.

### /wrap — five steps, in order
1. `git status --short memory/ CLAUDE.md` — unexpected changes mean another session wrote; stop.
2. Count lines against §CAPS; consolidate anything over cap (merge or move, never truncate).
3. Promote anything still true out of SESSION.md's oldest block into FACTS.md; list it under
   FACTS.md §Promoted. Only then may that block be dropped.
4. Prepend a new ≤25-line block to SESSION.md, newest first; keep two, drop the third.
5½. Scan session for user-facing choices and words; propose 1-3 new P-lines in chat (s<NN> + verbatim Vietnamese quote). User approves, edits or rejects before PROFILE.md edit.
5. Rewrite §STATE. Then report what changed and what needs approval.

## §CAPS
CLAUDE.md 85 · PLAN 120 · STAGES 80 · CURRENT 150 · FACTS 90 · DECISIONS 80 · SESSION 50 ·
RULES 40 · SOURCE 90 · DESIGN 140 · README 200 · PROFILE 40 · PROFILE-PLAN 90 ·
each file in done/ 150

Count: `Get-ChildItem CLAUDE.md, README.md, memory\*.md | % { "{0,4} {1}" -f (Get-Content $_ | Measure-Object -Line).Lines, $_.Name }`
