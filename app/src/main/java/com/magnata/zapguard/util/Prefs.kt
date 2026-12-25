package com.magnata.zapguard.util

import android.content.Context

object Prefs {
    private const val FILE = "zapguard_prefs"
    fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun recOn(c: Context) = p(c).getBoolean("rec_on", true)
    fun setRecOn(c: Context, v: Boolean) = p(c).edit().putBoolean("rec_on", v).apply()

    fun audioOn(c: Context) = p(c).getBoolean("audio_on", true)
    fun setAudioOn(c: Context, v: Boolean) = p(c).edit().putBoolean("audio_on", v).apply()

    fun msgOn(c: Context) = p(c).getBoolean("msg_on", true)
    fun setMsgOn(c: Context, v: Boolean) = p(c).edit().putBoolean("msg_on", v).apply()

    // "m4a" ou "wav"
    fun format(c: Context): String = p(c).getString("fmt", "m4a") ?: "m4a"
    fun setFormat(c: Context, v: String) = p(c).edit().putString("fmt", v).apply()

    // forçar viva-voz na ligação pra pegar os dois lados
    fun speaker(c: Context) = p(c).getBoolean("speaker", false)
    fun setSpeaker(c: Context, v: Boolean) = p(c).edit().putBoolean("speaker", v).apply()

    // bolinha que grava a tela pelo gravador do Samsung
    fun bolaOn(c: Context) = p(c).getBoolean("bola_on", true)
    fun setBolaOn(c: Context, v: Boolean) = p(c).edit().putBoolean("bola_on", v).apply()
    // true = tela preta e guarda so o audio; false = tela normal e guarda o video
    fun soAudio(c: Context) = p(c).getBoolean("so_audio", true)
    fun setSoAudio(c: Context, v: Boolean) = p(c).edit().putBoolean("so_audio", v).apply()
    fun bolaY(c: Context) = p(c).getInt("bola_y", -1)
    fun setBolaY(c: Context, v: Int) = p(c).edit().putInt("bola_y", v).apply()

    fun onboarded(c: Context) = p(c).getBoolean("onboarded", false)
    fun setOnboarded(c: Context, v: Boolean) = p(c).edit().putBoolean("onboarded", v).apply()
}
