#!/usr/bin/env bash
# Reads the report of Trivy about the libraries of the application: fails on a critical vulnerability and names each one.
# Usage: critical-libraries.sh <report.json>. Tested by the job Pipeline steps: .github/tests/critical-libraries.bats.
set -eu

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
  echo "names=$(paste -s -d ';' <<< "$names" | sed 's/;/; /g')"
} >> "$GITHUB_OUTPUT"
# Fewer than this means that Trivy did not read the libraries inside the application file.
if [[ "$libraries" -lt 50 ]]; then
  echo "Too few libraries: Trivy did not read the libraries inside the application file."
  exit 1
fi
[[ "$critical" -eq 0 ]]
