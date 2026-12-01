package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.CallBridgePrefs
import com.example.data.EventLogStore

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        if (Build.VERSION.SDK_INT >= 35) return

        val config = CallBridgePrefs.loadConfig(context)
        if (!config.autoStartOnBoot) {
            EventLogStore.info("收到开机广播，但「开机自动启动」开关已关闭，跳过拉起服务")
            return
        }

        try {
            EventLogStore.info("收到开机广播，正在自动启动 CallBridge 前台服务…")
            CallBridgeService.start(context.applicationContext)
        } catch (t: Throwable) {
            EventLogStore.error("开机自启拉起前台服务失败：${t.message}")
        }
    }
}
