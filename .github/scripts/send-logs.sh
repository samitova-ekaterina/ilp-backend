#!/usr/bin/env bash
# Sends the logs that take-logs.sh has taken to Grafana Cloud Logs, all jobs of the run in one stream, in the order of the time.
# The storage takes a line that is up to an hour older than the newest one of its stream, so every run has a stream of its own.
# A part that is sent twice, after a cut answer or a rerun of this job, can show twice in the storage.
# Tested by the job Pipeline steps: .github/tests/pipeline-logs.bats.
set -euo pipefail
# sent: the lines that the storage has taken, for the words about a failure. A command can fail without a word; its text goes to the log as it stands
# here, without the values.
sent=0
trap 'echo "A command of send-logs.sh failed, in the line $LINENO: $BASH_COMMAND. Lines that the storage has taken: $sent."' ERR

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
trap 'rm -rf "$work" || true' EXIT

# One line of the log becomes "<time><tab><JSON>", the time in units of 100 nanoseconds. GitHub begins every line with the time; a line
# without it keeps the time before, and the first lines take the first time of the log. A log without any time,
# with one that cannot be read, or without any text is not sent: its job is named, the others are sent, and the step fails at the end.
# Colours are taken out, empty lines are left out. A line may have 256 KB in the storage; 60000 characters are at most 240 KB.
lost=0
mark=$'\xEF\xBB\xBF'
time='[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}[.][0-9]{7}Z'
jq -r '.jobs[] | [.id, .name, .conclusion // "unknown"] | @tsv' "$FOLDER/jobs.json" > "$work/jobs"
while IFS=$'\t' read -r id name conclusion; do
  if [[ ! -f "$FOLDER/$id.txt" ]]; then continue; fi
  first=$(LC_ALL=C grep -a -m 1 -o -E "^($mark)?$time( |"$'\r'"|\$)" "$FOLDER/$id.txt" | head -n 1 | LC_ALL=C grep -a -o -E "$time" || true)
  if [[ -z "$first" ]]; then
    lost=$((lost + 1))
    echo "The log of the job $name has no time in it and cannot be sent."
    continue
  fi
  if ! jq -R -r -n --arg first "$first" --arg time "$time" --arg name "$name" --arg conclusion "$conclusion" --arg branch "$BRANCH" '
    foreach inputs as $line ({time: $first};
      ($line | ltrimstr("\ufeff") | rtrimstr("\r")) as $text
      | if $text | test("^" + $time + "( |$)")
        then {time: $text[0:28], text: $text[29:]} else {time, text: $text} end;
      (.text | gsub("\u001b\\[[0-9;?]*[A-Za-z]"; "")) as $text
      | select($text | test("[^[:space:]]"))
      | "\(.time[0:19] + "Z" | fromdateiso8601)\(.time[20:27])\t\({text: (if ($text | length) > 60000 then $text[0:60000] + " [the rest of the line is cut]" else $text end),
          about: {job_name: $name, conclusion: $conclusion, branch: $branch}} | tojson)")' "$FOLDER/$id.txt" > "$work/one"; then
    lost=$((lost + 1))
    echo "The log of the job $name could not be read and is not sent."
    continue
  fi
  if [[ ! -s "$work/one" ]]; then
    lost=$((lost + 1))
    echo "The log of the job $name has no text in it, there is nothing to send."
    continue
  fi
  cat "$work/one" >> "$work/lines"
done < "$work/jobs"
if [[ ! -s "$work/lines" ]]; then
  echo "The logs of the run $RUN have no lines; nothing is sent."
  exit 1
fi

# GitHub gives the time to 100 nanoseconds, the storage keeps single ones: every line gets a time later than the line before it, so
# lines of one moment stay in the order of the log, and the same text twice stays twice.
LC_ALL=C sort -s -t $'\t' -k 1,1 "$work/lines" \
  | awk -F '\t' '{ second = substr($1, 1, 10) + 0; part = substr($1, 11, 7) * 100
      if (second < before || (second == before && part <= last)) { second = before; part = last + 1 }
      if (part > 999999999) { second++; part = 0 }
      before = second; last = part
      printf "%d%09d\t%s\n", second, part, substr($0, length($1) + 2) }' \
  | jq -R -c 'index("\t") as $tab | .[0:$tab] as $time | .[$tab + 1:] | fromjson | [$time, .text, .about]' > "$work/values"

# Parts of two megabytes at most, a second apart: the storage limits how fast one stream may grow.
# No try starts later than about nine minutes after the first one, and the last one may take a minute more.
send_seconds=540
try_seconds=60
start=$(date +%s)
deadline=$((start + send_seconds))
split --line-bytes=2000000 --numeric-suffixes --suffix-length=4 "$work/values" "$work/part-"
all=$(wc -l < "$work/values")
for part in "$work"/part-*; do
  if [[ "$sent" -gt 0 ]]; then sleep 1; fi
  jq -s -c --arg repository "${GITHUB_REPOSITORY#*/}" --arg workflow "$WORKFLOW_NAME" --arg run "$RUN" --arg attempt "$ATTEMPT" \
    '{streams: [{stream: {service_name: "pipeline", repository: $repository, workflow: $workflow, run: $run, attempt: $attempt}, values: .}]}' "$part" > "$work/body"
  # Every command on a line of its own: when one fails inside a calculation, Bash leaves the loop and goes on as if all was sent.
  lines=$(wc -l < "$part")
  now=$(date +%s)
  left=$((deadline - now))
  if ((left <= 0)); then
    echo "The time is over; lines that the storage has taken: $sent of $all, the others are not sent."
    exit 1
  fi
  : > "$work/answer"
  # curl tries again after 408, 429, 500, 502, 503, 504, a timeout and a refused connection. Only 204 means that the lines are taken:
  # a refusal, a redirect and 260, the answer of a storage that is closed for new logs, end the step. The storage may have taken an earlier try
  # whose answer was lost, so the message does not say that nothing came.
  if ! code=$(curl --proto '=https' --silent --show-error --max-time $((left < try_seconds ? left : try_seconds)) \
    --retry 4 --retry-delay 15 --retry-max-time "$left" --retry-connrefused --output "$work/answer" --write-out '%{http_code}' \
    --user "$LOGS_USER:$LOGS_KEY" --header 'Content-Type: application/json' --data-binary "@$work/body" "$LOGS_URL/loki/api/v1/push") \
    || [[ "$code" != 204 ]]; then
    echo "The storage did not confirm that it took the logs; lines confirmed before that: $sent of $all, the next ones may have come. Its last code: $code. Its answer: $(head -c 500 "$work/answer" || true)"
    exit 1
  fi
  sent=$((sent + lines))
done
echo "Lines sent to Grafana Cloud Logs: $sent. To read them: {repository=\"${GITHUB_REPOSITORY#*/}\", run=\"$RUN\"}"
if [[ "$lost" -gt 0 ]]; then exit 1; fi
