#!/usr/bin/env bash
# Reads the report of Trivy about the libraries of the application: fails on a critical vulnerability and names each one.
# Usage: critical-libraries.sh <report.json>. Tested by the job Pipeline steps: .github/tests/critical-libraries.bats.
set -euo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of critical-libraries.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

report="$1"
libraries=$(jq '[.Results[]?.Packages[]?] | length' "$report")
critical=$(jq '[.Results[]?.Vulnerabilities[]?] | length' "$report")
# The names go to the log and into a table of the summary, so the signs that would break either are taken out.
names=$(jq -r '.Results[]?.Vulnerabilities[]?
  | "\(.VulnerabilityID): \(.PkgName) \(.InstalledVersion), " + (if (.FixedVersion // "") == "" then "no fixed version yet" else "fixed in \(.FixedVersion)" end)
  | gsub("[[:cntrl:]|`<>]+"; " ") | gsub("##\\["; "## [")' "$report" | LC_ALL=C sort -u)
echo "Libraries read by Trivy: $libraries. Critical vulnerabilities: $critical."
if [[ -n "$names" ]]; then
  echo "- ${names//$'\n'/$'\n'- }"
fi
{
  echo "libraries=$libraries"
  echo "critical=$critical"
  echo "names=${names//$'\n'/; }"
} >> "$GITHUB_OUTPUT"
# Fewer than this means that Trivy did not read the libraries inside the application file.
if [[ "$libraries" -lt 50 ]]; then
  echo "Too few libraries: Trivy did not read the libraries inside the application file."
  exit 1
fi
if [[ "$critical" -gt 0 ]]; then exit 1; fi
