#!/usr/bin/env bash
# Says whether a CI run does the slow checks itself: prints `check=true` or `check=false` for
# GITHUB_OUTPUT (.github/workflows/check.yml, job `scope`).
# `false` only for a push to a branch whose open pull request is at this very commit and can be
# merged: then GitHub starts a run for the pull request too. Every doubt, a failed request included,
# answers `true`: a run too many costs minutes, a run too few would lose the checks.
set -euo pipefail

if [[ "$GITHUB_EVENT_NAME" != push || "$GITHUB_REF_TYPE" != branch || "$GITHUB_REF_NAME" == main ]]; then
  echo "check=true"
  exit 0
fi

# GitHub works out whether a pull request can be merged after the push, so `null` is asked again.
for attempt in 1 2 3 4 5 6; do
  if [[ "$attempt" != 1 ]]; then sleep "${SCOPE_WAIT:-5}"; fi
  number=$(gh api -X GET "repos/$GITHUB_REPOSITORY/pulls" -f state=open \
    -f head="$GITHUB_REPOSITORY_OWNER:$GITHUB_REF_NAME" --jq '.[0].number // empty') || break
  if [[ -z "$number" ]]; then break; fi
  answer=$(gh api "repos/$GITHUB_REPOSITORY/pulls/$number" \
    --jq '"\(.state) \(.head.sha) \(.mergeable)"') || break
  if [[ "$answer" == "open $GITHUB_SHA true" ]]; then
    echo "The run of pull request $number checks this commit." >&2
    echo "check=false"
    exit 0
  fi
  if [[ "$answer" == "open $GITHUB_SHA false" ]]; then break; fi
done
echo "check=true"
