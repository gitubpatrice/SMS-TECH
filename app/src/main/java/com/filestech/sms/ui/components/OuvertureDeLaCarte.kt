package com.filestech.sms.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import timber.log.Timber

/**
 * 2027-01-02 — l'intention qui montre [adresse] dans l'application de cartes du téléphone : `geo:0,0?q=…`, le format
 * que toutes comprennent (Google Maps, Organic Maps, OsmAnd…). Aucune permission, et aucun repli vers un site :
 * l'adresse n'est remise qu'à l'application choisie par l'utilisateur, au moment où il touche le lien.
 */
internal fun intentionDeCarte(adresse: String): Intent =
    Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(adresse)))

/** Ouvre la carte sur [adresse] ; `false` si aucune application ne s'en charge, à l'appelant de le dire. */
internal fun ouvrirLaCarte(context: Context, adresse: String): Boolean =
    runCatching { context.startActivity(intentionDeCarte(adresse)) }
        // Jamais l'adresse dans le journal : elle vient d'un message.
        .onFailure { Timber.w("Carte non ouverte : %s", it.javaClass.simpleName) }
        .isSuccess
