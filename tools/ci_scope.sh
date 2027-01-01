#!/usr/bin/env bash
set -eo pipefail

SCOPE=full
REASON="trusted main/manual validation"
SURFACE_DIFF_AVAILABLE=false
HAS_RUNTIME=false
HAS_CI=false
HAS_TOOLING=false
HAS_BUILD=false
HAS_DOCS=false
MIXED_SURFACE=false
MIXED_SURFACE_REASON=""
DEVICE_APK=false
STABLE_METADATA_ONLY=false
BUILD_IDENTITY_TOOL="$(dirname "${BASH_SOURCE[0]}")/build_identity.py"

detect_device_apk() {
  local base_sha="$1" head_sha="$2"
  local old_props new_props old_code new_code old_build new_build old_name new_name
  old_props="$(git show "$base_sha:gradle.properties")"
  new_props="$(git show "$head_sha:gradle.properties")"
  old_code="$(sed -n 's/^combinedStatus.versionCode=//p' <<< "$old_props")"
  new_code="$(sed -n 's/^combinedStatus.versionCode=//p' <<< "$new_props")"
  old_build="$(sed -n 's/^combinedStatus.buildId=//p' <<< "$old_props")"
  new_build="$(sed -n 's/^combinedStatus.buildId=//p' <<< "$new_props")"
  if ! [[ "$old_code" =~ ^[1-9][0-9]*$ && "$new_code" =~ ^[1-9][0-9]*$ ]] ||
     ! python3 "$BUILD_IDENTITY_TOOL" "$old_build" || ! python3 "$BUILD_IDENTITY_TOOL" "$new_build"; then
    echo "::error::Missing or invalid Build identity in Git history."
    exit 1
  fi
  old_name="$(sed -n 's/^combinedStatus.versionName=//p' <<< "$old_props")"
  new_name="$(sed -n 's/^combinedStatus.versionName=//p' <<< "$new_props")"
  if [[ "$old_name" != "$new_name" && "$old_code" == "$new_code" && "$old_build" == "$new_build" ]]; then
    echo "::error::A versionName promotion must include a paired Build identity."
    exit 1
  fi
  if [[ "$old_code" != "$new_code" || "$old_build" != "$new_build" ]]; then
    [[ "$old_code" != "$new_code" && "$old_build" != "$new_build" ]] || {
      echo "::error::A delivery checkpoint must change versionCode and buildId together."
      exit 1
    }
    (( new_code > old_code )) || {
      echo "::error::Device checkpoint versionCode must increase relative to its branch base."
      exit 1
    }

    python3 "$BUILD_IDENTITY_TOOL" "$new_build" "$old_build"

    # An installable checkpoint must also upgrade the other protected channels.
    local channel channel_props channel_code channel_build
    for channel in main dev; do
      # A protected push has already been compared with its previous commit.
      if [[ "$EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/$channel" ]]; then
        continue
      fi
      channel_props="$(git show "refs/remotes/origin/$channel:gradle.properties")" || {
        echo "::error::Cannot verify the $channel Build identity."
        exit 1
      }
      channel_code="$(sed -n 's/^combinedStatus.versionCode=//p' <<< "$channel_props")"
      channel_build="$(sed -n 's/^combinedStatus.buildId=//p' <<< "$channel_props")"
      if ! [[ "$channel_code" =~ ^[1-9][0-9]*$ ]] || ! python3 "$BUILD_IDENTITY_TOOL" "$channel_build"; then
        echo "::error::Invalid $channel Build identity."
        exit 1
      fi
      # Stable promotion reuses the already-tested dev Build; it is not a new
      # development checkpoint. Accept equality only for an exact-tree,
      # ancestry-preserving main promotion from the protected dev head.
      if [[ "$channel" == "dev" && "$new_code" == "$channel_code" &&
            "$new_build" == "$channel_build" ]] &&
         { [[ "$EVENT_NAME" == "pull_request" && "$PR_BASE_REF" == "main" ]] ||
           [[ "$EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/main" ]]; } &&
         git merge-base --is-ancestor refs/remotes/origin/dev "$head_sha" &&
         [[ "$(git rev-parse "$head_sha^{tree}")" == "$(git rev-parse "refs/remotes/origin/dev^{tree}")" ]]; then
        echo "Promoting exact verified dev Build $new_build to main."
        continue
      fi
      if (( new_code <= channel_code )) || ! python3 "$BUILD_IDENTITY_TOOL" "$new_build" "$channel_build"; then
        echo "::error::Device checkpoint $new_build ($new_code) cannot upgrade or uniquely identify the $channel Build $channel_build ($channel_code)."
        exit 1
      fi
    done
    DEVICE_APK=true
    if [[ "$new_name" != "$old_name" && "$new_name" =~ ^[1-9][0-9]*\.[0-9]+\.[0-9]+$ ]] &&
       only_release_metadata "$base_sha" "$head_sha"; then
      STABLE_METADATA_ONLY=true
    fi
  fi
}

has_non_routine_gradle_properties() {
  local base_sha="$1"
  local head_sha="$2"
  local changes identity_keys="${3:-versionCode|buildId}"

  changes="$(
    git diff --unified=0 "$base_sha" "$head_sha" -- gradle.properties |
      awk -v keys="$identity_keys" '/^[+-][^+-]/ {
        line = substr($0, 2)
        if (line !~ ("^combinedStatus\\.(" keys ")=")) {
          print line
        }
      }'
  )" || exit 1
  [[ -n "$changes" ]]
}

# A new formal version can use an already-accepted runtime without producing
# another dev Canary. Any non-identity/build/source change keeps normal routing.
only_release_metadata() {
  local path
  [[ "$SURFACE_DIFF_AVAILABLE" == "true" ]] || return 1
  for path in "${CHANGED_FILES[@]}"; do
    case "$path" in
      gradle.properties|CHANGELOG.md|README.md|README_zh-CN.md|docs/*.md|third_party/*/README.md) ;;
      *) return 1 ;;
    esac
  done
  ! has_non_routine_gradle_properties "$1" "$2" 'versionName|versionCode|buildId'
}

classify_changes() {
  local base_sha="$1" head_sha="$2" runtime_mode="$3"
  local full_reason="" needs_runtime=false path path_label path_reason

  # Record both ends of moves and preserve raw paths, including non-ASCII
  # names. A failed Git query must fail CI, not look like an empty diff.
  git diff --no-renames --name-only -z "$base_sha" "$head_sha" > "$RUNNER_TEMP/validation-changed-files"
  mapfile -d '' -t CHANGED_FILES < "$RUNNER_TEMP/validation-changed-files"
  SURFACE_DIFF_AVAILABLE=true

  for path in "${CHANGED_FILES[@]}"; do
    # The reason is a one-line GitHub output; never insert a raw filename.
    printf -v path_label '%q' "$path"
    path_reason="build/CI/dependency-affecting path changed: $path_label"
    case "$path" in
      .github/workflows/*|.github/actions/*|.github/dependabot.yml)
        HAS_CI=true
        full_reason="${full_reason:-$path_reason}"
        ;;
      tools/*)
        HAS_TOOLING=true
        full_reason="${full_reason:-$path_reason}"
        ;;
      gradle/*|build.gradle.kts|settings.gradle.kts|app/build.gradle.kts|app/proguard-rules.pro|gradlew|gradlew.bat)
        HAS_BUILD=true
        full_reason="${full_reason:-$path_reason}"
        ;;
      gradle.properties)
        if has_non_routine_gradle_properties "$base_sha" "$head_sha"; then
          HAS_BUILD=true
          full_reason="${full_reason:-non-routine Gradle property changed}"
        else
          needs_runtime=true
        fi
        ;;
      app/*|compat/*)
        HAS_RUNTIME=true
        needs_runtime=true
        ;;
      docs/*|README.md|README_zh-CN.md|CHANGELOG.md|CONTRIBUTING.md|LICENSE)
        HAS_DOCS=true
        ;;
    esac
  done

  if [[ "$HAS_RUNTIME" == "true" && ( "$HAS_CI" == "true" || "$HAS_TOOLING" == "true" || "$HAS_BUILD" == "true" ) ]]; then
    MIXED_SURFACE=true
    MIXED_SURFACE_REASON="runtime and build/CI/tooling surfaces share one diff"
  fi

  if [[ -n "$full_reason" ]]; then
    SCOPE=full
    REASON="$full_reason"
  elif [[ "$needs_runtime" == "true" && "$runtime_mode" == "full" ]]; then
    SCOPE=full
    REASON="stable/full runtime validation"
  elif [[ "$needs_runtime" == "true" ]]; then
    SCOPE=runtime
    REASON="ordinary runtime validation"
  else
    SCOPE=light
    REASON="mechanical/documentation-only change"
  fi
}

if [[ "$EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/dev" ]]; then
  if [[ -n "$PUSH_BEFORE_SHA" && "$PUSH_BEFORE_SHA" != "0000000000000000000000000000000000000000" ]]; then
    classify_changes "$PUSH_BEFORE_SHA" "$PUSH_HEAD_SHA" runtime
  fi
elif [[ "$EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/main" ]]; then
  if [[ -n "$PUSH_BEFORE_SHA" && "$PUSH_BEFORE_SHA" != "0000000000000000000000000000000000000000" ]]; then
    classify_changes "$PUSH_BEFORE_SHA" "$PUSH_HEAD_SHA" full
  fi
elif [[ "$EVENT_NAME" == "pull_request" ]]; then
  # Only the PR's changes count; the base branch may have advanced independently.
  PR_DIFF_BASE="$(git merge-base "$PR_BASE_SHA" "$PR_HEAD_SHA")"
  if [[ "$PR_BASE_REF" == "dev" || "$PR_BASE_REF" == "main" ]]; then
    if [[ "$PR_HEAD_REF" == "it" ]]; then
      echo "::error::IT branch must not merge wholesale into $PR_BASE_REF. Port reviewed public fixes from a fresh dev branch."
      exit 1
    fi
  fi
  runtime_mode=runtime
  if [[ "$PR_BASE_REF" == "main" ]]; then
    runtime_mode=full
  fi
  classify_changes "$PR_DIFF_BASE" "$PR_HEAD_SHA" "$runtime_mode"
  if [[ "$PR_BASE_REF" == "dev" || "$PR_BASE_REF" == "main" ]]; then
    for path in "${CHANGED_FILES[@]}"; do
      case "$path" in
        app/src/internal/*|it-only/*)
          echo "::error::IT-exclusive files may not enter public branches."
          exit 1
          ;;
      esac
    done
  fi
  if [[ "$PR_DRAFT" == "true" ]]; then
    SCOPE=light
    REASON="draft pull request"
  fi
fi

if [[ "$EVENT_NAME" == "push" && -n "$PUSH_BEFORE_SHA" &&
      "$PUSH_BEFORE_SHA" != "0000000000000000000000000000000000000000" ]]; then
  detect_device_apk "$PUSH_BEFORE_SHA" "$PUSH_HEAD_SHA"
elif [[ "$EVENT_NAME" == "pull_request" ]]; then
  detect_device_apk "$PR_DIFF_BASE" "$PR_HEAD_SHA"
fi

if [[ "$DEVICE_APK" == "true" && "$SCOPE" == "light" && "$PR_DRAFT" != "true" ]]; then
  if [[ "$GITHUB_REF" == "refs/heads/main" || "$PR_BASE_REF" == "main" ]]; then
    SCOPE=full
  else
    SCOPE=runtime
  fi
  REASON="explicit APK delivery checkpoint: Build identity changed"
fi

if [[ "$MIXED_SURFACE" == "true" ]]; then
  echo "::warning title=Mixed validation surfaces::$MIXED_SURFACE_REASON. Full remains required while these surfaces are combined. If they are independently mergeable and reversible, isolate the build/CI/tooling change and back-sync it before continuing ordinary runtime work."
fi

RUN_ANDROID=false
RUN_DEBUG=false
RUN_CANARY=false

# Codacy needs a source-matched report for each protected push, even docs-only.
if [[ "$SCOPE" == "runtime" || "$SCOPE" == "full" ||
      ( "$EVENT_NAME" == "push" && ( "$GITHUB_REF" == "refs/heads/main" || "$GITHUB_REF" == "refs/heads/dev" ) ) ]]; then
  RUN_ANDROID=true
fi
if [[ ( "$SCOPE" == "full" || ( "$SCOPE" == "runtime" && ( "$EVENT_NAME" == "pull_request" || "$DEVICE_APK" == "false" ) ) ) &&
      ! ( "$EVENT_NAME" == "push" && "$GITHUB_REF" == "refs/heads/main" ) &&
      ! ( "$EVENT_NAME" == "pull_request" && "$PR_BASE_REF" == "main" ) ]]; then
  RUN_DEBUG=true
fi
if [[ "$DEVICE_APK" == "true" && "$STABLE_METADATA_ONLY" == "false" &&
      ( ( "$SCOPE" == "full" && "$EVENT_NAME" == "pull_request" &&
          ( "$PR_BASE_REF" != "main" ||
            ( "$PR_HEAD_REF" == hotfix/* && "$PR_HEAD_REPO" == "$GITHUB_REPOSITORY" ) ) ) ||
      ( "$SCOPE" == "runtime" && "$EVENT_NAME" == "pull_request" && "$PR_BASE_REF" != "main" && "$PR_HEAD_REPO" == "$GITHUB_REPOSITORY" ) ||
      ( ( "$SCOPE" == "runtime" || "$SCOPE" == "full" ) && "$EVENT_NAME" == "push" &&
          "$GITHUB_REF" == "refs/heads/dev" ) ) ]]; then
  RUN_CANARY=true
fi

# Debug unit tests still compile the Debug variant. For an explicit
# non-debuggable Canary checkpoint or metadata-only stable promotion, avoid
# assembling unnecessary dev APKs.
if [[ "$RUN_CANARY" == "true" || "$STABLE_METADATA_ONLY" == "true" ]]; then
  RUN_DEBUG=false
fi

echo "scope=$SCOPE" >> "$GITHUB_OUTPUT"
echo "reason=$REASON" >> "$GITHUB_OUTPUT"
echo "run_android=$RUN_ANDROID" >> "$GITHUB_OUTPUT"
echo "run_debug=$RUN_DEBUG" >> "$GITHUB_OUTPUT"
echo "run_canary=$RUN_CANARY" >> "$GITHUB_OUTPUT"
echo "device_apk=$DEVICE_APK" >> "$GITHUB_OUTPUT"
echo "stable_metadata_only=$STABLE_METADATA_ONLY" >> "$GITHUB_OUTPUT"
echo "surface_diff_available=$SURFACE_DIFF_AVAILABLE" >> "$GITHUB_OUTPUT"
echo "has_runtime=$HAS_RUNTIME" >> "$GITHUB_OUTPUT"
echo "has_ci=$HAS_CI" >> "$GITHUB_OUTPUT"
echo "has_tooling=$HAS_TOOLING" >> "$GITHUB_OUTPUT"
echo "has_build=$HAS_BUILD" >> "$GITHUB_OUTPUT"
echo "has_docs=$HAS_DOCS" >> "$GITHUB_OUTPUT"
echo "mixed_surface=$MIXED_SURFACE" >> "$GITHUB_OUTPUT"
echo "mixed_surface_reason=$MIXED_SURFACE_REASON" >> "$GITHUB_OUTPUT"
echo "Validation scope: $SCOPE ($REASON)"
