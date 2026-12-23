#!/usr/bin/env bash
# Sends the logs that take-logs.sh has taken to Grafana Cloud Logs, all jobs of the run in one stream, in the order of the time.
# The storage takes a line that is up to an hour older than the newest one of its stream, so every run has a stream of its own.
# A part that is sent twice, after a cut answer or a rerun of this job, can show twice in the storage.
# Tested by the job Pipeline steps: .github/tests/pipeline-logs.bats.
set -euo pipefail

# LOGS_URL, LOGS_USER and LOGS_KEY: the address, the user number and the key of the storage; FOLDER: the taken logs.
# RUN, ATTEMPT, WORKFLOW_NAME and BRANCH: the finished run that the logs belong to.
if [[ ! "${LOGS_URL:-}" =~ ^https://([a-z0-9-]+\.)+grafana\.net$ || ! "${LOGS_USER:-}" =~ ^[0-9]+$ || -z "${LOGS_KEY:-}" ]]; then
  echo "The variables GRAFANA_LOGS_URL and GRAFANA_LOGS_USER or the secret GRAFANA_LOGS_KEY are missing or have another form; the logs are not sent."
  exit 1
fi
if [[ ! -s "$FOLDER/jobs.json" ]]; then
  echo "There are no logs to send."
  exit 1
fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# One line of the log becomes "<time><tab><JSON>". GitHub begins every line with the time; a line without it keeps the time before.
# Colours are taken out, empty lines are left out. A line may have 256 KB in the storage; 60000 characters are at most 240 KB.
while IFS=$'\t' read -r id name conclusion; do
  if [[ ! -f "$FOLDER/$id.txt" ]]; then continue; fi
  jq -R -r -n --arg name "$name" --arg conclusion "$conclusion" --arg branch "$BRANCH" '
    foreach inputs as $line ({time: null};
      ($line | ltrimstr("\ufeff") | rtrimstr("\r")) as $text
      | if $text | test("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{7}Z( |$)")
        then {time: $text[0:28], text: $text[29:]} else {time, text: $text} end;
      (.text | gsub("\u001b\\[[0-9;?]*[A-Za-z]"; "")) as $text
      | select(.time != null and ($text | test("[^[:space:]]")))
      | "\(.time)\t\({text: (if ($text | length) > 60000 then $text[0:60000] + " [the rest of the line is cut]" else $text end),
          about: {job_name: $name, conclusion: $conclusion, branch: $branch}} | tojson)")' "$FOLDER/$id.txt" >> "$work/lines"
done < <(jq -r '.jobs[] | [.id, .name, .conclusion // "unknown"] | @tsv' "$FOLDER/jobs.json")
if [[ ! -s "$work/lines" ]]; then
  echo "The logs of the run $RUN have no lines; nothing is sent."
  exit 1
fi

# GitHub gives the time to 100 nanoseconds, the storage keeps single ones: every line gets a time later than the line before it, so
# lines of one moment stay in the order of the log, and the same text twice stays twice.
LC_ALL=C sort -s -t $'\t' -k 1,1 "$work/lines" \
  | awk -F '\t' '{ second = substr($1, 1, 19); part = substr($1, 21, 7) * 100
      if (second == before && part <= last) part = last + 1
      if (part > 999999999) part = 999999999
      before = second; last = part
      printf "%s%09d\t%s\n", second, part, substr($0, length($1) + 2) }' \
  | jq -R -c '(index("\t")) as $tab | .[0:$tab] as $time | .[$tab + 1:] | fromjson
      | [(($time[0:19] + "Z" | fromdateiso8601 | tostring) + $time[19:28]), .text, .about]' > "$work/values"

# Parts of two megabytes at most, a second apart: the storage limits how fast one stream may grow.
split --line-bytes=2000000 --numeric-suffixes --suffix-length=4 "$work/values" "$work/part-"
sent=0
for part in "$work"/part-*; do
  if [[ "$sent" -gt 0 ]]; then sleep 1; fi
  jq -s -c --arg repository "${GITHUB_REPOSITORY#*/}" --arg workflow "$WORKFLOW_NAME" --arg run "$RUN" --arg attempt "$ATTEMPT" \
    '{streams: [{stream: {service_name: "pipeline", repository: $repository, workflow: $workflow, run: $run, attempt: $attempt}, values: .}]}' "$part" > "$work/body"
  # curl tries again after 408, 429, 500, 502, 503, 504, a timeout and a refused connection; the storage answers 204 without a text.
  if ! answer=$(curl --proto '=https' --silent --show-error --fail-with-body --max-time 60 --retry 4 --retry-delay 15 --retry-connrefused \
    --user "$LOGS_USER:$LOGS_KEY" --header 'Content-Type: application/json' --data-binary "@$work/body" "$LOGS_URL/loki/api/v1/push"); then
    echo "The storage did not take the logs; lines sent before that: $sent of $(wc -l < "$work/values"). Its answer: ${answer:0:500}"
    exit 1
  fi
  sent=$((sent + $(wc -l < "$part")))
done
echo "Lines sent to Grafana Cloud Logs: $sent. To read them: {repository=\"${GITHUB_REPOSITORY#*/}\", run=\"$RUN\"}"
