package com.betterbrightness

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the service again after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val expected = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (expected && CurveStore(context).enabled) BrightnessService.start(context)
    }
}
