#!/bin/bash
# Installs the latest github.com/bachjae/asian-skills when a cloud session starts.
#
# Skills go to ~/.claude/skills, which overrides this repo's .claude/skills, so
# the checkout stays clean. If GitHub can't be reached, the last installed copy
# or the committed one is used. A failure here never blocks the session.
set -uo pipefail

[ "${CLAUDE_CODE_REMOTE:-}" = "true" ] || exit 0

repo=https://github.com/bachjae/asian-skills
dest="${CLAUDE_CONFIG_DIR:-$HOME/.claude}/skills"
state="$dest/.asian-skills" # line 1: installed commit, then one skill name per line

give_up() {
  echo "asian-skills: $1; using the saved copy" >&2
  exit 0
}

cd / || exit 0
export GIT_TERMINAL_PROMPT=0

latest=$(timeout 15 git ls-remote "$repo" HEAD 2>/dev/null | cut -f1)
[ -n "$latest" ] || give_up "could not reach GitHub"
[ "$latest" != "$(head -n 1 "$state" 2>/dev/null)" ] || exit 0

mkdir -p "$dest" && tmp=$(mktemp -d "$dest/.sync-XXXXXX") || give_up "could not write to $dest"
trap 'rm -rf "$tmp"' EXIT
timeout 40 git clone --quiet --depth 1 "$repo" "$tmp/repo" 2>/dev/null || give_up "download failed"

managed=$(tail -n +2 "$state" 2>/dev/null)
is_managed() { grep -qxF -- "$1" <<<"$managed"; }

git -C "$tmp/repo" rev-parse HEAD >"$tmp/state"
for skill in "$tmp"/repo/plugins/*/skills/*/; do
  [ -f "$skill/SKILL.md" ] || continue
  name=$(basename "$skill")
  # Leave a personal skill that this script did not install alone
  if [ -e "$dest/$name" ] && ! is_managed "$name"; then continue; fi
  rm -rf "${dest:?}/$name" && mv "$skill" "$dest/$name" || give_up "could not install $name"
  echo "$name" >>"$tmp/state"
done
[ "$(wc -l <"$tmp/state")" -gt 1 ] || give_up "no skills found in the download"

# Remove skills that were deleted from the source repo
while IFS= read -r name; do
  [ -n "$name" ] || continue
  grep -qxF -- "$name" <(tail -n +2 "$tmp/state") || rm -rf "${dest:?}/$name"
done <<<"$managed"

mv "$tmp/state" "$state"
echo '{"hookSpecificOutput": {"hookEventName": "SessionStart", "reloadSkills": true}}'
