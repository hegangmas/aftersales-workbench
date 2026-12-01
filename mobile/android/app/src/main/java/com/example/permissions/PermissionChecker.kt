package com.example.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionChecklistState(
    val phoneAndCallLogGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val allFilesAccessGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
) {
    val grantedCount: Int
        get() = listOf(
            phoneAndCallLogGranted,
            notificationsGranted,
            allFilesAccessGranted,
            batteryOptimizationIgnored,
        ).count { it }

    val totalCount: Int = 4
    val allReady: Boolean get() = grantedCount == totalCount
}

object PermissionChecker {
    val PHONE_AND_CALL_LOG_PERMISSIONS = (listOf(
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
    ) + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) listOf(Manifest.permission.ANSWER_PHONE_CALLS) else emptyList()).toTypedArray()

    fun checkAll(context: Context): PermissionChecklistState {
        return PermissionChecklistState(
            phoneAndCallLogGranted = isPhoneAndCallLogGranted(context),
            notificationsGranted = isNotificationsGranted(context),
            allFilesAccessGranted = isAllFilesAccessGranted(),
            batteryOptimizationIgnored = isBatteryOptimizationIgnored(context),
        )
    }

    fun isPhoneAndCallLogGranted(context: Context): Boolean {
        return PHONE_AND_CALL_LOG_PERMISSIONS.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isNotificationsGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isAllFilesAccessGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            if (appIntent.resolveActivity(context.packageManager) != null) {
                appIntent
            } else {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            }
        } else {
            createAppDetailsSettingsIntent(context)
        }
    }

    @SuppressLint("BatteryLife")
    fun createIgnoreBatteryOptimizationsIntent(context: Context): Intent {
        val requestIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        return if (requestIntent.resolveActivity(context.packageManager) != null) {
            requestIntent
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    fun createNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            createAppDetailsSettingsIntent(context)
        }
    }

    fun createAppDetailsSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
    }
}
