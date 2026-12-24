package com.filestech.sms.data.repository

/**
 * 2026-12-23 — **le corps d'un message vocal envoyé** : « 🎤 0:12 », un aperçu que l'appli écrit pour la liste des
 * conversations (`ConversationMirror.upsertOutgoingMms`), et que le MMS lui-même ne porte pas (`MmsSender.sendVoiceMms`
 * part sans légende). Écrit et relu ici seulement : le renvoi d'un MMS ([com.filestech.sms.data.mms.LecteurDeMmsARenvoyerRoom])
 * doit le reconnaître pour ne pas l'envoyer comme une légende.
 */
internal object ApercuVocal {

    /** L'aperçu d'un message vocal de [durationMs] millisecondes. */
    fun de(durationMs: Long): String {
        val totalSec = (durationMs / 1000).coerceAtLeast(0)
        return "$MICRO %d:%02d".format(totalSec / 60, totalSec % 60)
    }

    /**
     * [corps] a la forme exacte de [de]. Les chiffres sont ceux de la langue du téléphone (`String.format` sans
     * `Locale`) : tout chiffre décimal Unicode est admis.
     */
    fun est(corps: String): Boolean = FORME.matches(corps)

    private const val MICRO = "🎤"
    private val FORME = Regex("""$MICRO \p{Nd}+:\p{Nd}{2}""")
}
