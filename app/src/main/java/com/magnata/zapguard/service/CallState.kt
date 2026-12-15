package com.magnata.zapguard.service

/** Estado compartilhado entre a acessibilidade (acha o nome) e o listener (liga/desliga). */
object CallState {
    @Volatile var lastContact: String? = null
    @Volatile var recording: Boolean = false
}
