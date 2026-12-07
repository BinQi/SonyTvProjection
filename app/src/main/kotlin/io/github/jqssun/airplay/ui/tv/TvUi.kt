package io.github.jqssun.airplay.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.get
import io.github.jqssun.airplay.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.net.Inet4Address

data class NetworkStatus(val connected: Boolean, val type: String, val ip: String?)

@Composable
fun rememberNetworkStatus(): NetworkStatus {
    val context = LocalContext.current
    val wifi = stringResource(R.string.home_wifi)
    val ethernet = stringResource(R.string.home_ethernet)
    var status by remember { mutableStateOf(NetworkStatus(false, "", null)) }
    LaunchedEffect(Unit) {
        while (true) {
            status = readNetworkStatus(context, wifi, ethernet)
            delay(3000)
        }
    }
    return status
}

private fun readNetworkStatus(
    context: android.content.Context,
    wifiLabel: String,
    ethernetLabel: String,
): NetworkStatus {
    return runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching NetworkStatus(false, "", null)
        val network = cm.activeNetwork ?: return@runCatching NetworkStatus(false, "", null)
        val caps = cm.getNetworkCapabilities(network)
        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val type = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> wifiLabel
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> ethernetLabel
            else -> ""
        }
        val ip = cm.getLinkProperties(network)?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
            ?.address?.hostAddress
        NetworkStatus(connected, type, ip)
    }.getOrDefault(NetworkStatus(false, "", null))
}

val TvBackground = Color(0xFF0B0F14)
val TvSurface = Color(0xFF151B23)
val TvPrimary = Color(0xFF2F6FED)
val TvAccent = Color(0xFF5EEAD4)
val TvText = Color(0xFFF8FAFC)
val TvMuted = Color(0xFF94A3B8)

@Composable
fun TvCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TvPrimary,
            background = TvBackground,
            surface = TvSurface,
            onPrimary = Color.White,
            onBackground = TvText,
            onSurface = TvText,
        ),
        content = content,
    )
}

@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        focused -> Color.White
        primary -> TvPrimary
        else -> Color(0xFF1E293B)
    }
    Box(
        modifier = modifier
            .border(if (focused) 4.dp else 1.dp, if (focused) TvAccent else Color(0x22FFFFFF), shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 28.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (focused) TvBackground else TvText,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun TvStatusChip(text: String, active: Boolean = true) {
    val color = if (active) TvAccent else TvMuted
    Row(
        modifier = Modifier
            .background(Color(0x1AFFFFFF), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

/** 电视首页：设备名 + 网络状态 + 连接步骤 */
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val name by viewModel.pref(Prefs.SERVER_NAME).collectAsState()
    val serverState by viewModel.serverState.collectAsState()
    val dlnaRunning by io.github.jqssun.airplay.dlna.DlnaController.running.collectAsState()
    val network = rememberNetworkStatus()
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0B1220), TvBackground, Color(0xFF0E1622))
                )
            )
            .padding(horizontal = 72.dp, vertical = 56.dp),
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.home_waiting),
                    color = TvAccent,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = name.ifBlank { stringResource(R.string.app_name) },
                    color = TvText,
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(26.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TvStatusChip(
                        text = if (network.connected) {
                            stringResource(R.string.home_connected)
                        } else {
                            stringResource(R.string.home_network_offline)
                        },
                        active = network.connected,
                    )
                    Spacer(Modifier.width(12.dp))
                    if (network.connected) {
                        TvStatusChip(text = "${network.type} · ${network.ip ?: stringResource(R.string.home_ip_unknown)}")
                    }
                    Spacer(Modifier.width(12.dp))
                    TvStatusChip(
                        text = if (dlnaRunning) stringResource(R.string.home_dlna_on) else stringResource(R.string.home_dlna_off),
                        active = dlnaRunning,
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (serverState != io.github.jqssun.airplay.service.AirPlayService.ServerState.RUNNING) {
                    TvStatusChip(text = stringResource(R.string.home_airplay_off), active = false)
                }
                Spacer(Modifier.height(44.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvActionButton(
                        text = stringResource(R.string.home_settings),
                        onClick = onOpenSettings,
                        primary = true,
                        modifier = Modifier.focusRequester(firstFocus),
                    )
                    TvActionButton(
                        text = stringResource(R.string.home_about),
                        onClick = onOpenAbout,
                    )
                }
            }

            Spacer(Modifier.width(56.dp))

            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
            ) {
                StepCard(
                    index = "1",
                    title = stringResource(R.string.home_step_ios_title),
                    body = stringResource(R.string.home_step_ios_body),
                )
                Spacer(Modifier.height(20.dp))
                StepCard(
                    index = "2",
                    title = stringResource(R.string.home_step_android_title),
                    body = stringResource(R.string.home_step_android_body),
                )
            }
        }
    }
}

@Composable
private fun StepCard(index: String, title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xB3121A26), RoundedCornerShape(20.dp))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(20.dp))
            .padding(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(TvPrimary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(index, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(18.dp))
        Column {
            Text(title, color = TvText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(body, color = TvMuted, fontSize = 17.sp, lineHeight = 24.sp)
        }
    }
}

@Composable
fun ErrorBanner(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color(0xE6B91C1C), RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {    val context = LocalContext.current
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "-"
    }
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { backFocus.requestFocus() } }
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvBackground)
            .padding(horizontal = 72.dp, vertical = 56.dp),
    ) {
        Text(stringResource(R.string.about_title), color = TvText, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(32.dp))
        Text(
            "${stringResource(R.string.about_version)}：$version",
            color = TvText,
            fontSize = 22.sp,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.about_license_summary),
            color = TvMuted,
            fontSize = 18.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.about_licenses_desc),
            color = TvMuted,
            fontSize = 18.sp,
            lineHeight = 26.sp,
        )
        Spacer(Modifier.weight(1f))
        TvActionButton(
            text = stringResource(R.string.settings_cancel),
            onClick = onBack,
            modifier = Modifier.focusRequester(backFocus),
        )
    }
}
