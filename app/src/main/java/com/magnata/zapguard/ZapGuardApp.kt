package com.magnata.zapguard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class ZapGuardApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_REC, getString(R.string.ch_rec_name),
                    NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.ch_rec_desc)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_SYNC, getString(R.string.ch_sync_name),
                    NotificationManager.IMPORTANCE_MIN)
            )
        }
    }

    companion object {
        const val CH_REC = "rec"
        const val CH_SYNC = "sync"
    }
}
