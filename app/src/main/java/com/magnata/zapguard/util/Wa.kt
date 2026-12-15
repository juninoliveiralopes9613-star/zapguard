package com.magnata.zapguard.util

object Wa {
    const val PKG_MAIN = "com.whatsapp"
    const val PKG_BIZ = "com.whatsapp.w4b"
    val PACKAGES = listOf(PKG_MAIN, PKG_BIZ)

    fun isWa(pkg: String?): Boolean = pkg == PKG_MAIN || pkg == PKG_BIZ

    // nome curto pra mostrar na tela
    fun label(pkg: String?): String = when (pkg) {
        PKG_BIZ -> "Business"
        PKG_MAIN -> "Principal"
        else -> "WhatsApp"
    }
}
