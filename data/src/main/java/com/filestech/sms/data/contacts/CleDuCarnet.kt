package com.filestech.sms.data.contacts

import com.filestech.sms.core.ext.normalizePhone

/**
 * 2027-01-02 — **sous quelle clé [ContactsReader] retient ce qu'il sait de [rawPhone].** Un numéro : ses chiffres. Un
 * expéditeur à lettres (« PayPal », « SFR 123 ») : son nom entier. Les chiffres seuls rangeaient « SFR 123 » avec le
 * numéro 123 : le contact de l'un donnait son nom, et désormais sa photo, à l'autre. Tous les noms sans chiffre
 * partageaient aussi la clé vide ; sans effet constaté, Android ne trouvant aucun contact pour eux (mesuré, API 34).
 * Même bascule sur la présence d'une lettre que `blockKey`.
 */
internal fun cleDuCarnet(rawPhone: String): String =
    if (rawPhone.any(Char::isLetter)) rawPhone.trim().lowercase() else rawPhone.normalizePhone()

/**
 * 2027-01-02 — l'adresse [uri] d'une photo, pour qu'elle change avec la photo : l'image déjà chargée est retenue sous
 * cette adresse. Android le garantit pour une grande photo (`display_photo/<numéro>`, neuf à chaque fois), pas pour un
 * contact qui n'a qu'une vignette (`contacts/<id>/photo`) ; le nombre de [changements] du carnet y est alors ajouté,
 * en fragment, que le fournisseur ne lit pas.
 */
internal fun daterLaPhoto(uri: String, changements: Int): String =
    if (uri.endsWith("/photo")) "$uri#$changements" else uri
