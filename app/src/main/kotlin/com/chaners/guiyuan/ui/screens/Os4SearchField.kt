package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import top.yukonga.miuix.kmp.blur.Backdrop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/** Search field geometry follows PR #423's GlassSearchOverlay; surface belongs to the parent bar. */
@Composable
internal fun Os4SearchField(
    search: PageSearch,
    backdrop: Backdrop?,
    materialProgress: State<Float>,
) {
    val query = search.query
    val active = search.active
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MiuixTheme.colorScheme

    LaunchedEffect(active) {
        if (active) {
            focusRequester.requestFocus()
            keyboard?.show()
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    BasicTextField(
        state = search.queryState,
        inputTransformation = SearchQueryFilter,
        enabled = active,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { keyboard?.hide() },
        modifier = Modifier
            .fillMaxWidth()
            .height(GlassSearchOverlayDefaults.BarHeight)
            .focusRequester(focusRequester),
        decorator = { field ->
            Os4SearchSurface(
                modifier = Modifier.fillMaxSize(),
                backdrop = backdrop,
                materialProgress = materialProgress,
            ) {
                SearchDecoration(
                    query = query,
                    onClear = {
                        search.queryState.clearText()
                        focusRequester.requestFocus()
                    },
                    field = field,
                )
            }
        },
    )
}

@Composable
private fun SearchDecoration(
    query: String,
    onClear: () -> Unit,
    field: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val mutedColor = if (MiuixTheme.isDynamicColor) colors.onSurfaceVariantSummary else colors.disabledOnSurface
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = mutedColor,
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.feature_search),
                    style = MiuixTheme.textStyles.body1,
                    color = mutedColor,
                )
            }
            field()
        }
        if (query.isNotEmpty()) {
            SearchClearButton(
                onClick = onClear,
                modifier = Modifier.size(24.dp),
                contentDescription = stringResource(R.string.feature_search_clear),
            )
        }
    }
}
