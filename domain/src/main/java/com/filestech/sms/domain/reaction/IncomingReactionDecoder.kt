package com.filestech.sms.domain.reaction

/**
 * v1.4.1 — pure-Kotlin decoder for incoming SMS bodies that look like a reaction sent
 * back by another SMS Tech instance (or by Apple Messages / Google Messages, which use
 * the same Tapback wire format).
 *
 * Two formats produced by SMS Tech's own [com.filestech.sms.domain.usecase
 * .SendReactionUseCase.buildTapbackBody] are decoded :
 *
 *   - **`Reacted <emoji> to «<preview>»`** — the standard Tapback shape. The preview
 *     may end with `…` if SMS Tech had to truncate the original body to fit the
 *     UCS-2 70-char segment cap. The trailing `…` is stripped before exposing
 *     [DecodedReaction.previewPrefix] so the caller can match it as a `LIKE prefix%`
 *     against stored outgoing message bodies.
 *
 *   - **`Reacted <emoji>`** (no `to «…»` tail) — produced by SMS Tech when reacting to
 *     a message with no text body (a voice MMS / image without caption). The caller
 *     should match the most recent outgoing message in the conversation (ordered by
 *     date desc) as the target.
 *
 * **Pure emojis are NOT decoded.** SMS Tech's "emoji only" reaction mode (cf.
 * `SendingSettings.reactionEmojiOnly`) sends just the emoji byte sequence — but a
 * real text message containing only an emoji ("👍 great job!") is ambiguous and we
 * MUST NOT silently swallow it as a reaction. Users on emoji-only mode trade
 * cross-SMS-Tech badge rendering for legacy-OEM cleanliness.
 *
 * Stateless object, no Android dependency, fully unit-testable.
 */
object IncomingReactionDecoder {

    /**
     * Result of a successful decode.
     *
     * @property emoji  the verbatim emoji string the remote user reacted with. May be a
     *   multi-codepoint cluster (ZWJ family, flag, skin-tone modifier). Caller stores it
     *   in `messages.reaction_emoji` as-is.
     * @property previewPrefix the body prefix of the original message the remote reacted
     *   to, or `null` when the wire format had no `to «…»` segment (target = most recent
     *   outgoing in the conversation). The `…` truncation marker is stripped.
     * @property kind  signals to the caller how strict the matching against an outgoing
     *   message must be. [Kind.Tapback] = full verbose Tapback wire format, always safe
     *   to bind to ANY recent outgoing in the conversation. [Kind.EmojiOnly] = the body
     *   contained nothing but one-to-two emojis, which is ambiguous with a real "❤️"
     *   message — caller MUST require a recent outgoing within a tight time window
     *   (see [EMOJI_ONLY_REACT_WINDOW_MS]) to avoid promoting a genuine emoji message
     *   into a fake reaction.
     */
    data class DecodedReaction(
        val emoji: String,
        val previewPrefix: String?,
        val kind: Kind,
        /**
         * v1.6.2 — `true` quand l'encoder a tronqué le body original (preview suivi de
         * `…`) faute de tenir dans 1 segment UCS-2. Permet au matcher
         * [com.filestech.sms.data.repository.ConversationMirror.applyIncomingReaction]
         * de distinguer :
         *   - non tronqué : le `previewPrefix` est LE body complet → match EXACT
         *     (élimine l'ambiguïté quand plusieurs OUTGOING partagent un même
         *     préfixe court : "Hello" vs "Hello world").
         *   - tronqué : seul un préfixe est connu → match `STARTS WITH` reste l'unique
         *     stratégie possible (avec l'ambiguïté résiduelle inhérente au protocole).
         *
         * `false` pour [Kind.EmojiOnly] (pas de preview).
         */
        val wasTruncated: Boolean = false,
        /**
         * Le genre de pièce jointe visé par `Reacted <emoji> to an image` / `Loved a movie`… ; `null` pour une réaction à
         * un texte. L'appelant la pose sur le dernier message sortant qui porte une telle pièce
         * ([TapbackAttachment.designe]), et non sur le dernier message tout court.
         */
        val pieceJointe: TapbackAttachment? = null,
    ) {
        enum class Kind { Tapback, EmojiOnly }
    }

    /**
     * v1.4.1 — time window applied to [Kind.EmojiOnly] candidates : the caller only
     * promotes the SMS to a reaction badge if there is an outgoing message in the
     * conversation strictly younger than this. 5 min covers the realistic UX of a
     * friend reacting right after we typed something, while preventing a "❤️" SMS
     * sent days later (unrelated) from being misread as a reaction to our last DM.
     *
     * `internal` because the only consumer is [com.filestech.sms.data.repository
     * .ConversationMirror.applyIncomingReaction] in the same Gradle module —
     * keeping it out of the public surface follows the project's minimal-visibility
     * convention.
     */
    const val EMOJI_ONLY_REACT_WINDOW_MS: Long = 5 * 60 * 1_000L

    /**
     * Max number of UTF-16 code units accepted as a pure-emoji body. 16 covers up
     * to 2 ZWJ clusters (a man-woman-girl family = 7 code units, two of those = 14).
     * Anything longer is unlikely to be a reaction — almost certainly text.
     */
    private const val EMOJI_ONLY_MAX_UNITS: Int = 16

    /**
     * v1.5.1 — defensive cap on decoder input length. iPhones used to cut a Tapback's quote
     * at 50 chars + `…` so it fit in a single UCS-2 SMS segment (70 chars). Since iOS 26
     * (Sept 2025), iPhones and Google Messages quote the whole message over SMS, across
     * several segments. In one inspected Messages history (`chat.db`, a single user, so a
     * limited sample), the longest SMS Tapback an iPhone recognised was 299 chars (5 SMS).
     * On a real phone (2026-12-05) an iPhone sent `Liked “<505 chars>”` over SMS : 513 chars.
     *
     * The regexes below only ever see a body of at most [MAX_DECODE_INPUT_LENGTH] chars. This
     * neutralises a theoretical ReDoS on [TAPBACK_WITH_PREVIEW_REGEX] : an attacker sending a
     * multi-part SMS like `Reacted ❤️ to «aaaa…` (no closing guillemet, 3000 chars) would
     * otherwise force the regex engine into heavy backtracking on the non-greedy quantifiers.
     * A longer body goes to [decodeLongQuote] instead, which reads only the forms iPhones and
     * Google Messages send with a whole message quoted, without a regex over the quote.
     */
    private const val MAX_DECODE_INPUT_LENGTH: Int = 400

    /**
     * In [decodeLongQuote], the opening quote must come within this many chars : `Laughed at “`
     * is 12, `Reacted <emoji> to “` about 30 with a ZWJ family emoji.
     */
    private const val LONG_QUOTE_HEAD_MAX: Int = 48

    /** Opening quotes accepted by the quoted forms, the mirror of [CLOSING_QUOTES]. */
    private val OPENING_QUOTES: CharArray = charArrayOf('“', '"', '«')

    /**
     * Tries to decode [body] as a reaction-back. Returns `null` when [body] is plain
     * text — caller falls back to the regular "store as incoming SMS" path.
     */
    fun decode(body: String): DecodedReaction? {
        if (body.length > MAX_DECODE_INPUT_LENGTH) return decodeLongQuote(body)
        // iOS sépare parfois les mots par une espace insécable, que `\s` ne reconnaît pas : les
        // motifs lisent [trimmed], où elles sont des espaces. La citation, elle, est prise dans
        // [brut] aux mêmes positions (remplacement caractère pour caractère) : elle reste telle
        // qu'envoyée, et la comparaison au message stocké (`forQuoteMatch`, LIKE SQL) la voit
        // avec les mêmes caractères que lui.
        val brut = body.trim()
        val trimmed = body.replace('\u00A0', ' ').replace('\u202F', ' ').trim()
        if (trimmed.isEmpty()) return null

        // v1.8.1 — French readable WITH sender name prefix :
        // `<Nom> a réagi par <emoji> à votre message : «<preview>»`. Tried
        // FIRST because it's a strict super-pattern of the anonymous form.
        // The captured name is currently NOT exposed in DecodedReaction (the
        // caller already knows the contact via the SMS sender address), but
        // keeping the regex strict prevents misclassification of e.g.
        // "Réagi par X à votre message" as if it started with a name.
        READABLE_FR_NAMED_WITH_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[2].trim()
            val rawPreview = m.citation(3, brut)
            val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
            val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
            if (!estUnEmoji(emoji) || preview.isEmpty()) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = preview,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = wasTruncated,
            )
        }

        // v1.8.1 — French readable WITH sender name, no preview (MMS image) :
        // `<Nom> a réagi par <emoji> à votre message`.
        READABLE_FR_NAMED_NO_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[2]
            if (!estUnEmoji(emoji)) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = null,
                kind = DecodedReaction.Kind.Tapback,
            )
        }

        // v1.8.1 (wording neutral) — French readable WITHOUT name :
        // `Réagi par <emoji> à votre message : «<preview>»`.
        READABLE_FR_WITH_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1].trim()
            val rawPreview = m.citation(2, brut)
            val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
            val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
            if (!estUnEmoji(emoji) || preview.isEmpty()) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = preview,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = wasTruncated,
            )
        }

        // v1.8.1 — French readable WITHOUT name, no preview :
        // `Réagi par <emoji> à votre message`.
        READABLE_FR_NO_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1]
            if (!estUnEmoji(emoji)) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = null,
                kind = DecodedReaction.Kind.Tapback,
            )
        }

        // v1.9.0 — Emoji + quote compact format : `<emoji> «<preview>»`.
        // Strict : emoji = 1ʳᵉ token sans whitespace + au moins 1 codepoint
        // emoji vrai (cf. [estUnEmoji]). v1.9.0 audit fix SEC-7 :
        // l'ancien guard `emoji.all { it.code < 128 }` acceptait à tort un
        // mot accentué français (`été «aperçu»` → réaction faussement
        // décodée). Le nouveau guard exige au moins un char dans les blocs
        // emoji Unicode connus.
        //
        // Fast-path SEC-6 anti-ReDoS : on skip la regex si pas de guillemet
        // fermant (la regex non-greedy backtracke sur input pathologique).
        if (trimmed.contains('»') || trimmed.lastIndexOf('"') > 0) {
            EMOJI_WITH_QUOTE_REGEX.matchEntire(trimmed)?.let { m ->
                val emoji = m.groupValues[1]
                val rawPreview = m.citation(2, brut)
                if (!estUnEmoji(emoji)) return@let
                val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
                val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
                if (preview.isEmpty()) return@let
                return DecodedReaction(
                    emoji = emoji,
                    previewPrefix = preview,
                    kind = DecodedReaction.Kind.Tapback,
                    wasTruncated = wasTruncated,
                )
            }
        }

        // v1.8.1 — LEGACY v1.8.0 format (kept for backward compat) :
        // `J'ai réagi par <emoji> à : «<preview>»`. Run AFTER the new regex
        // so v1.8.1+ messages match the new (preferred) format first.
        READABLE_FR_LEGACY_WITH_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1].trim()
            val rawPreview = m.citation(2, brut)
            val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
            val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
            if (!estUnEmoji(emoji) || preview.isEmpty()) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = preview,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = wasTruncated,
            )
        }
        READABLE_FR_LEGACY_NO_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1]
            if (!estUnEmoji(emoji)) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = null,
                kind = DecodedReaction.Kind.Tapback,
            )
        }

        // Apple, reaction to an attachment : `Reacted 😬 to an image` / `Loved an attachment`,
        // `… a movie`, `… an audio message`.
        // No preview : the caller binds it to the most recent outgoing message with an
        // attachment, or stores the SMS as text when there is none ("Liked an image" typed
        // by hand in a conversation without attachments stays a message).
        APPLE_ATTACHMENT_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1].ifEmpty { APPLE_VERB_EMOJI.getValue(m.groupValues[2]) }
            if (!estUnEmoji(emoji)) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = null,
                kind = DecodedReaction.Kind.Tapback,
                pieceJointe = TapbackAttachment.entries.first { it.noun == m.groupValues[3].replace(ESPACES, " ") },
            )
        }

        // Apple, the six classic Tapbacks : `Loved “<message>”`, `Laughed at “<message>”`…
        APPLE_CLASSIC_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = APPLE_VERB_EMOJI.getValue(m.groupValues[1])
            val rawPreview = m.citation(2, brut)
            val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
            val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
            if (preview.isEmpty()) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = preview,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = wasTruncated,
            )
        }

        // Tapback with preview : `Reacted <emoji> to «<preview>»`. The `«` and `»` are
        // the Unicode guillemets that SMS Tech emits (forces UCS-2 single-segment).
        TAPBACK_WITH_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1].trim()
            val rawPreview = m.citation(2, brut)
            // v1.6.2 — capture si l'encoder a tronqué (marker `…` en queue). Le caller
            // utilise ce flag pour choisir entre match exact et match préfixe.
            val wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER)
            val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
            if (!estUnEmoji(emoji) || preview.isEmpty()) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = preview,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = wasTruncated,
            )
        }

        // Google Messages (or Samsung) : `👍 to “<message>”`.
        decodeEmojiToQuote(trimmed, brut)?.let { return it }

        // Tapback without preview : `Reacted <emoji>` (original message had no text body,
        // e.g. voice MMS / image-only). Caller matches the most recent outgoing message
        // in the conversation.
        //
        // The captured token MUST :
        //   - contain no whitespace (a real emoji never does ; "Reacted to your post"
        //     would otherwise be misread as emoji="to your post"),
        //   - be an emoji ([estUnEmoji]) : neither "Reacted hello" nor "Reacted énervé" is one.
        TAPBACK_NO_PREVIEW_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = m.groupValues[1]
            if (!estUnEmoji(emoji)) return null
            return DecodedReaction(
                emoji = emoji,
                previewPrefix = null,
                kind = DecodedReaction.Kind.Tapback,
            )
        }

        // v1.4.1 — emoji-only candidate (SendingSettings.reactionEmojiOnly = true). The
        // body contains nothing but one or two emojis. We tag it [Kind.EmojiOnly] so
        // the caller knows to require a tight time window before promoting it to a
        // reaction badge — a stand-alone "❤️" SMS is also a perfectly valid real
        // message and must not be silently folded onto an unrelated past outgoing.
        if (looksLikeEmojiOnly(trimmed)) {
            return DecodedReaction(
                emoji = trimmed,
                previewPrefix = null,
                kind = DecodedReaction.Kind.EmojiOnly,
            )
        }

        return null
    }

    /**
     * Le groupe [index] lu dans [brut] plutôt que dans le texte normalisé : la citation telle
     * qu'envoyée, espaces insécables comprises. Même longueur des deux côtés, donc mêmes positions.
     */
    private fun MatchResult.citation(index: Int, brut: String): String =
        groups[index]?.range?.let { brut.substring(it) }.orEmpty()

    /**
     * Google Messages (or Samsung) : `👍 to “<message>”`, the whole message quoted, new lines
     * included. Same emoji guard as the compact `<emoji> «…»` form, so a sentence like
     * `Talk to “Bob”` is never read as a reaction ; and the caller still requires a sent
     * message matching the quote, or the SMS stays text. Fast path : skip the regex unless the
     * body ends with a closing quote.
     */
    private fun decodeEmojiToQuote(trimmed: String, brut: String): DecodedReaction? {
        if (trimmed.last() !in CLOSING_QUOTES) return null
        val m = EMOJI_TO_QUOTE_REGEX.matchEntire(trimmed) ?: return null
        val emoji = m.groupValues[1]
        val rawPreview = m.citation(2, brut)
        val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
        if (!estUnEmoji(emoji) || preview.isEmpty()) return null
        return DecodedReaction(
            emoji = emoji,
            previewPrefix = preview,
            kind = DecodedReaction.Kind.Tapback,
            wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER),
        )
    }

    /**
     * A body over [MAX_DECODE_INPUT_LENGTH] : since iOS 26, an iPhone or Google Messages reacting
     * to a long message quotes it whole, so the reaction is as long as the message. Only their
     * forms are read here : `Liked “…”` (the six Apple verbs), `Reacted 😂 to “…”` and
     * `👍 to “…”`. SMS Tech's own forms (French, `❤️ «…»`) never go past 400 chars.
     *
     * Linear in the body's length, with no regex over the quote : the body must end with a
     * closing quote, the opening quote must sit in the first [LONG_QUOTE_HEAD_MAX] chars, and only
     * the head up to it goes through [LONG_QUOTE_HEAD_REGEX]. The quote is everything between the
     * two, what `(.+?)[”"»]$` captures in the short forms.
     */
    private fun decodeLongQuote(body: String): DecodedReaction? {
        val brut = body.trim()
        val trimmed = body.replace('\u00A0', ' ').replace('\u202F', ' ').trim()
        val closed = trimmed.lastOrNull()?.let { it in CLOSING_QUOTES } == true
        // Avant le dernier caractère : un `"` seul, ouvrant ET fermant, donnait une citation de longueur négative.
        val open = if (closed) trimmed.dropLast(1).take(LONG_QUOTE_HEAD_MAX).indexOfAny(OPENING_QUOTES) else -1
        val head = if (open >= 0) LONG_QUOTE_HEAD_REGEX.matchEntire(trimmed.substring(0, open + 1)) else null
        val emoji = head?.let(::longQuoteEmoji) ?: return null
        val rawPreview = brut.substring(open + 1, brut.length - 1)
        val preview = rawPreview.removeSuffix(TRUNCATION_MARKER).trim()
        return preview.takeIf { it.isNotEmpty() }?.let {
            DecodedReaction(
                emoji = emoji,
                previewPrefix = it,
                kind = DecodedReaction.Kind.Tapback,
                wasTruncated = rawPreview.trimEnd().endsWith(TRUNCATION_MARKER),
            )
        }
    }

    /**
     * The emoji a [LONG_QUOTE_HEAD_REGEX] match stands for, or `null` when its token is no emoji :
     * an Apple verb's emoji, or the token of `Reacted` or of Google Messages, held to the same [estUnEmoji]
     * as every other form.
     */
    private fun longQuoteEmoji(head: MatchResult): String? {
        val (verb, reacted, google) = head.destructured
        return when {
            verb.isNotEmpty() -> APPLE_VERB_EMOJI.getValue(verb)
            else -> reacted.ifEmpty { google }.takeIf(::estUnEmoji)
        }
    }

    /**
     * The head of a long quoted reaction, up to and including its opening quote : (1) an Apple
     * verb, (2) the emoji of `Reacted <emoji> to`, or (3) the emoji of Google Messages' `<emoji> to`.
     * Run on at most [LONG_QUOTE_HEAD_MAX] chars.
     */
    private val LONG_QUOTE_HEAD_REGEX = Regex(
        """^(?:(Loved|Liked|Disliked|Laughed at|Emphasized|Questioned)\s+[“«]|""" +
            """(?:Reacted\s+(\S+)|(\S+))\s+to\s+[“"«])$""",
    )

    /**
     * The body is nothing but one or two emojis : short enough ([EMOJI_ONLY_MAX_UNITS]), and [estUnEmoji] end to end.
     *
     * 2026-12-24 — it used to accept ANY non-ASCII text without a space. `É` ("yes" in Brazilian Portuguese), `да`,
     * `好的` or `…` sent within five minutes of one of our messages vanished from the thread and became its badge.
     *
     * Keycaps (`1️⃣`) stay out, as before : alone they are rather an answer ("1") than a reaction.
     */
    private fun looksLikeEmojiOnly(text: String): Boolean =
        text.length <= EMOJI_ONLY_MAX_UNITS && text.none { it.code < 128 } && estUnEmoji(text)

    private val ESPACES = Regex("\\s+")

    /** Lone Unicode horizontal ellipsis SMS Tech appends when the preview was truncated. */
    private const val TRUNCATION_MARKER: String = "…"

    /**
     * Matches `Reacted <emoji> to «<preview>»` with both standard Unicode guillemets
     * `«»` (what SMS Tech always emits) and a defensive ASCII fallback using the plain
     * double-quote `"..."` — covers carriers / OEMs that occasionally strip non-ASCII
     * punctuation from SMS bodies. The emoji group is non-greedy and the preview group
     * accepts any char (including new lines, defensively) because SMS Tech sanitises
     * but a third-party SMS app on the other end might inject CRLF that the parser
     * should still survive.
     *
     * `\s++` (possessive) here and in the French forms : a plain `\s+` next to a lazy `(.+?)`
     * lets both take the same spaces, and `Reacted` + 380 spaces cost ~60 ms (cubic). Possessive,
     * it never gives back what it took ; what follows (`to`, `à`, a quote, `:`) is never a space,
     * so the matches are the same, in about 1 ms.
     */
    private val TAPBACK_WITH_PREVIEW_REGEX = Regex(
        """^Reacted\s++(.+?)\s++to\s++[«"“](.+?)[»"”]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /** Apple's six classic Tapback verbs, and the emoji each stands for. */
    private val APPLE_VERB_EMOJI: Map<String, String> = mapOf(
        "Loved" to "❤️",
        "Liked" to "👍",
        "Disliked" to "👎",
        "Laughed at" to "😂",
        "Emphasized" to "‼️",
        "Questioned" to "❓",
    )

    /**
     * `Loved “<message>”` — what iOS sends over SMS for a classic Tapback. Seen in a real
     * Messages history (`chat.db`) for all six verbs, always with curly quotes.
     *
     * No straight `"` here, unlike the forms that carry an emoji : `Loved "Dune"` is a sentence someone types, and
     * nothing else would tell it from a reaction.
     */
    private val APPLE_CLASSIC_REGEX = Regex(
        """^(Loved|Liked|Disliked|Laughed at|Emphasized|Questioned)\s+[“«](.+?)[”»]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * `Reacted <emoji> to an image` / `Loved an attachment` — iOS reacting to a picture or a file.
     * A real Messages history (`chat.db`) shows `an image`, `a movie` and `an audio message`,
     * the last two over SMS too ; `an attachment` was never seen there but is kept.
     */
    private val APPLE_ATTACHMENT_REGEX = Regex(
        """^(?:Reacted\s+(\S+)\s+to|(Loved|Liked|Disliked|Laughed at|Emphasized|Questioned))\s+""" +
            """(an\s+image|an\s+attachment|a\s+movie|an\s+audio\s+message)$""",
    )

    /**
     * `👍 to “<message>”` — what Google Messages (or Samsung) sends for a reaction over SMS. In a
     * real Messages history (`chat.db`) the emoji arrives wrapped in U+200B (`​👍​ to “…”`) ; the
     * receiver's `stripInvisibleChars` removes it before decoding.
     */
    private val EMOJI_TO_QUOTE_REGEX = Regex(
        """^(\S+)\s+to\s+[“"«](.+?)[”"»]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /** Closing quotes accepted by the quoted forms, for the [EMOJI_TO_QUOTE_REGEX] fast path. */
    private const val CLOSING_QUOTES: String = "”\"»"

    /**
     * Matches `Reacted <emoji>` with no trailing `to «…»` segment. The capture group
     * is `\S+` (single token, no whitespace) so a casual sentence like
     * `"Reacted to your post earlier today."` cannot slip through ; the `decode`
     * function further rejects pure-ASCII tokens (real emoji always carry at least
     * one non-ASCII codepoint).
     */
    private val TAPBACK_NO_PREVIEW_REGEX = Regex("""^Reacted\s+(\S+)$""")

    /**
     * v1.8.1 — French readable WITH sender name + preview :
     * `<Nom> a réagi par <emoji> à votre message : «<preview>»`.
     * Capture groups : (1) name, (2) emoji, (3) preview.
     *
     * The name group is `[^\s].{0,38}[^\s]|[^\s]` — at most 40 chars, no leading
     * nor trailing whitespace, can be any non-control character (the encoder
     * already sanitises names via [SenderNameProvider]). Must NOT contain "a réagi"
     * to avoid greedily eating the rest of the sentence (use non-greedy plus the
     * explicit " a réagi" separator).
     */
    private val READABLE_FR_NAMED_WITH_PREVIEW_REGEX = Regex(
        """^(.{1,40}?)\s++a\s++réagi\s++par\s++(.+?)\s++à\s++votre\s++message\s*+:\s*+[«"](.+?)[»"]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * v1.8.1 — French readable WITH sender name, no preview (MMS image only) :
     * `<Nom> a réagi par <emoji> à votre message`.
     */
    private val READABLE_FR_NAMED_NO_PREVIEW_REGEX = Regex(
        """^(.{1,40}?)\s+a\s+réagi\s+par\s+(\S+)\s+à\s+votre\s+message$""",
    )

    /**
     * v1.8.1 (wording neutral) — French readable WITHOUT name, with preview :
     * `Réagi par <emoji> à votre message : «<preview>»`.
     */
    private val READABLE_FR_WITH_PREVIEW_REGEX = Regex(
        """^Réagi\s++par\s++(.+?)\s++à\s++votre\s++message\s*+:\s*+[«"](.+?)[»"]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * v1.8.1 — French readable WITHOUT name, no preview :
     * `Réagi par <emoji> à votre message`.
     */
    private val READABLE_FR_NO_PREVIEW_REGEX = Regex(
        """^Réagi\s+par\s+(\S+)\s+à\s+votre\s+message$""",
    )

    /**
     * v1.8.0 LEGACY — kept for retro-compat. Format
     * `J'ai réagi par <emoji> à : «<preview>»` emitted by v1.8.0 only.
     */
    private val READABLE_FR_LEGACY_WITH_PREVIEW_REGEX = Regex(
        """^J['’]ai\s++réagi\s++par\s++(.+?)\s++à\s*+:\s*+[«"](.+?)[»"]$""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * v1.8.0 LEGACY — `J'ai réagi par <emoji>` no preview.
     */
    private val READABLE_FR_LEGACY_NO_PREVIEW_REGEX = Regex(
        """^J['’]ai\s+réagi\s+par\s+(\S+)$""",
    )

    /**
     * v1.9.0 — format compact "emoji + citation" : `<emoji> «<preview>»`.
     * Emoji = 1ʳᵉ token sans whitespace, preview entre guillemets typographiques
     * `«»` (ou `"..."` ASCII en fallback gateway).
     *
     * **Audit fix SEC-6** : la classe négative `[^»"]+` remplace `.+?` pour
     * éliminer tout risque de backtracking catastrophique sur input
     * pathologique (ex: `❤️ «aaaa...` sans guillemet fermant). L'engine
     * ne peut plus revenir en arrière puisque chaque caractère est soit
     * accepté soit non-matchant définitivement. Plus de `DOT_MATCHES_ALL`
     * (les réactions sont mono-ligne).
     */
    private val EMOJI_WITH_QUOTE_REGEX = Regex(
        """^(\S+)\s+[«"]([^»"]{1,200})[»"]$""",
    )

    /**
     * 2026-12-24 — [texte] n'est fait QUE d'emojis, un au moins. Seule question posée par toutes les formes de réaction :
     * un SMS pris à tort pour une réaction disparaît du fil, alors qu'une réaction manquée reste lisible comme texte.
     *
     * Trois règles cohabitaient (« non vide », « un caractère non ASCII », « un caractère d'emoji quelque part ») et
     * laissaient passer des mots : « Marie a réagi par téléphone à votre message », `Reacted really badly to «…»`.
     *
     * Compté en points de code, et non en `Char` : un idéogramme rare (`𠮷`) est lui aussi une paire de substitution.
     */
    private fun estUnEmoji(texte: String): Boolean {
        val touche = texte.contains(CADRE_DE_TOUCHE)
        val drapeau = texte.contains(DRAPEAU_NOIR)
        var unEmoji = false
        var i = 0
        while (i < texte.length) {
            val point = texte.codePointAt(i)
            when {
                estUneBase(point) || (touche && point in TOUCHES) -> unEmoji = true
                !estUnLiant(point, drapeau) -> return false
            }
            i += Character.charCount(point)
        }
        return unEmoji
    }

    private fun estUneBase(point: Int): Boolean = EMOJIS.any { point in it }

    /**
     * Ce qui compose un emoji sans en être un : liant, sélecteurs de forme, cadre de touche, et les lettres invisibles d'un
     * drapeau régional, admises seulement avec le drapeau noir qui les porte.
     */
    private fun estUnLiant(point: Int, drapeau: Boolean): Boolean =
        point == 0x200D || point in 0xFE0E..0xFE0F || point == CADRE_DE_TOUCHE.code ||
            (drapeau && point in 0xE0020..0xE007F)

    private const val CADRE_DE_TOUCHE: Char = '\u20E3'

    private val TOUCHES: Set<Int> = "0123456789#*".map { it.code }.toSet()

    private const val DRAPEAU_NOIR: String = "\uD83C\uDFF4"

    /**
     * Les emojis d'Unicode (propriété `Emoji`), en hexadécimal ; la liste vient de `Character.isEmoji` (JDK 21, Unicode 15),
     * qu'Android n'offre pas à toutes ses versions. Au-delà du plan de base, les blocs réservés aux emojis sont pris
     * entiers, pour ceux des Unicode à venir.
     *
     * Pas de blocs entiers en deçà : `○` (« oui » en japonais), `✓`, `★`, `♪` ou `①` y voisinent avec les emojis, et sont
     * du texte (relectures GPT et Claude du 2026-12-24).
     */
    private const val PLAGES_EMOJIS: String =
        "A9 AE 203C 2049 2122 2139 2194-2199 21A9-21AA 231A-231B 2328 23CF 23E9-23F3 23F8-23FA 24C2 " +
            "25AA-25AB 25B6 25C0 25FB-25FE 2600-2604 260E 2611 2614-2615 2618 261D 2620 2622-2623 2626 262A " +
            "262E-262F 2638-263A 2640 2642 2648-2653 265F-2660 2663 2665-2666 2668 267B 267E-267F 2692-2697 " +
            "2699 269B-269C 26A0-26A1 26A7 26AA-26AB 26B0-26B1 26BD-26BE 26C4-26C5 26C8 26CE-26CF 26D1 " +
            "26D3-26D4 26E9-26EA 26F0-26F5 26F7-26FA 26FD 2702 2705 2708-270D 270F 2712 2714 2716 271D 2721 " +
            "2728 2733-2734 2744 2747 274C 274E 2753-2755 2757 2763-2764 2795-2797 27A1 27B0 27BF 2934-2935 " +
            "2B05-2B07 2B1B-2B1C 2B50 2B55 3030 303D 3297 3299 " +
            "1F004 1F0CF 1F170-1F171 1F17E-1F17F 1F18E 1F191-1F19A 1F1E6-1F1FF 1F201-1F202 1F21A 1F22F " +
            "1F232-1F23A 1F250-1F251 1F300-1F64F 1F680-1F6FF 1F7E0-1F7F0 1F90C-1F9FF 1FA70-1FAFF"

    private val EMOJIS: List<IntRange> = PLAGES_EMOJIS.split(' ').map { plage ->
        val bornes = plage.split('-').map { it.toInt(radix = 16) }
        bornes.first()..bornes.last()
    }
}
