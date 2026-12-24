package com.filestech.sms.security

import android.content.Context
import com.filestech.sms.core.crypto.KeystoreManager
import com.filestech.sms.data.local.datastore.SecurityStore
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.DatabaseKeyManager
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.repository.ConversationEraser
import com.filestech.sms.domain.clipboard.ClipboardCleaner
import com.filestech.sms.domain.notification.AllNotificationsCanceller
import com.filestech.sms.domain.security.PanicStateProvider
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.AppSettingsSource
import com.filestech.sms.domain.settings.LockMode
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * v1.28.6 — « Supprimer toutes mes données » en session leurre n'efface que ce que le leurre montre.
 *
 * Trouvé par l'audit de motif du 2026-09-12 : le bouton, volontairement visible en leurre (v1.27.11,
 * comme « Réinitialiser tous les réglages »), exécutait la purge TOTALE — coffre réel, PIN, code
 * panique — depuis une session dont la raison d'être est de les préserver. Aucun test n'existait
 * sur `nukeEverything`, dans aucun module.
 *
 * Les deux chemins sont tenus : en leurre, l'effaceur reçoit chaque conversation hors coffre en
 * mode ordinaire et RIEN d'autre n'est touché ; hors leurre, la purge totale reste ce qu'elle
 * était. Contrôle négatif fait le 2026-09-12 : sans la branche, les deux tests « en leurre » tombent
 * (l'effaceur n'est jamais appelé).
 */
class PanicServiceDecoyTest {

    @TempDir lateinit var dossier: File

    private class FakeSettings(initial: AppSettings) : AppSettingsSource {
        private val backing = MutableStateFlow(initial)
        override val flow: Flow<AppSettings> get() = backing
        override val state: StateFlow<AppSettings> get() = backing
        override suspend fun hydratedOrNull(): AppSettings = backing.value
        override suspend fun update(transform: (AppSettings) -> AppSettings) = backing.update(transform)
    }

    private val securiteArmee = AppSettings().security.copy(lockMode = LockMode.PIN, flagSecure = false)
    private val reglagesModifies = AppSettings(security = securiteArmee).let {
        it.copy(advanced = it.advanced.copy(splashShown = true))
    }

    private val database = mockk<AppDatabase>(relaxed = true)
    private val keyManager = mockk<DatabaseKeyManager>(relaxed = true)
    private val keystore = mockk<KeystoreManager>(relaxed = true)
    private val securityStore = mockk<SecurityStore>(relaxed = true)
    private val conversationDao = mockk<ConversationDao>()
    private val eraser = mockk<ConversationEraser>()
    private val barriere = VaultPurgeBarrier()
    private val notifications = mockk<AllNotificationsCanceller>(relaxed = true)
    private val pressePapiers = mockk<ClipboardCleaner>(relaxed = true)
    private val copiesMms = mockk<com.filestech.sms.data.sync.CopieMmsRecus> {
        coEvery { effacerLeJournal() } returns 0
    }
    private val settings = FakeSettings(reglagesModifies)

    private fun fichier(chemin: String): File = File(dossier, chemin).apply {
        parentFile!!.mkdirs()
        writeText("x")
    }

    private fun service(decoy: Boolean): PanicService {
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns File(dossier, "files").apply { mkdirs() }
        every { context.cacheDir } returns File(dossier, "cache").apply { mkdirs() }
        every { context.getDatabasePath(any()) } returns File(dossier, "databases/${AppDatabase.DATABASE_NAME}")
        val panicState = object : PanicStateProvider {
            override val isPanicDecoyActive: Boolean = decoy
        }
        return PanicService(
            context = context,
            database = database,
            keyManager = keyManager,
            keystore = keystore,
            securityStore = securityStore,
            settings = settings,
            panicState = panicState,
            conversationDao = conversationDao,
            eraser = eraser,
            barriere = barriere,
            notifications = notifications,
            pressePapiers = pressePapiers,
            io = UnconfinedTestDispatcher(),
            copiesMms = { copiesMms },
        )
    }

    @Test
    fun `en leurre, seules les conversations hors coffre partent, par l'effaceur ordinaire`() = runTest {
        coEvery { conversationDao.idsHorsCoffre() } returns listOf(7L, 9L)
        coEvery { eraser.erase(any(), any()) } returns ConversationEraser.Issue(true, true, conservee = false)
        val pieceJointeDuCoffre = fichier("files/mms_attachments/coffre.jpg")
        val export = fichier("files/exports/fil.pdf")

        service(decoy = true).nukeEverything()

        coVerify(exactly = 1) { eraser.erase(7L, ConversationEraser.Mode.ORDINAIRE) }
        coVerify(exactly = 1) { eraser.erase(9L, ConversationEraser.Mode.ORDINAIRE) }
        coVerify(exactly = 0) { eraser.erase(any(), ConversationEraser.Mode.COFFRE) }
        coVerify(exactly = 0) { eraser.erase(any(), ConversationEraser.Mode.COFFRE_FORCE) }
        // Rien de ce que le leurre protège n'est touché.
        verify(exactly = 0) { database.close() }
        verify(exactly = 0) { keyManager.destroyKeyFile() }
        verify(exactly = 0) { keystore.deleteKey(any()) }
        // v1.28.6 — la verification porte sur `clearAll`, le seul appel que la purge fait
        // desormais. Les quatre precedentes (`clearPin`, `clearPanic`, `setFailCount`,
        // `clearLockout`) seraient devenues VACUEUSES : plus personne ne les appelle, donc
        // « exactly = 0 » aurait ete vrai meme si le leurre avait vide le magasin entier — soit
        // le PIN reel et le code panique, c'est-a-dire tout ce que le leurre protege.
        coVerify(exactly = 0) { securityStore.clearAll() }
        // Les notifications, elles, partent dans les DEUX sessions : une purge de leurre qui les
        // laisserait la ou la vraie les efface serait une difference observable (I1).
        verify(exactly = 1) { notifications.cancelAll() }
        verify(exactly = 1) { notifications.retirerLesSonneries() }
        // Le presse-papiers aussi : l'extrait copie juste avant ne doit pas survivre a la purge,
        // et il part dans les deux sessions pour ne pas les rendre distinguables.
        verify(exactly = 1) { pressePapiers.clear() }
        assertThat(pieceJointeDuCoffre.exists()).isTrue()
        // Le bloc sécurité est préservé, le reste revient aux défauts, le splash se rejouera.
        assertThat(settings.state.value.security).isEqualTo(securiteArmee)
        assertThat(settings.state.value.advanced.splashShown).isFalse()
        assertThat(export.exists()).isFalse()
    }

    @Test
    fun `en leurre, une conversation qui resiste n'empeche pas les suivantes ni les reglages`() = runTest {
        coEvery { conversationDao.idsHorsCoffre() } returns listOf(1L, 2L, 3L)
        coEvery { eraser.erase(2L, any()) } throws IllegalStateException("verrou")
        coEvery { eraser.erase(1L, any()) } returns ConversationEraser.Issue(true, true, conservee = false)
        coEvery { eraser.erase(3L, any()) } returns ConversationEraser.Issue(true, true, conservee = false)

        service(decoy = true).nukeEverything()

        coVerify(exactly = 1) { eraser.erase(3L, ConversationEraser.Mode.ORDINAIRE) }
        assertThat(settings.state.value.advanced.splashShown).isFalse()
        assertThat(settings.state.value.security).isEqualTo(securiteArmee)
    }

    /**
     * v1.28.6 — UNE COPIE SYSTEME QUI RESISTE EST COMPTEE, pour que l'application le DISE au lieu
     * de promettre « irréversible ». Cause habituelle : SMS Tech n'est pas l'application SMS par
     * défaut et le système lui refuse la suppression. Un échec dont on ne sait rien compte ici
     * aussi : le doute se résout du côté « nous n'avons pas tout effacé ».
     */
    @Test
    fun `une copie systeme qui resiste, ou un echec, est comptee en residu`() = runTest {
        coEvery { conversationDao.idsToutes() } returns listOf(1L, 2L, 3L)
        coEvery { eraser.erase(1L, any()) } returns
            ConversationEraser.Issue(systemCopyGone = true, localeComplete = true, conservee = false)
        coEvery { eraser.erase(2L, any()) } returns
            ConversationEraser.Issue(systemCopyGone = false, localeComplete = true, conservee = false)
        coEvery { eraser.erase(3L, any()) } throws IllegalStateException("fournisseur indisponible")

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.copiesSystemeRestantes).isEqualTo(2)
        // v1.28.9 — l'exception de la conversation 3 vient de la partie locale d'`erase` : elle
        // compte AUSSI en échec local, sinon le dialogue n'en donnait que la cause « copie système ».
        assertThat(residu.echecsLocaux).isEqualTo(1)
        // Et la destruction a bien eu lieu malgre les residus : la base ne survit pas a la purge.
        verify(exactly = 1) { database.close() }
        coVerify(exactly = 1) { securityStore.clearAll() }
    }

    @Test
    fun `hors leurre, TOUTES les conversations passent par l'effaceur puis tout est detruit`() = runTest {
        coEvery { conversationDao.idsToutes() } returns listOf(7L, 8L)
        coEvery { eraser.erase(any(), any()) } returns ConversationEraser.Issue(true, true, conservee = false)

        val residu = service(decoy = false).nukeEverything()

        // v1.28.6 — les copies dans `content://sms` partent AVANT la base : sans cela, la
        // resynchronisation du lancement suivant ramenait tout, coffre compris et en clair.
        coVerify(exactly = 1) { eraser.erase(7L, ConversationEraser.Mode.ORDINAIRE) }
        coVerify(exactly = 1) { eraser.erase(8L, ConversationEraser.Mode.ORDINAIRE) }
        coVerify(exactly = 0) { conversationDao.idsHorsCoffre() }
        assertThat(residu.copiesSystemeRestantes).isEqualTo(0)
        // v1.28.9 — contrôle positif des tests « liste illisible » et « échec local » plus bas.
        assertThat(residu.listeIllisible).isFalse()
        assertThat(residu.echecsLocaux).isEqualTo(0)
        assertThat(residu.complet).isTrue()
        verify(exactly = 1) { database.close() }
        verify(exactly = 1) { keyManager.destroyKeyFile() }
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_DB_MASTER) }
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_VAULT_KEK) }
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_SETTINGS_AEAD) }
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_PANIC_DECOY) }
        // v1.28.9 — la clé de la porte biométrique part aussi : sa seule présence dirait qu'un verrou
        // biométrique a existé.
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_BIOMETRIC_GATE) }
        // v1.28.6 — LE MAGASIN SECURISE PART EN ENTIER, et non par liste de cles nommees. Elle
        // en nommait huit sur dix-huit : le PIN DU COFFRE, sa temporisation, l'horodatage du
        // dernier deverrouillage et le jeton de notification n'y ont jamais ete ajoutes et
        // survivaient a la purge, dans un DataStore non chiffre. Trouve par l'audit du
        // 2026-09-12, et par l'audit 3 axes pre-release au meme moment (son S2).
        coVerify(exactly = 1) { securityStore.clearAll() }
        verify(exactly = 1) { notifications.cancelAll() }
        verify(exactly = 1) { notifications.retirerLesSonneries() }
        verify(exactly = 1) { pressePapiers.clear() }
        // 2026-11-19 (issue #98) — les copies de MMS reçus du journal, avant que les réglages ne l'emportent.
        coVerify(exactly = 1) { copiesMms.effacerLeJournal() }
        assertThat(settings.state.value).isEqualTo(AppSettings())
    }

    /**
     * 2026-11-19 (issue #98) — une copie de MMS reçu que le fournisseur n'a pas pu effacer compte comme copie système
     * restante : la purge ne se dit pas complète. Contrôle négatif : sans l'appel, ou sans le compte, ce cas tombe.
     */
    @Test
    fun `une copie MMS du journal qui resiste est comptee, en leurre comme hors leurre`() = runTest {
        coEvery { conversationDao.idsToutes() } returns emptyList()
        coEvery { conversationDao.idsHorsCoffre() } returns emptyList()
        coEvery { copiesMms.effacerLeJournal() } returns 1

        val totale = service(decoy = false).nukeEverything()
        val leurre = service(decoy = true).nukeEverything()

        assertThat(totale.copiesSystemeRestantes).isEqualTo(1)
        assertThat(totale.complet).isFalse()
        assertThat(leurre.copiesSystemeRestantes).isEqualTo(1)
    }

    /**
     * v1.28.9 (audit data-room du 2026-09-14, DR1) — **un alias qui survit à sa suppression est compté.**
     *
     * `KeystoreManager.deleteKey` avale ses propres exceptions : le `runCatching` qui entourait les appels
     * ne voyait jamais d'échec, et une clé qui résistait laissait la purge se dire complète. Seule la
     * relecture de l'alias le dit. Le mock rend ici ce que rendrait le Keystore après un refus silencieux :
     * l'alias est toujours là. Contrôle positif : le test précédent exige un compte rendu complet.
     */
    @Test
    fun `un alias Keystore qui survit a sa suppression compte en echec local`() = runTest {
        coEvery { conversationDao.idsToutes() } returns emptyList()
        every { keystore.containsAlias(KeystoreManager.ALIAS_VAULT_KEK) } returns true

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.echecsLocaux).isEqualTo(1)
        assertThat(residu.complet).isFalse()
        // Un refus n'arrête pas la purge : les alias suivants sont tout de même présentés.
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_SETTINGS_AEAD) }
        verify(exactly = 1) { keystore.deleteKey(KeystoreManager.ALIAS_BIOMETRIC_GATE) }
    }

    /**
     * v1.28.6 (audit 3 axes pre-release, S1) — **la purge n'est pas annulable.**
     *
     * Elle vit dans un `viewModelScope` : quitter les Reglages pendant qu'elle tourne annulait le
     * job. La v1.28.5 avait mis les ecritures de fin sous `NonCancellable` pour cette raison ;
     * cette version a ajoute AU-DESSUS un balayage suspendu et long — la barriere prend un
     * `Mutex`, l'effaceur parle au fournisseur pour chaque message — sans reporter la lecon d'un
     * cran plus haut. Annule en cours de balayage, on detruisait la base sans avoir propage les
     * suppressions : les messages revenaient a la synchronisation suivante, c'est-a-dire le defaut
     * que cette meme version ferme.
     *
     * Le test annule le `Job` appelant PENDANT le balayage, a la premiere conversation, et exige
     * que les suivantes soient tout de meme presentees a l'effaceur et que la destruction aille au
     * bout. Controle negatif mesure le 2026-09-12 : avec `withContext(io)` seul, il tombe — la
     * suite de chaque conversation suivante ne s'execute jamais, le `yield()` levant l'annulation.
     */
    @Test
    fun `une annulation pendant le balayage n'interrompt pas la purge`() = runTest {
        coEvery { conversationDao.idsToutes() } returns listOf(1L, 2L, 3L)
        val portee = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        coEvery { eraser.erase(1L, any()) } coAnswers {
            portee.cancel()
            ConversationEraser.Issue(true, true, conservee = false)
        }
        // Les suivantes SUSPENDENT avant de rendre compte : `yield()` leve si le job est annule.
        // Sans ce point de suspension, rien dans ce test ne suspendrait reellement — un mock rend
        // la main sans jamais consulter l'annulation — et une verification sur l'APPEL aurait ete
        // vraie meme sans `NonCancellable` : un test qui ne peut pas echouer. Ce qui est compte,
        // c'est donc ce qui s'est passe APRES la suspension, et non l'appel lui-meme.
        val effacees = mutableListOf<Long>()
        coEvery { eraser.erase(2L, any()) } coAnswers {
            yield()
            effacees += 2L
            ConversationEraser.Issue(true, true, conservee = false)
        }
        coEvery { eraser.erase(3L, any()) } coAnswers {
            yield()
            effacees += 3L
            ConversationEraser.Issue(true, true, conservee = false)
        }

        val service = service(decoy = false)
        portee.launch { service.nukeEverything() }.join()

        assertThat(effacees).containsExactly(2L, 3L).inOrder()
        verify(exactly = 1) { database.close() }
        coVerify(exactly = 1) { securityStore.clearAll() }
        assertThat(settings.state.value).isEqualTo(AppSettings())
    }

    /**
     * v1.28.6 (relecture securite du delta final, S1) — un presse-papiers qui leve ne fait pas
     * planter la purge. C'etait la seule etape sans filet, et la derniere avant le compte rendu :
     * une exception y remontait APRES la destruction de la base et des cles, et AVANT le dialogue
     * de confirmation. Controle negatif mesure le 2026-09-12 : sans le `runCatching`, la purge
     * leve et ce test tombe.
     */
    @Test
    fun `un presse-papiers qui leve n'empeche pas la purge de rendre compte`() = runTest {
        coEvery { conversationDao.idsToutes() } returns listOf(4L)
        coEvery { eraser.erase(any(), any()) } returns ConversationEraser.Issue(true, true, conservee = false)
        every { pressePapiers.clear() } throws SecurityException("presse-papiers refuse")

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.copiesSystemeRestantes).isEqualTo(0)
        coVerify(exactly = 1) { securityStore.clearAll() }
        verify(exactly = 1) { notifications.cancelAll() }
        verify(exactly = 1) { notifications.retirerLesSonneries() }
    }

    /**
     * v1.28.9 (septième note d'Andrew, constat 2) — **une liste illisible n'est pas une liste vide.**
     *
     * `getOrDefault(emptyList())` faisait passer l'échec de lecture pour « aucune conversation » :
     * aucune copie système n'était présentée au fournisseur, et le dialogue annonçait « Rien ne
     * reviendra ». La destruction locale a quand même lieu — on purge parce que quelqu'un va prendre
     * le téléphone —, mais le compte rendu le dit. Contrôle positif : le test « TOUTES les
     * conversations » ci-dessus exige un compte rendu complet.
     */
    @Test
    fun `hors leurre, une liste illisible se dit et n'arrete pas la destruction locale`() = runTest {
        coEvery { conversationDao.idsToutes() } throws IllegalStateException("base indisponible")

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.listeIllisible).isTrue()
        assertThat(residu.complet).isFalse()
        coVerify(exactly = 0) { eraser.erase(any(), any()) }
        verify(exactly = 1) { database.close() }
        coVerify(exactly = 1) { securityStore.clearAll() }
    }

    /** Le jumeau en session leurre, que la note d'Andrew ne citait pas : le même aveu, avec les mêmes mots. */
    @Test
    fun `en leurre, une liste illisible se dit aussi`() = runTest {
        coEvery { conversationDao.idsHorsCoffre() } throws IllegalStateException("base indisponible")

        val residu = service(decoy = true).nukeEverything()

        assertThat(residu.listeIllisible).isTrue()
        assertThat(residu.complet).isFalse()
        coVerify(exactly = 0) { eraser.erase(any(), any()) }
        assertThat(settings.state.value.security).isEqualTo(securiteArmee)
        assertThat(settings.state.value.advanced.splashShown).isFalse()
    }

    /** La ligne est partie, pas son fichier : l'effaceur l'a dit, la purge le compte. */
    @Test
    fun `un dependant qui resiste dans l'effaceur compte en echec local`() = runTest {
        coEvery { conversationDao.idsToutes() } returns listOf(1L, 2L)
        coEvery { eraser.erase(1L, any()) } returns
            ConversationEraser.Issue(systemCopyGone = true, localeComplete = false, conservee = false)
        coEvery { eraser.erase(2L, any()) } returns ConversationEraser.Issue(true, true, conservee = false)

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.echecsLocaux).isEqualTo(1)
        assertThat(residu.copiesSystemeRestantes).isEqualTo(0)
        assertThat(residu.complet).isFalse()
    }

    /** Une étape locale qui lève était avalée : l'empreinte du PIN restait, et la purge se disait complète. */
    @Test
    fun `un magasin securise qui leve compte en echec local`() = runTest {
        coEvery { conversationDao.idsToutes() } returns emptyList()
        coEvery { securityStore.clearAll() } throws IllegalStateException("DataStore")

        val residu = service(decoy = false).nukeEverything()

        assertThat(residu.echecsLocaux).isEqualTo(1)
        assertThat(residu.listeIllisible).isFalse()
        assertThat(residu.complet).isFalse()
    }
}
