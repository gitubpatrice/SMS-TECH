package com.filestech.sms.data.repository

import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.mapper.toDomain
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.repository.MessagesRecusRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** 2026-12-01 — cf. [MessagesRecusRepository]. Le Coffre est écarté dans la requête elle-même (`in_vault = 0`). */
@Singleton
class MessagesRecusRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) : MessagesRecusRepository {

    override suspend fun recusAilleursDepuis(depuis: Long, sauf: Long, limite: Int): List<Message> = withContext(io) {
        messageDao.recusAilleursDepuis(depuis, sauf, limite).map { it.toDomain() }
    }
}
