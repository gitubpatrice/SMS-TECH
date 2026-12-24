package com.filestech.sms.data.repository

import com.filestech.sms.data.local.db.dao.AttachmentDao
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.repository.TypesDesPiecesJointes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** [TypesDesPiecesJointes], lus dans la table `attachments`. */
@Singleton
class TypesDesPiecesJointesRoom @Inject constructor(
    private val attachmentDao: AttachmentDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) : TypesDesPiecesJointes {
    override suspend fun de(messageId: Long): List<String> = withContext(io) {
        attachmentDao.findForMessage(messageId).map { it.mimeType }
    }
}
