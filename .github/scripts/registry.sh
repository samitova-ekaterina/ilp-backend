# shellcheck shell=bash
# The rules by which the scripts of the pipeline read the answers of the registry and write tags to it; sourced, not run.
# Every question to the registry about a checksum and every write of a tag goes through these functions,
# so no script reads an answer by rules of its own. The table of the answers is in docs/pipeline.md.
# Tested by the job Pipeline steps: .github/tests/registry.bats and .github/tests/registry-answers.bats.

# says_missing <reference> <log>: returns 0 when the log has the whole line by which docker buildx says that
# the registry has no such tag; any other message is unclear.
says_missing() {
  local reference="$1" log="$2"
  if grep -q -i -x -F -e "ERROR: $reference: not found" "$log"; then
    return 0
  fi
  return 1
}

# digest_of <reference>: prints the checksum of the image that the reference names. Returns 0 when the registry showed it,
# 2 when the registry said that there is no such tag, 3 when it showed the image without a checksum
# and 1 for any other answer; in the cases 1 and 3 the answer of the registry goes to the log.
digest_of() {
  local reference="$1" log="$RUNNER_TEMP/registry-answer.log" digest
  if ! docker buildx imagetools inspect "$reference" > "$log" 2>&1; then
    if says_missing "$reference" "$log"; then
      return 2
    fi
    cat "$log" >&2
    return 1
  fi
  digest=$(awk '/^Digest:/ {print $2; exit}' "$log")
  if [[ ! "$digest" =~ ^sha256:[0-9a-f]{64}$ ]]; then
    cat "$log" >&2
    return 3
  fi
  echo "$digest"
  return 0
}

# write_tag <reference> <address> <attempt> <what> <where>: points the tag of the reference at the image with the address
# and reads the tag back. The start of the write goes to the step output first: from then on the tag may name the image
# before or the new one, and the summary says that the change is not confirmed. Returns 0 only when the registry shows
# the tag on that image; otherwise 1, with a line that says what is known.
write_tag() {
  local reference="$1" address="$2" attempt="$3" what="$4" where="$5" status=0 digest
  echo "attempt=$attempt" >> "$GITHUB_OUTPUT"
  # Without this option the command would wrap the image into a new list with another checksum.
  if ! docker buildx imagetools create --prefer-index=false --tag "$reference" "$address"; then
    echo "The write of $what failed; whether it names $where is not known."
    return 1
  fi
  digest=$(digest_of "$reference") || status=$?
  if [[ "$status" -eq 3 ]]; then
    echo "${what^} was written, but the registry showed it without a checksum afterwards; whether it names $where is not known."
    return 1
  elif [[ "$status" -ne 0 ]]; then
    echo "${what^} was written, but the registry did not show it afterwards; whether it names $where is not known."
    return 1
  fi
  if [[ "${address%@*}@$digest" != "$address" ]]; then
    echo "${what^} does not name $where after the write: '${address%@*}@$digest'."
    return 1
  fi
  return 0
}
