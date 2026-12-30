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
export HAPLE_CERT_SHA256=1111111111111111111111111111111111111111111111111111111111111111

cat > "$ANDROID_SDK_ROOT/build-tools/37.0.0/apksigner" <<'SDK'
#!/usr/bin/env bash
printf 'Verified using v2 scheme (APK Signature Scheme v2): %s\n' "${FIXTURE_V2-false}"
if [[ "${FIXTURE_V3-true}" != "" ]]; then
  printf 'Verified using v3 scheme (APK Signature Scheme v3): %s\n' "${FIXTURE_V3-true}"
fi
if [[ "${FIXTURE_EXTRA_V3:-}" != "" ]]; then
  printf 'Verified using v3 scheme (APK Signature Scheme v3): %s\n' "$FIXTURE_EXTRA_V3"
fi
printf 'Verified using v3.1 scheme (APK Signature Scheme v3.1): %s\n' "${FIXTURE_V31-false}"
if [[ "${FIXTURE_SIGNER_COUNT-1}" != "" ]]; then
  printf 'Number of signers: %s\n' "${FIXTURE_SIGNER_COUNT-1}"
fi
if [[ "${FIXTURE_CERT-$HAPLE_CERT_SHA256}" != "" ]]; then
  printf 'V3.0 Signer: certificate SHA-256 digest: %s\n' "${FIXTURE_CERT-$HAPLE_CERT_SHA256}"
fi
if [[ "${FIXTURE_EXTRA_CERT:-}" != "" ]]; then
  printf 'Signer #2 certificate SHA-256 digest: %s\n' "$FIXTURE_EXTRA_CERT"
fi
exit "${FIXTURE_VERIFY_STATUS:-0}"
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
reject "wrong certificate" env FIXTURE_CERT=2222222222222222222222222222222222222222222222222222222222222222 bash "$verify"
reject "v2-only signature" env FIXTURE_V2=true FIXTURE_V3=false bash "$verify"
reject "missing v3 status" env FIXTURE_V3= bash "$verify"
reject "v3.1 status instead of v3" env FIXTURE_V3=false FIXTURE_V31=true bash "$verify"
reject "conflicting v3 status" env FIXTURE_EXTRA_V3=false bash "$verify"
reject "apksigner verification failed" env FIXTURE_VERIFY_STATUS=1 bash "$verify"
reject "debuggable APK" env FIXTURE_DEBUGGABLE=true bash "$verify"
reject "multiple APK signers" env FIXTURE_SIGNER_COUNT=2 FIXTURE_EXTRA_CERT=2222222222222222222222222222222222222222222222222222222222222222 bash "$verify"
reject "extra certificate despite single signer count" env FIXTURE_EXTRA_CERT="$HAPLE_CERT_SHA256" bash "$verify"
reject "missing signer count" env FIXTURE_SIGNER_COUNT= bash "$verify"
reject "missing certificate" env FIXTURE_CERT= bash "$verify"
reject "invalid expected certificate digest" env HAPLE_CERT_SHA256=fixture-cert bash "$verify"
echo "Signed APK verifier: 1 accepted and 19 rejected fixture cases"
