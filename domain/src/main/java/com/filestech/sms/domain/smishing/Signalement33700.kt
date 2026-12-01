package com.filestech.sms.domain.smishing

import com.filestech.sms.domain.model.Message
import java.util.Calendar
import java.util.TimeZone

/**
 * 2026-12-01 — **signaler un SMS indésirable au 33700**, le service des opérateurs français contre les SMS indésirables,
 * géré par l'AF2M. Décidé par Patrice : « un bouton direct pour envoyer au 33700 en France ». La CNIL le dit « ouvert
 * aux clients de tous les opérateurs », gratuit chez Bouygues Telecom, Orange France et SFR, au prix d'un SMS ailleurs :
 * aucun texte de l'application ne le dit donc gratuit.
 *
 * # Le protocole
 *
 * On transfère le SMS au 33700 ; un robot répond en demandant le numéro de l'expéditeur, puis (depuis 2023) la date de
 * réception au format `JJMM` (`2604` pour le 26 avril) et l'heure au format `HHMM` (`1210` pour 12 h 10). Chaque
 * réponse est un SMS. Sources : Wikipédia (« 33700 »), Alloforfait ; le texte exact des questions n'est publié sur
 * aucune page officielle, d'où des réponses PRÊTES que l'utilisateur envoie lui-même quand on les lui demande, plutôt
 * qu'un envoi automatique qui devinerait l'ordre des questions.
 *
 * # Qui peut l'utiliser
 *
 * Une SIM FRANÇAISE ([simFrancaise]) : le numéro court est traité par le centre SMS de l'opérateur de la SIM. Il marche
 * donc à l'étranger avec une SIM française (« dans la mesure où l'opérateur français sert l'utilisateur », Wikipédia), et
 * pas en France avec une SIM étrangère. C'est la différence avec les numéros d'urgence, que choisit le pays du RÉSEAU.
 *
 * **Outre-mer compris** (Patrice, 2026-12-01, sur ma recommandation). Une SIM d'outre-mer ne se dit pas `fr` : Android
 * tire le pays de l'indicatif mobile de la SIM (`MccTable`, relu dans les sources d'Android) — 340 → `gp` (Antilles et
 * Guyane), 647 → `re` (La Réunion et Mayotte), 742 → `gf`, 308 → `pm`. Que leurs opérateurs acheminent le 33700 n'a pu
 * être vérifié nulle part. S'ils ne le font pas, le refus vient du réseau APRÈS l'envoi : le SMS de signalement passe en
 * échec (bulle rouge dans le fil du 33700) et les réponses prêtes ne sont plus proposées. Avant l'envoi, Android
 * lui-même peut demander une confirmation de frais : ses règles de numéros courts (`sms_short_codes.xml`) classent le
 * 33700 comme gratuit pour `fr` seulement, et comme numéro court ordinaire ailleurs (outre-mer, itinérance). `mq`,
 * `yt`, `mf` et `bl` sont là si un téléphone déduit le pays plus finement. Restent dehors la Nouvelle-Calédonie, la
 * Polynésie et Wallis-et-Futuna (`nc`, `pf`, `wf`), qui ont leurs propres opérateurs, et Monaco.
 */
object Signalement33700 {

    /** Le numéro court du service. */
    const val NUMERO: String = "33700"

    /** Les pays de SIM (`simCountryIso`, en minuscules) qui joignent le 33700 : la métropole et l'outre-mer. */
    val PAYS_DE_SIM: Set<String> = setOf("fr", "gp", "mq", "gf", "mf", "bl", "re", "yt", "pm")

    /** La SIM de ce pays joint-elle le 33700 ? `null` (pays illisible) : non. */
    fun simFrancaise(pays: String?): Boolean = pays?.trim()?.lowercase() in PAYS_DE_SIM

    /**
     * Le message peut-il être signalé ? Un SMS REÇU qui porte un texte et un expéditeur, arrivé sur une SIM française,
     * hors du Coffre et hors de la session leurre (où rien ne sort de l'application), et pas dans la conversation du
     * 33700 lui-même.
     */
    fun proposable(
        message: Message,
        simFrancaise: Boolean,
        auCoffre: Boolean,
        sessionLeurre: Boolean,
    ): Boolean =
        simFrancaise &&
            !auCoffre &&
            !sessionLeurre &&
            message.isIncoming &&
            message.type == Message.Type.SMS &&
            message.body.isNotBlank() &&
            message.address.isNotBlank() &&
            !estLe33700(message.address)

    /** L'adresse est-elle celle du 33700 ? Espaces et séparateurs ignorés. */
    fun estLe33700(adresse: String): Boolean = adresse.filter { it.isLetterOrDigit() } == NUMERO

    /**
     * Le numéro de l'expéditeur tel que le 33700 l'attend : la forme nationale à dix chiffres pour un numéro français,
     * de métropole (`+33 6 12 34 56 78` → `0612345678`) ou d'outre-mer (`+262 692 12 34 56` → `0692123456`, de même
     * pour +590, +594 et +596), les chiffres seuls pour un autre numéro, et le nom tel quel pour un expéditeur
     * alphanumérique (« AMELI »), qui n'a pas de numéro.
     */
    fun numeroDeLExpediteur(adresse: String): String {
        val brut = adresse.trim()
        val chiffres = brut.filter { it.isDigit() }
        val estUnNumero = chiffres.isNotEmpty() && brut.all { it.isDigit() || it in SEPARATEURS }
        if (!estUnNumero) return brut
        val international = when {
            brut.startsWith("+") -> chiffres
            brut.startsWith("00") -> chiffres.drop(2)
            else -> return chiffres
        }
        val indicatif = INDICATIFS_FRANCAIS.firstOrNull { international.startsWith(it) }
        return when {
            indicatif != null && international.length == indicatif.length + CHIFFRES_APRES_LE_ZERO ->
                "0" + international.drop(indicatif.length)
            else -> "+$international"
        }
    }

    /** Métropole, puis La Réunion et Mayotte, Guadeloupe (et Saint-Martin, Saint-Barthélemy), Guyane, Martinique. */
    private val INDICATIFS_FRANCAIS = listOf("33", "262", "590", "594", "596")

    /** Un numéro français national : un zéro, puis neuf chiffres. */
    private const val CHIFFRES_APRES_LE_ZERO = 9

    /** Les trois réponses prêtes : numéro de l'expéditeur, date `JJMM` et heure `HHMM` de réception. */
    data class Reponses(val numero: String, val date: String, val heure: String)

    /** [dateReception] en millisecondes, lue dans le [fuseau] du téléphone : c'est l'heure que l'utilisateur a vue. */
    fun reponses(adresse: String, dateReception: Long, fuseau: TimeZone): Reponses {
        val c = Calendar.getInstance(fuseau).apply { timeInMillis = dateReception }
        fun deux(n: Int) = n.toString().padStart(2, '0')
        return Reponses(
            numero = numeroDeLExpediteur(adresse),
            date = deux(c.get(Calendar.DAY_OF_MONTH)) + deux(c.get(Calendar.MONTH) + 1),
            heure = deux(c.get(Calendar.HOUR_OF_DAY)) + deux(c.get(Calendar.MINUTE)),
        )
    }

    /** Une réponse prête n'est plus proposée au-delà : le signalement est terminé ou abandonné. */
    const val DUREE_DES_REPONSES_MS: Long = 24L * 60 * 60 * 1000

    /**
     * Espace, espace insécable, fine insécable, et la ponctuation d'un numéro écrit à la main. Lu aussi par
     * [NouveauNumero.estUnNumeroDeTelephone] : un numéro s'écrit de la même façon pour les deux.
     */
    internal const val SEPARATEURS = " +-.()/\u00A0\u202F"
}
