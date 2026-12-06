package com.filestech.sms.domain.repository

import com.filestech.sms.domain.model.Contact

interface ContactRepository {
    suspend fun lookupByPhone(rawPhone: String): Contact?
    suspend fun listAll(): List<Contact>

    /**
     * 2026-12-01 — oublie ce que l'on sait de [rawPhone] (trouvé ou introuvable), pour que la recherche suivante relise
     * les contacts d'Android : le numéro vient peut-être d'être enregistré. Une implémentation sans cache n'a rien à
     * oublier.
     */
    suspend fun oublier(rawPhone: String) = Unit

    /**
     * 2026-12-06 — oublie les numéros trouvés INTROUVABLES, et eux seuls : l'un d'eux vient peut-être d'être enregistré
     * dans les contacts. Les contacts déjà trouvés restent en mémoire. Une implémentation sans cache n'a rien à oublier.
     */
    suspend fun oublierLesInconnus() = Unit
}
