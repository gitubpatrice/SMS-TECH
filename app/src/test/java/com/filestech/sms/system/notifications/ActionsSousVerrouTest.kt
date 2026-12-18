package com.filestech.sms.system.notifications

import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.security.AppLockManager.LockState
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_COPY_CODE
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_DELETE
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_MARK_READ
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_REPLY
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_RETRY_SEND
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.RefusDeCopie
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.conversationAMarquerLue
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.messageDeLaNotification
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.refusASignaler
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.refusDeCopie
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.refuseeSousVerrou
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-11-15 (v1.30.1, courriel d'Andrew) — sous le verrou de l'app, seules les actions qui ENVOIENT un
 * message sont refusées... tant que le téléphone est déverrouillé. « Marquer comme lu » était refusé sans
 * un mot dès que le verrou de l'app était actif (mesuré sur émulateur API 34) ; depuis l'écran de
 * verrouillage du TÉLÉPHONE, il le reste (relecture Claude du 2026-11-15).
 */
class ActionsSousVerrouTest {

    @Test
    fun `marquer comme lu passe sous verrou de l'app, telephone deverrouille`() {
        assertThat(refuseeSousVerrou(ACTION_MARK_READ, appareilVerrouille = false)).isFalse()
    }

    @Test
    fun `marquer comme lu est refuse depuis l'ecran de verrouillage du telephone`() {
        assertThat(refuseeSousVerrou(ACTION_MARK_READ, appareilVerrouille = true)).isTrue()
    }

    /** 2026-11-28 — « Copier le code » n'envoie rien : la règle de « Marquer comme lu », téléphone déverrouillé. */
    @Test
    fun `copier le code passe sous verrou de l'app telephone deverrouille, jamais telephone verrouille`() {
        assertThat(refuseeSousVerrou(ACTION_COPY_CODE, appareilVerrouille = false)).isFalse()
        assertThat(refuseeSousVerrou(ACTION_COPY_CODE, appareilVerrouille = true)).isTrue()
    }

    /** 2026-11-28 — la copie : ni téléphone verrouillé, ni session leurre, ni conversation absente ou au Coffre. */
    @Test
    fun `refus de copie`() {
        val ordinaire = conversation(id = 7L, auCoffre = false)
        for (etat in listOf(LockState.Disabled, LockState.Locked, LockState.Unlocked)) {
            assertThat(refusDeCopie(telephoneVerrouille = false, etat, ordinaire)).isNull()
        }
        assertThat(refusDeCopie(telephoneVerrouille = true, LockState.Unlocked, ordinaire))
            .isEqualTo(RefusDeCopie.TELEPHONE_VERROUILLE)
        assertThat(refusDeCopie(telephoneVerrouille = false, LockState.PanicDecoy, ordinaire))
            .isEqualTo(RefusDeCopie.SESSION_LEURRE)
        val auCoffre = conversation(id = 7L, auCoffre = true)
        assertThat(refusDeCopie(telephoneVerrouille = false, LockState.Unlocked, auCoffre))
            .isEqualTo(RefusDeCopie.CONVERSATION)
        assertThat(refusDeCopie(telephoneVerrouille = false, LockState.Unlocked, null))
            .isEqualTo(RefusDeCopie.CONVERSATION)
    }

    /**
     * 2026-12-01 (audit 3 axes de la 1.32.0, L1) — seul le téléphone verrouillé se dit. Dire le refus de la session
     * leurre la révélerait à qui tient le téléphone ; celui d'une conversation partie n'a plus de notification à qui
     * parler.
     */
    @Test
    fun `seul le refus de copie pour telephone verrouille se dit`() {
        assertThat(refusASignaler(RefusDeCopie.TELEPHONE_VERROUILLE)).isEqualTo(MotifRefus.COPIE)
        assertThat(refusASignaler(RefusDeCopie.SESSION_LEURRE)).isNull()
        assertThat(refusASignaler(RefusDeCopie.CONVERSATION)).isNull()
        assertThat(refusASignaler(null)).isNull()
    }

    @Test
    fun `repondre et renvoyer restent refuses sous verrou, telephone deverrouille ou non`() {
        for (appareilVerrouille in listOf(false, true)) {
            assertThat(refuseeSousVerrou(ACTION_REPLY, appareilVerrouille)).isTrue()
            assertThat(refuseeSousVerrou(ACTION_RETRY_SEND, appareilVerrouille)).isTrue()
        }
    }

    @Test
    fun `marquer comme lu vise la conversation designee, jamais une conversation du Coffre`() {
        assertThat(conversationAMarquerLue(conversation(id = 7L, auCoffre = false))).isEqualTo(7L)
        assertThat(conversationAMarquerLue(conversation(id = 7L, auCoffre = true))).isNull()
        assertThat(conversationAMarquerLue(null)).isNull()
    }

    private fun conversation(id: Long, auCoffre: Boolean) = Conversation(
        id = id,
        threadId = null,
        addresses = listOf(PhoneAddress.of("+33611111111")),
        displayName = null,
        lastMessageAt = 0L,
        lastMessagePreview = null,
        unreadCount = 1,
        pinned = false,
        archived = false,
        muted = false,
        inVault = auCoffre,
        draft = null,
    )

    @Test
    fun `une action inconnue ou absente est refusee sous verrou`() {
        assertThat(refuseeSousVerrou("com.filestech.sms.action.AUTRE", appareilVerrouille = false)).isTrue()
        assertThat(refuseeSousVerrou(null, appareilVerrouille = false)).isTrue()
    }

    /** 2026-12-18 — « Supprimer » efface : sous verrou de l'app, refusé comme « Répondre », téléphone déverrouillé ou non. */
    @Test
    fun `supprimer est refuse sous verrou de l'app, telephone deverrouille ou non`() {
        for (appareilVerrouille in listOf(false, true)) {
            assertThat(refuseeSousVerrou(ACTION_DELETE, appareilVerrouille)).isTrue()
        }
    }

    /** 2026-12-18 — seul le message que la notification annonce s'efface : présent, reçu, dans cette conversation. */
    @Test
    fun `supprimer vise le message recu de la notification, rien d'autre`() {
        val ordinaire = conversation(id = 7L, auCoffre = false)
        assertThat(messageDeLaNotification(message(conversationId = 7L), ordinaire)).isTrue()

        assertThat(messageDeLaNotification(null, ordinaire)).isFalse()
        assertThat(messageDeLaNotification(message(conversationId = 8L), ordinaire)).isFalse()
        assertThat(messageDeLaNotification(message(conversationId = 7L, recu = false), ordinaire)).isFalse()
        assertThat(messageDeLaNotification(message(conversationId = 7L), null)).isFalse()
    }

    private fun message(conversationId: Long, recu: Boolean = true) = Message(
        id = 42L,
        conversationId = conversationId,
        address = "+33611111111",
        body = "Bonjour",
        type = Message.Type.SMS,
        direction = if (recu) Message.Direction.INCOMING else Message.Direction.OUTGOING,
        date = 0L,
        dateSent = null,
        read = false,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )
}
