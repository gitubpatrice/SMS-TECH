package com.filestech.sms.data.contacts

import com.filestech.sms.core.ext.normalizePhone

/**
 * 2026-12-11 (courriel : dans un groupe, les numéros remplacent les noms depuis la 1.33.0) — **un numéro reçu sans
 * « + » se cherche aussi avec.**
 *
 * Les captures montraient, sous les bulles reçues d'un groupe, des numéros américains écrits sans « + »
 * (`1808…`), chez une utilisatrice en voyage. Android cherche un contact (`PhoneLookup`) en mettant le numéro au
 * format international selon le pays OÙ L'ON EST (`ContactsDatabaseHelper`, AOSP) : hors des États-Unis, `1808…`
 * n'y devient pas `+1808…`, et la comparaison des fins de numéro qui sauve d'ordinaire la mise est coupée sur les
 * appareils réglés en comparaison stricte. Sa réponse le confirme presque : le détail du groupe, qui cherche les
 * mêmes personnes par l'adresse des membres de la conversation, montre leurs noms ; les bulles, qui les cherchent
 * par l'adresse du message, sans « + », montrent les numéros. Rien ne trace la recherche en release.
 *
 * La forme `+` + chiffres, elle, ne dépend d'aucun pays : si le numéro brut ne trouve rien, on cherche celle-là.
 * Seulement pour une forme qui ne peut guère être autre chose qu'un numéro international privé de son « + » :
 * 11 à 15 chiffres (E.164 en compte 15 au plus), sans 0 initial (préfixe national ou international dans la plupart
 * des pays), sans `*` ni `#`. Un numéro national de 11 chiffres sans 0 existe (mobiles chinois, `138…`) : il trouve
 * son contact dès la première recherche, faite dans son pays, et la seconde ne trouverait qu'un contact portant
 * exactement les mêmes chiffres derrière `+` (relecture GPT : `138 5234 5678` inconnu, contact `+1 385 234 5678`).
 * Une coïncidence de dix chiffres, de l'ordre d'une chance sur un milliard par message inconnu ; elle donnerait un
 * nom faux, et un message non effacé par « Bloquer les inconnus ». Écarter la seconde recherche quand le numéro est
 * valide dans le pays du téléphone l'éviterait, mais casserait le correctif là où un numéro américain en est un :
 * `180…` est un mobile chinois. Choix assumé : la règle simple.
 *
 * Rend `null` quand il n'y a rien à essayer.
 */
internal fun formeInternationale(brut: String): String? {
    val chiffres = brut.trim().normalizePhone()
    val essai = chiffres.length in CHIFFRES_MIN..CHIFFRES_MAX &&
        chiffres.all(Char::isAsciiDigitChar) &&
        !chiffres.startsWith('0')
    return if (essai) "+$chiffres" else null
}

/**
 * 2026-12-11 — cherche [brut], puis sa [formeInternationale] s'il ne trouve rien. La seconde recherche n'a lieu que
 * sur un échec de la première : un numéro qui trouve son contact tel quel le garde.
 */
internal fun <T : Any> chercherAvecRepli(brut: String, chercher: (String) -> T?): T? =
    chercher(brut) ?: formeInternationale(brut)?.let(chercher)

private const val CHIFFRES_MIN = 11
private const val CHIFFRES_MAX = 15

/** `isDigit` accepte aussi les chiffres arabes ou devanagari, que le fournisseur de contacts ne compare pas. */
private fun Char.isAsciiDigitChar(): Boolean = this in '0'..'9'
