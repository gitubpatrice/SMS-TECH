package com.filestech.sms.system.share

import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.AiguillagePartage.Decision
import com.filestech.sms.system.share.IncomingShareHolder.Cible
import com.filestech.sms.system.share.IncomingShareHolder.Pending
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * 2026-11-20 (courriel : « Transférer » n'écrit rien dans la conversation choisie) — **ce qu'AppRoot fait d'un dépôt.**
 *
 * La garde SEC-03 (v1.4.1) effaçait un partage arrivé pendant qu'un fil était ouvert, et les transferts avec. Ce que
 * ces cas fixent : un transfert et le texte d'un lien `sms:` ne sont jamais aiguillés ici.
 *
 * 2026-12-11 (courriel : deux partages perdus, aucun moyen de partager vers un groupe) — un partage venu d'une autre
 * application mène à la LISTE des conversations, d'où qu'il arrive, et n'est plus effacé en chemin : la liste le
 * montre (bandeau), toucher une conversation le lui donne. Seuls l'expiration et la session leurre l'effacent.
 * Sauf « Nouveau message », qui reste ouvert avec le même bandeau (même jour, après l'audit avant release).
 */
class AiguillagePartageTest {

    private val maintenant = 1_800_000_000_000L

    // Les routes telles que les écrit Navigation pour les destinations typées de `Routes.kt`.
    private val liste = "com.filestech.sms.ui.navigation.Conversations?archived={archived}&blocked={blocked}"
    private val fil = "com.filestech.sms.ui.navigation.Thread/{conversationId}"
    private val nouveauMessage = "com.filestech.sms.ui.navigation.Compose?initialAddress={initialAddress}&groupe={groupe}"
    private val medias = "com.filestech.sms.ui.navigation.MediaGallery/{conversationId}"
    private val verrou = "com.filestech.sms.ui.navigation.Lock"

    private fun depot(cible: Cible, ilYaMs: Long = 0L, postedAt: Long = maintenant - ilYaMs) =
        Pending(uris = emptyList(), mimeType = null, text = "Bonjour", postedAt = postedAt, cible = cible)

    private fun decider(pending: Pending?, route: String?, verrouille: Boolean = false, leurre: Boolean = false) =
        AiguillagePartage.decider(pending, route, verrouille, leurre, maintenant)

    @Test
    fun `un transfert lance depuis un fil n'est ni efface ni aiguille`() {
        assertThat(decider(depot(Cible.Conversation(7L)), fil)).isEqualTo(Decision.RIEN)
        assertThat(decider(depot(Cible.EnAttente), fil)).isEqualTo(Decision.RIEN)
        assertThat(decider(depot(Cible.EnAttente), nouveauMessage)).isEqualTo(Decision.RIEN)
        assertThat(decider(depot(Cible.EnAttente), liste)).isEqualTo(Decision.RIEN)
    }

    /**
     * Le défaut du 2026-12-11, cas 2 : partage arrivé pendant qu'un fil était ouvert, effacé sans un mot. Contrôle
     * négatif : la règle SEC-03 rend EFFACER ici, et « Nouveau message » pour la liste.
     */
    @Test
    fun `un partage arrive dans un fil ou les medias ramene a la liste, sans etre efface`() {
        for (route in listOf(fil, medias)) {
            assertThat(decider(depot(Cible.AChoisir), route)).isEqualTo(Decision.REVENIR_A_LA_LISTE)
        }
    }

    /**
     * 2026-12-11 (Patrice, après l'audit) — revenir à la liste dépilait « Nouveau message » et perdait les
     * destinataires déjà choisis : l'écran reste, son bandeau montre le partage. Contrôle négatif : la règle du matin
     * rendait REVENIR_A_LA_LISTE pour cette route, ce cas échoue contre elle.
     */
    @Test
    fun `un partage arrive dans Nouveau message y reste, sans etre efface`() {
        assertThat(decider(depot(Cible.AChoisir), nouveauMessage)).isEqualTo(Decision.RIEN)
        val groupe = "com.filestech.sms.ui.navigation.Compose?initialAddress=&groupe=true"
        assertThat(decider(depot(Cible.AChoisir), groupe)).isEqualTo(Decision.RIEN)
    }

    /** Le bandeau, sur la liste comme dans « Nouveau message » : un partage à choisir, et jamais en session leurre. */
    @Test
    fun `le bandeau ne montre qu'un partage a choisir, hors session leurre`() {
        val ouvert = AppLockManager.LockState.Unlocked
        assertThat(AiguillagePartage.bandeauVisible(depot(Cible.AChoisir), ouvert)).isTrue()
        assertThat(AiguillagePartage.bandeauVisible(depot(Cible.EnAttente), ouvert)).isFalse()
        assertThat(AiguillagePartage.bandeauVisible(depot(Cible.Conversation(7L)), ouvert)).isFalse()
        assertThat(AiguillagePartage.bandeauVisible(null, ouvert)).isFalse()
        assertThat(AiguillagePartage.bandeauVisible(depot(Cible.AChoisir), AppLockManager.LockState.PanicDecoy))
            .isFalse()
    }

    /** La liste montre le partage par son bandeau, Archives et bloquées comprises : rien à faire. */
    @Test
    fun `un partage arrive sur la liste y reste`() {
        assertThat(decider(depot(Cible.AChoisir), liste)).isEqualTo(Decision.RIEN)
        // Graphe pas encore posé (démarrage à froid par le partage) : il s'ouvre sur la liste.
        assertThat(decider(depot(Cible.AChoisir), null)).isEqualTo(Decision.RIEN)
    }

    /** Une restauration ou une migration en cours ne doit pas être dépilée : la liste se pose par-dessus. */
    @Test
    fun `un partage arrive sur un autre ecran y pose la liste, sans rien depiler`() {
        for (ecran in listOf("Settings", "Backup", "Migration", "Vault", "About", "ScheduledMessages", "Blocked")) {
            assertThat(decider(depot(Cible.AChoisir), "com.filestech.sms.ui.navigation.$ecran"))
                .isEqualTo(Decision.OUVRIR_LA_LISTE)
        }
    }

    @Test
    fun `verrou ou ecran du verrou font attendre le partage`() {
        assertThat(decider(depot(Cible.AChoisir), liste, verrouille = true)).isEqualTo(Decision.RIEN)
        assertThat(decider(depot(Cible.AChoisir), fil, verrouille = true)).isEqualTo(Decision.RIEN)
        assertThat(decider(depot(Cible.AChoisir), verrou)).isEqualTo(Decision.RIEN)
        assertThat(decider(null, liste)).isEqualTo(Decision.RIEN)
    }

    /**
     * Aucun partage n'entre dans la session leurre ; il ne doit pas non plus attendre la vraie session. Un transfert
     * entre conversations du leurre, lui, n'est pas touché. Contrôle négatif : l'ancienne règle rendait RIEN.
     */
    @Test
    fun `en session leurre un partage est efface, pas un transfert`() {
        assertThat(decider(depot(Cible.AChoisir), liste, leurre = true)).isEqualTo(Decision.EFFACER)
        assertThat(decider(depot(Cible.Conversation(7L)), fil, leurre = true)).isEqualTo(Decision.RIEN)
    }

    /** Relecture Claude : un dépôt expiré n'irait plus nulle part ; il ne reste pas dans le relais. */
    @Test
    fun `un depot expire est efface, quelle que soit sa cible`() {
        val partage = depot(Cible.AChoisir, ilYaMs = IncomingShareHolder.TTL_EN_ATTENTE_MS + 1)
        val transfert = depot(Cible.Conversation(7L), ilYaMs = IncomingShareHolder.PENDING_TTL_MS + 1)
        assertThat(decider(partage, liste, verrouille = true)).isEqualTo(Decision.EFFACER)
        assertThat(decider(transfert, fil)).isEqualTo(Decision.EFFACER)
    }

    /** Choisir une conversation sur la liste prend plus d'une minute : le partage attend dix minutes. */
    @Test
    fun `un partage de neuf minutes attend toujours sa conversation`() {
        assertThat(decider(depot(Cible.AChoisir, ilYaMs = 9L * 60_000L), fil)).isEqualTo(Decision.REVENIR_A_LA_LISTE)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `suivre ramene a la liste depuis un fil, puis efface le partage a son expiration`() = runTest {
        val relais = IncomingShareHolder().apply {
            set(depot(Cible.AChoisir, postedAt = System.currentTimeMillis()))
        }
        val gestes = mutableListOf<String>()

        launch {
            AiguillagePartage.suivre(
                relais = relais,
                route = { fil },
                verrouille = false,
                leurre = false,
                revenirALaListe = { gestes += "revenir" },
                ouvrirLaListe = { gestes += "ouvrir" },
            )
        }
        runCurrent()
        assertThat(gestes).containsExactly("revenir")
        assertThat(relais.pending.value).isNotNull()

        advanceUntilIdle()
        assertThat(relais.pending.value).isNull()
    }

    /** L'effacement à expiration vise CE partage : un autre, posé pendant l'attente, reste. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `suivre n'efface pas un partage pose pendant l'attente`() = runTest {
        val relais = IncomingShareHolder().apply {
            set(depot(Cible.AChoisir, postedAt = System.currentTimeMillis()))
        }
        launch {
            AiguillagePartage.suivre(
                relais = relais,
                route = { liste },
                verrouille = false,
                leurre = false,
                revenirALaListe = {},
                ouvrirLaListe = {},
            )
        }
        runCurrent()
        val suivant = depot(Cible.AChoisir, postedAt = System.currentTimeMillis() + 1)
        relais.set(suivant)

        advanceUntilIdle()
        assertThat(relais.pending.value).isEqualTo(suivant)
    }
}
