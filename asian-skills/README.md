# Asian Skills

Agent skills for website design, software and app development, social content and brand identity. Named by an Asian parent. Held to an Asian standard.

85 skills in four plugins. Every skill has a name your parents would use and a plain-English description, so Claude still picks the right one on its own. Not sure which to use? Type `/ask-auntie`.

## Installation

### 1. Once per machine

In Claude Code:

```
/plugin marketplace add bachjae/asian-skills
/plugin install asian-core@asian-skills
```

Or, on Windows, run the full setup, which also installs the global instructions in [`config/`](./config) into `~/.claude` (keeping a `.bak` of anything it replaces) and turns on `asian-core` for your user, so every repo has it:

```powershell
git clone https://github.com/bachjae/asian-skills
cd asian-skills
powershell -ExecutionPolicy Bypass -File setup.ps1
```

### 2. Once per repo: `/housewarming`

Open Claude in the repo and run `/housewarming`. It looks at the repo, proposes the bundles it needs, and writes a committed `.claude/settings.json` so the right plugins turn on for anyone who opens it.

### 3. Done. Now go do your homework.

## The plugins

| Plugin | For | Sets | Skills |
|---|---|---|---|
| `asian-core` | Every repo | Planning, Engineering, Agents and standards | 34 |
| `asian-web` | Websites and web apps | Design, Motion, UI review, SEO, Vercel | 30 |
| `asian-app` | Expo and React Native apps | App | 12 |
| `asian-content` | Social content and brand | Content, Brand and marketing | 9 |

`asian-web` also turns on the [claude-seo](https://github.com/AgriciDaniel/claude-seo) plugin for deep SEO (`/seo`), and carries impeccable's design-check hooks (session start, after each edit, and a deep pass at stop).

## The main flow

1. **`/udumb-take-notes`** (or `/udumb` outside a repo): get interviewed until the plan holds up. take-notes also writes `docs/CONTEXT.md` and decision records to `docs/adr/`.
2. **`/write-it-down`** turns the conversation into a spec issue, and **`/chore-list`** splits it into ordered tickets. Too big and foggy for a spec? **`/five-year-plan`** maps the decisions first.
3. **`/do-homework`** builds each ticket test-first with `no-test-no-dinner`, then reviews it with `report-card`.
4. **`/asian-standard`** before shipping.

## asian-standard

An A is average. [`asian-standard`](./plugins/asian-core/skills/asian-standard/SKILL.md) scores finished work out of **200%**:

- **First 100:** every finding from the normal reviewers is fixed (`report-card`, `flying-slipper`, `inspect-before-guests`, `think-of-grandma`, `little-cousin-visits`, `say-thank-you`, whichever fit the change).
- **Second 100:** a stretch bar no regular review checks: zero warnings, a test for every branch, no dead code, worst-case data on every screen, keyboard and screen reader everywhere, copy that reads well aloud, inside the performance budget.
- **Above and beyond:** it then improves UI, UX, DX (developer experience) and AX (agent experience) in the area it touched, even though nobody asked. Each improvement is its own `asian-standard:` commit, so any one can be reverted. It asks first before anything big, and it follows turn-off-the-lights: better, not bigger.

It grades each area on the Asian scale: **A**verage, **B**ad, **C**an't eat dinner, **D**on't come home, **F**ind a new family. Only 200% earns "Acceptable. For now."

## Reference

### asian-core

#### Planning

- **[ask-auntie](./plugins/asian-core/skills/ask-auntie/SKILL.md)** *(was `which-skill`)*: Tells you which skill fits your situation.
- **[chore-list](./plugins/asian-core/skills/chore-list/SKILL.md)** *(was `to-tickets`)*: Splits a spec into ordered tickets.
- **[daily-routine](./plugins/asian-core/skills/daily-routine/SKILL.md)** *(was `loop-me`)*: Interviews you about recurring work and writes workflow specs.
- **[family-meeting](./plugins/asian-core/skills/family-meeting/SKILL.md)** *(was `product-brainstorming`)*: Widens the options before you pick one idea.
- **[family-tree](./plugins/asian-core/skills/family-tree/SKILL.md)** *(was `domain-modeling`)*: Builds the project's shared terms and records decisions.
- **[five-year-plan](./plugins/asian-core/skills/five-year-plan/SKILL.md)** *(was `wayfinder`)*: Maps work too big for one session as decision tickets.
- **[go-library](./plugins/asian-core/skills/go-library/SKILL.md)** *(was `research`)*: One agent reads primary sources and writes findings to `docs/research/`.
- **[tell-your-brother](./plugins/asian-core/skills/tell-your-brother/SKILL.md)** *(was `handoff`)*: Writes a handoff so a fresh session can continue.
- **[udumb-take-notes](./plugins/asian-core/skills/udumb-take-notes/SKILL.md)** *(was `grill-with-docs`)*: Same interview, and writes `docs/CONTEXT.md` and decision records as it goes.
- **[udumb](./plugins/asian-core/skills/udumb/SKILL.md)** *(was `grill-me`)*: Interviews you relentlessly until a plan holds up.
- **[write-it-down](./plugins/asian-core/skills/write-it-down/SKILL.md)** *(was `to-spec`)*: Turns the conversation into a spec issue.

#### Engineering

- **[clean-your-room](./plugins/asian-core/skills/clean-your-room/SKILL.md)** *(was `deslop-code`)*: Removes AI-generated code slop.
- **[do-homework](./plugins/asian-core/skills/do-homework/SKILL.md)** *(was `implement`)*: Builds a spec or ticket test-first, then reviews it.
- **[family-business](./plugins/asian-core/skills/family-business/SKILL.md)** *(was `create-a-backend`)*: Chooses and builds the backend shape.
- **[family-ledger](./plugins/asian-core/skills/family-ledger/SKILL.md)** *(was `supabase-postgres-best-practices`)*: Postgres query, index and schema rules.
- **[flying-slipper](./plugins/asian-core/skills/flying-slipper/SKILL.md)** *(was `thermo-nuclear-code-quality-review`)*: Extremely strict maintainability review.
- **[hand-me-downs](./plugins/asian-core/skills/hand-me-downs/SKILL.md)** *(was `composition-patterns`)*: React component composition patterns.
- **[house-rules](./plugins/asian-core/skills/house-rules/SKILL.md)** *(was `codebase-design`)*: Vocabulary for designing deep modules.
- **[no-test-no-dinner](./plugins/asian-core/skills/no-test-no-dinner/SKILL.md)** *(was `tdd`)*: Test-driven development, one red-green step at a time.
- **[piano-practice](./plugins/asian-core/skills/piano-practice/SKILL.md)** *(was `react-best-practices`)*: Vercel's 70 React and Next.js performance rules.
- **[renovate](./plugins/asian-core/skills/renovate/SKILL.md)** *(was `improve-codebase-architecture`)*: Finds refactors that make modules deeper and easier to test.
- **[report-card](./plugins/asian-core/skills/report-card/SKILL.md)** *(was `code-review`)*: Reviews a diff against repo rules and the issue it came from.
- **[show-your-work](./plugins/asian-core/skills/show-your-work/SKILL.md)** *(was `create-verification-skill`)*: Generates a skill that drives your app like a user.
- **[stranger-danger](./plugins/asian-core/skills/stranger-danger/SKILL.md)** *(was `auth`)*: Sets up sign-in (Clerk, Better Auth, Auth0) on Next.js.
- **[table-manners](./plugins/asian-core/skills/table-manners/SKILL.md)** *(was `web-design-guidelines`)*: Checks UI code against web interface guidelines.
- **[turn-off-the-lights](./plugins/asian-core/skills/turn-off-the-lights/SKILL.md)** *(was `ponytail`)*: Smallest complete change; nothing wasted.
- **[who-did-this](./plugins/asian-core/skills/who-did-this/SKILL.md)** *(was `diagnosing-bugs`)*: Builds a reliable failing test, then hunts the cause.

#### Agents and standards

- **[army](./plugins/asian-core/skills/army/SKILL.md)**: Sends a task to 21 subagents: 1 general, 4 captains and 16 soldiers.
- **[asian-standard](./plugins/asian-core/skills/asian-standard/SKILL.md)**: Scores finished work out of 200% and keeps improving it past what was asked.
- **[eldest-child](./plugins/asian-core/skills/eldest-child/SKILL.md)** *(was `chief-of-staff`)*: Pursues one long goal by coordinating subagents.
- **[extra-classes](./plugins/asian-core/skills/extra-classes/SKILL.md)** *(was `skill-creator`)*: Creates and tests new skills.
- **[housewarming](./plugins/asian-core/skills/housewarming/SKILL.md)**: Turns on the right asian-skills plugins for this repo.
- **[mom-is-out](./plugins/asian-core/skills/mom-is-out/SKILL.md)** *(was `afk`)*: Works through the project for hours while you're away.
- **[stop-going-in-circles](./plugins/asian-core/skills/stop-going-in-circles/SKILL.md)** *(was `loop-design-check`)*: Designs and reviews an agent loop so it can't spin or cheat.

### asian-web

#### Design

- **[blend-in](./plugins/asian-web/skills/blend-in/SKILL.md)** *(was `mobile-native`)*: Makes a web app feel installed on a phone.
- **[iron-your-shirt](./plugins/asian-web/skills/iron-your-shirt/SKILL.md)** *(was `better-ui`)*: Radius, shadows, optical alignment, icon states.
- **[look-presentable](./plugins/asian-web/skills/look-presentable/SKILL.md)** *(was `frontend-design`)*: Distinctive visual direction for new UI.
- **[matching-clothes](./plugins/asian-web/skills/matching-clothes/SKILL.md)** *(was `better-colors`)*: Palettes, color tokens, measured contrast.
- **[neat-handwriting](./plugins/asian-web/skills/neat-handwriting/SKILL.md)** *(was `better-typography`)*: Type scale, spacing, wrapping, punctuation.
- **[not-good-enough](./plugins/asian-web/skills/not-good-enough/SKILL.md)** *(was `impeccable`)*: Full design direction, critique, polish and build.
- **[parent-teacher-conference](./plugins/asian-web/skills/parent-teacher-conference/SKILL.md)** *(was `better-interface`)*: Runs every design reviewer and returns one ranked report.
- **[practice-until-perfect](./plugins/asian-web/skills/practice-until-perfect/SKILL.md)** *(was `emil-design-eng`)*: Emil Kowalski's design-engineering polish philosophy.
- **[red-pen](./plugins/asian-web/skills/red-pen/SKILL.md)** *(was `wireframe-reviewer`)*: Critiques a page structure.
- **[say-thank-you](./plugins/asian-web/skills/say-thank-you/SKILL.md)** *(was `better-writing`)*: Interface copy: labels, errors, empty states.
- **[school-uniform](./plugins/asian-web/skills/school-uniform/SKILL.md)** *(was `ui-styling`)*: shadcn/ui and Tailwind reference.
- **[seating-chart](./plugins/asian-web/skills/seating-chart/SKILL.md)** *(was `wireframe-writer`)*: Plans a page section by section toward one conversion.
- **[sit-up-straight](./plugins/asian-web/skills/sit-up-straight/SKILL.md)** *(was `better-layout`)*: Grouping, alignment, spacing, responsive structure.

#### Motion

- **[join-dance-club](./plugins/asian-web/skills/join-dance-club/SKILL.md)** *(was `find-animation-opportunities`)*: Finds where the UI should animate, and where it shouldn't.
- **[walk-dont-run](./plugins/asian-web/skills/walk-dont-run/SKILL.md)** *(was `better-motion`)*: Decides what animates, with exact values.

#### UI review

- **[inspect-before-guests](./plugins/asian-web/skills/inspect-before-guests/SKILL.md)** *(was `interface-review`)*: Reviews a branch for interface regressions.
- **[little-cousin-visits](./plugins/asian-web/skills/little-cousin-visits/SKILL.md)** *(was `break-ui`)*: Throws worst-case data at the UI.
- **[mock-exam](./plugins/asian-web/skills/mock-exam/SKILL.md)** *(was `webapp-testing`)*: Drives the local app in Playwright and takes screenshots.
- **[sit-still](./plugins/asian-web/skills/sit-still/SKILL.md)** *(was `fix-layout-shift`)*: Finds and fixes content that jumps while loading.
- **[think-of-grandma](./plugins/asian-web/skills/think-of-grandma/SKILL.md)** *(was `better-accessibility`)*: Keyboard, screen reader, WCAG 2.2.

#### SEO

- **[auntie-gossip](./plugins/asian-web/skills/auntie-gossip/SKILL.md)** *(was `keyword-research`)*: Finds keyword opportunities (OpenSEO).
- **[class-ranking](./plugins/asian-web/skills/class-ranking/SKILL.md)** *(was `competitive-landscape`)*: Who's winning the whole search market.
- **[compare-to-cousin](./plugins/asian-web/skills/compare-to-cousin/SKILL.md)** *(was `competitor-analysis`)*: One competitor in depth.
- **[neighborhood-reputation](./plugins/asian-web/skills/neighborhood-reputation/SKILL.md)** *(was `local-seo`)*: Google Maps and the local pack.
- **[sort-the-tupperware](./plugins/asian-web/skills/sort-the-tupperware/SKILL.md)** *(was `keyword-clustering`)*: Groups keywords and maps them to pages.
- **[why-not-number-one](./plugins/asian-web/skills/why-not-number-one/SKILL.md)** *(was `seo-audit`)*: One-page plain-language SEO report with one action for the week.

#### Vercel

- **[first-day-of-school](./plugins/asian-web/skills/first-day-of-school/SKILL.md)** *(was `deployments-cicd`)*: Deploy, promote, roll back on Vercel.
- **[home-address](./plugins/asian-web/skills/home-address/SKILL.md)** *(was `domains`)*: Domains and DNS on Vercel.
- **[secret-family-recipe](./plugins/asian-web/skills/secret-family-recipe/SKILL.md)** *(was `env-vars`)*: Vercel environment variables.
- **[spare-key](./plugins/asian-web/skills/spare-key/SKILL.md)** *(was `access-protected-vercel-deployment`)*: Gets into protected Vercel previews for testing.

### asian-app

#### App

- **[call-your-mother](./plugins/asian-app/skills/call-your-mother/SKILL.md)** *(was `eas-update`)*: Over-the-air updates with EAS Update.
- **[college-application](./plugins/asian-app/skills/college-application/SKILL.md)** *(was `eas-app-stores`)*: Submitting to the App Store and Google Play.
- **[dont-point](./plugins/asian-app/skills/dont-point/SKILL.md)** *(was `gestures`)*: Drag, swipe and sheets that follow the finger.
- **[family-resemblance](./plugins/asian-app/skills/family-resemblance/SKILL.md)** *(was `expo-design-system`)*: Theme, design tokens and component conventions for an Expo app.
- **[first-phone](./plugins/asian-app/skills/first-phone/SKILL.md)** *(was `expo-overview`)*: Expo overview and where to start.
- **[grocery-run](./plugins/asian-app/skills/grocery-run/SKILL.md)** *(was `expo-data-fetching`)*: Data fetching in Expo: React Query, caching, offline, loading and error states.
- **[mom-taxi](./plugins/asian-app/skills/mom-taxi/SKILL.md)** *(was `expo-router`)*: Navigation with Expo Router.
- **[phone-manners](./plugins/asian-app/skills/phone-manners/SKILL.md)** *(was `expo-native-ui`)*: Native UI patterns in Expo.
- **[practice-at-home](./plugins/asian-app/skills/practice-at-home/SKILL.md)** *(was `expo-dev-client`)*: Development builds for local and internal testing.
- **[skip-a-grade](./plugins/asian-app/skills/skip-a-grade/SKILL.md)** *(was `expo-upgrade`)*: Upgrading the Expo SDK.
- **[talent-show](./plugins/asian-app/skills/talent-show/SKILL.md)** *(was `animate-expo`)*: Animation in React Native and Expo.
- **[use-what-we-have](./plugins/asian-app/skills/use-what-we-have/SKILL.md)** *(was `expo-ui`)*: Native SwiftUI and Jetpack Compose controls through @expo/ui.

### asian-content

#### Content

- **[back-in-my-day](./plugins/asian-content/skills/back-in-my-day/SKILL.md)** *(was `storytelling-hooks`)*: Hooks and scripts for short-form video.
- **[brag-to-relatives](./plugins/asian-content/skills/brag-to-relatives/SKILL.md)** *(was `titles-and-thumbnails`)*: Video titles and thumbnail ideas.
- **[forward-to-family-chat](./plugins/asian-content/skills/forward-to-family-chat/SKILL.md)** *(was `social-hook-writer`)*: Hooks for text posts (LinkedIn, X, Threads).
- **[fridge-display](./plugins/asian-content/skills/fridge-display/SKILL.md)** *(was `canva-creator`)*: Runs a campaign through Canva designs and captions.
- **[holiday-card](./plugins/asian-content/skills/holiday-card/SKILL.md)** *(was `content-creation`)*: Marketing copy across channels.
- **[photo-album](./plugins/asian-content/skills/photo-album/SKILL.md)** *(was `carousel-narratives`)*: Instagram and LinkedIn carousels.
- **[tv-for-homework](./plugins/asian-content/skills/tv-for-homework/SKILL.md)** *(was `watch`)*: Watches a video and answers questions about it.

#### Brand and marketing

- **[family-name](./plugins/asian-content/skills/family-name/SKILL.md)** *(was `brand`)*: Brand identity, voice, guidelines, tokens.
- **[red-envelope](./plugins/asian-content/skills/red-envelope/SKILL.md)** *(was `marketing-campaign`)*: Plans a launch campaign that converts.

## Where the skills came from

Most skills are copies of other people's work, renamed and in places edited for this workflow: research goes to `docs/research/`, workflow specs to `docs/workflows/`, project terms to `docs/CONTEXT.md`, and tickets to GitHub issues through `gh`. [`sources.json`](./sources.json) records each skill's original name, upstream repo and commit, so you can pull upstream changes on purpose. Upstream authors include [Matt Pocock](https://github.com/mattpocock/skills), [Emil Kowalski](https://github.com/emilkowalski/skills), [Jakub Krehel](https://github.com/jakubkrehel/skills), [Expo](https://github.com/expo/skills), [Vercel](https://github.com/vercel-labs/agent-skills), [Anthropic](https://github.com/anthropics/skills), [Supabase](https://github.com/supabase/agent-skills) and [OpenSEO](https://github.com/every-app/open-seo). Every upstream is MIT or Apache-2.0 licensed: their license texts and copyright notices are in [`THIRD_PARTY_NOTICES.md`](./THIRD_PARTY_NOTICES.md), and skills that shipped their own license keep it in their folder. Everything written for this repo is under the [MIT license](./LICENSE).

## Layout

```
.claude-plugin/marketplace.json     the marketplace: four plugins
plugins/<plugin>/.claude-plugin/    each plugin's manifest
plugins/<plugin>/skills/<set>/<skill>/SKILL.md
plugins/asian-web/hooks/hooks.json  impeccable's design-check hooks
config/                             CLAUDE.md and RTK.md for ~/.claude
setup.ps1                           one-time machine setup
sources.json                        where each skill came from
THIRD_PARTY_NOTICES.md, licenses/   upstream licenses and credits
```

Check the manifests after any change with `claude plugin validate .`
