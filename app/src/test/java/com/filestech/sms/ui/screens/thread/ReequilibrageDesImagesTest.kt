package com.filestech.sms.ui.screens.thread

import com.filestech.sms.ui.screens.thread.ThreadViewModel.PendingAttachment
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * 2026-12-06 — **le rééquilibrage des images ne touche pas un envoi commencé** (relecture GPT) : ajouter une image
 * recompresse celles en attente à leur nouvelle part du plafond MMS, et la compression SUPPRIME le fichier d'origine.
 * Une image arrivée pendant le décompte « Annuler l'envoi » effaçait ainsi la photo du MMS en partance.
 *
 * Le compresseur de test fait ce que fait `ThreadViewModel.compressImage` quand il réussit : il écrit une copie
 * réduite à côté, et supprime la source.
 */
class ReequilibrageDesImagesTest {

    @TempDir
    lateinit var dossier: File

    private val compresses = mutableListOf<File>()

    private val compresser: suspend (File, Long) -> File? = { source, part ->
        compresses += source
        File(dossier, source.nameWithoutExtension + "-compressed.jpg").apply {
            writeBytes(ByteArray((part / 2).toInt()))
            source.delete()
        }
    }

    private fun piece(nom: String, mime: String, taille: Int) = PendingAttachment(
        file = File(dossier, nom).apply { writeBytes(ByteArray(taille)) },
        mimeType = mime,
        displayName = nom,
        sizeBytes = taille.toLong(),
    )

    @Test
    fun `l'image d'un envoi commence garde son fichier, les autres prennent leur part`() = runTest {
        val enPartance = piece("partance.jpg", "image/jpeg", 200_000)
        val enAttente = piece("attente.jpg", "image/jpeg", 200_000)

        val remplacees = reequilibrerLesImages(
            enAttente = listOf(enPartance, enAttente),
            enVol = setOf(enPartance),
            part = PART,
            compresser = compresser,
        )

        assertThat(enPartance.file.exists()).isTrue()
        assertThat(compresses).containsExactly(enAttente.file)
        assertThat(remplacees.keys).containsExactly(enAttente)
        assertThat(remplacees.getValue(enAttente).sizeBytes).isAtMost(PART)
    }

    @Test
    fun `sous sa part, autre chose qu'une image, ou compression en echec - rien ne change`() = runTest {
        val petite = piece("petite.jpg", "image/jpeg", 50_000)
        val document = piece("doc.pdf", "application/pdf", 200_000)
        val rebelle = piece("rebelle.jpg", "image/jpeg", 200_000)
        val echoue: suspend (File, Long) -> File? = { source, part ->
            if (source == rebelle.file) null else compresser(source, part)
        }

        val remplacees = reequilibrerLesImages(listOf(petite, document, rebelle), emptySet(), PART, echoue)

        assertThat(remplacees).isEmpty()
        assertThat(compresses).isEmpty()
        assertThat(listOf(petite, document, rebelle).all { it.file.exists() }).isTrue()
    }

    private companion object {
        const val PART = 100_000L
    }
}
