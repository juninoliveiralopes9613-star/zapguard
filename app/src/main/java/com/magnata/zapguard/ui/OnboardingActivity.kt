package com.magnata.zapguard.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.magnata.zapguard.databinding.ActivityOnboardingBinding
import com.magnata.zapguard.databinding.ItemPermBinding
import com.magnata.zapguard.util.PermUtil
import com.magnata.zapguard.util.Prefs

class OnboardingActivity : AppCompatActivity() {

    private lateinit var b: ActivityOnboardingBinding
    private val adapter = PermAdapter()

    private val reqPerm = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh() }

    data class Perm(
        val name: String,
        val desc: String,
        val granted: () -> Boolean,
        val action: () -> Unit
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.permList.layoutManager = LinearLayoutManager(this)
        b.permList.adapter = adapter
        b.btnContinue.setOnClickListener {
            Prefs.setOnboarded(this, true)
            finish()
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val list = mutableListOf(
            Perm("Microfone", "Pra gravar o áudio das ligações.",
                { PermUtil.hasMic(this) },
                {
                    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    reqPerm.launch(perms.toTypedArray())
                }),
            Perm("Notificações", "Pra mostrar o aviso enquanto grava e capturar mensagens.",
                { PermUtil.hasNotifPost(this) },
                {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                        reqPerm.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }),
            Perm("Gravador de ligações (Acessibilidade)",
                "Detecta quando a ligação do WhatsApp começa e termina.",
                { PermUtil.accessibilityOn(this) },
                { PermUtil.openAccessibility(this) }),
            Perm("Leitor de notificações",
                "Pra guardar as mensagens e ver as apagadas (só contato).",
                { PermUtil.notifListenerOn(this) },
                { PermUtil.openNotifListener(this) }),
            Perm("Acesso aos arquivos",
                "Pra copiar os áudios e mídias dos dois WhatsApp.",
                { PermUtil.hasMedia(this) },
                { PermUtil.openAllFiles(this) }),
            Perm("Bateria sem economia",
                "Pra o app não ser morto no meio de uma ligação.",
                { true },
                { PermUtil.openBattery(this) })
        )
        adapter.submit(list)
        b.btnContinue.isEnabled = true
    }

    inner class PermAdapter : RecyclerView.Adapter<PermAdapter.VH>() {
        private val items = mutableListOf<Perm>()
        fun submit(l: List<Perm>) { items.clear(); items.addAll(l); notifyDataSetChanged() }

        inner class VH(val v: ItemPermBinding) : RecyclerView.ViewHolder(v.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(ItemPermBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val p = items[pos]
            h.v.permName.text = p.name
            h.v.permDesc.text = p.desc
            val ok = p.granted()
            h.v.permStatus.text = if (ok) "Liberado" else "Falta"
            h.v.permStatus.setTextColor(
                if (ok) 0xFF2AA66E.toInt() else 0xFFE05A4D.toInt()
            )
            h.v.permBtn.visibility = if (ok) android.view.View.GONE else android.view.View.VISIBLE
            h.v.permBtn.setOnClickListener { p.action() }
        }
    }
}
