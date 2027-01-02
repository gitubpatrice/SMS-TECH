package com.filestech.sms.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.domain.repository.ContactRepository

/**
 * 2027-01-02 (demande d'un utilisateur) — le carnet d'adresses où chercher la photo d'un contact, posé une fois par
 * `MainActivity`. `null` hors de l'application (aperçus, tests) : les avatars restent des initiales.
 */
internal val LocalCarnet = staticCompositionLocalOf<ContactRepository?> { null }

/**
 * 2027-01-02 — « Afficher les avatars » (Réglages → Conversations), posé par `MainActivity`. La liste, la recherche et
 * le Coffre retirent l'avatar entier ; « Transférer » et « Nouveau message », qui gardent les initiales, ne montrent
 * alors aucune photo : cf. [Avatar].
 */
internal val LocalPhotosDesAvatars = staticCompositionLocalOf { true }

/**
 * L'adresse de la photo que le carnet du téléphone donne au contact de [numero] ; `null` sans photo, sans contact ou
 * sans accès aux contacts.
 *
 * La recherche se fait ligne par ligne, quand l'avatar paraît, et non pour toute la liste à la fois : une liste de
 * plusieurs centaines de conversations ne coûte que ses lignes visibles. Une photo déjà connue est là dès la première
 * image. Elle est redemandée quand le carnet a changé (`ContactRepository.revision`), et l'ancienne reste affichée en
 * attendant : pas de clignotement au retour dans l'application.
 */
@Composable
internal fun photoDuContact(numero: String?): String? {
    val carnet = LocalCarnet.current
    if (carnet == null || numero.isNullOrBlank()) return null
    val revision by carnet.revision.collectAsStateWithLifecycle()
    var photo by remember(carnet, numero) { mutableStateOf(carnet.photoConnue(numero)) }
    LaunchedEffect(carnet, numero, revision) {
        photo = runCatchingCancellable { carnet.lookupByPhone(numero)?.photoUri }.getOrNull()
    }
    return photo
}
