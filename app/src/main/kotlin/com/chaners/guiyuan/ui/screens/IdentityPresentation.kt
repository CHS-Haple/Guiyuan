package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.system.RuntimeEnv

private const val IdentitySeparator = "｜"

internal fun fullAppVersion(version: String, build: String): String = "v$version-$build"

internal fun deviceIdentityLabel(env: RuntimeEnv, unavailable: String): String =
    listOf(
        env.device.trim(),
        env.model.trim().takeIf { it.isNotBlank() && !it.equals(env.device.trim(), ignoreCase = true) },
    ).filterNotNull().filter(String::isNotBlank).ifEmpty { listOf(unavailable) }
        .joinToString(IdentitySeparator)

internal fun androidIdentityLabel(env: RuntimeEnv, unavailable: String): String =
    if (env.androidVersion.isNotBlank()) "Android ${env.androidVersion}${IdentitySeparator}API ${env.sdk}" else unavailable
