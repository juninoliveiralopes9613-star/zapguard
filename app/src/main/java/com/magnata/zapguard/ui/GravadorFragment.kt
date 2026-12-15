package com.magnata.zapguard.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.magnata.zapguard.R
import com.magnata.zapguard.databinding.FragmentGravadorBinding
import com.magnata.zapguard.databinding.ItemRecordingBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GravadorFragment : Fragment() {

    private var _b: FragmentGravadorBinding? = null
    private val b get() = _b!!

    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var recording = false
    private var startAt = 0L
    private var player: MediaPlayer? = null
    private val h = Handler(Looper.getMainLooper())
    private val adapter = Adapter()

    private val reqMic = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> if (ok) toggle() }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _b = FragmentGravadorBinding.inflate(i, c, false)
        return b.root
    }

    override fun onViewCreated(v: View, s: Bundle?) {
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.recBtn.setOnClickListener {
            if (!recording && ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                reqMic.launch(Manifest.permission.RECORD_AUDIO); return@setOnClickListener
            }
            toggle()
        }
        loadList()
    }

    private fun toggle() { if (recording) stop() else start() }

    private fun start() {
        try {
            val dir = baseDir(); dir.mkdirs()
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val f = File(dir, "REC_$stamp.m4a")
            file = f
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                MediaRecorder(requireContext()) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(128000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            rec = r
            recording = true
            startAt = System.currentTimeMillis()
            b.recInner.setBackgroundResource(R.drawable.rec_square)
            b.recInner.layoutParams = b.recInner.layoutParams.apply {
                width = dp(28); height = dp(28)
            }
            b.recInner.requestLayout()
            b.hint.text = "Gravando... toca pra parar"
            b.wave.clear()
            tick()
        } catch (e: Exception) {
            recording = false
            try { rec?.release() } catch (_: Exception) {}
            rec = null
        }
    }

    private fun stop() {
        recording = false
        h.removeCallbacksAndMessages(null)
        try { rec?.stop() } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        rec = null
        b.recInner.setBackgroundResource(R.drawable.rec_dot)
        b.recInner.layoutParams = b.recInner.layoutParams.apply {
            width = dp(34); height = dp(34)
        }
        b.recInner.requestLayout()
        b.hint.text = "Toca pra começar a gravar"
        b.timer.text = "00:00"
        b.wave.clear()
        file?.let { if (it.exists() && it.length() < 800) it.delete() }
        loadList()
    }

    private fun tick() {
        if (!recording) return
        val amp = try { rec?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
        b.wave.push((amp / 20000f).coerceIn(0f, 1f))
        val s = (System.currentTimeMillis() - startAt) / 1000
        b.timer.text = "%02d:%02d".format(s / 60, s % 60)
        h.postDelayed({ tick() }, 70)
    }

    private fun loadList() {
        val files = baseDir().walkTopDown().maxDepth(1).filter { it.isFile }.toList()
            .sortedByDescending { it.lastModified() }
        adapter.submit(files)
    }

    private fun play(f: File) {
        try {
            player?.release()
            player = MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
        } catch (_: Exception) {}
    }

    private fun share(f: File) {
        try {
            val uri = FileProvider.getUriForFile(
                requireContext(), requireContext().packageName + ".fileprovider", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"; putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Compartilhar / baixar"))
        } catch (_: Exception) {}
    }

    private fun confirmDelete(f: File) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Apagar").setMessage("Apagar essa gravação de vez?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ -> if (f.delete()) loadList() }.show()
    }

    private fun baseDir(): File =
        File(File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS), "ZapGuard"), "Gravador")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroyView() {
        super.onDestroyView()
        h.removeCallbacksAndMessages(null)
        if (recording) { try { rec?.stop() } catch (_: Exception) {}; try { rec?.release() } catch (_: Exception) {} }
        rec = null; recording = false
        player?.release(); player = null
        _b = null
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        private val items = mutableListOf<File>()
        fun submit(l: List<File>) { items.clear(); items.addAll(l); notifyDataSetChanged() }
        inner class VH(val v: ItemRecordingBinding) : RecyclerView.ViewHolder(v.root)
        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(ItemRecordingBinding.inflate(LayoutInflater.from(p.context), p, false))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(hh: VH, pos: Int) {
            val f = items[pos]
            hh.v.name.text = "Gravação"
            hh.v.badge.visibility = View.GONE
            hh.v.sub.text = SimpleDateFormat("dd/MM 'às' HH:mm", Locale.getDefault())
                .format(Date(f.lastModified())) + " · " + sizeStr(f.length())
            hh.v.btnPlay.setOnClickListener { play(f) }
            hh.v.btnShare.text = "Baixar/Enviar"
            hh.v.btnShare.setOnClickListener { share(f) }
            hh.v.btnDel.setOnClickListener { confirmDelete(f) }
        }
    }

    private fun sizeStr(bytes: Long): String {
        val kb = bytes / 1024.0
        return if (kb < 1024) "%.0f KB".format(kb) else "%.1f MB".format(kb / 1024)
    }
}
