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
- Draw the region, name the file, show the rendered thing. Abstraction lands nowhere. (P-010)

## §Language
P-006 | 2026-10-09 | Asks in 4-14 lowercase words, no final punctuation, typos left uncorrected; the brevity is typing speed, not a request for a short answer — the same register produced s11's 16 questions and s10's demand for numbers on every choice | evidence: s12 "m track là làm cái gì", "oke vậy làm hết m01 luôn đi" | conf: med
P-007 | 2026-10-09 | Says "chúng ta" for the work, not "you" — a reply reporting what Claude did, rather than where the project now stands, answers a question they did not ask | evidence: s12 "chúng ta đã chạm tới t bao nhiêu sủa s01", s17 "chúng ta đã làm tới đâu rồi nhỉ" | conf: high

## §Character
P-005 | 2026-10-09 | When something is unclear they want the real artifact AND an explanation — the explanation is not to be dropped, it is to be made easy | evidence: s11 Q14 "Vừa đưa vật thật ra, vừa giải thích thêm nhưng giải thích dễ hiểu" | conf: high
P-010 | 2026-10-09 | Abstraction does not land in any register — name the file and say what breaks, draw the UI region, demonstrate the process word, then ask. Three independent sightings: "accent"/"toast"/"option string" redrawn as ASCII before an answer came, "mockup"/"wave"/"stage" each shown before one did, abstract process talk rejected outright | evidence: FACTS [pref] 2026-10-06, 2026-10-07, 2026-10-08, migrated | conf: high
P-019 | 2026-11-10 | No amount of time pressure buys a quality cut — "không có thời gian" and "vẫn đảm bảo chất lượng" arrived in the same breath, so the ask is always the fastest path that still holds the bar, never the fastest path | evidence: s17 "Tôi không có thời gian. Nên cần bạn đẩy M track cảng nhanh càng tốt để tôi chuyển sang app chính" | conf: med

## §Thinking
P-002 | 2026-10-09 | Does not just take the recommendation — chose the two-branch write rule at Q6 over the recommended append-only | evidence: s11 Q6 "Lai: làm rõ tại chỗ, rút lại thì append" | conf: high
P-015 | 2026-10-10 | A frozen PLAN is enforced against their own convenience, yet never at the cost of the stage looking finished — settings.json left under "Later" and named a scope change dressed as a convenience, while theme, accent, rail side and Mica still persist | evidence: D-032, D-024 | conf: high
P-017 | 2026-10-10 | Matching their own machine wins for the shell they drive daily and loses to dependency stability — rail on the right because VS Code is, yet weka-stable 3.8.7 pinned over the weka-dev line matching the 3.9.6 installed here | evidence: D-013, D-015 | conf: high
P-018 | 2026-11-10 | Budgets and delegates work in SESSIONS — asked the M-track's remaining cost in that unit rather than in hours or tasks, took the floor of the 2-3 range offered, and had the first one started as its own session instead of run in the chat they were reading | evidence: s17 "Bạn hãy ước lượng nếu nhanh nhất mà vẫn đảm bảo chất lượng thì cần bao nhiêu session?", "tạo một thẻ session ở trong đây và chạy session đầu tiên đi" | conf: med

## §Retracted
<!-- A rejected or disproven line moves here UNCHANGED with its reason. Never delete one: a wrong
     read tells the next session what the obvious-but-wrong reading of this person is. D-039. -->
P-004 | 2026-10-09 | RETRACTED the day it was drafted. Read as: "Chưa hiểu" means show the real artifact INSTEAD of explaining further | why wrong: the user rejected the either/or, not the showing — see P-005. Claude mistook "explain less" for "explain better" | evidence: s11 Q14
