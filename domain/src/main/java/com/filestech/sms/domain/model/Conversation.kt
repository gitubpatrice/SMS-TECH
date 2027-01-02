package com.filestech.sms.domain.model

data class Conversation(
    val id: Long,
    /**
     * `thread_id` du fournisseur système AOSP, ou `null` tant qu'aucun n'est connu — une
     * conversation créée depuis le composeur ou à la réception n'en a pas avant la resynchro.
     *
     * v1.28.3 — était `Long` avec la sentinelle `0L`. Cf. `ConversationEntity.threadId` : sous
     * l'index UNIQUE de la colonne, cette sentinelle partagée faisait s'entre-détruire les
     * conversations sans fil système.
     */
    val threadId: Long?,
    val addresses: List<PhoneAddress>,
    val displayName: String?,
    val lastMessageAt: Long,
    val lastMessagePreview: String?,
    val unreadCount: Int,
    val pinned: Boolean,
    val archived: Boolean,
    val muted: Boolean,
    val inVault: Boolean,
    val draft: String?,
    /** v1.11.0 — couleur ARGB de la bulle sortante. `null` = celle des réglages (`Appearance.defaultBubbleColorArgb`). */
    val bubbleColorArgb: Int? = null,
    /** v1.11.0 — URI `content://` d'un avatar custom choisi par l'user. `null` = la photo du contact, sinon ses initiales. */
    val avatarUri: String? = null,
    /**
     * v1.25.3 — vrai quand **toutes** les adresses du fil sont dans la liste noire.
     *
     * Calculé à la volée par `ConversationRepositoryImpl.observeAll`, jamais persisté : la liste
     * noire est la seule source de vérité, et une conversation redevient normale au déblocage.
     */
    val blocked: Boolean = false,
    /** v1.28.3 — nom choisi par l'utilisateur pour un groupe, local au téléphone. Cf. [GroupName]. */
    val customName: String? = null,
) {
    val isGroup: Boolean get() = addresses.size > 1

    /**
     * v1.28.3 — **la** règle de titre : nom choisi, sinon nom résolu, sinon les numéros. Six
     * sites la recalculaient chacun de leur côté ; un nom choisi aurait dû être ajouté six fois.
     */
    val title: String
        get() = customName?.takeIf { it.isNotBlank() }
            ?: displayName?.takeIf { it.isNotBlank() }
            ?: addresses.joinToString { it.raw }
    val firstAddress: PhoneAddress? get() = addresses.firstOrNull()

    /** 2027-01-02 — le numéro du contact d'une conversation à deux, pour sa photo ; `null` pour un groupe. */
    val numeroDuContact: String? get() = addresses.singleOrNull()?.raw
}
