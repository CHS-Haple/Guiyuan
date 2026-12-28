#!/usr/bin/env bash
set -euo pipefail

if (( $# == 0 )); then
  echo "Usage: bash tools/verify_xposed_metadata.sh APK..." >&2
  exit 2
fi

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

  java_entry_count="$(
    unzip -p "$apk" META-INF/xposed/java_init.list |
      tr -d '\r' |
      sed '/^[[:space:]]*$/d' |
      wc -l |
      tr -d ' '
  )"
  if [[ "$java_entry_count" != "1" ]]; then
    echo "Hot reload requires exactly one Java entry class in $apk." >&2
    exit 1
  fi
done
