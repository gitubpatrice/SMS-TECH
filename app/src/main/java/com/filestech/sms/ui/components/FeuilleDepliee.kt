package com.filestech.sms.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable

/**
 * État d'une feuille du bas qui s'ouvre en entier, sans palier à mi-hauteur : le comportement de
 * toutes les feuilles de l'appli.
 *
 * Remplace `rememberModalBottomSheetState(skipPartiallyExpanded = true)`, déprécié par Material 3
 * 1.5.0, avec les mêmes positions permises (cachée, dépliée) et la même position de départ
 * (cachée). Le réglage « mi-hauteur déterministe » de la nouvelle API ne joue que sur la position
 * mi-hauteur, absente ici : rien ne change à l'écran.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberFeuilleDepliee(): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
