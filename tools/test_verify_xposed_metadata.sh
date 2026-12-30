#!/usr/bin/env bash
set -euo pipefail

# These fixtures test archive metadata only; none is an installable APK.
fixtures="$(mktemp -d)"
trap 'rm -rf "$fixtures"' EXIT
python3 - "$fixtures" <<'PY'
from pathlib import Path
import sys
import warnings
from zipfile import ZipFile

directory = Path(sys.argv[1])
entry = "META-INF/xposed/java_init.list"
props = "META-INF/xposed/module.prop"
scope = "META-INF/xposed/scope.list"
properties = "minApiVersion=102\ntargetApiVersion=102\nstaticScope=true\nexceptionMode=protective\nautoHotReload=true\n"
valid = {
    entry: "com.chaners.guiyuan.xposed.GyModule\n",
    props: properties,
    scope: "com.android.systemui\ncom.android.settings\n",
}

def package(name, entries):
    with ZipFile(directory / (name + ".apk"), "w") as archive:
        for path, value in entries:
            # Deliberately construct invalid duplicate ZIP entries for rejection tests.
            with warnings.catch_warnings():
                warnings.filterwarnings("ignore", message="Duplicate name:", category=UserWarning)
                archive.writestr(path, value)

package("valid", valid.items())
package("unordered-crlf", (valid | {props: "\r\n".join(reversed(properties.splitlines())) + "\r\n"}).items())
package("obfuscated-entry", (valid | {entry: "a.b\n"}).items())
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
bash "$verify" "$fixtures/valid.apk" "$fixtures/unordered-crlf.apk" "$fixtures/obfuscated-entry.apk"
for case in conflicting-property duplicate-property missing-property wrong-property extra-property \
    duplicate-entry duplicate-props duplicate-scope missing-entry multi-entry-class legacy-entry wrong-scope; do
  if bash "$verify" "$fixtures/$case.apk" > /dev/null 2>&1; then
    echo "Unexpectedly accepted invalid metadata: $case" >&2
    exit 1
  fi
done
echo "Xposed metadata verifier: 3 accepted and 12 rejected fixtures"
