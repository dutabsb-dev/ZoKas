package com.karyaku.kasir

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bus navigasi deep-link AsKos ke sub-menu Pengaturan (Printer, Manajemen Akun, Profil Toko, dll.)
 */
object AskosNavigationBus {
    private val _pendingSettingsTarget = MutableStateFlow<String?>(null)
    val pendingSettingsTarget: StateFlow<String?> = _pendingSettingsTarget.asStateFlow()

    fun requestSettingsSection(sectionKey: String) {
        _pendingSettingsTarget.value = sectionKey
    }

    fun consumeSettingsSection() {
        _pendingSettingsTarget.value = null
    }
}
