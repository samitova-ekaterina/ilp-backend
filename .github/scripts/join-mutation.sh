#!/usr/bin/env bash
# Joins the reports of the parts of the mutation tests into one and checks that the tests have detected at least 80 % of the mutants of all the parts together.
# Tested by the job Pipeline steps: .github/tests/join-mutation.bats.
set -Eeuo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of join-mutation.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# PARTS: how many parts there are; the part 1 has left its report in the folder mutation-part-1 and so on.
folder="${FOLDER:-build/reports/pitest}"
threshold=80
# No other report may be taken for the joined one: the program that writes the summary reads this file also after a failure.
rm -f "$folder/mutations.xml"
if [[ ! "${PARTS:-}" =~ ^[1-9][0-9]?$ ]]; then
  echo "The number of the parts of the mutation tests is not given."
  exit 1
fi
if [[ -e "$folder/mutation-part-$((PARTS + 1))" ]]; then
  echo "There are more than $PARTS parts of the mutation tests, and the report would leave the others out."
  exit 1
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for ((part = 1; part <= PARTS; part++)); do
  report="$folder/mutation-part-$part/mutations.xml"
  if [[ ! -s "$report" ]]; then
    echo "The part $part of $PARTS has left no report, so the classes of this part are not checked."
    exit 1
  fi
  # PIT writes one mutant on one line, two lines before them and one after. A report that was cut or looks otherwise is not counted.
  if ! awk '
    NR == 1 { good = /^<\?xml / }
    NR == 2 { good = good && /^<mutations[ >]/ }
    NR < 3 { next }
    ended { good = 0 }
    $0 == "</mutations>" { ended = 1; next }
    !/^<mutation .*<\/mutation>$/ { good = 0 }
    { print; mutants++ }
    END { exit !(good && ended && mutants) }
  ' "$report" > "$work/part"; then
    echo "The report of the part $part of $PARTS is damaged or has no mutants in it."
    exit 1
  fi
  cat "$work/part" >> "$work/mutants"
  sed -n 's/.*<mutatedClass>\([^<]*\)<\/mutatedClass>.*/\1/p' "$work/part" | sort -u >> "$work/classes"
done
twice=$(sort "$work/classes" | uniq -d)
if [[ -n "$twice" ]]; then
  echo "The mutants of these classes are in more than one part and would be counted twice:"
  echo "$twice"
  exit 1
fi

{
  echo '<?xml version="1.0" encoding="UTF-8"?>'
  echo '<mutations partial="true">'
  cat "$work/mutants"
  echo '</mutations>'
} > "$folder/mutations.xml"
all=$(wc -l < "$work/mutants")
detected=$(awk "/^<mutation detected='true' /{ number++ } END { print number + 0 }" "$work/mutants")
echo "Mutants detected by the tests in the $PARTS parts together: $detected of $all."
if ((detected * 100 < all * threshold)); then
  echo "That is less than $threshold %."
  exit 1
fi
