package com.filestech.sms.system.settings

import android.content.Context
import com.filestech.sms.R
import com.filestech.sms.domain.settings.ReponsesRapides

/**
 * 2026-12-06 — les **réponses rapides** proposées : celles de l'utilisateur ([reglage], déjà rangées par
 * [ReponsesRapides]), ou à défaut celles de l'application, dans la langue de l'application. Une seule source pour le
 * composeur, la notification et la boîte de dialogue des réglages.
 *
 * [context] est celui de l'application : la langue par application s'applique au processus (cf. le nom de repli
 * d'une pièce jointe dans `ThreadViewModel`), il rend donc la langue choisie.
 */
fun phrasesDeReponse(context: Context, reglage: List<String>?): List<String> =
    reglage ?: PHRASES_PAR_DEFAUT.map { context.getString(it) }

private val PHRASES_PAR_DEFAUT = listOf(
    R.string.quick_reply_default_1,
    R.string.quick_reply_default_2,
    R.string.quick_reply_default_3,
    R.string.quick_reply_default_4,
)
