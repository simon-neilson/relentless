#!/usr/bin/env bash
#
# The fast checks CI runs, minus the tests, so a push doesn't fail CI on formatting, SpotBugs or
# stale generated code. Run it before every push (CLAUDE.md). It takes about a minute per part.
#
#   tool/check.sh          check the parts this branch changes, compared with origin/main
#   tool/check.sh --all    check the backend and the app
#
# It fixes what it safely can (Java and Dart formatting) and leaves those fixes for you to commit.
# Then it checks:
#   backend: compile, then SpotBugs with FindSecBugs (the analysis CI's `verify` runs), then the
#            complexity budget (tool/complexity_gate.py)
#   app:     generated design tokens, strings and API client are up to date, flutter analyze,
#            then the complexity budget
#   web:     npm run check in web/ (types, lint, format, tests), then the complexity budget
#
# It runs no tests: run the ones your change touches yourself, and leave the full suites to CI.
# Heavy steps go through tool/heavy.sh, so parallel sessions on one machine share it politely.

set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"
heavy="$repo_root/tool/heavy.sh"

all=false
case "${1:-}" in
  --all) all=true ;;
  "") ;;
  -h | --help)
    sed -n '3,15p' "$0" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  *)
    echo "Unknown option: $1 (try --help)" >&2
    exit 2
    ;;
esac

# The same split as CI's "Work out what changed": committed and uncommitted changes against main.
backend=$all
mobile=$all
web=$all
if [[ "$all" == false ]]; then
  base="$(git merge-base HEAD origin/main 2>/dev/null || echo HEAD)"
  files="$( (git diff --name-only "$base"; git ls-files --others --exclude-standard) | sort -u)"
  if grep -qE '^backend/' <<<"$files"; then backend=true; fi
  if grep -qE '^(mobile/|docs/design/|backend/openapi\.json$)' <<<"$files"; then mobile=true; fi
  if grep -qE '^(web/|docs/design/|backend/openapi\.json$)' <<<"$files"; then web=true; fi
fi
[[ -f web/package.json ]] || web=false

if [[ "$backend" == false && "$mobile" == false && "$web" == false ]]; then
  echo "Nothing to check: no backend, app or web changes against origin/main."
  exit 0
fi

failed=()

# The complexity budget of one part (tool/complexity_gate.py): quiet when it passes, apart from a
# reminder when listed functions can come off; the functions over budget when it fails.
complexity() {
  if ! command -v lizard >/dev/null && ! python3 -c 'import lizard' 2>/dev/null; then
    echo "   Skipped the $1 complexity budget: pipx install lizard==1.26.1 to run it here (CI runs it)."
    return 0
  fi
  local out
  if out="$(python3 "$repo_root/tool/complexity_gate.py" "$1")"; then
    if grep -q 'Within the limits now' <<<"$out"; then
      echo "   Some functions in $1/complexity_budget.txt are within the limits now:" \
        "tool/complexity_gate.py $1 --update takes their lines off."
    fi
  else
    grep -A50 'Over budget' <<<"$out"
    return 1
  fi
}

if [[ "$backend" == true ]]; then
  echo "== Backend: formatting, compile, SpotBugs"
  # The backend needs Java 25; use it when it's installed but not the default.
  if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/javac" ]] || ! "${JAVA_HOME}/bin/java" -version 2>&1 | grep -q '"25'; then
    for jdk in /usr/lib/jvm/java-25-openjdk-amd64 /usr/lib/jvm/java-25-openjdk-arm64 /opt/jdk25; do
      if [[ -x "$jdk/bin/javac" ]]; then export JAVA_HOME="$jdk"; break; fi
    done
  fi
  # Each step is chained with &&: errexit doesn't apply inside a subshell tested with ||.
  (
    cd backend &&
      ./mvnw -B -q -ntp spotless:apply &&
      "$heavy" ./mvnw -B -q -ntp compile spotbugs:check &&
      complexity backend
  ) || failed+=("backend (see the SpotBugs or compile errors above)")
  if git diff --name-only -- backend/src | grep -q .; then
    echo "   Formatting may have been fixed in backend/src. Commit those changes."
  fi
fi

if [[ "$mobile" == true ]]; then
  echo "== App: generated code, formatting, analyse"
  (
    cd mobile &&
      flutter pub get >/dev/null &&
      dart run tool/generate_design_tokens.dart >/dev/null &&
      {
        git diff --exit-code --stat -- lib/theme android/app/src/main/res/values ||
          { echo "   The design tokens were regenerated. Commit those changes."; false; }
      } &&
      dart run swagger_parser --check &&
      {
        dart format --output=none --set-exit-if-changed lib test tool >/dev/null ||
          { dart format lib test tool >/dev/null && echo "   Dart formatting was fixed. Commit those changes."; }
      } &&
      "$heavy" flutter analyze &&
      complexity mobile
  ) || failed+=("app (see above)")
fi

if [[ "$web" == true ]]; then
  echo "== Web: npm run check"
  (cd web && npm run check && complexity web) || failed+=("web (see above)")
fi

if ((${#failed[@]})); then
  printf 'tool/check.sh failed: %s\n' "${failed[@]}" >&2
  exit 1
fi
echo "tool/check.sh: all checks passed."
