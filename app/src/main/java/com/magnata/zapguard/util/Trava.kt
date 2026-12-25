package com.magnata.zapguard.util

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Senha de números pra abrir o app. Guarda só o embaralhado (PBKDF2), nunca a senha. */
object Trava {
    @Volatile var aberta = false
    private var bloqueadoAte = 0L

    fun temSenha(c: Context) = Prefs.p(c).contains("senha_h")

    fun cria(c: Context, senha: String) {
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Prefs.p(c).edit().putString("senha_s", b64(sal)).putString("senha_h", b64(conta(senha, sal)))
            .putInt("senha_erros", 0).apply()
        aberta = true
    }

    /** segundos que faltam pra poder tentar de novo (0 = liberado) */
    fun espera(): Long = ((bloqueadoAte - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)

    fun confere(c: Context, senha: String): Boolean {
        if (espera() > 0) return false
        val p = Prefs.p(c)
        val sal = Base64.decode(p.getString("senha_s", "") ?: "", Base64.NO_WRAP)
        val certo = Base64.decode(p.getString("senha_h", "") ?: "", Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(certo, conta(senha, sal))
        val erros = if (ok) 0 else p.getInt("senha_erros", 0) + 1
        p.edit().putInt("senha_erros", erros).apply()
        if (erros >= 5) bloqueadoAte = SystemClock.elapsedRealtime() + 30_000
        if (ok) aberta = true
        return ok
    }

    private fun conta(s: String, sal: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(s.toCharArray(), sal, 60_000, 256)).encoded

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}
