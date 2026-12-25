package com.magnata.zapguard

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import com.magnata.zapguard.util.Trava

class ZapGuardApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // saiu do app, trancou
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var naTela = 0
            override fun onActivityStarted(a: Activity) { naTela++ }
            override fun onActivityStopped(a: Activity) {
                if (--naTela <= 0 && !a.isChangingConfigurations) Trava.aberta = false
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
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
