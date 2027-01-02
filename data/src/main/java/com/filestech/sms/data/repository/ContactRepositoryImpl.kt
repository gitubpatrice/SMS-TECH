package com.filestech.sms.data.repository

import com.filestech.sms.data.contacts.ContactsReader
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.repository.ContactRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContactRepositoryImpl @Inject constructor(
    private val reader: ContactsReader,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ContactRepository {

    override suspend fun lookupByPhone(rawPhone: String): Contact? = withContext(io) {
        reader.lookupByPhone(rawPhone)
    }

    override suspend fun listAll(): List<Contact> = withContext(io) { reader.listAll() }

    override suspend fun oublier(rawPhone: String) = reader.oublier(rawPhone)

    override suspend fun oublierLesInconnus() = reader.oublierLesInconnus()

    override suspend fun toutOublier() = reader.invalidate()

    override suspend fun etatDesContacts(): Long? = withContext(io) { reader.derniereModification() }

    override val revision: StateFlow<Int> get() = reader.revision

    override fun photoConnue(rawPhone: String): String? = reader.photoConnue(rawPhone)
}
