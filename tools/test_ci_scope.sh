#!/usr/bin/env bash
set -euo pipefail

scope="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/ci_scope.sh"
fixtures="$(mktemp -d)"
trap 'rm -rf "$fixtures"' EXIT
cd "$fixtures"
git init -q
git config user.name 'CI scope fixture'
git config user.email 'fixture@example.invalid'
git config core.quotePath true
git config diff.renames true
mkdir -p app/src/main/kotlin tools docs .github/workflows
printf 'combinedStatus.versionName=1.2.3\ncombinedStatus.versionCode=261230127\ncombinedStatus.buildId=20261230-2127\n' > gradle.properties
printf 'class Feature\n' > app/src/main/kotlin/Feature.kt
printf '# Note\n' > docs/Note.md
printf 'exit 0\n' > tools/fixture.sh
git add .
git commit -qm base
base="$(git rev-parse HEAD)"
git update-ref refs/remotes/origin/dev "$base"
git update-ref refs/remotes/origin/main "$base"

export GITHUB_REPOSITORY=CHS-Haple/Guiyuan RUNNER_TEMP="$fixtures"
export GITHUB_OUTPUT="$fixtures/outputs"
export EVENT_NAME=pull_request PR_DRAFT=false PR_BASE_REF=dev PR_BASE_SHA="$base"
export PR_HEAD_REPO="$GITHUB_REPOSITORY" PR_HEAD_REF=fix/scope-fixture GITHUB_REF=refs/pull/1/merge
export PUSH_BEFORE_SHA='' PUSH_HEAD_SHA=''

cases=0
reset_fixture() {
  git checkout -q --detach "$base"
  git update-ref refs/remotes/origin/dev "$base"
  git update-ref refs/remotes/origin/main "$base"
  EVENT_NAME=pull_request PR_DRAFT=false PR_BASE_REF=dev PR_BASE_SHA="$base"
  PR_HEAD_REF=fix/scope-fixture GITHUB_REF=refs/pull/1/merge
  PUSH_BEFORE_SHA='' PUSH_HEAD_SHA=''
}
commit_fixture() {
  git add -A -- app tools docs gradle.properties
  git commit -qm "$1"
  export PR_HEAD_SHA="$(git rev-parse HEAD)"
}
verify() {
  local label="$1" expected
  shift
  : > "$GITHUB_OUTPUT"
  bash "$scope" > /dev/null
  for expected in "$@"; do
    if ! grep -Fxq "$expected" "$GITHUB_OUTPUT"; then
      echo "$label: missing expected result $expected" >&2
      cat "$GITHUB_OUTPUT" >&2
      exit 1
    fi
  done
  # Every output must have exactly one line/value, including the reason.
  test "$(wc -l < "$GITHUB_OUTPUT")" = 15
  cases=$((cases + 1))
}
reject() {
  local label="$1" expected="$2"
  : > "$GITHUB_OUTPUT"
  if bash "$scope" > "$fixtures/rejection" 2>&1; then
    echo "$label: unexpectedly accepted" >&2
    exit 1
  fi
  grep -Fq "$expected" "$fixtures/rejection"
  test ! -s "$GITHUB_OUTPUT"
  cases=$((cases + 1))
}

printf '\nMore documentation.\n' >> docs/Note.md
commit_fixture docs
verify docs 'scope=light' 'run_android=false' 'has_docs=true' 'device_apk=false'
EVENT_NAME=push GITHUB_REF=refs/heads/dev PUSH_BEFORE_SHA="$base" PUSH_HEAD_SHA="$PR_HEAD_SHA"
verify docs-push 'scope=light' 'run_android=true' 'run_debug=false'
reset_fixture

git mv docs/Note.md docs/Renamed.md
commit_fixture docs-rename
verify docs-rename 'scope=light' 'has_docs=true' 'has_runtime=false'
reset_fixture

printf '\n// runtime edit\n' >> app/src/main/kotlin/Feature.kt
commit_fixture runtime
verify runtime 'scope=runtime' 'run_android=true' 'run_debug=true' 'has_runtime=true'
PR_BASE_REF=main
verify main-runtime 'scope=full' 'run_android=true' 'run_debug=false'
PR_BASE_REF=dev PR_DRAFT=true
verify draft-runtime 'scope=light' 'run_android=false' 'has_runtime=true'
reset_fixture

git mv app/src/main/kotlin/Feature.kt docs/Feature.kt
commit_fixture runtime-out-of-app
verify runtime-out-of-app 'scope=runtime' 'run_android=true' 'has_runtime=true' 'has_docs=true'
reset_fixture

git mv docs/Note.md app/src/main/kotlin/Note.md
commit_fixture runtime-into-app
verify runtime-into-app 'scope=runtime' 'has_runtime=true' 'has_docs=true'
reset_fixture

printf 'class Feature2\n' > app/src/main/kotlin/功能.kt
commit_fixture unicode
verify unicode-path 'scope=runtime' 'run_android=true' 'has_runtime=true'
reset_fixture

git mv tools/fixture.sh docs/fixture.sh
commit_fixture tooling-out
verify tooling-out 'scope=full' 'run_android=true' 'has_tooling=true' 'has_docs=true'
reset_fixture

printf '\n# tool edit\n' >> tools/fixture.sh
printf '\n// runtime edit\n' >> app/src/main/kotlin/Feature.kt
commit_fixture mixed
verify mixed 'scope=full' 'has_tooling=true' 'has_runtime=true' 'mixed_surface=true'
reset_fixture

printf '# fixture only\n' > "tools/"$'line\nbreak.sh'
commit_fixture newline
verify newline-path 'scope=full' 'run_android=true' 'has_tooling=true'
reset_fixture

printf 'miuix.version=fixture\n' >> gradle.properties
commit_fixture gradle-nonroutine
verify gradle-nonroutine 'scope=full' 'has_build=true' 'device_apk=false'
reset_fixture

sed -i -e 's/261230127/261230128/' -e 's/20261230-2127/20261230-2128/' gradle.properties
commit_fixture build-pair
verify build-pair 'scope=runtime' 'device_apk=true' 'run_canary=true' 'run_debug=false' 'has_build=false'
PR_DRAFT=true
verify draft-build-pair 'scope=light' 'device_apk=true' 'run_canary=false' 'run_android=false'
PR_DRAFT=false PR_BASE_REF=main PR_HEAD_REF=dev
git update-ref refs/remotes/origin/dev "$PR_HEAD_SHA"
verify exact-dev-promotion 'scope=full' 'device_apk=true' 'run_canary=false'

# A stable push must retain dev ancestry as well as its exact source tree.
# The real promotion PR can pass before a squash merge loses that ancestry.
dev_head="$PR_HEAD_SHA"
dev_tree="$(git rev-parse "$dev_head^{tree}")"
main_before="$(git commit-tree "$(git rev-parse "$base^{tree}")" -p "$base" -m 'previous stable')"
squashed="$(git commit-tree "$dev_tree" -p "$main_before" -m 'squashed promotion')"
promoted="$(git commit-tree "$dev_tree" -p "$main_before" -p "$dev_head" -m 'stable promotion')"
EVENT_NAME=push GITHUB_REF=refs/heads/main PUSH_BEFORE_SHA="$main_before"
PUSH_HEAD_SHA="$squashed"
git update-ref refs/remotes/origin/main "$squashed"
reject squash-promotion 'cannot upgrade or uniquely identify the dev Build'
PUSH_HEAD_SHA="$promoted"
git update-ref refs/remotes/origin/main "$promoted"
verify merge-promotion 'scope=full' 'device_apk=true' 'run_canary=false' 'run_debug=false'

printf '\n# Unreviewed change.\n' >> docs/Note.md
commit_fixture different-tree
different_tree="$(git rev-parse "$PR_HEAD_SHA^{tree}")"
PUSH_HEAD_SHA="$(git commit-tree "$different_tree" -p "$main_before" -p "$dev_head" -m 'different promotion tree')"
git update-ref refs/remotes/origin/main "$PUSH_HEAD_SHA"
reject promotion-different-tree 'cannot upgrade or uniquely identify the dev Build'
reset_fixture

sed -i -e 's/1.2.3/1.2.4/' -e 's/261230127/261230128/' -e 's/20261230-2127/20261230-2128/' gradle.properties
printf '\n# Release notes.\n' >> docs/Note.md
commit_fixture formal-metadata
verify formal-metadata 'scope=full' 'device_apk=true' 'stable_metadata_only=true' 'run_canary=false' 'run_debug=false' 'run_android=true'
EVENT_NAME=push GITHUB_REF=refs/heads/dev PUSH_BEFORE_SHA="$base" PUSH_HEAD_SHA="$PR_HEAD_SHA"
verify formal-metadata-dev 'scope=full' 'device_apk=true' 'stable_metadata_only=true' 'run_canary=false' 'run_debug=false'
reset_fixture

sed -i -e 's/1.2.3/1.2.4/' -e 's/261230127/261230128/' -e 's/20261230-2127/20261230-2128/' gradle.properties
printf '\n// Runtime change.\n' >> app/src/main/kotlin/Feature.kt
commit_fixture formal-runtime
verify formal-runtime 'scope=full' 'device_apk=true' 'stable_metadata_only=false' 'run_canary=true'
reset_fixture

sed -i -e 's/1.2.3/1.2.4/' -e 's/261230127/261230128/' -e 's/20261230-2127/20261230-2128/' gradle.properties
printf 'miuix.version=fixture\n' >> gradle.properties
commit_fixture formal-dependency
verify formal-dependency 'scope=full' 'device_apk=true' 'stable_metadata_only=false' 'run_canary=true'
reset_fixture

sed -i 's/1.2.3/1.2.4/' gradle.properties
commit_fixture version-unpaired
reject version-unpaired 'versionName promotion must include a paired Build identity'
reset_fixture

sed -i 's/261230127/261230128/' gradle.properties
commit_fixture unpaired-code
reject unpaired-code 'must change versionCode and buildId together'
reset_fixture

# A larger Android versionCode is not sufficient: the in-app updater orders
# the Build by calendar date and sequence, and a delivery sequence is unique.
for invalid in 20261229-2128 20261230-2126 20261231-2127; do
  sed -i -e 's/261230127/261230128/' -e "s/20261230-2127/$invalid/" gradle.properties
  commit_fixture "regressed-$invalid"
  reject "regressed-$invalid" 'Build date must not decrease and sequence must increase'
  reset_fixture
done

for invalid in 20260230-2128 20261231-02128 20261231-123456789; do
  sed -i -e 's/261230127/261230128/' -e "s/20261230-2127/$invalid/" gradle.properties
  commit_fixture "invalid-$invalid"
  reject "invalid-$invalid" 'Missing or invalid Build identity'
  reset_fixture
done

sed -i -e 's/261230127/270101128/' -e 's/20261230-2127/20270101-2128/' gradle.properties
commit_fixture next-year
verify next-year 'scope=runtime' 'device_apk=true' 'run_canary=true'
reset_fixture

# A work branch may be newer than its fork point but must still advance the
# protected branches' Build identities independently of versionCode.
sed -i -e 's/261230127/261230128/' -e 's/20261230-2127/20261231-2129/' gradle.properties
commit_fixture newer-main
newer_main="$PR_HEAD_SHA"
reset_fixture
git update-ref refs/remotes/origin/main "$newer_main"
sed -i -e 's/261230127/270101130/' -e 's/20261230-2127/20270101-2128/' gradle.properties
commit_fixture regressed-main-sequence
reject regressed-main-sequence 'cannot upgrade or uniquely identify the main Build'
reset_fixture

mkdir -p app/src/internal
printf '# internal\n' > app/src/internal/fixture.md
commit_fixture forbidden
reject forbidden 'IT-exclusive files may not enter public branches'
reset_fixture

printf '\n# edit\n' >> docs/Note.md
commit_fixture forbidden-branch
PR_HEAD_REF=it
reject forbidden-branch 'IT branch must not merge wholesale'
reset_fixture

printf '\n# edit\n' >> docs/Note.md
commit_fixture diff-error
mkdir "$fixtures/bin"
real_git="$(command -v git)"
export real_git
cat > "$fixtures/bin/git" <<'GIT'
#!/usr/bin/env bash
if [[ "$1" == diff && "$2" == --no-renames ]]; then
  echo 'fixture Git diff failed' >&2
  exit 128
fi
exec "$real_git" "$@"
GIT
chmod +x "$fixtures/bin/git"
PATH="$fixtures/bin:$PATH" reject diff-error 'fixture Git diff failed'

echo "CI scope: $cases fixture cases passed"
