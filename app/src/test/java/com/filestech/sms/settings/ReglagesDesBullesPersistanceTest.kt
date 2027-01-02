package com.filestech.sms.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.domain.settings.Appearance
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
 * 2027-01-02 — la date à côté de l'heure et la couleur de bulle par défaut, sur le disque : ce que l'on choisit est
 * relu, et revenir au bleu de l'application (`null`) efface bien la couleur d'avant. JUnit 4 par le moteur vintage :
 * corps en bloc.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ReglagesDesBullesPersistanceTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val porteeMagasin = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val magasin by lazy { magasinDeTest(dossier, porteeMagasin) }

    @After
    fun fermeLeMagasin() {
        porteeMagasin.cancel()
    }

    private fun apresEcriture(change: (Appearance) -> Appearance): Appearance = runBlocking {
        val portee = CoroutineScope(Dispatchers.Unconfined)
        try {
            SettingsRepository(magasin, portee).update { it.copy(appearance = change(it.appearance)) }
            SettingsRepository(magasin, portee).flow.first().appearance
        } finally {
            portee.cancel()
        }
    }

    @Test
    fun parDefaut_niDateNiCouleur() {
        val apparence = apresEcriture { it }
        assertThat(apparence.showMessageDate).isFalse()
        assertThat(apparence.defaultBubbleColorArgb).isNull()
    }

    @Test
    fun laDateEtLaCouleurSontRelues() {
        val apparence = apresEcriture { it.copy(showMessageDate = true, defaultBubbleColorArgb = ROUGE) }
        assertThat(apparence.showMessageDate).isTrue()
        assertThat(apparence.defaultBubbleColorArgb).isEqualTo(ROUGE)
    }

    @Test
    fun revenirAuBleuEffaceLaCouleur() {
        apresEcriture { it.copy(defaultBubbleColorArgb = ROUGE) }
        assertThat(apresEcriture { it.copy(defaultBubbleColorArgb = null) }.defaultBubbleColorArgb).isNull()
    }

    private companion object {
        val ROUGE = 0xFFC62828.toInt()
    }
}
