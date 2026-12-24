package com.filestech.sms.di

import com.filestech.sms.data.backup.BackupService
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.location.LocationResolver
import com.filestech.sms.data.mms.LecteurDeMmsARenvoyerRoom
import com.filestech.sms.data.mms.MmsSender
import com.filestech.sms.data.mms.OutgoingAttachmentStoreImpl
import com.filestech.sms.data.repository.BlockedNumberRepositoryImpl
import com.filestech.sms.data.repository.ContactRepositoryImpl
import com.filestech.sms.data.repository.ConversationMirror
import com.filestech.sms.data.repository.ConversationRepositoryImpl
import com.filestech.sms.data.repository.QuickReplyRepositoryImpl
import com.filestech.sms.data.repository.ScheduledMessageRepositoryImpl
import com.filestech.sms.data.repository.TypesDesPiecesJointesRoom
import com.filestech.sms.data.sender.SenderNameProviderImpl
import com.filestech.sms.data.sms.DefaultSmsAppManager
import com.filestech.sms.data.sms.SimsActivesAndroid
import com.filestech.sms.data.sms.SmsSenderImpl
import com.filestech.sms.data.sms.SystemCopyEraser
import com.filestech.sms.data.sms.TelephonyReader
import com.filestech.sms.data.sms.TelephonySystemCopyEraser
import com.filestech.sms.domain.backup.BackupRestorer
import com.filestech.sms.domain.clipboard.ClipboardCleaner
import com.filestech.sms.domain.emergency.IAmOkMessageProvider
import com.filestech.sms.domain.location.LocationProvider
import com.filestech.sms.domain.mms.LecteurDeMmsARenvoyer
import com.filestech.sms.domain.mms.MmsDispatcher
import com.filestech.sms.domain.mms.OutgoingAttachmentStore
import com.filestech.sms.domain.mms.SurveillanceDesEnvoisMms
import com.filestech.sms.domain.notification.AllNotificationsCanceller
import com.filestech.sms.domain.notification.ConversationNotificationCanceller
import com.filestech.sms.domain.pdf.PdfExporter
import com.filestech.sms.domain.repository.BlockedNumberRepository
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.OutgoingMessageMirror
import com.filestech.sms.domain.repository.QuickReplyRepository
import com.filestech.sms.domain.repository.ScheduledMessageRepository
import com.filestech.sms.domain.repository.TypesDesPiecesJointes
import com.filestech.sms.domain.safety.SafetyMessageTexts
import com.filestech.sms.domain.scheduler.ScheduledMessageScheduler
import com.filestech.sms.domain.security.PanicStateProvider
import com.filestech.sms.domain.sender.DefaultSmsAppChecker
import com.filestech.sms.domain.sender.SenderNameProvider
import com.filestech.sms.domain.sender.SentSmsRecorder
import com.filestech.sms.domain.sender.SimsActives
import com.filestech.sms.domain.sender.SmsSender
import com.filestech.sms.domain.settings.AppSettingsSource
import com.filestech.sms.domain.vault.VaultMover
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.security.VaultManager
import com.filestech.sms.system.clipboard.ClipboardCleanerImpl
import com.filestech.sms.system.emergency.IAmOkMessageProviderImpl
import com.filestech.sms.system.notifications.AllNotificationsCancellerImpl
import com.filestech.sms.system.notifications.IncomingMessageNotifier
import com.filestech.sms.system.pdf.ConversationPdfExporter
import com.filestech.sms.system.safety.AndroidSafetyMessageTexts
import com.filestech.sms.system.scheduler.ScheduledMessageSchedulerImpl
import com.filestech.sms.system.scheduler.SurveillanceDesEnvoisMmsWorkManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton
    abstract fun bindConversationRepository(impl: ConversationRepositoryImpl): ConversationRepository

    /**
     * v1.28.1 — l'effacement de la copie systeme d'un message. Interface pour que le contrat
     * destructeur soit falsifiable en test, cf. [com.filestech.sms.data.sms.SystemCopyEraser].
     */
    @Binds @Singleton
    abstract fun bindSystemCopyEraser(impl: TelephonySystemCopyEraser): SystemCopyEraser

    @Binds @Singleton
    abstract fun bindBlockedNumberRepository(impl: BlockedNumberRepositoryImpl): BlockedNumberRepository

    @Binds @Singleton
    abstract fun bindContactRepository(impl: ContactRepositoryImpl): ContactRepository

    @Binds @Singleton
    abstract fun bindQuickReplyRepository(impl: QuickReplyRepositoryImpl): QuickReplyRepository

    /** 2026-12-01 — garde-fou « code reçu ailleurs » (cf. `CodeRecuAilleurs`). */
    @Binds @Singleton
    abstract fun bindMessagesRecusRepository(
        impl: com.filestech.sms.data.repository.MessagesRecusRepositoryImpl,
    ): com.filestech.sms.domain.repository.MessagesRecusRepository

    /** 2026-12-23 — le point sur le cadenas de la liste (cf. `ConversationsViewModel.pointSurLeCoffre`). */
    @Binds @Singleton
    abstract fun bindNonLusDuCoffreRepository(
        impl: com.filestech.sms.data.repository.NonLusDuCoffreRepositoryImpl,
    ): com.filestech.sms.domain.repository.NonLusDuCoffreRepository

    @Binds @Singleton
    abstract fun bindScheduledMessageRepository(impl: ScheduledMessageRepositoryImpl): ScheduledMessageRepository

    @Binds @Singleton
    abstract fun bindSmsSender(impl: SmsSenderImpl): SmsSender

    // 2026-11-10 (v1.30.1) — la liste des SIM du choix de SIM, de la validation a l'envoi et des
    // etiquettes des bulles.
    @Binds @Singleton
    abstract fun bindSimsActives(impl: SimsActivesAndroid): SimsActives

    @Binds @Singleton
    abstract fun bindDefaultSmsAppChecker(impl: DefaultSmsAppManager): DefaultSmsAppChecker

    @Binds @Singleton
    abstract fun bindOutgoingAttachmentStore(impl: OutgoingAttachmentStoreImpl): OutgoingAttachmentStore

    @Binds @Singleton
    abstract fun bindScheduledMessageScheduler(impl: ScheduledMessageSchedulerImpl): ScheduledMessageScheduler

    // 2026-12-23 (courriel de Santiago) — le chien de garde propre à chaque envoi MMS.
    @Binds @Singleton
    abstract fun bindSurveillanceDesEnvoisMms(impl: SurveillanceDesEnvoisMmsWorkManager): SurveillanceDesEnvoisMms

    // 2026-12-23 (courriel de Santiago) — ce qu'il faut pour renvoyer un MMS en échec.
    @Binds @Singleton
    abstract fun bindLecteurDeMmsARenvoyer(impl: LecteurDeMmsARenvoyerRoom): LecteurDeMmsARenvoyer

    // 2026-12-24 (PR #164) — « an image », « a movie »… d'une réaction à un message sans texte.
    @Binds @Singleton
    abstract fun bindTypesDesPiecesJointes(impl: TypesDesPiecesJointesRoom): TypesDesPiecesJointes

    @Binds @Singleton
    abstract fun bindVaultMover(impl: VaultManager): VaultMover

    @Binds @Singleton
    abstract fun bindPanicStateProvider(impl: AppLockManager): PanicStateProvider

    @Binds @Singleton
    abstract fun bindLocationProvider(impl: LocationResolver): LocationProvider

    // v1.28.12 — les corps de SMS d'urgence et de Safety Call, dans la langue de l'application.
    // Meme motif que `bindIAmOkMessageProvider` ci-dessous, qui avait deja sorti le message
    // « Je vais bien » vers les ressources ; les trois modeles d'urgence, les trois de Safety
    // Call et les trois relances y etaient restes en francais en dur jusqu'ici.
    @Binds @Singleton
    abstract fun bindSafetyMessageTexts(impl: AndroidSafetyMessageTexts): SafetyMessageTexts

    @Binds @Singleton
    abstract fun bindSenderNameProvider(impl: SenderNameProviderImpl): SenderNameProvider

    @Binds @Singleton
    abstract fun bindPdfExporter(impl: ConversationPdfExporter): PdfExporter

    @Binds @Singleton
    abstract fun bindBackupRestorer(impl: BackupService): BackupRestorer

    @Binds @Singleton
    abstract fun bindIAmOkMessageProvider(impl: IAmOkMessageProviderImpl): IAmOkMessageProvider

    @Binds @Singleton
    abstract fun bindSentSmsRecorder(impl: TelephonyReader): SentSmsRecorder

    @Binds @Singleton
    abstract fun bindMmsDispatcher(impl: MmsSender): MmsDispatcher

    @Binds @Singleton
    abstract fun bindOutgoingMessageMirror(impl: ConversationMirror): OutgoingMessageMirror

    @Binds @Singleton
    abstract fun bindAppSettingsSource(impl: SettingsRepository): AppSettingsSource

    @Binds @Singleton
    abstract fun bindConversationNotificationCanceller(
        impl: IncomingMessageNotifier,
    ): ConversationNotificationCanceller

    // 2026-11-16 (v1.31.0) — une alerte repartie par l'autre SIM retire la notification d'échec du premier envoi.
    @Binds @Singleton
    abstract fun bindNotificationDEchecDEnvoi(
        impl: com.filestech.sms.system.notifications.OutgoingFailureNotifier,
    ): com.filestech.sms.domain.notification.NotificationDEchecDEnvoi

    // 2026-12-06 (courriel de Nicole) — un envoi programmé qui n'est pas parti se dit, cf. `ScheduledSendAttempt`.
    @Binds @Singleton
    abstract fun bindAvisDEnvoiProgramme(
        impl: com.filestech.sms.system.notifications.OutgoingFailureNotifier,
    ): com.filestech.sms.system.scheduler.AvisDEnvoiProgramme

    @Binds @Singleton
    abstract fun bindAllNotificationsCanceller(
        impl: AllNotificationsCancellerImpl,
    ): AllNotificationsCanceller

    @Binds @Singleton
    abstract fun bindClipboardCleaner(impl: ClipboardCleanerImpl): ClipboardCleaner
}
