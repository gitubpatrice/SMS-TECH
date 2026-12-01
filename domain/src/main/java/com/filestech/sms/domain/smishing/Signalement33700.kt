package com.filestech.sms.domain.smishing

import com.filestech.sms.domain.model.Message
import java.util.Calendar
import java.util.TimeZone

/**
 * 2026-12-01 — **signaler un SMS indésirable au 33700**, le service gratuit des opérateurs français (Orange, SFR,
 * Bouygues Telecom, Free et les opérateurs virtuels), géré par l'AF2M. Décidé par Patrice : « un bouton direct pour
 * envoyer au 33700 en France ».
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
 * Une SIM FRANÇAISE ([PAYS]) : le numéro court est traité par le centre SMS de l'opérateur de la SIM. Il marche donc à
 * l'étranger avec une SIM française (« dans la mesure où l'opérateur français sert l'utilisateur », Wikipédia), et pas
 * en France avec une SIM étrangère. C'est la différence avec les numéros d'urgence, que choisit le pays du RÉSEAU.
 * Les départements d'outre-mer ne sont pas inclus : rien n'a été vérifié pour eux.
 */
object Signalement33700 {

    /** Le numéro court du service. */
    const val NUMERO: String = "33700"

    /** Le pays de SIM (`simCountryIso`, en minuscules) qui joint le 33700. */
    const val PAYS: String = "fr"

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
     * Le numéro de l'expéditeur tel que le 33700 l'attend : la forme nationale à dix chiffres pour un numéro français
     * (`+33 6 12 34 56 78` → `0612345678`), les chiffres seuls pour un autre numéro, et le nom tel quel pour un
     * expéditeur alphanumérique (« AMELI »), qui n'a pas de numéro.
     */
    fun numeroDeLExpediteur(adresse: String): String {
        val brut = adresse.trim()
        val chiffres = brut.filter { it.isDigit() }
        val estUnNumero = chiffres.isNotEmpty() && brut.all { it.isDigit() || it in SEPARATEURS }
        if (!estUnNumero) return brut
        return when {
            brut.startsWith("+33") && chiffres.length == LONGUEUR_FR_INTERNATIONALE -> "0" + chiffres.drop(2)
            brut.startsWith("0033") && chiffres.length == LONGUEUR_FR_INTERNATIONALE + 2 -> "0" + chiffres.drop(4)
            brut.startsWith("+") -> "+$chiffres"
            else -> chiffres
        }
    }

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

    /** Espace, espace insécable, fine insécable, et la ponctuation d'un numéro écrit à la main. */
    private const val SEPARATEURS = " +-.()/\u00A0\u202F"

    /** `+33` suivi des neuf chiffres d'un numéro français : onze chiffres. */
    private const val LONGUEUR_FR_INTERNATIONALE = 11
}
