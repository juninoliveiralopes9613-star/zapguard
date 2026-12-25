package com.magnata.zapguard.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.magnata.zapguard.R
import com.magnata.zapguard.databinding.ActivityMainBinding
import com.magnata.zapguard.service.MediaSyncService
import com.magnata.zapguard.util.PermUtil
import com.magnata.zapguard.util.Prefs
import com.magnata.zapguard.util.Trava

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        // não deixa a lista aparecer na miniatura dos apps recentes
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        else window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        b.bottomNav.setOnItemSelectedListener { item ->
            val f: Fragment = when (item.itemId) {
                R.id.nav_rec -> ListFragment.new(ListFragment.KIND_REC)
                R.id.nav_gravador -> GravadorFragment()
                R.id.nav_audio -> ListFragment.new(ListFragment.KIND_AUDIO)
                R.id.nav_msg -> ListFragment.new(ListFragment.KIND_MSG)
                else -> ConfigFragment()
            }
            supportFragmentManager.beginTransaction().replace(R.id.container, f).commit()
            true
        }
        if (savedInstanceState == null) b.bottomNav.selectedItemId = R.id.nav_rec
    }

    override fun onResume() {
        super.onResume()
        b.root.visibility = if (Trava.aberta) View.VISIBLE else View.INVISIBLE
        if (!Trava.aberta) {
            startActivity(Intent(this, SenhaActivity::class.java))
            return
        }
        if (!Prefs.onboarded(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            return
        }
        // copia áudios/mídias novos do WhatsApp toda vez que abre o app
        if (Prefs.audioOn(this) && PermUtil.hasMedia(this)) {
            try { MediaSyncService.run(this) } catch (_: Exception) {}
        }
    }
}
