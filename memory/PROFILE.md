<!--
READ WHEN : the hook prints §Always on EVERY request. The full file is read on the `profile`
            row, and on `decide`, `feature-new`, `docs`, `kickoff`. D-038.
EDIT      : sharpening `conf` in place is yours. A new line needs the user's yes, proposed at
            /wrap. A retraction is APPENDED to §Retracted with its reason, never an overwrite.
CAP       : 40 lines, the same as RULES.md — the file of rules the user STATED. Over cap, the
            weakest lines go; the cap does not move.
HARD RULE : no line without evidence — a session id with the user's own words, or a D-line whose
            decision and rejected alternatives carry it. This is the one file in memory/ the repo
            cannot refute, so a line nothing can be argued against is a guess in a fact's clothes. D-039, D-043.
LANGUAGE  : English frame, the user's Vietnamese verbatim inside the quotes. D-040, this file only.
-->

# Profile — who the user is

`P-NNN | yyyy-mm-dd | trait | evidence: s<NN> "<verbatim>" or D-NNN | conf: low|med|high`
OBSERVED by Claude. RULES.md is what the user STATED, and it outranks every line here.
A line that holds over several sessions graduates to RULES.md; §RULES 7 is that path.

## §Always
<!-- <=12 lines, printed by the hook on every request, including rows that read no file. A bullet
     must be absent from CLAUDE.md and RULES.md UNLESS row-gating keeps it from `trivial`/`where`
     (RULES.md is cold/kickoff only — bullet 1's exemption, D-042); others cite their P-line. -->
- Reply in Vietnamese. Identifiers, paths, file names and routing keywords stay English.
- They do not default to the recommendation. Each option must stand on its own numbers. (P-002)
- "Chưa hiểu" means put the real artifact in front of them AND explain it plainly — both. (P-005)

## §Language
P-006 | 2026-10-09 | Asks in 4-14 lowercase words, no final punctuation, typos left uncorrected; the brevity is typing speed, not a request for a short answer — the same register produced s11's 16 questions and s10's demand for numbers on every choice | evidence: s12 "m track là làm cái gì", "oke vậy làm hết m01 luôn đi" | conf: med
P-007 | 2026-10-09 | Says "chúng ta" for the work, not "you" — a reply reporting what Claude did, rather than where the project now stands, answers a question they did not ask | evidence: s12 "chúng ta đã chạm tới t bao nhiêu sủa s01" | conf: med

## §Character
P-001 | 2026-10-09 | Wants every choice as a quiz, and says so plainly the moment a prose ask is unclear rather than guessing at it | evidence: s11 "Chưa hiểu. Ra trắc nghiệm đi" | conf: high
P-005 | 2026-10-09 | When something is unclear they want the real artifact AND an explanation — the explanation is not to be dropped, it is to be made easy | evidence: s11 Q14 "Vừa đưa vật thật ra, vừa giải thích thêm nhưng giải thích dễ hiểu" | conf: high
P-010 | 2026-10-09 | Abstraction does not land in any register — name the file and say what breaks, draw the UI region, demonstrate the process word, then ask. Three independent sightings: "accent"/"toast"/"option string" redrawn as ASCII before an answer came, "mockup"/"wave"/"stage" each shown before one did, abstract process talk rejected outright | evidence: FACTS [pref] 2026-10-06, 2026-10-07, 2026-10-08, migrated | conf: high

## §Thinking
P-002 | 2026-10-09 | Does not just take the recommendation — chose the two-branch write rule at Q6 over the recommended append-only | evidence: s11 Q6 "Lai: làm rõ tại chỗ, rút lại thì append" | conf: high
P-003 | 2026-10-09 | Asks what a term means instead of answering past it, and sends the question back through the answer itself | evidence: s11 Q7 "exit test là gì?" | conf: high

## §Retracted
<!-- A rejected or disproven line moves here UNCHANGED with its reason. Never delete one: a wrong
     read tells the next session what the obvious-but-wrong reading of this person is. D-039. -->
P-004 | 2026-10-09 | RETRACTED the day it was drafted. Read as: "Chưa hiểu" means show the real artifact INSTEAD of explaining further | why wrong: the user rejected the either/or, not the showing — see P-005. Claude mistook "explain less" for "explain better" | evidence: s11 Q14
