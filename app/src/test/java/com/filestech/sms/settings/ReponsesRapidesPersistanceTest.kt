package com.filestech.sms.settings

import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.testing.magasinDeTest
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 2026-12-06 — les **réponses rapides** sur le disque, par le vrai [SettingsRepository]. Trois états à ne pas
 * confondre : la liste de l'utilisateur (relue dans son ordre), une liste qu'il a VIDÉE (relue vide, pas remplacée
 * par les phrases de l'application), et « Rétablir » (`null` : la clé disparaît, les phrases de l'application
 * reviennent, dans la langue du moment).
 *
 * ⚠️ JUnit 4 exécuté par le moteur *vintage* : corps en bloc, jamais `fun f() = runBlocking {…}`
 * (cf. [SettingsHydrationTest]).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ReponsesRapidesPersistanceTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val porteeMagasin = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val magasin by lazy { magasinDeTest(dossier, porteeMagasin) }

    @After
    fun fermeLeMagasin() {
        porteeMagasin.cancel()
    }

    private fun relues(portee: CoroutineScope) = runBlocking {
        SettingsRepository(magasin, portee).flow.first().sending.quickReplies
    }

    private fun ecrire(portee: CoroutineScope, phrases: List<String>?) = runBlocking {
        SettingsRepository(magasin, portee).update { it.copy(sending = it.sending.copy(quickReplies = phrases)) }
    }

    @Test
    fun laListeDeLUtilisateurEstRelueDansSonOrdre() {
        val portee = CoroutineScope(Dispatchers.Unconfined)
        try {
            ecrire(portee, listOf("Je suis en réunion", "OK"))

            assertThat(relues(portee)).containsExactly("Je suis en réunion", "OK").inOrder()
        } finally {
            portee.cancel()
        }
    }

    @Test
    fun uneListeVideeEstRelueVide() {
        val portee = CoroutineScope(Dispatchers.Unconfined)
        try {
            ecrire(portee, emptyList())

            assertThat(runBlocking { magasin.data.first()[PHRASES] }).isEqualTo("")
            assertThat(relues(portee)).isEmpty()
        } finally {
            portee.cancel()
        }
    }

    @Test
    fun retablirRetireLaCle() {
        val portee = CoroutineScope(Dispatchers.Unconfined)
        try {
            ecrire(portee, listOf("OK"))
            ecrire(portee, null)

            assertThat(runBlocking { magasin.data.first()[PHRASES] }).isNull()
            assertThat(relues(portee)).isNull()
        } finally {
            portee.cancel()
        }
    }

    private companion object {
        /** La clé telle qu'elle est écrite sur le disque. */
        val PHRASES = stringPreferencesKey("send.quickReplies")
    }
}
