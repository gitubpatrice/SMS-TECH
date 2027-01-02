package com.filestech.sms.domain.repository

import com.filestech.sms.domain.model.Contact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

    /**
     * 2026-12-12 (courriel de Jovanna) — oublie tout ce que l'on sait des contacts, trouvés comme introuvables : un
     * contact a été renommé, et le nom gardé en mémoire serait l'ancien. Une implémentation sans cache n'a rien à oublier.
     */
    suspend fun toutOublier() = Unit

    /**
     * 2026-12-12 — l'état des contacts d'Android : la date de la dernière modification d'un contact (un renommage la
     * change), ou `null` s'ils sont illisibles (permission refusée). Deux valeurs différentes disent qu'un contact a
     * changé entre les deux lectures. Une implémentation qui ne le sait pas rend `null`.
     */
    suspend fun etatDesContacts(): Long? = null

    /**
     * 2027-01-02 — avance chaque fois que l'on oublie quelque chose ([oublier], [oublierLesInconnus], [toutOublier]) : ce
     * qui est affiché d'un contact, sa photo par exemple, est alors à redemander. Une implémentation sans cache n'avance
     * jamais.
     */
    val revision: StateFlow<Int> get() = JAMAIS_REVISE

    /** 2027-01-02 — la photo du contact de [rawPhone] si elle est déjà en mémoire, sans rien chercher ; sinon `null`. */
    fun photoConnue(rawPhone: String): String? = null
}

/** Une seule instance : un flux neuf à chaque lecture relancerait sans fin celui qui l'observe. */
private val JAMAIS_REVISE: StateFlow<Int> = MutableStateFlow(0)
