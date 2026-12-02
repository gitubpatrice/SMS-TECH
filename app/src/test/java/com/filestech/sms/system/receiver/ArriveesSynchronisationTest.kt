package com.filestech.sms.system.receiver

import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.domain.settings.AppSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 (point L4 de l'audit de la 1.32.0) — **la passe qu'une écriture déclenche ne relit pas tous les SMS.**
 *
 * Dans un profil secondaire, chaque écriture dans le stockage partagé, d'où qu'elle vienne, lance une passe
 * ([ArriveesDuProfilPrincipal.importerEtNotifier]). Elle lançait la synchronisation complète, dont le rapprochement
 * des suppressions relit tous les identifiants de SMS. Elle importe et notifie toujours, mais sans ce rapprochement ;
 * les passes d'un SMS reçu, du démarrage et du premier plan le gardent.
 */
class ArriveesSynchronisationTest {

    private val synchro = mockk<TelephonySyncManager>(relaxed = true)

    private val arrivees = ArriveesDuProfilPrincipal(
        synchro = synchro,
        messageDao = mockk<MessageDao> { coEvery { plusGrandId() } returns 0L },
        attachmentDao = mockk(relaxed = true),
        notifier = mockk(relaxed = true),
        ecartement = mockk(relaxed = true),
        settings = mockk<SettingsRepository> { every { flow } returns flowOf(AppSettings()) },
    )

    @Test fun `une passe d ecriture synchronise sans le rapprochement des suppressions`() = runTest {
        arrivees.importerEtNotifier("stockage modifie", apresUneEcriture = true)

        coVerify(exactly = 1) { synchro.synchroniserMaintenant("stockage modifie", rapprocherLesSuppressions = false) }
        coVerify(exactly = 0) { synchro.synchroniserMaintenant(any(), rapprocherLesSuppressions = true) }
    }

    @Test fun `un SMS recu et le premier plan synchronisent en entier`() = runTest {
        arrivees.importerEtNotifier("SMS_RECEIVED")
        arrivees.marquerVu("premier plan")

        coVerify(exactly = 1) { synchro.synchroniserMaintenant("SMS_RECEIVED", rapprocherLesSuppressions = true) }
        coVerify(exactly = 1) { synchro.synchroniserMaintenant("premier plan", rapprocherLesSuppressions = true) }
        coVerify(exactly = 0) { synchro.synchroniserMaintenant(any(), rapprocherLesSuppressions = false) }
    }
}
