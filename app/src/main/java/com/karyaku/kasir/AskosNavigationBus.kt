package com.karyaku.kasir

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AskosProductDraftStep {
    IDLE,
    NAME,
    CATEGORY,
    PRICE,
    STOCK,
    COST_PRICE
}

data class AskosProductDraft(
    val isActive: Boolean = false,
    val step: AskosProductDraftStep = AskosProductDraftStep.IDLE,
    val name: String = "",
    val category: String = "",
    val price: Long? = null,
    val stock: Int? = null,
    val costPrice: Long? = null,
    val shouldSave: Boolean = false,
    val shouldClose: Boolean = false
)

/**
 * Bus navigasi deep-link AsKos ke sub-menu Pengaturan & Wizard Tambah Produk Otomatis
 */
object AskosNavigationBus {
    private val _pendingSettingsTarget = MutableStateFlow<String?>(null)
    val pendingSettingsTarget: StateFlow<String?> = _pendingSettingsTarget.asStateFlow()

    private val _productDraft = MutableStateFlow(AskosProductDraft())
    val productDraft: StateFlow<AskosProductDraft> = _productDraft.asStateFlow()

    fun requestSettingsSection(sectionKey: String) {
        _pendingSettingsTarget.value = sectionKey
    }

    fun consumeSettingsSection() {
        _pendingSettingsTarget.value = null
    }

    fun startProductDraft() {
        _productDraft.value = AskosProductDraft(
            isActive = true,
            step = AskosProductDraftStep.NAME
        )
    }

    fun updateProductDraft(draft: AskosProductDraft) {
        _productDraft.value = draft
    }

    fun cancelProductDraft(closeForm: Boolean = true) {
        _productDraft.value = AskosProductDraft(
            isActive = false,
            step = AskosProductDraftStep.IDLE,
            shouldClose = closeForm
        )
    }

    fun consumeProductDraftClose() {
        if (_productDraft.value.shouldClose) {
            _productDraft.value = _productDraft.value.copy(shouldClose = false)
        }
    }
}
