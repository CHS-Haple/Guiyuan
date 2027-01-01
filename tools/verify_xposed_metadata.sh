#!/usr/bin/env bash
set -euo pipefail

if (( $# == 0 )); then
  echo "Usage: bash tools/verify_xposed_metadata.sh APK..." >&2
  exit 2
fi

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
test -n "$SDK_ROOT"
apkanalyzer="$(find "$SDK_ROOT/cmdline-tools" -type f -name apkanalyzer | sort -V | tail -n 1)"
test -n "$apkanalyzer" && test -x "$apkanalyzer"

required=(
  "META-INF/xposed/java_init.list"
  "META-INF/xposed/module.prop"
  "META-INF/xposed/scope.list"
)

expected_prop="$(
  printf '%s\n' "minApiVersion=102" "targetApiVersion=102" "staticScope=true" \
    "exceptionMode=protective" "autoHotReload=true" | LC_ALL=C sort
)"

for apk in "$@"; do
  entries="$(unzip -Z1 "$apk")"

  for entry in "${required[@]}"; do
    count="$(awk -v entry="$entry" '$0 == entry { count++ } END { print count + 0 }' <<< "$entries")"
    if [[ "$count" != 1 ]]; then
      echo "Expected exactly one modern Xposed metadata entry in $apk: $entry (found $count)" >&2
      exit 1
    fi
  done

  if grep -Fxq "assets/xposed_init" <<< "$entries"; then
    echo "Legacy Xposed entry metadata must not be packaged in $apk." >&2
    exit 1
  fi

  scope="$(unzip -p "$apk" META-INF/xposed/scope.list | tr -d '\r')"
  expected_scope="$(printf '%s\n' "com.android.systemui" "com.android.settings")"
  if [[ "$scope" != "$expected_scope" ]]; then
    echo "Unexpected Xposed scope in $apk." >&2
    exit 1
  fi

  module_prop="$(unzip -p "$apk" META-INF/xposed/module.prop | sed 's/\r$//' | LC_ALL=C sort)"
  if [[ "$module_prop" != "$expected_prop" ]]; then
    echo "Unexpected Xposed module properties in $apk." >&2
    exit 1
  fi

  java_entry="$(unzip -p "$apk" META-INF/xposed/java_init.list | sed 's/\r$//; /^[[:space:]]*$/d')"
  if [[ -z "$java_entry" || "$java_entry" == *$'\n'* || "$java_entry" == -* ]]; then
    echo "Hot reload requires exactly one Java entry class in $apk." >&2
    exit 1
  fi

  # R8 adapts the metadata to the binary name in the APK. Resolve that exact
  # name with the SDK instead of assuming the original source name survived.
  if ! entry_code="$("$apkanalyzer" dex code --class "$java_entry" "$apk")"; then
    echo "Xposed Java entry is not defined in $apk: $java_entry" >&2
    exit 1
  fi
  if ! awk -v descriptor="L${java_entry//./\/};" '
    $1 == ".class" && $NF == descriptor {
      public_class = 0
      abstract_class = 0
      for (i = 2; i < NF; i++) {
        if ($i == "public") public_class = 1
        if ($i == "abstract" || $i == "interface") abstract_class = 1
      }
      if (public_class && !abstract_class) concrete++
    }
    $1 == ".super" && $2 == "Lio/github/libxposed/api/XposedModule;" { module_super++ }
    $1 == ".method" && $NF == "<init>()V" {
      for (i = 2; i < NF; i++) if ($i == "public") public_constructor++
    }
    END { exit !(concrete == 1 && module_super == 1 && public_constructor == 1) }
  ' <<< "$entry_code"; then
    echo "Xposed Java entry must be a public concrete XposedModule with a public no-arg constructor in $apk: $java_entry" >&2
    exit 1
  fi
done
