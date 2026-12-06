package com.filestech.sms.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

/**
 * Champ de saisie d'un secret — code de l'application, PIN du coffre, phrase d'une sauvegarde.
 *
 * 2026-12-06 — Compose 1.13 déprécie `PasswordVisualTransformation` : les champs de secrets passent
 * à [OutlinedSecureTextField], réglé ici pour faire exactement ce que faisaient les anciens.
 *
 *  - **Aucun caractère en clair**, pas même le dernier tapé : `TextObfuscationMode.Hidden`. Le
 *    réglage par défaut du composant, `System`, suit l'option Android « Afficher les mots de passe »
 *    et montre un instant chaque caractère tapé — l'ancien masque ne le faisait jamais. [enClair]
 *    affiche le texte, sur demande de l'utilisateur seulement (l'œil des phrases de sauvegarde).
 *  - **Ni copier ni couper**, et TalkBack l'annonce comme un mot de passe : le composant s'en charge.
 *  - **Des points pour l'accessibilité aussi.** Le texte qu'un service d'accessibilité lit est celui
 *    que le champ déclare « éditable ». L'ancien champ y mettait les points ; le champ sécurisé de
 *    Compose 1.13 y met le texte EN CLAIR (mesuré sur l'émulateur API 34 : « 4821 » contre « •••• »).
 *    Une application malveillante à qui l'on a accordé l'accessibilité — le vecteur classique des
 *    chevaux de Troie bancaires sur Android — lirait le code. [masquePourLAccessibilite] le remplace
 *    par des points : posé en tête de la chaîne de modificateurs, sur le même nœud que le champ, il
 *    est appliqué après lui et l'emporte.
 *  - [filtre] : ce que l'ancien `onValueChange` refusait ou coupait (longueur, chiffres).
 *  - [onSaisie] : ce que l'ancien `onValueChange` faisait en plus (retirer un message d'erreur).
 *    Appelé seulement quand l'UTILISATEUR change le texte : vider le champ après une tentative ne
 *    l'appelle pas, sans quoi le message d'une tentative refusée pourrait s'effacer de lui-même.
 *
 * ⚠️ L'état se crée par `remember { TextFieldState() }`, JAMAIS par `rememberTextFieldState()` :
 * celui-ci est « saveable », il écrirait le secret dans l'état sauvegardé de l'activité, que le
 * système garde hors de l'application. Les anciens champs (`remember { mutableStateOf("") }`) ne
 * le faisaient pas.
 */
@Composable
internal fun ChampSecret(
    etat: TextFieldState,
    label: String,
    clavier: KeyboardType,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    enClair: Boolean = false,
    filtre: InputTransformation? = null,
    onSaisie: (() -> Unit)? = null,
    imeAction: ImeAction = ImeAction.Unspecified,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val saisie by rememberUpdatedState(onSaisie)
    val transformation = remember(filtre) {
        val apresSaisie = InputTransformation { if (changes.changeCount > 0) saisie?.invoke() }
        filtre?.then(apresSaisie) ?: apresSaisie
    }
    val action by rememberUpdatedState(onAction)
    OutlinedSecureTextField(
        state = etat,
        modifier = (if (enClair) Modifier else Modifier.masquePourLAccessibilite(etat)).then(modifier),
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = trailingIcon,
        supportingText = supportingText,
        isError = isError,
        inputTransformation = transformation,
        textObfuscationMode = if (enClair) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        textObfuscationCharacter = MASQUE,
        keyboardOptions = KeyboardOptions(keyboardType = clavier, imeAction = imeAction, autoCorrectEnabled = false),
        // `null` garde le geste par défaut de la touche (passer au champ suivant, fermer le clavier).
        onKeyboardAction = if (onAction == null) null else KeyboardActionHandler { action?.invoke() },
    )
}

/** Le texte « éditable » que lit l'accessibilité : un point par caractère, comme l'ancien champ. */
private fun Modifier.masquePourLAccessibilite(etat: TextFieldState): Modifier = semantics {
    editableText = AnnotatedString(MASQUE.toString().repeat(etat.text.length))
}

/** Le caractère de masquage, le même à l'écran et pour l'accessibilité (celui de Material 3 par défaut). */
private const val MASQUE = '•'

/** Refuse toute saisie qui laisserait autre chose que des chiffres dans le champ. */
internal object ChiffresSeulement : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!asCharSequence().all { it.isDigit() }) revertAllChanges()
    }
}

/**
 * Le secret saisi, copié dans un `CharArray` que l'appelant effacera, sans créer de `String` de
 * plus. Le champ, lui, en crée une à chaque frappe (`TextFieldBuffer.toTextFieldCharSequence`),
 * comme l'ancien `String` du `value` : la limite acceptée en v1.13.0 (audit NEW-2) reste la même.
 */
internal fun TextFieldState.copierLeSecret(): CharArray {
    val texte = text
    return CharArray(texte.length) { texte[it] }
}

/**
 * Vide le champ ET son historique « annuler » : les modifications faites par le code y entrent aussi,
 * et le secret effacé y resterait, récupérable par Ctrl+Z sur un clavier physique.
 */
internal fun TextFieldState.effacerLeSecret() {
    clearText()
    undoState.clearHistory()
}
