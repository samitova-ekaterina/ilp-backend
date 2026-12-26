#!/usr/bin/env bash
# Fails a pull request in which SonarQube Cloud found new issues, and lists them in the log. The quality gate of the free plan
# judges ratings and percentages, so it lets single issues pass. An issue that is accepted in the service is not counted.
# No key is needed: the project is public. Tested by the job Pipeline steps: .github/tests/new-issues.bats.
set -Eeuo pipefail
# A command can fail without a word, also in a function (-E); its text goes to the log as it stands here, without the values.
trap 'echo "A command of new-issues.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# PROJECT: the key of the project in SonarQube Cloud. PULL_REQUEST: the number of the pull request.
if [[ ! "${PROJECT:-}" =~ ^[A-Za-z0-9_.:-]+$ || ! "${PULL_REQUEST:-}" =~ ^[0-9]+$ ]]; then
  echo "The project or the number of the pull request is missing; the new issues are not read."
  exit 1
fi
service=https://sonarcloud.io
page="$service/project/issues?id=$PROJECT&pullRequest=$PULL_REQUEST&resolved=false"

# json_of <address>: prints the answer when it is one whole JSON object. A failed request and any other answer are tried again, five
# times in all: right after an analysis the service can answer for a short time with an error that it does not know the pull
# request. Only the HTTP code 200 is an answer: --fail lets a redirect through. What a JSON object says is judged once, below. The retries are made here
# and not by curl, because curl leaves the beginning of a cut answer in front of the next one. Bash drops a zero byte without a word,
# so tr puts another sign in its place and a damaged answer stays different from a right one.
json_of() {
  local body out try
  for try in 1 2 3 4 5; do
    if [[ "$try" -gt 1 ]]; then sleep 15; fi
    if out=$(curl --proto '=https' --silent --show-error --fail --max-time 30 --write-out '\n%{http_code}' "$service$1" | tr '\000' '\001') \
      && [[ "${out##*$'\n'}" = 200 ]] && body=${out%$'\n'*} \
      && jq -e -s 'length == 1 and (.[0] | type == "object")' <<< "$body" > /dev/null 2>&1; then
      printf '%s\n' "$body"
      return 0
    fi
  done
  return 1
}

# The list of the issues is empty also for a pull request that the service does not know, so the pull request is asked about first.
if ! measures=$(json_of "/api/measures/component?component=$PROJECT&pullRequest=$PULL_REQUEST&metricKeys=new_violations") \
  || ! jq -e --arg number "$PULL_REQUEST" --arg project "$PROJECT" \
    '.component | objects | .pullRequest == $number and .key == $project' <<< "$measures" > /dev/null; then
  echo "SonarQube Cloud did not show the pull request $PULL_REQUEST; whether it has new issues is not known."
  exit 1
fi
# The service counts the issues in two places, the measure and the list, and the list also holds the issues themselves. A pull
# request passes only when all of them are there and say zero; the largest number counts, so an incomplete answer hides nothing.
missing=()
numbers=()
# take_number <what it is> <value>: keeps the number for the comparison, or names what the service did not give.
take_number() {
  if [[ "$2" =~ ^(0|[1-9][0-9]{0,8})$ ]]; then numbers+=("$2"); else missing+=("$1"); fi
}
# take_numbers <what it is> <jq filter> <answer>: the same for every value that the filter finds; no value at all is missing too.
take_numbers() {
  local value values
  values=$(jq -r "[$2 | select(. != null)] | if length == 0 then \"none\" else .[] | tostring
    | if test(\"\\\\A[0-9]+\\\\z\") then . else \"not a number\" end end" <<< "$3")
  while IFS= read -r value; do take_number "$1" "$value"; done <<< "$values"
}
# has_form <jq condition> <answer>: succeeds when the fields that hold the numbers have the form in which they are read below; in
# another form a number would be passed over without a word.
has_form() { jq -e "$1" <<< "$2" > /dev/null; }
# The value of a measure stands in one of three fields; every one that is there counts. Each count of the new issues has a value of
# its own: next to a whole one, a count without a value would be passed over.
if ! has_form '.component.measures | type == "array" and all(.[]; type == "object"
    and (.metric | type == "string" and test("\\A[a-z][a-z0-9_]*\\z"))
    and (.periods | . == null or (type == "array" and all(.[]; type == "object" and .value != null)))
    and (.period | . == null or (type == "object" and .value != null))
    and (.metric != "new_violations" or .value != null or .period != null or (.periods | . != null and . != [])))' "$measures"; then
  missing+=("the measures in their usual form")
fi
take_numbers "the count of the new issues" \
  '.component.measures[]? | select(.metric? == "new_violations") | .periods[]?.value?, .period?.value?, .value?' "$measures"
found=0
if list=$(json_of "/api/issues/search?componentKeys=$PROJECT&pullRequest=$PULL_REQUEST&resolved=false&ps=100"); then
  # The number of the list stands in two fields; each one that is there counts.
  if ! has_form '(.paging | . == null or (type == "object" and .total != null)) and ((has("total") | not) or .total != null)' "$list"; then
    missing+=("the pages of the list in their usual form")
  fi
  take_numbers "the number of the issues in the list" '.paging?.total?, .total?' "$list"
  found=$(jq -r 'if (.issues | type) == "array" then .issues | length else "none" end' <<< "$list")
  take_number "the issues of the list" "$found"
else
  missing+=("the list of the issues")
fi
issues=0
for number in "${numbers[@]}"; do
  if [[ "$number" -gt "$issues" ]]; then issues="$number"; fi
done

# The questions name the pull request and not the analysis, so the service answers by its last one. After a successful analysis it is
# the one just made, because the runs of one pull request do this job in turn; after a failed one it can be older.
if [[ "$issues" -gt 0 ]]; then
  echo "New issues in the last analysis of the pull request $PULL_REQUEST by SonarQube Cloud: $issues. Fix them, or accept one in the service with a reason:"
  # One line per issue: a line of the log that starts with :: or holds ##[ would be a command for the runner.
  if [[ "$found" =~ ^[1-9] ]]; then
    jq -r '.issues[] | if type == "object" then
        "- \(.severity // "no severity"), \(.rule), \(.component // "" | tostring | sub("^[^:]*:"; "")):\(.line // "whole file"): \(.message)"
      else "- \(tojson)" end
      | gsub("[[:cntrl:]]+"; " ") | gsub("##\\["; "## [")' <<< "$list"
  fi
  echo "Listed above: ${found/none/0} of $issues. All of them are on the page $page"
fi
if [[ "${#missing[@]}" -gt 0 ]]; then
  if [[ "$issues" -gt 0 ]]; then echo "issues=at least $issues" >> "$GITHUB_OUTPUT"; fi
  printf 'SonarQube Cloud did not give %s.\n' "${missing[@]}"
  echo "How many new issues the pull request has is not known, so the check fails."
  exit 1
fi
echo "issues=$issues" >> "$GITHUB_OUTPUT"
if [[ "$issues" -gt 0 ]]; then exit 1; fi
echo "SonarQube Cloud found no new issues in its last analysis of the pull request $PULL_REQUEST."
