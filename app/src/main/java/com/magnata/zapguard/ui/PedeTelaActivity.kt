package com.magnata.zapguard.ui

import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.magnata.zapguard.service.ProprioService
import com.magnata.zapguard.service.WaCallAccessibilityService

/** Janela invisível só pra mostrar a pergunta do Android "começar a gravar a tela?". */
class PedeTelaActivity : ComponentActivity() {

    private val pede = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == RESULT_OK && d != null) ProprioService.liga(this, r.resultCode, d)
        else WaCallAccessibilityService.inst?.proprioNegou()
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        aberta = true
        if (s != null) return
        val m = getSystemService(MediaProjectionManager::class.java)
        pede.launch(
            if (Build.VERSION.SDK_INT >= 34)
                m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else m.createScreenCaptureIntent()
        )
    }

    companion object { @Volatile var aberta = false }
}
