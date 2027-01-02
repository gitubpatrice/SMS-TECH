package com.filestech.sms.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 2027-01-02 (demande d'un utilisateur) — la ligne sous une bulle donne-t-elle la date avec l'heure
 * (`Appearance.showMessageDate`) ? Posé par [SmsTechTheme], comme [LocalMessageTextFactor] : les trois bulles (texte,
 * photo, vocal) le lisent sans qu'un paramètre de plus les traverse. `false` hors thème (aperçus, tests).
 */
internal val LocalDateDesMessages = staticCompositionLocalOf { false }
