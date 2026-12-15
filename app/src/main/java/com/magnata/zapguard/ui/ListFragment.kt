package com.magnata.zapguard.ui

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.magnata.zapguard.R
import com.magnata.zapguard.data.AppDatabase
import com.magnata.zapguard.data.MessageEntity
import com.magnata.zapguard.databinding.FragmentListBinding
import com.magnata.zapguard.databinding.ItemMessageBinding
import com.magnata.zapguard.databinding.ItemRecordingBinding
import com.magnata.zapguard.util.Wa
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ListFragment : Fragment() {

    private var _b: FragmentListBinding? = null
    private val b get() = _b!!
    private var kind = KIND_REC
    private var player: MediaPlayer? = null

    private val fileAdapter = FileAdapter()
    private val msgAdapter = MsgAdapter()
    private var allMsgs: List<MessageEntity> = emptyList()
    private var query = ""

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _b = FragmentListBinding.inflate(i, c, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        kind = arguments?.getInt(ARG_KIND) ?: KIND_REC
        b.list.layoutManager = LinearLayoutManager(requireContext())
        when (kind) {
            KIND_MSG -> {
                b.title.text = getString(R.string.tab_msg)
                b.list.adapter = msgAdapter
                b.search.visibility = View.VISIBLE
                b.search.addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        query = s?.toString()?.trim()?.lowercase() ?: ""
                        renderMsgs()
                    }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
                observeMsgs()
            }
            else -> {
                b.title.text = getString(if (kind == KIND_REC) R.string.tab_rec else R.string.tab_audio)
                b.list.adapter = fileAdapter
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (kind != KIND_MSG) loadFiles()
    }

    private fun observeMsgs() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                AppDatabase.get(requireContext()).messageDao().recent().collect {
                    allMsgs = it
                    renderMsgs()
                }
            }
        }
    }

    private fun renderMsgs() {
        val filtered = if (query.isEmpty()) allMsgs
        else allMsgs.filter {
            it.contact.lowercase().contains(query) || it.body.lowercase().contains(query)
        }
        msgAdapter.submit(filtered)
        toggleEmpty(filtered.isEmpty())
    }

    private fun loadFiles() {
        val sub = if (kind == KIND_REC) "Ligacoes" else "Audios"
        val dir = File(File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS), "ZapGuard"), sub)
        val files = (dir.walkTopDown().maxDepth(3).filter { it.isFile }.toList())
            .sortedByDescending { it.lastModified() }
        fileAdapter.submit(files)
        toggleEmpty(files.isEmpty())
    }

    private fun toggleEmpty(empty: Boolean) {
        b.empty.visibility = if (empty) View.VISIBLE else View.GONE
        b.list.visibility = if (empty) View.GONE else View.VISIBLE
        if (empty) b.empty.text = when (kind) {
            KIND_REC -> "Nenhuma ligação gravada ainda.\nAtenda uma chamada no WhatsApp pra testar."
            KIND_AUDIO -> "Nenhum áudio salvo ainda."
            else -> "Nenhuma mensagem guardada ainda."
        }
    }

    private fun play(f: File) {
        try {
            player?.release()
            player = MediaPlayer().apply {
                setDataSource(f.absolutePath); prepare(); start()
            }
        } catch (_: Exception) {}
    }

    private fun share(f: File) {
        try {
            val uri = FileProvider.getUriForFile(
                requireContext(), requireContext().packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Enviar"))
        } catch (_: Exception) {}
    }

    private fun confirmDelete(f: File) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Apagar")
            .setMessage("Apagar esse arquivo de vez? Não dá pra desfazer.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ ->
                if (f.delete()) loadFiles()
            }.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        player?.release(); player = null
        _b = null
    }

    // ---------- adapters ----------
    inner class FileAdapter : RecyclerView.Adapter<FileAdapter.VH>() {
        private val items = mutableListOf<File>()
        fun submit(l: List<File>) { items.clear(); items.addAll(l); notifyDataSetChanged() }
        inner class VH(val v: ItemRecordingBinding) : RecyclerView.ViewHolder(v.root)
        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(ItemRecordingBinding.inflate(LayoutInflater.from(p.context), p, false))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, pos: Int) {
            val f = items[pos]
            val name = f.name
            h.v.name.text = prettyName(name)
            h.v.sub.text = SimpleDateFormat("dd/MM 'às' HH:mm", Locale.getDefault())
                .format(Date(f.lastModified())) + " · " + sizeStr(f.length())
            val label = when {
                name.contains("Business") -> "Business"
                name.contains("Principal") -> "Principal"
                else -> ""
            }
            h.v.badge.visibility = if (label.isEmpty()) View.GONE else View.VISIBLE
            h.v.badge.text = label
            h.v.btnPlay.setOnClickListener { play(f) }
            h.v.btnShare.setOnClickListener { share(f) }
            h.v.btnDel.setOnClickListener { confirmDelete(f) }
        }
    }

    inner class MsgAdapter : RecyclerView.Adapter<MsgAdapter.VH>() {
        private val items = mutableListOf<MessageEntity>()
        fun submit(l: List<MessageEntity>) { items.clear(); items.addAll(l); notifyDataSetChanged() }
        inner class VH(val v: ItemMessageBinding) : RecyclerView.ViewHolder(v.root)
        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(ItemMessageBinding.inflate(LayoutInflater.from(p.context), p, false))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = items[pos]
            h.v.name.text = m.contact
            h.v.body.text = m.body
            h.v.deleted.visibility = if (m.deleted) View.VISIBLE else View.GONE
            h.v.meta.text = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                .format(Date(m.postedAt)) + " · " + Wa.label(m.pkg)
        }
    }

    private fun prettyName(n: String): String {
        // tira timestamp e extensão, deixa o nome do contato
        var s = n.substringBeforeLast('.')
        val parts = s.split("_")
        return if (parts.size >= 3) parts.drop(2).joinToString("_") else s
    }

    private fun sizeStr(bytes: Long): String {
        val kb = bytes / 1024.0
        return if (kb < 1024) "%.0f KB".format(kb) else "%.1f MB".format(kb / 1024)
    }

    companion object {
        const val KIND_REC = 0
        const val KIND_AUDIO = 1
        const val KIND_MSG = 2
        private const val ARG_KIND = "kind"
        fun new(kind: Int) = ListFragment().apply {
            arguments = Bundle().apply { putInt(ARG_KIND, kind) }
        }
    }
}
