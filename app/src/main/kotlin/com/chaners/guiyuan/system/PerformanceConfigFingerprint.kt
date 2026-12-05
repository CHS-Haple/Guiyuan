package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.RuntimeSnapshot
import com.chaners.guiyuan.settings.VisualCfg
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class ConfigEvidence(
    val entry: Int,
    val icon: Int,
    val diagnosticLevel: String,
    val feature: FeatureCfg,
    val visual: VisualCfg,
)

private val fingerprintCodec = Json { encodeDefaults = true }

/** App-owned configuration evidence, excluding the transient change timestamp. */
internal fun performanceConfigFingerprint(snapshot: RuntimeSnapshot): String {
    val evidence = ConfigEvidence(snapshot.settingsEntry, snapshot.settingsIcon, snapshot.level, snapshot.feature, snapshot.visual)
    val bytes = fingerprintCodec.encodeToString(evidence).encodeToByteArray()
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return "v1:" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
