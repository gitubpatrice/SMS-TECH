package com.filestech.sms.ui.components

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.domain.model.Attachment
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * 2026-11-30 (courriel d'un utilisateur, Fairphone 5) — sur l'écran : le menu ⋮ d'une bulle à pièce jointe propose
 * « Ouvrir avec une autre app », « Partager » et « Enregistrer », une bulle sans pièce jointe ne les propose pas ;
 * les fenêtres de choix et de confirmation du coffre ([FenetresDeSortie]). Et le vrai `FileProvider` de
 * l'application : la pièce jointe qui sort se relit, et se copie entière.
 *
 * Les gestes qui lanceraient une autre application visent une pièce jointe ABSENTE : rien ne s'ouvre par-dessus le
 * test, et l'appel de [SortieDesPiecesJointes.signalerFichierAbsent] prouve que le geste a été exécuté.
 */
class SortieDesPiecesJointesEcranTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dossier: File get() = File(context.filesDir, "mms_attachments")
    private val crees = mutableListOf<File>()

    @After
    fun nettoyer() {
        crees.forEach { it.delete() }
    }

    private fun piece(nom: String, fichier: File) = Attachment(
        id = nom.hashCode().toLong(),
        messageId = 1,
        mimeType = "audio/amr",
        fileName = nom,
        sizeBytes = 2_048,
        localUri = fichier.absolutePath,
        width = null,
        height = null,
        durationMs = null,
    )

    private fun absente(nom: String) = piece(nom, File(dossier, "absente-$nom"))

    private fun ouvrirLeMenu() {
        compose.onNodeWithContentDescription(context.getString(R.string.action_message_actions)).performClick()
    }

    @Test
    fun menuDUneBulleAPieceJointe_proposeLesTroisGestes() {
        var partages = 0
        compose.setContent {
            BubbleMenuTrigger(
                onDelete = {},
                actionsPieceJointe = ActionsPieceJointe(onOuvrirAvec = {}, onPartager = { partages++ }, onEnregistrer = {}),
            )
        }
        ouvrirLeMenu()
        compose.onNodeWithText(context.getString(R.string.image_viewer_open_with)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_save)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_share)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertThat(partages).isEqualTo(1)
    }

    @Test
    fun menuDUneBulleSansPieceJointe_neLesProposePas() {
        compose.setContent { BubbleMenuTrigger(onDelete = {}) }
        ouvrirLeMenu()
        compose.onNodeWithText(context.getString(R.string.action_delete)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_share)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.image_viewer_open_with)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.action_save)).assertDoesNotExist()
    }

    @Test
    fun coffre_laConfirmationAnnuleeNeLaisseRienPartir_puisConfirmeeExecute() {
        var absents = 0
        val sortie = SortieDesPiecesJointes(context, lancerEnregistrement = { _, _ -> }, signalerFichierAbsent = { absents++ })
        sortie.dansLeCoffre = true
        compose.setContent { FenetresDeSortie(sortie) }

        sortie.demander(GesteDeSortie.PARTAGER, listOf(absente("voix.amr")), horodatage = 0)
        compose.onNodeWithText(context.getString(R.string.attachment_vault_leave_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.attachment_vault_leave_title)).assertDoesNotExist()
        assertThat(absents).isEqualTo(0)

        sortie.demander(GesteDeSortie.PARTAGER, listOf(absente("voix.amr")), horodatage = 0)
        compose.onNodeWithText(context.getString(R.string.action_continue)).performClick()
        compose.onNodeWithText(context.getString(R.string.attachment_vault_leave_title)).assertDoesNotExist()
        assertThat(absents).isEqualTo(1)
    }

    @Test
    fun plusieursPiecesJointes_laFenetreDeChoixLesNomme() {
        var absents = 0
        val sortie = SortieDesPiecesJointes(context, lancerEnregistrement = { _, _ -> }, signalerFichierAbsent = { absents++ })
        compose.setContent { FenetresDeSortie(sortie) }

        sortie.demander(GesteDeSortie.OUVRIR_AVEC, listOf(absente("matin.amr"), absente("soir.amr")), horodatage = 0)
        compose.onNodeWithText(context.getString(R.string.attachment_choose_title)).assertIsDisplayed()
        compose.onNodeWithText("matin.amr", substring = true).assertIsDisplayed()
        compose.onNodeWithText("soir.amr", substring = true).assertIsDisplayed().performClick()
        compose.onNodeWithText(context.getString(R.string.attachment_choose_title)).assertDoesNotExist()
        assertThat(absents).isEqualTo(1)
    }

    /** Le chemin réel : `FileProvider` de l'application, borné à `mms_attachments/`. */
    @Test
    fun fileProvider_laPieceJointeSeRelitEtSeCopieEntiere() {
        dossier.mkdirs()
        val contenu = ByteArray(150_000) { (it % 241).toByte() }
        val source = File(dossier, "sortie-test.amr").apply { writeBytes(contenu) }.also { crees += it }
        val vocal = piece("sortie-test.amr", source)

        val uri = checkNotNull(vocal.toShareableUri(context))
        assertThat(uri.authority).isEqualTo("${context.packageName}.fileprovider")
        assertThat(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }).isEqualTo(contenu)

        val destination = File(context.cacheDir, "sortie-copie.amr").also { crees += it }
        assertThat(copierPieceJointe(context, vocal, android.net.Uri.fromFile(destination))).isTrue()
        assertThat(destination.readBytes()).isEqualTo(contenu)
    }
}
