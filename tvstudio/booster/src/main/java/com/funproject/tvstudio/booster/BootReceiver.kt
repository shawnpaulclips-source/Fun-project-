package com.funproject.tvstudio.booster

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Restores the last boost after the TV reboots or the companion is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = context.getSharedPreferences("boost", Context.MODE_PRIVATE)
        if (!p.getBoolean(BoostService.KEY_ON, false)) return
        val i = Intent(context, BoostService::class.java).setAction(BoostService.ACTION_SET)
            .putExtra(BoostService.EXTRA_GAIN, p.getInt(BoostService.KEY_GAIN, 0))
        runCatching { if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i) }
    }
}
