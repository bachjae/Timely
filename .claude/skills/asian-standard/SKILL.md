---
name: asian-standard
description: Hold finished work to a standard far above a normal review. Scores the change out of 200%, fixes every finding, then improves UI, UX, DX and AX beyond what was asked, in revertable commits. Use when the user says "asian standard", asks if work is good enough to ship, or wants the strictest possible review of a change.
---

# Asian Standard

An A is average. This skill scores finished work out of **200%** and does not stop at "it works" or "the review passed". It fixes what the reviewers find, then improves the work past what anyone asked for, and reports a grade that only reads "Acceptable" at 200.

## 1. Pin the change

Find what changed: the diff since the branch point (`git merge-base HEAD origin/HEAD`, or the commit the user names), plus uncommitted work. Classify each changed file: **code**, **UI** (components, pages, styles), **copy** (user-facing text), **docs and agent files** (README, CLAUDE.md, skills, docs/).

The scope is the change **plus what it directly connects to**: the callers of a changed function, the page that renders a changed component, the docs that describe a changed behavior. Reworking the rest of the app is `mom-is-out`'s job, not this one.

## 2. First 100%: every normal finding fixed

Run the reviewers that fit the change as subagents on Sonnet, **at most 3 at a time**. Give each subagent the path of the reviewer's SKILL.md to read and follow (find it with a glob such as `**/skills/*/flying-slipper/SKILL.md` under the plugins folder); do not rely on the Skill tool, because some reviewers are user-invoked only. Each reviewer returns findings only; this skill applies the fixes.

| Change touches | Reviewers |
|---|---|
| code | `report-card` (standards and spec), `flying-slipper` (maintainability) |
| UI | `inspect-before-guests` (interface regressions), `think-of-grandma` (accessibility), `little-cousin-visits` (worst-case data) |
| copy | `say-thank-you` |

Skip a reviewer whose plugin is not installed and say so in the report. The first 100 is earned only when every finding is fixed or explicitly waived by the user.

## 3. Second 100%: the stretch bar

Checks no regular review makes. Score each that applies; skip the ones that do not fit the change and say why.

- **Zero warnings:** lint and type check pass with no warnings, not just no errors.
- **Every branch tested:** each new branch, error path and edge case in changed code has a test that fails without it.
- **No dead weight:** no unused exports, variables, files, dependencies or commented-out code in the touched area.
- **Worst-case data everywhere:** every touched screen holds up with long text, empty states, one item, thousands of items, slow network and errors.
- **Keyboard and screen reader everywhere:** every touched flow completes without a mouse and announces names, roles and states.
- **Reads well aloud:** every touched piece of copy is clear when read out loud, with no jargon the user would not say.
- **Inside budget:** no new layout shift, no image without dimensions, no bundle growth without a reason (`sit-still` and `piano-practice` hold the rules).

## 4. Above and beyond: improve what nobody asked for

After both bars, look across four areas in scope and make it better than requested:

- **UI:** how it looks. Spacing, alignment, hierarchy, states, polish.
- **UX:** how it works for the person using it. Fewer steps, clearer feedback, better defaults, better errors.
- **DX:** how it feels to the next developer. Clearer names, smaller functions, better types, faster feedback.
- **AX:** how easily Claude and other agents can work here. Accurate CLAUDE.md and docs, descriptive names, fast single test commands, no hidden setup.

Rules for these improvements:

- **Better, not bigger.** Higher quality, not more code. Follow `turn-off-the-lights`: no new dependency for what a few lines do, no abstraction for later. Deleting code counts as improving it.
- **One improvement, one commit.** Each lands as its own commit whose message starts `asian-standard:`, so any single one can be reverted.
- **Ask first before anything big:** a new dependency, a refactor across many files, or a visible design change. Propose it in the report instead of doing it.

## 5. Rescore, up to 3 rounds

After fixing and improving, score again. Repeat at most 3 rounds. Then stop and report, even below 200.

## 6. The report card

Grade each area on the Asian grading scale, then give the total.

| Grade | Meaning |
|---|---|
| A | Average |
| B | Bad |
| C | Can't eat dinner |
| D | Don't come home |
| F | Find a new family |

```
ASIAN STANDARD REPORT CARD

Code   B   2 flying-slipper findings left (see below)
UI     A
UX     A
DX     B   no test for the empty-cart path
AX     A

Score: 170% / 200%. Why not 200?

Fixed: <list>
Improved without being asked: <one line per asian-standard: commit>
Still short: <each remaining gap, with the file and what it needs>
Needs your OK: <big improvements proposed, not made>
```

Only a 200% score earns the line **"Acceptable. For now."** Anything less ends with **"Why not 200?"** and the list of what is still short.
