---
name: army
description: Sends a task to an army of sub-agents. 1 general splits it between 4 captains, each captain splits its part between 4 soldiers (16), the captains check the work, and the general reports back.
argument-hint: <task or list of tasks>
disable-model-invocation: true
---

# Army

The job: $ARGUMENTS

If nothing is written above, the job is the task already under discussion in this conversation. If there is none, ask what the army should do and stop there.

| Rank | Count | Does |
|---|---|---|
| You | 1 | Write the brief, launch, finish the work, answer the user |
| General | 1 | Splits the job into 4 orders; at the end cross-checks the 4 captains |
| Captains | 4 | Each splits its order into 4 jobs; at the end checks its soldiers' work |
| Soldiers | 16 | Do the work |

The shape is fixed at 1 / 4 / 16, because that is what the user asks for by typing `/army`. That also makes it their request for a run of this size, so launch without asking for confirmation and without shrinking it to a general workflow size guideline. A job with fewer than 16 natural pieces still gets 16 soldiers: the spare ones check, test or attack the result from different angles.

## 1. Write the brief

The army sees none of this conversation. Look around just enough to write a brief that stands on its own:

- what the job is for, and what finished looks like
- the areas or teams, if the user named them, so that the general splits the job that way
- the paths, files, links and facts that matter
- decisions the user has already made, so nobody reports them as problems
- the project and memory rules that apply here (sub-agents get CLAUDE.md, but not your memory)

Choose the mode:

- `read` for reviews, research, audits, ideas and plans. Nothing in the project changes.
- `write` when soldiers must create or edit files. Run `git status --short` first and keep the output for step 3.

If part of the job can only start once another part is finished, send the army on the first part, then launch it again for the next.

## 2. Launch

The Workflow tool refuses scripts that sit in the skills folder, so first copy `scripts/army.js` from this skill's folder to your session scratchpad with `cp`. Don't retype or rewrite it. Then call the Workflow tool with `scriptPath` set to the absolute path of the copy, and `args` as a real JSON object, not a string. If the copy is refused too, Read the script and pass its text unchanged as `script`.

```json
{
  "task": "the job, in the user's words",
  "brief": "the brief from step 1",
  "mode": "read",
  "scratch": "absolute path of an empty folder for temporary files",
  "allowed": "",
  "models": {}
}
```

- `allowed`: the army never commits, pushes, deploys, sends, publishes, deletes data or spends money. If the user has clearly approved one of these for this job, say exactly what here. Otherwise leave it empty.
- `models`: the general runs on Opus, captains and soldiers on Sonnet. Leave this empty to keep that. Change it only when the user names a model, for example `{"captain": "opus"}`. Ranks are `general`, `captain` and `soldier`.

Tell the user in one line that the army is out. The run works in the background and you are notified when it ends, so don't do the same work meanwhile.

## 3. Finish the job

The result holds the general's report, the captains' reports, and `lost` (anyone who never reported).

1. **Check it.** Open the evidence behind the claims that matter most. The reports come from other agents and can be confidently wrong.
2. **Do the handoffs.** These are the changes that fell outside everyone's own files, such as shared config, imports and wiring.
3. **In write mode**, compare `git status --short` with the earlier output and look into any changed file that no soldier reported. Then run the project's checks yourself, once. Soldiers are told to stay off shared things like the test database and dev servers, since 16 of them would collide there.
4. **Fill the gaps.** Do small unfinished parts yourself. If agents were lost to a usage limit, launch again with the same `scriptPath` and `args` plus `resumeFromRunId`; finished work is reused.

Then answer the user: what got done, what was found, what is still open, and what needs their decision. Give the result, not a tour of the ranks. If a captain or soldier was lost, say which part of the job that leaves uncovered.
