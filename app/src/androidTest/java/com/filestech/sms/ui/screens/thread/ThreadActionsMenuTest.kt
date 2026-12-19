package com.filestech.sms.ui.screens.thread

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-18 (Santiago) — « Copier le numéro » dans le menu ⋮ d'une conversation à deux : il n'était que dans
 * « Détails », à côté du numéro, et n'y avait pas été trouvé. Absent d'un groupe, qui a plusieurs numéros (l'écran
 * passe alors `null`).
 */
class ThreadActionsMenuTest {

    @get:Rule val compose = createComposeRule()

    private val copierLeNumero: String
        get() = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.thread_details_copy_number)

    private fun menu(onCopyNumber: (() -> Unit)?) {
        compose.setContent {
            ThreadActionsMenu(
                expanded = true,
                hasContact = true,
                exportPossible = true,
                inVault = false,
                onMoveVault = {},
                onDismiss = {},
                onCreateContact = {},
                onAddContact = {},
                onDetails = {},
                onCopyNumber = onCopyNumber,
                onMedia = {},
                onExportPdf = {},
                onAppearance = {},
                onRename = null,
                archivage = null,
                onBlock = {},
                onDelete = {},
                canSchedule = false,
                onScheduleSend = {},
            )
        }
    }

    @Test
    fun conversationADeux_copierLeNumeroDansLeMenu() {
        var copies = 0
        menu(onCopyNumber = { copies++ })

        compose.onNodeWithText(copierLeNumero).assertIsDisplayed().performClick()

        assertThat(copies).isEqualTo(1)
    }

    @Test
    fun groupe_pasDeCopierLeNumero() {
        menu(onCopyNumber = null)

        assertThat(compose.onAllNodes(hasText(copierLeNumero)).fetchSemanticsNodes()).isEmpty()
    }
}
