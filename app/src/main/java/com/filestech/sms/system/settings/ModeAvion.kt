package com.filestech.sms.system.settings

import android.content.Context
import android.provider.Settings

/**
 * 2026-12-03 — **le mode avion se dit.** Un utilisateur dont chaque SMS échouait (courriel du 3-12) avait mis son
 * téléphone en mode avion sans s'en rendre compte ; l'appli ne disait que « impossible d'envoyer ».
 *
 * Le réglage d'Android est lu au moment de l'échec, pas le code d'erreur : selon le fabricant, un envoi refusé en
 * mode avion rend `RESULT_ERROR_RADIO_OFF` ou un échec générique. Avec les appels Wi-Fi, un SMS peut partir en
 * mode avion : il n'échoue pas, et rien n'est à dire. Illisible : `false`, et l'appelant garde son texte d'avant.
 *
 * 2026-12-04 — sorti d'`OutgoingFailureNotifier` : l'échec d'une alerte d'urgence et celui de « Je vais bien » le
 * disent aussi.
 */
fun modeAvionActif(contexte: Context): Boolean = runCatching {
    Settings.Global.getInt(contexte.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
}.getOrDefault(false)
