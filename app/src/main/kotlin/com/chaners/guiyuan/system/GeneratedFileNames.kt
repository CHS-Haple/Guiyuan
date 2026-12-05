package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Shared naming only; document providers and capture owners retain their storage lifecycles. */
internal object GeneratedFileNames {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    fun create(
        prefix: String,
        extension: String,
        now: OffsetDateTime = OffsetDateTime.now(),
        unique: Boolean = false,
    ): String {
        val suffix = if (unique) "-${UUID.randomUUID()}" else ""
        return "$prefix${BuildConfig.BUILD_ID}-${now.format(timeFormat)}$suffix$extension"
    }
}
