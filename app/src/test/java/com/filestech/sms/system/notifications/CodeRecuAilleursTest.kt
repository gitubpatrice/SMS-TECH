package com.filestech.sms.system.notifications

import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.repository.MessagesRecusRepository
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **le garde-fou « code reçu ailleurs »** (cf. [CodeRecuAilleurs]) : un envoi qui reprend un code de
 * vérification reçu il y a peu dans une autre conversation. Les codes viennent du corpus de [CodeDeVerification]
 * (`existants.txt`, P01 et P02).
 */
class CodeRecuAilleursTest {

    private val maintenant = 1_764_600_000_000L

    private fun recu(id: Long, conversationId: Long, adresse: String, corps: String) = Message(
        id = id,
        conversationId = conversationId,
        address = adresse,
        body = corps,
        type = Message.Type.SMS,
        direction = Message.Direction.INCOMING,
        date = maintenant - 60_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private val whatsapp = recu(1L, 2L, "WhatsApp", "Your WhatsApp code: 482-913. Don't share this code with others")
    private val google = recu(2L, 3L, "Google", "G-517204 is your Google verification code.")
    private val sansCode = recu(3L, 4L, "+33612345678", "On se voit à 18 h 30 ?")

    private fun depot(vararg recus: Message): MessagesRecusRepository = mockk {
        coEvery { recusAilleursDepuis(any(), any(), any()) } returns recus.toList()
    }

    // ──────────────── Ce que le texte envoyé écrit ────────────────

    @Test fun `un code s ecrit d un seul tenant ou en groupes`() {
        val ecritures = listOf(
            "482913",
            "482 913",
            "482-913",
            "482.913",
            "482  913", // deux espaces
            "482 - 913", // tiret entre deux espaces
            "4 8 2 9 1 3",
            "482\u00A0913", // espace insécable
            "482\u202F913", // espace fine insécable
            "482\u2009913", // espace fine
            "c'est 482\u2011913 !", // trait d'union insécable
            "482\u2013913", // tiret demi-cadratin
            "482\u2212913", // signe moins
        )
        for (texte in ecritures) {
            assertWithMessage(texte).that(CodeRecuAilleurs.nombresEcrits(texte)).contains("482913")
        }
    }

    @Test fun `les groupes voisins se recollent de toutes les facons contigues`() {
        assertThat(CodeRecuAilleurs.nombresEcrits("rdv à 14 30 4821 merci"))
            .containsAtLeast("14", "30", "4821", "1430", "304821", "14304821")
    }

    @Test fun `une virgule, une lettre ou plus de trois separateurs coupent la suite`() {
        for (texte in listOf("482, 913", "482a913", "482    913", "482 /913")) {
            val nombres = CodeRecuAilleurs.nombresEcrits(texte)
            assertWithMessage(texte).that(nombres).containsAtLeast("482", "913")
            assertWithMessage(texte).that(nombres).doesNotContain("482913")
        }
    }

    @Test fun `un nombre de plus de huit chiffres n est pas un code`() {
        assertThat(CodeRecuAilleurs.nombresEcrits("0612345678")).doesNotContain("0612345678")
        assertThat(CodeRecuAilleurs.nombresEcrits("06 12 34 56 78")).contains("06123456")
    }

    // ──────────────── La recherche ────────────────

    private suspend fun chercher(repo: MessagesRecusRepository, texte: String) = CodeRecuAilleurs.chercher(
        repo,
        texte,
        conversationCible = 9L,
        maintenant = maintenant,
        calcul = Dispatchers.Unconfined,
    )

    @Test fun `le code recu ailleurs est trouve, sous toutes ses formes`() = runTest {
        val repo = depot(whatsapp, google, sansCode)
        for (texte in listOf("482913", "Voilà : 482 913", "le code c'est 482-913")) {
            val trouve = chercher(repo, texte)
            assertThat(trouve?.code).isEqualTo("482913")
            assertThat(trouve?.expediteur).isEqualTo("WhatsApp")
        }
        assertThat(chercher(repo, "517204")?.expediteur).isEqualTo("Google")
    }

    @Test fun `un autre nombre, ou aucun code recu, ne trouve rien`() = runTest {
        // Une virgule n'est pas un séparateur : les groupes ne se recollent pas.
        assertThat(chercher(depot(whatsapp), "Je rappelle au 4829, 13 h")).isNull()
        assertThat(chercher(depot(whatsapp), "48291")).isNull()
        assertThat(chercher(depot(sansCode), "1830")).isNull()
    }

    @Test fun `la base est lue sur la bonne fenetre, hors de la conversation cible`() = runTest {
        val repo = depot(whatsapp)
        chercher(repo, "482913")
        coVerify(exactly = 1) {
            repo.recusAilleursDepuis(maintenant - CodeRecuAilleurs.FENETRE_MS, 9L, CodeRecuAilleurs.MESSAGES_LUS)
        }
    }

    @Test fun `sans nombre de quatre chiffres, la base n est pas lue`() = runTest {
        val repo = depot(whatsapp)
        for (texte in listOf("D'accord, à demain !", "rdv à 18 h", "j'arrive dans 5 min, 2e étage")) {
            assertThat(chercher(repo, texte)).isNull()
        }
        coVerify(exactly = 0) { repo.recusAilleursDepuis(any(), any(), any()) }
    }

    // ──────────────── La réponse tapée dans une notification ────────────────

    private suspend fun retenir(repo: MessagesRecusRepository, detectionActive: Boolean?, conversationId: Long? = 9L) =
        CodeRecuAilleurs.retenirLaReponse(
            texte = "482 913",
            conversationId = conversationId,
            detectionActive = detectionActive,
            repo = repo,
            maintenant = maintenant,
            calcul = Dispatchers.Unconfined,
        )

    @Test fun `la reponse qui reprend le code est retenue, detection active ou reglage illisible`() = runTest {
        assertThat(retenir(depot(whatsapp), detectionActive = true)).isTrue()
        // Réglages illisibles : la détection est tenue pour active.
        assertThat(retenir(depot(whatsapp), detectionActive = null)).isTrue()
    }

    @Test fun `detection coupee - la reponse part`() = runTest {
        val repo = depot(whatsapp)
        assertThat(retenir(repo, detectionActive = false)).isFalse()
        coVerify(exactly = 0) { repo.recusAilleursDepuis(any(), any(), any()) }
    }

    @Test fun `messages illisibles - la reponse part`() = runTest {
        val illisible: MessagesRecusRepository = mockk {
            coEvery { recusAilleursDepuis(any(), any(), any()) } throws IllegalStateException("base")
        }
        assertThat(retenir(illisible, detectionActive = true)).isFalse()
    }

    @Test fun `sans conversation connue, toutes les conversations comptent`() = runTest {
        val repo = depot(whatsapp)
        assertThat(retenir(repo, detectionActive = true, conversationId = null)).isTrue()
        coVerify(exactly = 1) { repo.recusAilleursDepuis(any(), -1L, any()) }
    }
}
