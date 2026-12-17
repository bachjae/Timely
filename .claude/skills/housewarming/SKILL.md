---
name: housewarming
description: Set up the current repo for the asian-skills pack. In an empty repo, first interviews the user about what the repo should be and writes the starting docs; then picks the bundles it needs and writes its committed .claude/settings.json so the right plugins turn on for anyone who opens it. Use when the user says "housewarming", "set up asian-skills here", or starts a new repo.
disable-model-invocation: true
---

# Housewarming

Writes the repo's `.claude/settings.json` so the asian-skills plugins it needs turn on whenever Claude opens it. An empty repo gets an interview first, because there is nothing yet to read.

## 0. Empty repo? Find out what it's for

A repo counts as **empty** when it holds nothing but `.git`, a `.gitignore`, a `LICENSE` and at most a README with no real content. If it isn't empty, skip to step 1.

In an empty repo, call the Skill tool twice, for "udumb" and "family-tree", and grill the user about the idea until it holds up. Cover at least:

- **What it is:** the idea in one sentence, and the problem it solves.
- **Who it's for:** the people who will use it, and what they do today instead.
- **What kind of thing:** website, web app, mobile app, backend or API, content or brand work, a mix.
- **The first version:** the smallest thing worth shipping, and what is deliberately left out.
- **Stack and hosting:** framework, database, auth, where it deploys. Recommend defaults that match the user's other repos (Next.js on Vercel, Expo for apps, Postgres) and let them confirm.
- **Done means:** how they will know the first version works.

When the user confirms you have reached a shared understanding, write:

- `README.md`: what the repo is, who it's for, and the first version's scope, in a few short paragraphs.
- `docs/CONTEXT.md`: the terms that came up, in the family-tree format.
- `docs/adr/0001-*.md`: one decision record per stack or hosting choice that was a real trade-off.
- `CLAUDE.md`: what the project is in two lines, the chosen stack, and a pointer to `docs/CONTEXT.md` and `docs/adr/`. Add commands only once they exist.

Then carry the answers into step 1: the kind of thing decides the bundles. Do not scaffold the app itself; after housewarming, suggest `/write-it-down` then `/chore-list` to plan the first version.

## 1. Look at the repo first

In an empty repo, the interview already answered this; propose bundles from it. Otherwise read `package.json`, `app.json` / `app.config.*`, the framework config files and the top-level folders, then propose bundles:

| Bundle | Turn on when |
|---|---|
| `asian-core` | Always. Planning, engineering, agents, asian-standard. |
| `asian-web` | A website or web app: Next.js, React, Vite, plain HTML, anything deployed to Vercel. |
| `asian-app` | An Expo or React Native app (`expo` in package.json, or an `app.json`). |
| `asian-content` | Social posts, campaigns or brand work live in this repo. |

Upstream plugins that come with a bundle:

| Plugin | Marketplace repo | Turn on with |
|---|---|---|
| `claude-seo@agricidaniel-claude-seo` | AgriciDaniel/claude-seo | `asian-web` |

## 2. Ask once

Show the proposed bundles with one line of evidence each (`expo` in package.json, or "you said it's a phone app"), and ask the user to confirm or change them in one question.

## 3. Write the settings

Merge into `.claude/settings.json`; never drop keys that are already there. Add only the marketplaces the chosen plugins need.

```json
{
  "extraKnownMarketplaces": {
    "asian-skills": { "source": { "source": "github", "repo": "bachjae/asian-skills" } },
    "agricidaniel-claude-seo": { "source": { "source": "github", "repo": "AgriciDaniel/claude-seo" } }
  },
  "enabledPlugins": {
    "asian-core@asian-skills": true,
    "asian-web@asian-skills": true,
    "claude-seo@agricidaniel-claude-seo": true
  }
}
```

## 4. Install and tell the user what's next

Run, for each chosen plugin:

```
claude plugin install <plugin>@<marketplace> --scope project
```

Then tell the user:

- Commit `.claude/settings.json` so the setup travels with the repo.
- Anyone else who clones it has to trust the folder and run the same install commands once.
- Run `/reload-plugins` or start a new session to load the skills.
- The asian-skills repo is private: installing needs GitHub access through `gh auth login` and `gh auth setup-git`.
