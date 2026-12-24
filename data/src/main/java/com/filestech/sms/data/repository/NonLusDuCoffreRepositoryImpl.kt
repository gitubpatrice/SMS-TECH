package com.filestech.sms.data.repository

import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.repository.NonLusDuCoffreRepository
import com.filestech.sms.security.AppLockManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 2026-12-23 — cf. [NonLusDuCoffreRepository]. La garde de la session leurre vit ici, sur la donnée, comme pour
 * `ConversationRepositoryImpl.observeVault` : l'écran cache déjà le cadenas, mais un consommateur futur ne doit pas
 * pouvoir y apprendre qu'un message attend au Coffre.
 */
@Singleton
class NonLusDuCoffreRepositoryImpl @Inject constructor(
    private val conversationDao: ConversationDao,
    private val appLock: AppLockManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) : NonLusDuCoffreRepository {

    override fun observe(): Flow<Boolean> =
        combine(appLock.state, conversationDao.observeVaultHasUnread()) { verrou, nonLu ->
            nonLu && verrou !is AppLockManager.LockState.PanicDecoy
        }.distinctUntilChanged().flowOn(io)
}
