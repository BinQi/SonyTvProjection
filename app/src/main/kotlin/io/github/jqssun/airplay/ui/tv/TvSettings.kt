package io.github.jqssun.airplay.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.dlna.DlnaService
import io.github.jqssun.airplay.viewmodel.MainViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val name by viewModel.pref(Prefs.SERVER_NAME).collectAsState()
    val aspect by viewModel.pref(Prefs.ASPECT_RATIO).collectAsState()
    val volume by viewModel.pref(Prefs.DEFAULT_VOLUME).collectAsState()
    val dlnaEnabled by viewModel.pref(Prefs.DLNA_ENABLED).collectAsState()
    val bootStart by viewModel.pref(Prefs.BOOT_AUTO_START).collectAsState()
    val background by viewModel.pref(Prefs.RUN_IN_BACKGROUND).collectAsState()
    val port by viewModel.pref(Prefs.SERVER_PORT).collectAsState()
    var showNameDialog by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    androidx.activity.compose.BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvBackground)
            .padding(horizontal = 72.dp, vertical = 48.dp),
    ) {
        Text(stringResource(R.string.settings_title), color = TvText, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(28.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingRow(
                title = stringResource(R.string.settings_device_name),
                description = stringResource(R.string.settings_device_name_desc),
                value = name,
                onClick = { showNameDialog = true },
                modifier = Modifier.focusRequester(firstFocus),
            )
            SettingRow(
                title = stringResource(R.string.settings_aspect),
                description = null,
                value = aspectLabel(aspect),
                onClick = { viewModel.set(Prefs.ASPECT_RATIO, nextAspect(aspect)) },
                onLeft = { viewModel.set(Prefs.ASPECT_RATIO, prevAspect(aspect)) },
                onRight = { viewModel.set(Prefs.ASPECT_RATIO, nextAspect(aspect)) },
            )
            SettingRow(
                title = stringResource(R.string.settings_volume),
                description = null,
                value = "${volume}%",
                onClick = {},
                onLeft = { viewModel.set(Prefs.DEFAULT_VOLUME, (volume - 5).coerceIn(0, 100)) },
                onRight = { viewModel.set(Prefs.DEFAULT_VOLUME, (volume + 5).coerceIn(0, 100)) },
            )
            SettingRow(
                title = stringResource(R.string.settings_dlna),
                description = stringResource(R.string.settings_dlna_desc),
                value = if (dlnaEnabled) stringResource(R.string.settings_value_on) else stringResource(R.string.settings_value_off),
                onClick = {
                    val next = !dlnaEnabled
                    viewModel.set(Prefs.DLNA_ENABLED, next)
                    if (next) DlnaService.start(context) else DlnaService.stop(context)
                },
            )
            SettingRow(
                title = stringResource(R.string.settings_autostart),
                description = stringResource(R.string.settings_autostart_desc),
                value = if (bootStart) stringResource(R.string.settings_value_on) else stringResource(R.string.settings_value_off),
                onClick = { viewModel.set(Prefs.BOOT_AUTO_START, !bootStart) },
            )
            SettingRow(
                title = stringResource(R.string.settings_background),
                description = stringResource(R.string.settings_background_desc),
                value = if (background) stringResource(R.string.settings_value_on) else stringResource(R.string.settings_value_off),
                onClick = { viewModel.set(Prefs.RUN_IN_BACKGROUND, !background) },
            )
            SettingRow(
                title = stringResource(R.string.settings_airplay_port),
                description = null,
                value = port.toString(),
                onClick = {},
            )
            SettingRow(
                title = stringResource(R.string.settings_about),
                description = null,
                value = ">",
                onClick = onOpenAbout,
            )
        }
        Spacer(Modifier.height(16.dp))
        TvActionButton(text = stringResource(R.string.settings_cancel), onClick = onBack)
    }

    if (showNameDialog) {
        var editing by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(R.string.settings_device_name)) },
            text = {
                OutlinedTextField(
                    value = editing,
                    onValueChange = { if (it.length <= 24) editing = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_name_hint)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = editing.trim().ifBlank { Prefs.SERVER_NAME.def }
                    viewModel.set(Prefs.SERVER_NAME, value)
                    showNameDialog = false
                }) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
            containerColor = TvSurface,
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    description: String?,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(if (focused) 3.dp else 1.dp, if (focused) TvAccent else Color(0x14FFFFFF), shape)
            .background(if (focused) Color(0xFF1E293B) else TvSurface, shape)
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!focused || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> onLeft?.let { it(); true } ?: false
                    Key.DirectionRight -> onRight?.let { it(); true } ?: false
                    else -> false
                }
            }
            .padding(horizontal = 26.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TvText, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(description, color = TvMuted, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.width(24.dp))
        Text(value, color = if (focused) TvAccent else TvMuted, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun aspectLabel(value: String): String = when (value) {
    "stretch" -> "拉伸铺满"
    "crop" -> "裁剪铺满"
    "43" -> "4:3"
    else -> "适应屏幕"
}

private val ASPECT_ORDER = listOf("fit", "stretch", "crop", "43")

private fun nextAspect(value: String): String {
    val idx = ASPECT_ORDER.indexOf(value).takeIf { it >= 0 } ?: 0
    return ASPECT_ORDER[(idx + 1) % ASPECT_ORDER.size]
}

private fun prevAspect(value: String): String {
    val idx = ASPECT_ORDER.indexOf(value).takeIf { it >= 0 } ?: 0
    return ASPECT_ORDER[(idx - 1 + ASPECT_ORDER.size) % ASPECT_ORDER.size]
}
