package com.filestech.sms.ui.screens.thread

import android.graphics.BitmapFactory
import java.io.File

/**
 * 2026-12-09 (1.34.0, courriel de Jim) — **ce téléphone sait-il lire cette image ?** Seul l'en-tête est lu
 * (`inJustDecodeBounds`) : aucune image n'est décodée, rien n'est alloué.
 *
 * Faux pour un format que le décodeur d'Android de ce téléphone ne connaît pas, et pour un fichier abîmé.
 * Sert à dire POURQUOI une photo n'a pas pu être réduite au plafond MMS : illisible, ou lisible mais trop lourde.
 */
internal fun enTeteDImageLisible(fichier: File): Boolean {
    val bornes = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(fichier.absolutePath, bornes) }
    return bornes.outWidth > 0 && bornes.outHeight > 0
}
