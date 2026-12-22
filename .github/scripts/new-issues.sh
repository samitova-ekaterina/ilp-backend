#!/usr/bin/env bash
# Fails a pull request in which SonarQube Cloud found new issues, and lists them in the log. The quality gate of the free plan
# judges ratings and percentages, so it lets single issues pass. An issue that is accepted in the service is not counted.
# No key is needed: the project is public. Tested by the job Pipeline steps: .github/tests/new-issues.bats.
set -eu

# PROJECT: the key of the project in SonarQube Cloud. PULL_REQUEST: the number of the pull request.
if [[ ! "${PROJECT:-}" =~ ^[A-Za-z0-9_.:-]+$ || ! "${PULL_REQUEST:-}" =~ ^[0-9]+$ ]]; then
  echo "The project or the number of the pull request is missing; the new issues are not read."
  exit 1
fi
service=https://sonarcloud.io
page="$service/project/issues?id=$PROJECT&pullRequest=$PULL_REQUEST&resolved=false"

# json_of <address>: prints the answer when it is one whole JSON object. Any other answer is asked for again, five questions at most:
# right after an analysis the service can say for a short time that it does not know the pull request. The retries are made here
# and not by curl, because curl leaves the beginning of a cut answer in front of the next one.
json_of() {
  local body try
  for try in 1 2 3 4 5; do
    if [[ "$try" -gt 1 ]]; then sleep 15; fi
    if body=$(curl --proto '=https' --silent --show-error --fail --max-time 30 "$service$1") \
      && jq -e -s 'length == 1 and (.[0] | type == "object")' <<< "$body" > /dev/null 2>&1; then
      printf '%s\n' "$body"
      return 0
    fi
  done
  return 1
}

# The list of the issues is empty also for a pull request that the service does not know, so the pull request is asked about first.
if ! measures=$(json_of "/api/measures/component?component=$PROJECT&pullRequest=$PULL_REQUEST&metricKeys=new_violations") \
  || ! jq -e --arg number "$PULL_REQUEST" '.component | objects | .pullRequest == $number' <<< "$measures" > /dev/null; then
  echo "SonarQube Cloud did not show the pull request $PULL_REQUEST; whether it has new issues is not known."
  exit 1
fi
if ! list=$(json_of "/api/issues/search?componentKeys=$PROJECT&pullRequest=$PULL_REQUEST&resolved=false&ps=100"); then
  echo "SonarQube Cloud did not give the list of the issues; whether the pull request has new issues is not known."
  exit 1
fi
listed=$(jq -r '.paging.total? // .total? // empty' <<< "$list")
if [[ ! "$listed" =~ ^[0-9]+$ ]]; then
  echo "The list of the issues has no number of them; whether the pull request has new issues is not known."
  exit 1
fi
# The service counts the issues in a second place too; the larger number counts, so an incomplete list hides nothing.
counted=$(jq -r '[.component.measures[]? | select(.metric == "new_violations") | .periods[0]?.value // .period?.value // .value] | .[0] // empty' <<< "$measures")
if [[ ! "$counted" =~ ^[0-9]+$ ]]; then
  echo "SonarQube Cloud did not count the new issues; whether the pull request has new issues is not known."
  exit 1
fi
issues=$((listed > counted ? listed : counted))
echo "issues=$issues" >> "$GITHUB_OUTPUT"
if [[ "$issues" -eq 0 ]]; then
  echo "SonarQube Cloud found no new issues in the pull request $PULL_REQUEST."
  exit 0
fi
echo "New issues that SonarQube Cloud found in the pull request $PULL_REQUEST: $issues. Fix them, or accept one in the service with a reason:"
# One line per issue: a line of the log that starts with :: or holds ##[ would be a command for the runner.
jq -r '.issues[]? | "- \(.severity // "no severity"), \(.rule), \(.component // "" | sub("^[^:]*:"; "")):\(.line // "whole file"): \(.message)"
  | gsub("[[:cntrl:]]+"; " ") | gsub("##\\["; "## [")' <<< "$list"
echo "Listed above: $(jq '.issues | length' <<< "$list") of $issues. All of them are on the page $page"
exit 1
