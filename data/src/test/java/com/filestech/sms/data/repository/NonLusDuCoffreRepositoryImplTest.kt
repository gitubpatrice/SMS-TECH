package com.filestech.sms.data.repository

import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.security.AppLockManager.LockState
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * 2026-12-23 — le point sur le cadenas ne dit rien en session leurre, même quand un message attend au Coffre. Le
 * premier test est le contrôle positif : une garde qui rendrait toujours `false` passerait le second en cassant le point.
 */
class NonLusDuCoffreRepositoryImplTest {

    private fun point(verrou: LockState, nonLuAuCoffre: Boolean): Boolean {
        val dao = mockk<ConversationDao> { every { observeVaultHasUnread() } returns flowOf(nonLuAuCoffre) }
        val appLock = mockk<AppLockManager> { every { state } returns MutableStateFlow(verrou) }
        var resultat = false
        runTest { resultat = NonLusDuCoffreRepositoryImpl(dao, appLock, Dispatchers.Unconfined).observe().first() }
        return resultat
    }

    @Test
    fun `session ordinaire - le point suit les non-lus du Coffre`() {
        assertThat(point(LockState.Unlocked, nonLuAuCoffre = true)).isTrue()
        assertThat(point(LockState.Unlocked, nonLuAuCoffre = false)).isFalse()
    }

    @Test
    fun `session leurre - jamais de point`() {
        assertThat(point(LockState.PanicDecoy, nonLuAuCoffre = true)).isFalse()
    }
}
