package com.filestech.sms.system.signalement

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 2026-12-01 — **le signalement au 33700 en cours** : de quel expéditeur, reçu quand. Le fil du 33700 en tire les
 * réponses prêtes (`Signalement33700.reponses`) que le robot du 33700 demandera, une à une, juste après le transfert.
 *
 * En MÉMOIRE seulement, et c'est voulu : le 33700 répond en quelques secondes, l'utilisateur est alors dans le fil ; rien
 * de l'expéditeur d'une arnaque ne mérite d'être écrit sur le disque. Si Android arrête l'application entre-temps, les
 * réponses ne sont plus proposées et s'écrivent à la main. Un seul signalement à la fois : le dernier remplace le
 * précédent.
 */
@Singleton
class SignalementsAu33700 @Inject constructor() {

    /**
     * L'expéditeur signalé, la date de réception de son SMS, le moment du signalement (millisecondes), et la ligne du
     * SMS parti au 33700 ([idDuSignalement], `null` si inconnue) : s'il échoue, les réponses ne sont plus proposées.
     */
    data class EnCours(val adresse: String, val dateReception: Long, val signaleA: Long, val idDuSignalement: Long?)

    private val courant = MutableStateFlow<EnCours?>(null)

    val enCours: StateFlow<EnCours?> = courant.asStateFlow()

    fun commencer(adresse: String, dateReception: Long, maintenant: Long, idDuSignalement: Long? = null) {
        courant.value = EnCours(adresse, dateReception, maintenant, idDuSignalement)
    }

    fun terminer() {
        courant.value = null
    }
}
