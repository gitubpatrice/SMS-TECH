package com.filestech.sms.data.local.datastore

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.domain.settings.SwipeAction
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards against a field added to [AdvancedSettings] but never wired into the DataStore
 * serialisation — the class of bug that silently shipped `startupDbMigrationsDone` as an in-memory
 * flag `SettingsRepository.write` never persisted (v1.24.0). The in-memory fakes used by unit tests
 * cannot catch it: only a real DataStore round-trip can.
 *
 * Runs on the real app datastore (the emulator is disposable); every flag is reset in `tearDown`.
 */
@RunWith(AndroidJUnit4::class)
class SettingsRoundTripTest {

    private val repo = SettingsRepository(
        context = InstrumentationRegistry.getInstrumentation().targetContext,
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    @Before
    fun reset() = runBlocking { setAllMigrationFlags(false) }

    @After
    fun tearDown() = runBlocking { setAllMigrationFlags(false) }

    private suspend fun setAllMigrationFlags(value: Boolean) {
        repo.update { s ->
            s.copy(
                advanced = s.advanced.copy(
                    unreadResetV180 = value,
                    attachmentsMovedToFilesDirV147 = value,
                    dedupSameNumberV1230 = value,
                    startupDbMigrationsDone = value,
                ),
            )
        }
    }

    @Test
    fun everyStartupMigrationFlag_survivesADataStoreRoundTrip() = runBlocking {
        // Precondition: they start false.
        repo.flow.first().advanced.let { a ->
            assertThat(a.unreadResetV180).isFalse()
            assertThat(a.attachmentsMovedToFilesDirV147).isFalse()
            assertThat(a.dedupSameNumberV1230).isFalse()
            assertThat(a.startupDbMigrationsDone).isFalse()
        }

        setAllMigrationFlags(true)

        // A fresh read must see every flag persisted — this is exactly what the missing
        // `write`/`toAppSettings` mapping broke for `startupDbMigrationsDone`.
        repo.flow.first().advanced.let { a ->
            assertThat(a.unreadResetV180).isTrue()
            assertThat(a.attachmentsMovedToFilesDirV147).isTrue()
            assertThat(a.dedupSameNumberV1230).isTrue()
            assertThat(a.startupDbMigrationsDone).isTrue()
        }
    }

    /**
     * 2026-12-18 (courriel du 2026-12-17) — les deux sens du glissement des lignes de la liste. Les valeurs écrites
     * diffèrent des défauts : un champ jamais persisté relirait le défaut, et le test échouerait.
     */
    @Test
    fun swipeActions_surviveADataStoreRoundTrip() = runBlocking {
        val avant = repo.flow.first().conversations
        try {
            repo.update { s ->
                s.copy(
                    conversations = s.conversations.copy(
                        swipeTowardEnd = SwipeAction.ARCHIVE,
                        swipeTowardStart = SwipeAction.NONE,
                    ),
                )
            }
            repo.flow.first().conversations.let { c ->
                assertThat(c.swipeTowardEnd).isEqualTo(SwipeAction.ARCHIVE)
                assertThat(c.swipeTowardStart).isEqualTo(SwipeAction.NONE)
            }
        } finally {
            repo.update { s ->
                s.copy(
                    conversations = s.conversations.copy(
                        swipeTowardEnd = avant.swipeTowardEnd,
                        swipeTowardStart = avant.swipeTowardStart,
                    ),
                )
            }
        }
    }

    /**
     * 2026-12-18 — « Supprimer » sur la notification : écrit à l'inverse du défaut (désactivé), puis relu. Les deux
     * sens sont exigés : un champ jamais persisté relirait toujours la même valeur.
     */
    @Test
    fun notificationDeleteAction_survivesADataStoreRoundTrip() = runBlocking {
        val avant = repo.flow.first().notifications.deleteAction
        try {
            for (voulu in listOf(true, false)) {
                repo.update { s -> s.copy(notifications = s.notifications.copy(deleteAction = voulu)) }
                assertThat(repo.flow.first().notifications.deleteAction).isEqualTo(voulu)
            }
        } finally {
            repo.update { s -> s.copy(notifications = s.notifications.copy(deleteAction = avant)) }
        }
    }
}
