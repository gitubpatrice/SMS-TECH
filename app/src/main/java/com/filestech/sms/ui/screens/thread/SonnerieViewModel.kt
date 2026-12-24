package com.filestech.sms.ui.screens.thread

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.system.notifications.SonneriesDeConversation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** 2026-12-24 — la sonnerie de la conversation ouverte. À part de `ThreadViewModel` : rien ne les lie. */
@HiltViewModel
class SonnerieViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sonneries: SonneriesDeConversation,
) : ViewModel() {

    private val conversationId: Long = checkNotNull(savedStateHandle["conversationId"])

    suspend fun aUneSonnerie(): Boolean = runCatchingCancellable { sonneries.aUneSonnerie(conversationId) }
        .onFailure { Timber.w(it, "Sonnerie illisible") }
        .getOrDefault(false)

    /** [suite] reçoit le canal à ouvrir dans les réglages d'Android, ou `null` si rien n'a pu être préparé. */
    fun choisir(suite: (String?) -> Unit) {
        viewModelScope.launch {
            suite(
                runCatchingCancellable { sonneries.preparer(conversationId) }
                    .onFailure { Timber.w(it, "Sonnerie non preparee") }
                    .getOrNull(),
            )
        }
    }

    /** [suite] reçoit `true` si la conversation suit de nouveau le réglage général. */
    fun retirer(suite: (Boolean) -> Unit) {
        viewModelScope.launch {
            suite(
                runCatchingCancellable { sonneries.retirer(conversationId) }
                    .onFailure { Timber.w(it, "Sonnerie non retiree") }
                    .isSuccess,
            )
        }
    }
}
