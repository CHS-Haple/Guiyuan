package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.update.ReleaseCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.preference.SwitchPreference

/** About owns its transient check result and sheet visibility. The app owns the actual request. */
internal class AboutReleaseCheck(private val app: GyApplication, private val scope: CoroutineScope) {
    val updates get() = app.releaseUpdates
    var result by mutableStateOf<ReleaseCheck?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    fun start() {
        if (app.performanceSession.busy.value || updates.checking) return
        result = null
        visible = true
        scope.launch {
            val checked = updates.check(manual = true)
            if (checked == null) visible = false else {
                result = checked
                if (visible) showReleaseCheckToast(app, checked)
            }
        }
    }

    fun dismiss() {
        visible = false
    }
}

@Composable
internal fun rememberAboutReleaseCheck(app: GyApplication): AboutReleaseCheck {
    val scope = rememberCoroutineScope()
    return remember(app, scope) { AboutReleaseCheck(app, scope) }
}

@Composable
internal fun AboutReleaseCheckPreference(check: AboutReleaseCheck) {
    val app = LocalContext.current.applicationContext as GyApplication
    val busy by app.performanceSession.busy.collectAsState()
    ReleaseCheckPreference(check.updates.checking, busy, check::start)
}

@Composable
internal fun AutomaticReleaseUpdatePreference() {
    val updates = (LocalContext.current.applicationContext as GyApplication).releaseUpdates
    SwitchPreference(
        title = stringResource(R.string.update_auto),
        summary = stringResource(R.string.update_auto_summary),
        startAction = {
            SemanticLeadingIcon(
                rememberSymbolPainter(MiuixIcons.Symbol.Update),
                detailRes = R.drawable.ic_material_symbol_schedule,
            )
        },
        checked = updates.automatic,
        onCheckedChange = updates::setAutomaticEnabled,
    )
}

@Composable
internal fun ReleaseCheckPreference(checking: Boolean, performanceBusy: Boolean, onCheck: () -> Unit) {
    val enabled = !checking && !performanceBusy
    BasicComponent(
        title = stringResource(R.string.update_title),
        summary = stringResource(
            when {
                checking -> R.string.update_checking
                performanceBusy -> R.string.update_performance_busy
                else -> R.string.update_about_summary
            },
        ),
        startAction = { SemanticLeadingIcon(rememberSymbolPainter(MiuixIcons.Symbol.Update), enabled = enabled) },
        endActions = { if (checking) CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp) },
        enabled = enabled,
        onClick = onCheck,
    )
}
