package com.magnata.zapguard.ui

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import com.magnata.zapguard.databinding.ActivitySenhaBinding
import com.magnata.zapguard.util.Trava
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cria, troca ou pede a senha. A bolinha fecha os olhos enquanto a pessoa digita. */
class SenhaActivity : AppCompatActivity() {

    private enum class Passo { ATUAL, NOVA, REPETE, ABRIR }

    private lateinit var b: ActivitySenhaBinding
    private var passo = Passo.ABRIR
    private var nova = ""
    private var trocando = false
    private var ocupado = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivitySenhaBinding.inflate(layoutInflater)
        setContentView(b.root)
        trocando = intent.getBooleanExtra(TROCAR, false)
        vai(when {
            !Trava.temSenha(this) -> Passo.NOVA
            trocando -> Passo.ATUAL
            else -> Passo.ABRIR
        })
        b.campo.addTextChangedListener { t ->
            b.rosto.cara = if (t.isNullOrEmpty()) Rosto.Cara.PRONTA else Rosto.Cara.DORMINDO
            if (!t.isNullOrEmpty()) b.erro.text = ""
        }
        b.campo.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { confirma(); true } else false
        }
        b.ok.setOnClickListener { confirma() }
        onBackPressedDispatcher.addCallback(this) { if (trocando) finish() else moveTaskToBack(true) }
    }

    override fun onResume() {
        super.onResume()
        b.campo.requestFocus()
        b.campo.post { WindowCompat.getInsetsController(window, b.campo).show(WindowInsetsCompat.Type.ime()) }
    }

    private fun vai(p: Passo, erro: String = "") {
        passo = p
        b.titulo.text = when (p) {
            Passo.ABRIR -> "Digita tua senha"
            Passo.ATUAL -> "Senha de agora"
            Passo.NOVA -> if (trocando) "Escolhe a senha nova" else "Cria uma senha"
            Passo.REPETE -> "Repete a senha"
        }
        b.sub.text = when (p) {
            Passo.NOVA -> "De 4 a 8 números. Anota: não tem como recuperar."
            Passo.REPETE -> "Só pra ter certeza."
            else -> ""
        }
        b.ok.text = if (p == Passo.ABRIR) "Abrir" else "Continuar"
        b.erro.text = erro
        b.campo.text?.clear()
    }

    private fun confirma() {
        if (ocupado) return
        val v = b.campo.text?.toString().orEmpty()
        if (v.length < 4) { b.erro.text = "São pelo menos 4 números."; return }
        when (passo) {
            Passo.NOVA -> { nova = v; vai(Passo.REPETE) }
            Passo.REPETE ->
                if (v != nova) vai(Passo.NOVA, "Não bateu. Escolhe de novo.")
                else roda({ Trava.cria(applicationContext, v); true }) { finish() }
            else -> {
                if (Trava.espera() > 0) { b.erro.text = "Muitas tentativas. Espera ${Trava.espera()} segundos."; return }
                roda({ Trava.confere(applicationContext, v) }) { certo ->
                    when {
                        !certo -> { b.campo.text?.clear(); b.erro.text = "Senha errada." }
                        passo == Passo.ATUAL -> vai(Passo.NOVA)
                        else -> finish()
                    }
                }
            }
        }
    }

    private fun roda(conta: () -> Boolean, depois: (Boolean) -> Unit) {
        ocupado = true; b.ok.isEnabled = false
        lifecycleScope.launch {
            val r = withContext(Dispatchers.Default) { conta() }
            ocupado = false; b.ok.isEnabled = true
            depois(r)
        }
    }

    companion object { const val TROCAR = "trocar" }
}
