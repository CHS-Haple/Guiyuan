#!/usr/bin/env bash
set -euo pipefail

# Reuse the actual built DEX files; fixtures omit the manifest and signing data.
if (( $# != 1 )); then
  echo "Usage: bash tools/test_verify_xposed_metadata.sh BUILT_APK" >&2
  exit 2
fi
sample="$1"
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
test -n "$SDK_ROOT"
apkanalyzer="$(find "$SDK_ROOT/cmdline-tools" -type f -name apkanalyzer | sort -V | tail -n 1)"
test -n "$apkanalyzer" && test -x "$apkanalyzer"
# A real, non-Xposed application class must be rejected even though it exists.
app_class="$("$apkanalyzer" manifest print "$sample" | python3 -c '
import sys
import xml.etree.ElementTree as ET
manifest = ET.parse(sys.stdin).getroot()
name = manifest.find("application").attrib["{http://schemas.android.com/apk/res/android}name"]
package = manifest.attrib["package"]
print(package + name if name.startswith(".") else package + "." + name if "." not in name else name)
')"
"$apkanalyzer" dex code --class "$app_class" "$sample" >/dev/null

fixtures="$(mktemp -d)"
trap 'rm -rf "$fixtures"' EXIT
python3 - "$fixtures" "$sample" "$app_class" <<'PY'
from pathlib import Path
import re
import sys
import warnings
from zipfile import ZIP_DEFLATED, ZipFile

directory = Path(sys.argv[1])
entry = "META-INF/xposed/java_init.list"
props = "META-INF/xposed/module.prop"
scope = "META-INF/xposed/scope.list"
properties = "minApiVersion=102\ntargetApiVersion=102\nstaticScope=true\nexceptionMode=protective\nautoHotReload=true\n"
with ZipFile(sys.argv[2]) as sample:
    java_entry = sample.read(entry).decode("utf-8").strip()
    dex = {
        name: sample.read(name)
        for name in sample.namelist()
        if re.fullmatch(r"classes(?:[0-9]+)?\.dex", name)
    }
assert dex and java_entry and java_entry != sys.argv[3]
valid = {
    entry: java_entry + "\n",
    props: properties,
    scope: "com.android.systemui\ncom.android.settings\n",
}

def package(name, entries, include_dex=False):
    with ZipFile(directory / (name + ".apk"), "w", ZIP_DEFLATED) as archive:
        if include_dex:
            for path, value in dex.items():
                archive.writestr(path, value)
        for path, value in entries:
            # Deliberately construct invalid duplicate ZIP entries for rejection tests.
            with warnings.catch_warnings():
                warnings.filterwarnings("ignore", message="Duplicate name:", category=UserWarning)
                archive.writestr(path, value)

package("valid", valid.items(), include_dex=True)
package("unordered-crlf", (valid | {props: "\r\n".join(reversed(properties.splitlines())) + "\r\n"}).items(), include_dex=True)
package("entry-crlf", (valid | {entry: "\r\n" + java_entry + "\r\n"}).items(), include_dex=True)
package("missing-dex", valid.items())
package("missing-class", (valid | {entry: "com.chaners.guiyuan.missing.NotARealClass\n"}).items(), include_dex=True)
package("wrong-class", (valid | {entry: sys.argv[3] + "\n"}).items(), include_dex=True)
package("conflicting-property", (valid | {props: properties + "targetApiVersion=101\n"}).items())
package("duplicate-property", (valid | {props: properties + "staticScope=true\n"}).items())
package("missing-property", (valid | {props: properties.replace("autoHotReload=true\n", "")}).items())
package("wrong-property", (valid | {props: properties.replace("exceptionMode=protective", "exceptionMode=none")}).items())
package("extra-property", (valid | {props: properties + "unknown=true\n"}).items())
package("duplicate-entry", [*valid.items(), (entry, valid[entry])])
package("duplicate-props", [*valid.items(), (props, properties)])
package("duplicate-scope", [*valid.items(), (scope, valid[scope])])
package("missing-entry", [(path, value) for path, value in valid.items() if path != entry])
package("multi-entry-class", (valid | {entry: valid[entry] + "a.b\n"}).items())
package("legacy-entry", (valid | {"assets/xposed_init": valid[entry]}).items())
package("wrong-scope", (valid | {scope: "com.android.settings\n"}).items())
PY

verify="$(dirname "${BASH_SOURCE[0]}")/verify_xposed_metadata.sh"
bash "$verify" "$fixtures/valid.apk" "$fixtures/unordered-crlf.apk" "$fixtures/entry-crlf.apk"
for case in conflicting-property duplicate-property missing-property wrong-property extra-property \
    duplicate-entry duplicate-props duplicate-scope missing-entry multi-entry-class legacy-entry wrong-scope \
    missing-dex missing-class wrong-class; do
  if bash "$verify" "$fixtures/$case.apk" > /dev/null 2>&1; then
    echo "Unexpectedly accepted invalid metadata: $case" >&2
    exit 1
  fi
done
echo "Xposed metadata verifier: 3 accepted and 15 rejected fixtures"
