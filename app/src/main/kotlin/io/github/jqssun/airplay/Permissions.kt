package io.github.jqssun.airplay

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

// ACCESS_LOCAL_NETWORK 从 Android 17 (API 37) 开始引入；compileSdk 36 下用字面量
private const val SDK_LOCAL_NETWORK = 37
const val PERMISSION_ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

fun Context.hasLocalNetwork() = Build.VERSION.SDK_INT < SDK_LOCAL_NETWORK ||
    ContextCompat.checkSelfPermission(this, PERMISSION_ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

fun Context.appSettingsIntent() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
