---
description: Close the session — check for conflicts, count lines, promote facts, write SESSION.md, rewrite STATE
---

Run every wrap-up step from CLAUDE.md §RULES, in this order, step 5½ included. Do not skip one.
If a step cannot be completed, say so and stop rather than carrying on to the next.

### 1. Check for a parallel writer

```
git -C D:\Weka-GUI status --short memory/ CLAUDE.md
```

If there are changes you did not make in this session, **stop**. Another session — or the user
— wrote here, and the last write would win silently. Report what you see and let the user
decide before you touch anything.

### 2. Count lines against §CAPS

```
Get-ChildItem D:\Weka-GUI\CLAUDE.md, D:\Weka-GUI\memory\*.md | ForEach-Object { "{0,4}  {1}" -f (Get-Content $_ | Measure-Object -Line).Lines, $_.Name }
```

For every file over its cap, consolidate it: merge duplicate lines, or move detail into the
file that owns it. Never truncate. If consolidating would require an ask-first edit — anything
in PLAN.md, a deletion from FACTS.md, structure in STAGES.md — propose it instead of doing it.

### 3. Promote, then drop

If SESSION.md already holds two blocks, read the older one. Move anything still true into
FACTS.md as a tagged one-line fact, then list what you promoted under FACTS.md §Promoted.
**Only then** may that block be dropped. A fact about code must contain the English identifier
it is about, or a later grep will not find it.

### 4. Prepend this session's block to SESSION.md

At most 25 lines, newest first. Cover: what actually changed, what was tried and abandoned and
why, and what the next session should do first. Keep the second block; drop the third (step 3
has already drained it). Write what a stranger would need, not a transcript.

### 5½. Propose new PROFILE.md lines — write them down BEFORE you ask

Scan this session for the user-facing choices the user made and the words they used. Draft 1-3
new P-lines in PROFILE.md's own format, each carrying this session's id and a VERBATIM Vietnamese
quote.

**Write the drafted batch into the SESSION.md block from step 4 first. Only then ask.** s16
proposed its batch in chat alone, the session ended before the user answered, and the batch was
gone with nothing anywhere to recover it — PROFILE.md never changed and M02-T02 could not be
graded for 26 days. A batch that exists only in chat does not survive the session that drafted it.

Then ask in ONE message, carrying every ask-first edit the landing needs: the proposed lines, and
any eviction PROFILE.md's 40-line cap forces. The user approves, edits or rejects each line, and
only then may a line touch PROFILE.md.

Four things that are not yours to bend:

- Never draft a line you believe is wrong so that it will be rejected. The brake on this file is
  that nothing in it can be argued against; rigging a rejection voids the very test it would pass.
- A line the user REJECTS goes to §Retracted unchanged, with its reason appended.
- A line dropped because the cap is full is EVICTED or HELD, never retracted. Record it in
  SESSION.md with where its content still lives, and keep it out of §Retracted.
- If the user rejects nothing, say so and leave the rejection ungraded. Never reinterpret an
  approval into a rejection to make a test pass.

### 5. Rewrite CLAUDE.md §STATE

- `phase` — PLANNING / STAGING / DETAILING / EXECUTING / CLOSING / REPLANNING
- `stage` — N/M from STAGES.md
- `NEXT` — one imperative sentence. Not a topic, an instruction.
- `ASK` — the number of lines under CURRENT.md §Open questions
- `updated` — today's date

### Then report, in chat

What you changed in memory, which files are over cap, and anything waiting on the user's
approval. If §Open questions is not empty, list those questions so the user can answer now
rather than at the next kickoff.
