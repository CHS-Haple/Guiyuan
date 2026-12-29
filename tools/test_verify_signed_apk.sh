#!/usr/bin/env bash
set -euo pipefail

# Synthetic SDK outputs exercise the verifier without signing or real APKs.
fixtures="$(mktemp -d)"
trap 'rm -rf "$fixtures"' EXIT
export ANDROID_SDK_ROOT="$fixtures/sdk"
mkdir -p "$ANDROID_SDK_ROOT/build-tools/37.0.0" "$ANDROID_SDK_ROOT/cmdline-tools/test"
export SIGNED_APK_PATH="$fixtures/fixture.apk"
printf 'fixture\n' > "$SIGNED_APK_PATH"
export EXPECTED_VERSION_NAME=1.2.2
export HAPLE_CERT_SHA256=fixture-cert

cat > "$ANDROID_SDK_ROOT/build-tools/37.0.0/apksigner" <<'SDK'
#!/usr/bin/env bash
printf 'Signer #1 certificate SHA-256 digest: %s\n' "${FIXTURE_CERT:-fixture-cert}"
SDK
cat > "$ANDROID_SDK_ROOT/build-tools/37.0.0/aapt" <<'SDK'
#!/usr/bin/env bash
printf "package: name='%s' versionCode='%s' versionName='%s'\n" \
  "${FIXTURE_PACKAGE:-com.chaners.guiyuan}" "${FIXTURE_CODE-261229114}" "${FIXTURE_VERSION:-1.2.2}"
SDK
cat > "$ANDROID_SDK_ROOT/cmdline-tools/test/apkanalyzer" <<'SDK'
#!/usr/bin/env bash
printf '%s\n' "${FIXTURE_DEBUGGABLE:-false}"
SDK
chmod +x "$ANDROID_SDK_ROOT/build-tools/37.0.0/"* "$ANDROID_SDK_ROOT/cmdline-tools/test/apkanalyzer"

verify="$(dirname "${BASH_SOURCE[0]}")/verify_signed_apk.sh"
export EXPECTED_VERSION_CODE=261229114
bash "$verify" >/dev/null

reject() {
  local label="$1"
  shift
  if "$@" >/dev/null 2>&1; then
    echo "Unexpectedly accepted: $label" >&2
    exit 1
  fi
}

reject "missing expected versionCode" env -u EXPECTED_VERSION_CODE bash "$verify"
reject "empty expected versionCode" env EXPECTED_VERSION_CODE= bash "$verify"
reject "invalid expected versionCode" env EXPECTED_VERSION_CODE=abc bash "$verify"
reject "wrong versionCode" env FIXTURE_CODE=261229113 bash "$verify"
reject "missing APK versionCode" env FIXTURE_CODE= bash "$verify"
reject "wrong package" env FIXTURE_PACKAGE=other.package bash "$verify"
reject "wrong versionName" env FIXTURE_VERSION=1.2.1 bash "$verify"
reject "wrong certificate" env FIXTURE_CERT=other-cert bash "$verify"
reject "debuggable APK" env FIXTURE_DEBUGGABLE=true bash "$verify"
echo "Signed APK verifier: 1 accepted and 9 rejected fixture cases"
