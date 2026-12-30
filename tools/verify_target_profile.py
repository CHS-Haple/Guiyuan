#!/usr/bin/env python3
# Checks recorded SystemUI profile metadata against source, not APK bytes.
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
PROFILE_PATH = ROOT / "compat" / "targets" / "hyperos-17.03.260226.r.json"
XPOSED = ROOT / "app" / "src" / "main" / "kotlin" / "com" / "chaners" / "guiyuan" / "xposed"
PROBE_PATH = XPOSED / "SysUiCompatibilityProbe.kt"
STATUS_HOST_CAPTURE_PATH = XPOSED / "StatusBarHostCapture.kt"
NATIVE_STATUS_INVENTORY_PATH = XPOSED / "NativeStatusInventory.kt"
NETWORK_SOURCE_PATH = XPOSED / "network" / "SysUiNetworkSource.kt"
SCENE_SOURCE_PATH = XPOSED / "SysUiSceneSource.kt"
BATTERY_SOURCE_PATH = XPOSED / "SysUiBatterySource.kt"
BATTERY_EVIDENCE_PATH = BATTERY_SOURCE_PATH.with_name("SysUiBatteryEvidence.kt")
KEYGUARD_AOD_SOURCE_PATH = XPOSED / "SysUiKeyguardAodSource.kt"
FULL_AOD_SOURCE_PATH = XPOSED / "FullAodTransitionSource.kt"
KEYGUARD_ICON_SOURCE_PATH = XPOSED / "KeyguardIconTransitionSource.kt"
CC_CONTRACT_PATH = XPOSED / "CcNativeContract.kt"
OBSERVER_PATH = XPOSED / "network" / "NativeStatusObserver.kt"
HOME_MOVE_PATH = XPOSED / "HomeNativeMoveContract.kt"
WIFI_STANDARD_PATH = XPOSED / "network" / "WifiStandardNativeContract.kt"

HEX_LENGTHS = {"md5": 32, "sha1": 40, "sha256": 64}
KOTLIN_IDENTITY = r'((?:\\\$|[^"\\$\r\n])+)'


def fail(message: str) -> None:
    print(f"Target profile check failed: {message}", file=sys.stderr)
    raise SystemExit(1)


def validate_artifact(name: str, artifact: dict) -> None:
    for key, length in HEX_LENGTHS.items():
        value = artifact.get(key, "")
        if not re.fullmatch(rf"[0-9a-f]{{{length}}}", value):
            fail(f"{name}.{key} is not a normalized {length}-character hex digest")
    for key in ("sizeBytes", "dexCount", "classCount"):
        value = artifact.get(key)
        if not isinstance(value, int) or value <= 0:
            fail(f"{name}.{key} must be a positive integer")


def source_string_constant(
    source_text: str, name: str, label: str, prefix: str | None = None,
) -> str:
    # Accept only a complete literal, or the explicitly named constant + literal.
    # In Kotlin class identities only escaped dollars need decoding.
    base = rf"{re.escape(prefix)}[ \t]*\+[ \t]*" if prefix else ""
    matches = re.findall(
        rf'(?m)^[ \t]*(?:(?:private|internal|public|protected)[ \t]+)?'
        rf'const[ \t]+val[ \t]+{re.escape(name)}[ \t]*=[ \t]*'
        rf'(?:\r?\n[ \t]*)?{base}"{KOTLIN_IDENTITY}"'
        r'[ \t]*(?://[^\r\n]*)?\r?$',
        source_text,
    )
    if len(matches) != 1:
        fail(f"{label} source constant must be a unique supported expression: {name}")
    value = matches[0].replace("\\$", "$")
    return source_string_constant(source_text, prefix, label) + value if prefix else value


def declared_method(source_text: str, receiver: str, parameters: str, label: str) -> str:
    matches = re.findall(
        rf'{re.escape(receiver)}\.getDeclaredMethod\(\s*"{KOTLIN_IDENTITY}"'
        rf'{parameters}\s*\)',
        source_text,
    )
    if len(matches) != 1:
        fail(f"{label} source method lookup is missing or ambiguous")
    return matches[0].replace("\\$", "$")


profile = json.loads(PROFILE_PATH.read_text(encoding="utf-8"))
if profile.get("schemaVersion") != 1:
    fail("unsupported schemaVersion")
if not profile.get("generatedFromExactApks"):
    fail("profile must be marked as generated from exact APKs")

artifacts = profile.get("artifacts", {})
if set(artifacts) != {"systemUi"}:
    fail("profile must contain only the SystemUI artifact")
validate_artifact("systemUi", artifacts["systemUi"])

runtime_markers = profile.get("runtimeMarkers")
if not isinstance(runtime_markers, dict) or not runtime_markers:
    fail("runtimeMarkers is empty")

verified_systemui = set(profile.get("verifiedSystemUiClasses", []))
missing_verified = set(runtime_markers.values()) - verified_systemui
if missing_verified:
    fail("runtime markers not listed in the pinned SystemUI profile: " + ", ".join(sorted(missing_verified)))

probe_text = PROBE_PATH.read_text(encoding="utf-8")
probe_markers = dict(re.findall(r'"([^"]+)"\s+to\s+"([^"]+)"', probe_text))
if probe_markers != runtime_markers:
    fail(
        "runtime probe markers drifted from the pinned APK profile\n"
        f"profile={runtime_markers}\nprobe={probe_markers}"
    )

hook_points = profile.get("hookPoints", {})
verified_methods = profile.get("verifiedSystemUiMethods", {})
for hook_name, hook_point in hook_points.items():
    if not isinstance(hook_point, dict):
        fail(f"invalid hook point: {hook_name}")
    hook_class = hook_point.get("className")
    hook_signature = f"{hook_point.get('methodName', '')}{hook_point.get('descriptor', '')}"
    if hook_point.get("sourceArtifact") != "systemUi":
        fail(f"{hook_name} must originate from the SystemUI APK")
    if hook_class not in verified_systemui:
        fail(f"{hook_name} class is not listed in the pinned SystemUI profile")
    if hook_signature not in set(verified_methods.get(hook_class, [])):
        fail(f"{hook_name} method is not listed in the pinned SystemUI profile")

checked_hooks = set()


def check_hook(name: str, source_class: str, source_method: str, descriptor: str | None = None) -> None:
    hook = hook_points.get(name)
    if not isinstance(hook, dict):
        fail(f"missing hook point: {name}")
    if source_class != hook.get("className"):
        fail(f"source class drifted from profile: {name}")
    if source_method != hook.get("methodName"):
        fail(f"source method drifted from profile: {name}")
    if descriptor is not None and descriptor != hook.get("descriptor"):
        fail(f"hook descriptor drifted from profile: {name}")
    checked_hooks.add(name)


capture_text = STATUS_HOST_CAPTURE_PATH.read_text(encoding="utf-8")
capture_class = source_string_constant(
    capture_text,
    "HOST_CLASS_NAME",
    "status host capture",
)
capture_method = source_string_constant(
    capture_text,
    "HOST_READY_METHOD_NAME",
    "status host capture",
)
check_hook("statusHostInflated", capture_class, capture_method)

network_source_text = NETWORK_SOURCE_PATH.read_text(encoding="utf-8")
network_source_hook_constants = {
    "wifiBinderBind": ("WIFI_BINDER_CLASS_NAME", "WIFI_BIND_METHOD_NAME"),
    "wifiIconCollected": ("WIFI_ICON_EMITTER_CLASS_NAME", "WIFI_ICON_EMIT_METHOD_NAME"),
    "mobileBinderBind": ("MOBILE_BINDER_CLASS_NAME", "MOBILE_BIND_METHOD_NAME"),
    "mobileSignalCollected": (
        "MOBILE_SIGNAL_EMITTER_CLASS",
        "MOBILE_SIGNAL_EMIT_METHOD",
    ),
}
for hook_name, (class_constant, method_constant) in network_source_hook_constants.items():
    probe_class_name = source_string_constant(
        network_source_text,
        class_constant,
        f"network state source {hook_name}",
    )
    probe_method_name = source_string_constant(
        network_source_text,
        method_constant,
        f"network state source {hook_name}",
    )
    check_hook(hook_name, probe_class_name, probe_method_name)

observer_text = OBSERVER_PATH.read_text(encoding="utf-8")
observer_hook_contracts = {
    "homeIconAdded": ("HOME_MANAGER_CLASS", 'method.name == "'),
    "homeManagerRegistered": (
        "ICON_CONTROLLER_IMPL_CLASS",
        'method.name == "',
    ),
    "statusIconVisibility": (
        "STATUS_BAR_ICON_VIEW_CLASS",
        '.getDeclaredMethod("',
    ),
}
for hook_name, (class_constant, method_access) in observer_hook_contracts.items():
    hook = hook_points.get(hook_name)
    if not isinstance(hook, dict):
        fail(f"missing native observation hook point: {hook_name}")
    source_class = source_string_constant(
        observer_text, class_constant, f"native observer {hook_name}"
    )
    source_method = hook.get("methodName", "")
    if method_access + source_method + '"' not in observer_text:
        fail(f"native observer method lookup drifted from profile: {hook_name}")
    check_hook(hook_name, source_class, source_method)


scene_source_text = SCENE_SOURCE_PATH.read_text(encoding="utf-8")
scene_class = source_string_constant(
    scene_source_text,
    "BATTERY_VIEW_CLASS_NAME",
    "scene state source",
)
scene_method = source_string_constant(
    scene_source_text,
    "UPDATE_STATE_METHOD_NAME",
    "scene state source",
)
scene_field = source_string_constant(
    scene_source_text,
    "STATUS_BAR_STATE_FIELD_NAME",
    "scene state source",
)
check_hook("batteryStatusBarState", scene_class, scene_method)

verified_fields = profile.get("verifiedSystemUiFields", {})
if scene_field not in set(verified_fields.get(scene_class, [])):
    fail("scene state source field is not listed in the pinned SystemUI profile")



battery_source_text = BATTERY_SOURCE_PATH.read_text(encoding="utf-8")
battery_evidence_text = BATTERY_EVIDENCE_PATH.read_text(encoding="utf-8")
battery_source_class = source_string_constant(
    battery_source_text,
    "BATTERY_ICON_VIEW_CLASS_NAME",
    "battery semantic source",
)

battery_hook_constants = {
    "batteryMeterLevelChanged": (
        "BATTERY_METER_VIEW_CLASS", "BATTERY_LEVEL_METHOD_NAME",
    ),
    "batteryMeterChargeStateChanged": (
        "BATTERY_METER_VIEW_CLASS", "CHARGE_STATE_METHOD_NAME",
    ),
    "batteryMeterPowerSaveChanged": (
        "BATTERY_METER_VIEW_CLASS", "POWER_SAVE_METHOD_NAME",
    ),
    "batteryMeterPerformanceModeChanged": (
        "BATTERY_METER_VIEW_CLASS", "PERFORMANCE_METHOD_NAME",
    ),
    "batteryIconMiuiOptimizationChanged": (
        "BATTERY_ICON_VIEW_CLASS_NAME", "MIUI_OPTIMIZATION_METHOD",
    ),
}
for hook_name, (class_constant, method_constant) in battery_hook_constants.items():
    hook_class = source_string_constant(
        battery_source_text,
        class_constant,
        f"battery semantic source {hook_name}",
    )
    method_name = source_string_constant(
        battery_source_text,
        method_constant,
        f"battery semantic source {hook_name}",
    )
    check_hook(hook_name, hook_class, method_name)

battery_semantic_contract = profile.get("batterySemanticContract")
if not isinstance(battery_semantic_contract, dict):
    fail("missing batterySemanticContract")
battery_semantic_class = battery_semantic_contract.get("className")
if battery_semantic_class != battery_source_class:
    fail("battery semantic contract class drifted from source")
if battery_semantic_class not in verified_systemui:
    fail("battery semantic contract class is not listed in the pinned SystemUI profile")

progress_status = battery_semantic_contract.get("progressStatusMethod")
if not isinstance(progress_status, dict):
    fail("battery semantic progressStatusMethod is missing")
progress_signature = (
    f"{progress_status.get('methodName', '')}"
    f"{progress_status.get('descriptor', '')}"
)
if progress_signature not in set(verified_methods.get(battery_semantic_class, [])):
    fail("battery semantic progress method is not listed in the pinned SystemUI profile")
if not re.search(r'SysUiBatteryEvidence\.Reader\(classLoader\)', battery_source_text):
    fail("battery source no longer uses the pinned evidence reader")
if not re.search(
    r'getDeclaredMethod\(\s*"getProgressStatus"\s*\)',
    battery_evidence_text,
):
    fail("battery semantic source no longer reflects getProgressStatus")

battery_semantic_fields = set(battery_semantic_contract.get("fields", []))
verified_battery_fields = set(verified_fields.get(battery_semantic_class, []))
if not battery_semantic_fields or not battery_semantic_fields.issubset(verified_battery_fields):
    fail("battery semantic fields are not all verified in the SystemUI APK")
source_required_fields = set(
    re.findall(r'\b(?:requiredField|batteryRequiredField)\("([^"]+)"\)', battery_evidence_text)
)
if not battery_semantic_fields.issubset(source_required_fields):
    fail(
        "battery semantic source fields drifted from profile: " +
        ", ".join(sorted(battery_semantic_fields - source_required_fields))
    )


# Pinned lifecycle hooks added after the original target profile was created.
# These are backed by the same exact SystemUI artifact in SystemUI-Reference and
# are also resolved uniquely by runtime source code. Keep the profile and source
# constants in lockstep so CI cannot silently validate an obsolete hook surface.
lifecycle_hook_specs = (
    (
        "batteryAodSetAnimate",
        KEYGUARD_AOD_SOURCE_PATH,
        "BATTERY_VIEW_CLASS",
        "SET_AOD_ANIMATE_METHOD",
        "(Z)V",
    ),
    (
        "batteryAodToggleMode",
        KEYGUARD_AOD_SOURCE_PATH,
        "BATTERY_VIEW_CLASS",
        "TOGGLE_AOD_METHOD",
        "(Z)V",
    ),
    (
        "keyguardFullAodTransition",
        FULL_AOD_SOURCE_PATH,
        "CONTROLLER_CLASS",
        "ANIMATE_FULL_AOD_METHOD",
        "(ZZ)V",
    ),
    (
        "keyguardStatusIconTransition",
        KEYGUARD_ICON_SOURCE_PATH,
        "KEYGUARD_VIEW_CLASS",
        "ANIMATE_ICON_CONTAINER_METHOD",
        "(Z)V",
    ),
    (
        "controlCenterVisibility",
        CC_CONTRACT_PATH,
        "CONTROL_CENTER_CLASS",
        "CC_VISIBLE_METHOD",
        "(Z)V",
    ),
    (
        "controlCenterExpansion",
        CC_CONTRACT_PATH,
        "CC_HEADER_CALLBACK_CLASS",
        "CC_EXPANSION_METHOD",
        "(F)V",
    ),
    (
        "controlCenterAppearance",
        CC_CONTRACT_PATH,
        "CC_HEADER_CALLBACK_CLASS",
        "CC_APPEARANCE_METHOD",
        "(ZZ)V",
    ),
)
source_cache = {}
for (
    hook_name,
    source_path,
    class_constant,
    method_constant,
    expected_descriptor,
) in lifecycle_hook_specs:
    if source_path not in source_cache:
        source_cache[source_path] = source_path.read_text(encoding="utf-8")
    source_text = source_cache[source_path]
    source_class = source_string_constant(
        source_text,
        class_constant,
        hook_name,
    )
    source_method = source_string_constant(
        source_text,
        method_constant,
        hook_name,
    )
    check_hook(hook_name, source_class, source_method, expected_descriptor)

keyguard_aod_text = source_cache.get(KEYGUARD_AOD_SOURCE_PATH)
if keyguard_aod_text is None:
    keyguard_aod_text = KEYGUARD_AOD_SOURCE_PATH.read_text(encoding="utf-8")
keyguard_aod_class = source_string_constant(
    keyguard_aod_text,
    "BATTERY_VIEW_CLASS",
    "keyguard AOD",
)
for field_constant in ("TO_AOD_FIELD", "IS_AOD_ANIMATE_FIELD", "ANIM_TO_AOD_FIELD"):
    field_name = source_string_constant(
        keyguard_aod_text,
        field_constant,
        "keyguard AOD",
    )
    if field_name not in set(verified_fields.get(keyguard_aod_class, [])):
        fail(f"keyguard AOD field is not listed in the pinned SystemUI profile: {field_name}")

# The fake Control Center attach seam is deliberately not promoted to the
# static profile until SystemUI-Reference indexes that method explicitly.
# Runtime still resolves it uniquely and fails native if unavailable.

native_status_views = profile.get("nativeStatusViews", {})
expected_native_roles = {"mobileNetwork", "wifi", "battery"}
if set(native_status_views) != expected_native_roles:
    fail("nativeStatusViews must define mobileNetwork, wifi, and battery")
if not set(native_status_views.values()).issubset(verified_systemui):
    fail("native status view classes are not all verified in the SystemUI APK")

inventory_text = NATIVE_STATUS_INVENTORY_PATH.read_text(encoding="utf-8")
inventory_constants = {
    "mobileNetwork": "MOBILE_NETWORK_VIEW_CLASS",
    "wifi": "WIFI_VIEW_CLASS",
    "battery": "BATTERY_VIEW_CLASS",
}
for role, name in inventory_constants.items():
    if source_string_constant(inventory_text, name, role) != native_status_views[role]:
        fail(f"native status inventory class drifted from profile: {role}")

native_status_containers = profile.get("nativeStatusContainers", {})
expected_native_containers = {"miuiStatusIcons", "statusIcons", "batteryContainer"}
if set(native_status_containers) != expected_native_containers:
    fail("nativeStatusContainers must define miuiStatusIcons, statusIcons, and batteryContainer")
if not set(native_status_containers.values()).issubset(verified_systemui):
    fail("native status container classes are not all verified in the SystemUI APK")

container_constants = {
    "miuiStatusIcons": "MIUI_ICON_CONTAINER_CLASS",
    "statusIcons": "STATUS_ICON_CONTAINER_CLASS",
    "batteryContainer": "BATTERY_CONTAINER_CLASS",
}
for role, name in container_constants.items():
    if source_string_constant(inventory_text, name, role) != native_status_containers[role]:
        fail(f"native status container class drifted from profile: {role}")

# The presentation owner passes the declared native onLayout class to MOVE.
move_text = HOME_MOVE_PATH.read_text(encoding="utf-8")
check_hook(
    "homeNativeMoveGate",
    source_string_constant(inventory_text, "MIUI_ICON_CONTAINER_CLASS", "Home MOVE"),
    declared_method(move_text, "statusClass", "", "Home MOVE"),
    "()Z",
)

# Wi-Fi standard producer and collector use different, optional native hooks.
wifi_standard_text = WIFI_STANDARD_PATH.read_text(encoding="utf-8")
coroutine_descriptor = "(Ljava/lang/Object;)Ljava/lang/Object;"
check_hook(
    "wifiStandardProduced",
    source_string_constant(wifi_standard_text, "PRODUCER", "Wi-Fi standard producer", prefix="INJECT"),
    declared_method(wifi_standard_text, "producer", r",\s*Any::class\.java", "Wi-Fi standard producer"),
    coroutine_descriptor,
)
if not re.search(
    r'\bClass\.forName\(\s*WIFI_STANDARD_COLLECTOR_CLASS\s*,\s*false\s*,\s*loader\s*\)',
    network_source_text,
) or not re.search(
    r'\btype\.getDeclaredMethod\(\s*COROUTINE_RESUME_METHOD\s*,\s*Any::class\.java\s*\)',
    network_source_text,
):
    fail("source lookup drifted from profile: wifiStandardCollected")
check_hook(
    "wifiStandardCollected",
    source_string_constant(
        network_source_text, "WIFI_STANDARD_COLLECTOR_CLASS", "Wi-Fi standard collector",
        prefix="WIFI_BINDER_CLASS_NAME",
    ),
    source_string_constant(network_source_text, "COROUTINE_RESUME_METHOD", "Wi-Fi standard collector"),
    coroutine_descriptor,
)

if unchecked := set(hook_points) - checked_hooks:
    fail("recorded hooks without source checks: " + ", ".join(sorted(unchecked)))


print(f"Target profile: {profile['profileId']}")
print(
    "Recorded SystemUI: "
    f"{artifacts['systemUi']['displayName']} "
    f"md5={artifacts['systemUi']['md5']} "
    f"sha1={artifacts['systemUi']['sha1']} "
    f"dex={artifacts['systemUi']['dexCount']} "
    f"classes={artifacts['systemUi']['classCount']}"
)
print(f"Recorded runtime markers consistent: {len(runtime_markers)}")
print(f"Recorded hook point source identities consistent: {len(checked_hooks)}")
print(
    "Battery semantic contract: "
    f"{len(battery_semantic_fields)} recorded fields consistent, "
    "progress-status contract consistent"
)
print(f"Recorded native status views consistent: {len(native_status_views)}")
print(f"Recorded native status containers consistent: {len(native_status_containers)}")
print(
    "Check scope: recorded profile metadata and source consistency only; "
    "SystemUI APK bytes were not inspected"
)
