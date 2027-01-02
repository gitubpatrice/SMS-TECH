package com.filestech.sms.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * 2027-01-02 (demande d'un utilisateur) — l'avatar montre la photo du contact : après la photo choisie pour la
 * conversation, avant les initiales, jamais pour un groupe. Jugé sur les PIXELS : une image absente ne laisse aucune
 * trace dans l'arbre de sémantique.
 */
class PhotoDuContactTest {

    @get:Rule val compose = createComposeRule()

    private val dossier = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir

    private fun image(nom: String, couleur: Int): String {
        val fichier = File(dossier, "photo-du-contact-$nom.png")
        fichier.outputStream().use { sortie ->
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(couleur) }
                .compress(Bitmap.CompressFormat.PNG, 100, sortie)
        }
        return Uri.fromFile(fichier).toString()
    }

    private val rouge by lazy { image("rouge", android.graphics.Color.RED) }
    private val vert by lazy { image("vert", android.graphics.Color.GREEN) }

    private class Carnet(@Volatile var photo: String?) : ContactRepository {
        override val revision = MutableStateFlow(0)
        override suspend fun listAll(): List<Contact> = emptyList()

        /** Une image arrive après `waitForIdle` : « aucune photo » se juge sur l'absence de recherche. */
        @Volatile var recherches = 0
        override suspend fun lookupByPhone(rawPhone: String): Contact? {
            recherches++
            return Contact(1L, NOM, emptyList(), photoUri = photo)
        }
    }

    private fun conversation(vararg numeros: String, avatar: String? = null) = Conversation(
        id = 1L,
        threadId = null,
        addresses = numeros.map { PhoneAddress.of(it) },
        displayName = NOM,
        lastMessageAt = 1_700_000_000_000L,
        lastMessagePreview = "ok",
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
        avatarUri = avatar,
    )

    private fun afficher(carnet: ContactRepository?, conversation: Conversation, avatars: Boolean = true) {
        compose.setContent {
            CompositionLocalProvider(LocalCarnet provides carnet) {
                Box(Modifier.testTag(LIGNE)) {
                    ConversationRow(conversation = conversation, onClick = {}, showAvatars = avatars)
                }
            }
        }
    }

    /** La couleur est quelque part dans la ligne : l'avatar est le seul élément qui puisse être rouge ou vert pur. */
    private fun montre(couleur: Color): Boolean {
        val pixels = compose.onNodeWithTag(LIGNE).captureToImage().toPixelMap()
        // L'avatar est au début de la ligne : inutile de parcourir toute sa largeur, ni chaque pixel.
        val largeur = minOf(pixels.width, pixels.height * 2)
        return (0 until pixels.height step PAS).any { y -> (0 until largeur step PAS).any { x -> pixels[x, y] == couleur } }
    }

    private fun attendre(couleur: Color) = compose.waitUntil(5_000) { montre(couleur) }

    private fun initiales(n: Int) = compose.onAllNodesWithText(INITIALES).assertCountEquals(n)

    @Test
    fun laPhotoDuContactRemplaceSesInitiales() {
        afficher(Carnet(rouge), conversation(NUMERO))
        attendre(Color.Red)
        initiales(0)
    }

    @Test
    fun laPhotoChoisiePasseAvantCelleDuContact() {
        afficher(Carnet(rouge), conversation(NUMERO, avatar = vert))
        attendre(Color.Green)
        assertThat(montre(Color.Red)).isFalse()
    }

    @Test
    fun sansPhotoOuSansContactLesInitialesRestent() {
        afficher(Carnet(photo = null), conversation(NUMERO))
        compose.waitForIdle()
        initiales(1)
    }

    @Test
    fun unePhotoIllisibleRendLesInitiales() {
        val absente = Uri.fromFile(File(dossier, "photo-qui-n-existe-pas.png")).toString()
        afficher(Carnet(absente), conversation(NUMERO))
        compose.waitUntil(5_000) { compose.onAllNodesWithText(INITIALES).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun unePhotoChoisieIllisible_rendCelleDuContact() {
        val absente = Uri.fromFile(File(dossier, "photo-qui-n-existe-pas.png")).toString()
        afficher(Carnet(rouge), conversation(NUMERO, avatar = absente))
        attendre(Color.Red)
    }

    @Test
    fun unGroupeGardeSonIcone() {
        val carnet = Carnet(rouge)
        afficher(carnet, conversation(NUMERO, "+33600000099"))
        compose.waitForIdle()
        assertThat(carnet.recherches).isEqualTo(0)
        initiales(0)
    }

    @Test
    fun laPhotoSuitLeCarnet() {
        val carnet = Carnet(rouge)
        afficher(carnet, conversation(NUMERO))
        attendre(Color.Red)
        carnet.photo = vert
        carnet.revision.value++
        attendre(Color.Green)
    }

    @Test
    fun avatarsMasquesAucunePhoto() {
        val carnet = Carnet(rouge)
        afficher(carnet, conversation(NUMERO), avatars = false)
        compose.waitForIdle()
        assertThat(carnet.recherches).isEqualTo(0)
    }

    /** « Transférer » et « Nouveau message » gardent l'avatar : des initiales, ni photo choisie ni photo du contact. */
    @Test
    fun avatarsMasques_lAvatarRestantNeMontreQueDesInitiales() {
        val carnet = Carnet(rouge)
        compose.setContent {
            CompositionLocalProvider(LocalCarnet provides carnet, LocalPhotosDesAvatars provides false) {
                Avatar(label = NOM, customUri = vert, numero = NUMERO)
            }
        }
        compose.waitForIdle()
        initiales(1)
        assertThat(carnet.recherches).isEqualTo(0)
    }

    private companion object {
        const val NUMERO = "+33612345678"
        const val NOM = "Zoé Martin"
        const val INITIALES = "ZM"
        const val LIGNE = "ligne"
        const val PAS = 6
    }
}
