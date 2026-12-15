package com.magnata.zapguard.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.magnata.zapguard.BuildConfig
import com.magnata.zapguard.databinding.FragmentConfigBinding
import com.magnata.zapguard.util.Prefs

class ConfigFragment : Fragment() {

    private var _b: FragmentConfigBinding? = null
    private val b get() = _b!!

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _b = FragmentConfigBinding.inflate(i, c, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        b.swRec.isChecked = Prefs.recOn(ctx)
        b.swAudio.isChecked = Prefs.audioOn(ctx)
        b.swMsg.isChecked = Prefs.msgOn(ctx)
        b.swSpeaker.isChecked = Prefs.speaker(ctx)
        if (Prefs.format(ctx) == "wav") b.fmtWav.isChecked = true else b.fmtM4a.isChecked = true

        b.swRec.setOnCheckedChangeListener { _, v -> Prefs.setRecOn(ctx, v) }
        b.swAudio.setOnCheckedChangeListener { _, v -> Prefs.setAudioOn(ctx, v) }
        b.swMsg.setOnCheckedChangeListener { _, v -> Prefs.setMsgOn(ctx, v) }
        b.swSpeaker.setOnCheckedChangeListener { _, v -> Prefs.setSpeaker(ctx, v) }
        b.fmtGroup.setOnCheckedChangeListener { _, id ->
            Prefs.setFormat(ctx, if (id == b.fmtWav.id) "wav" else "m4a")
        }
        b.btnPerms.setOnClickListener {
            startActivity(Intent(ctx, OnboardingActivity::class.java))
        }
        b.folderInfo.text = "ZAP GUARD versão " + BuildConfig.VERSION_NAME +
            "\nTudo fica salvo em: Documentos/ZapGuard (Ligacoes, Audios)"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
