package com.filestech.sms.ui.components

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Curseur de position d'un vocal, piloté de l'extérieur : il suit [progression] (la position du
 * lecteur, de 0 à 1) à chaque composition, et un geste de l'utilisateur ne le déplace pas lui-même —
 * il passe par [onValueChange], qui fait chercher le lecteur, dont la nouvelle position revient
 * ensuite par [progression].
 *
 * Remplace `Slider(value = …)`, déprécié par Material 3 1.5.0, en refaisant ce que faisait cette
 * surcharge : un [SliderState] gardé, dont la valeur est réécrite à chaque composition. La
 * correction proposée par la bibliothèque, `rememberSliderState(value)`, ne lit la valeur qu'à la
 * création de l'état : le curseur resterait figé pendant la lecture.
 */
@Composable
internal fun CurseurDeLecture(
    progression: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val etat = remember { SliderState(value = progression) }
    etat.value = progression
    Slider(
        state = etat,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
    )
}
