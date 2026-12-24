package com.filestech.sms.settings

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.domain.settings.NotificationStyle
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
 * 2026-12-24 — le style « Bannière seule » (`BANNER`) a été retiré. Qui l'avait choisi doit rester au silence : retomber
 * sur la valeur par défaut ferait sonner son téléphone.
 *
 * ⚠️ JUnit 4 exécuté par le moteur *vintage* : corps en bloc, jamais `fun f() = runBlocking {…}`
 * (cf. [SettingsHydrationTest]).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class StyleDeNotificationPersistanceTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val porteeMagasin = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val magasin by lazy { magasinDeTest(dossier, porteeMagasin) }

    @After
    fun fermeLeMagasin() {
        porteeMagasin.cancel()
    }

    @Test
    fun banniereSeuleSeLitSilencieux() {
        verifie(enregistre = "BANNER", attendu = NotificationStyle.SILENT)
    }

    @Test
    fun lesStylesGardesSeLisentTelsQuels() {
        verifie(enregistre = "SILENT", attendu = NotificationStyle.SILENT)
        verifie(enregistre = "HEADS_UP", attendu = NotificationStyle.HEADS_UP)
    }

    @Test
    fun sansChoixOuNomInconnuLeStyleParDefaut() {
        verifie(enregistre = null, attendu = NotificationStyle.HEADS_UP)
        verifie(enregistre = "INCONNU", attendu = NotificationStyle.HEADS_UP)
    }

    /** Changer un AUTRE réglage réécrit tous les réglages : l'ancien nom doit alors devenir le nouveau. */
    @Test
    fun uneEcritureRemplaceLAncienNom() {
        runBlocking {
            val portee = CoroutineScope(Dispatchers.Unconfined)
            try {
                magasin.edit { it[STYLE] = "BANNER" }
                SettingsRepository(magasin, portee)
                    .update { it.copy(notifications = it.notifications.copy(deleteAction = true)) }

                assertThat(magasin.data.first()[STYLE]).isEqualTo("SILENT")
            } finally {
                portee.cancel()
            }
        }
    }

    private fun verifie(enregistre: String?, attendu: NotificationStyle) {
        runBlocking {
            val portee = CoroutineScope(Dispatchers.Unconfined)
            try {
                magasin.edit { if (enregistre == null) it.remove(STYLE) else it[STYLE] = enregistre }
                assertThat(SettingsRepository(magasin, portee).flow.first().notifications.style).isEqualTo(attendu)
            } finally {
                portee.cancel()
            }
        }
    }

    private companion object {
        /** La clé telle qu'elle est écrite sur le disque. */
        val STYLE = stringPreferencesKey("notif.style")
    }
}
