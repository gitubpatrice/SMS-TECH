package com.filestech.sms.domain.reaction

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * v1.4.1 — locks down the wire compatibility between
 * [com.filestech.sms.domain.usecase.SendReactionUseCase.buildTapbackBody] (encoder) and
 * [IncomingReactionDecoder.decode] (decoder).
 *
 * Each scenario corresponds to a real shape the encoder is documented to emit, so any
 * future refactor of the Tapback wire format MUST keep the round-trip green.
 */
class IncomingReactionDecoderTest {

    // ──────────────── Tapback with preview (the common path) ────────────────

    @Test fun `decodes Tapback with simple ASCII preview`() {
        val result = IncomingReactionDecoder.decode("Reacted ❤️ to «Hello»")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isEqualTo("Hello")
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    @Test fun `decodes Tapback with truncation marker (strips the ellipsis)`() {
        // SMS Tech appends `…` when the original body was truncated to fit one
        // UCS-2 segment. The decoder must strip it so the caller can match
        // `body LIKE 'preview%'` against the stored outgoing message.
        val result = IncomingReactionDecoder.decode("Reacted 👍 to «Lorem ipsum dolor sit…»")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("👍")
        assertThat(result.previewPrefix).isEqualTo("Lorem ipsum dolor sit")
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    @Test fun `decodes Tapback with multi-codepoint emoji (ZWJ family)`() {
        // 👨‍👩‍👧 = man + ZWJ + woman + ZWJ + girl (4 code points, 7 UTF-16 units).
        val result = IncomingReactionDecoder.decode("Reacted 👨‍👩‍👧 to «Family pic»")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("👨‍👩‍👧")
        assertThat(result.previewPrefix).isEqualTo("Family pic")
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    @Test fun `decodes Tapback with Unicode preview characters`() {
        val result = IncomingReactionDecoder.decode("Reacted 🎉 to «Joyeux anniversaire !»")
        assertThat(result).isNotNull()
        assertThat(result!!.previewPrefix).isEqualTo("Joyeux anniversaire !")
    }

    // ──────────────── Tapback without preview (voice/image MMS) ────────────────

    @Test fun `decodes Tapback without preview as previewPrefix null`() {
        val result = IncomingReactionDecoder.decode("Reacted ❤️")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isNull()
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    // ──────────────── v1.4.1 — emoji-only candidate (Kind.EmojiOnly) ────────────────

    @Test fun `decodes single emoji body as EmojiOnly candidate`() {
        // SMS Tech's `reactionEmojiOnly` mode sends just the emoji. The decoder now
        // tags it [Kind.EmojiOnly] so the caller knows to apply the 5 min time
        // window check before folding it onto an outgoing message.
        val result = IncomingReactionDecoder.decode("❤️")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isNull()
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.EmojiOnly)
    }

    @Test fun `decodes ZWJ family emoji body as EmojiOnly candidate`() {
        val result = IncomingReactionDecoder.decode("👨‍👩‍👧")
        assertThat(result).isNotNull()
        assertThat(result!!.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.EmojiOnly)
    }

    @Test fun `decodes double emoji body as EmojiOnly (some users send two emojis)`() {
        val result = IncomingReactionDecoder.decode("❤️❤️")
        assertThat(result).isNotNull()
        assertThat(result!!.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.EmojiOnly)
    }

    @Test fun `emoji with trailing text is NOT decoded as EmojiOnly`() {
        // A real one-emoji-plus-text message ("❤️ je t'aime") must NOT slip through ;
        // it's a regular message that just happens to start with an emoji.
        assertThat(IncomingReactionDecoder.decode("❤️ je t'aime")).isNull()
        assertThat(IncomingReactionDecoder.decode("👍 great job!")).isNull()
        assertThat(IncomingReactionDecoder.decode("ok 👍")).isNull()
    }

    @Test fun `emoji-only body too long is NOT decoded (likely a long emoji-soup message)`() {
        // 20 hearts = 40 UTF-16 units, well past the [EMOJI_ONLY_MAX_UNITS] cap.
        // Likely a real expressive message, not a reaction.
        val longBody = "❤️".repeat(20)
        assertThat(IncomingReactionDecoder.decode(longBody)).isNull()
    }

    // ──────────────── Negative cases ────────────────

    @Test fun `plain text is NOT decoded`() {
        assertThat(IncomingReactionDecoder.decode("Hello, how are you?")).isNull()
        assertThat(IncomingReactionDecoder.decode("OK")).isNull()
        assertThat(IncomingReactionDecoder.decode("")).isNull()
        assertThat(IncomingReactionDecoder.decode("   ")).isNull()
    }

    @Test fun `text containing the word Reacted without the wire format is NOT decoded`() {
        // Defensive: a casual sentence starting with "Reacted" must not match.
        assertThat(IncomingReactionDecoder.decode("Reacted to your post earlier today.")).isNull()
        // Empty emoji slot is rejected.
        assertThat(IncomingReactionDecoder.decode("Reacted  to «Hello»")).isNull()
        // Empty preview slot is rejected.
        assertThat(IncomingReactionDecoder.decode("Reacted ❤️ to «»")).isNull()
    }

    @Test fun `decodes Tapback with leading and trailing whitespace`() {
        // Mobile carriers occasionally pad SMS bodies — the decoder trims first.
        val result = IncomingReactionDecoder.decode("  Reacted ❤️ to «Hello»  ")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isEqualTo("Hello")
    }

    // ──────────────── v1.6.0 audit Q4 — ReDoS regression ────────────────

    @Test fun `decode rejects oversized body fast (ReDoS guard)`() {
        // A malicious sender could craft a multi-part SMS like `Reacted ❤️ to «aaa…`
        // with no closing guillemet to force the non-greedy regex into catastrophic
        // backtracking. The MAX_DECODE_INPUT_LENGTH guard short-circuits before the
        // regex sees the input.
        val malicious = "Reacted ❤️ to «" + "a".repeat(3000)
        val start = System.currentTimeMillis()
        val result = IncomingReactionDecoder.decode(malicious)
        val elapsed = System.currentTimeMillis() - start
        assertThat(result).isNull()
        // Allow generous CI slack ; on a real device the guard returns in microseconds.
        assertThat(elapsed).isLessThan(200L)
    }

    @Test fun `SMS Tech's own forms are not read past the cap`() {
        // `❤️ «…»` and the French forms are only ever sent by SMS Tech, which stays under 400.
        val long = "a".repeat(400)
        assertThat(IncomingReactionDecoder.decode("❤️ «$long»")).isNull()
        assertThat(IncomingReactionDecoder.decode("Réagi par ❤️ à votre message : «$long»")).isNull()
        assertThat(IncomingReactionDecoder.decode("J'ai réagi par ❤️ à : «$long»")).isNull()
    }

    // ──────────────── Past the cap : a whole long message quoted ────────────────

    /** About 500 chars over several lines, trailing spaces included, as people type them. */
    private val longMessage: String =
        "Morning\nHope the trip went well \n\n" +
            "Lots going on here this week, the build broke twice and we spent a day on it. ".repeat(6) +
            "\n\nAnyway it is working now and helping a lot already"

    @Test fun `decodes an iPhone Apple verb quoting a message over the cap`() {
        // Seen on a real phone : `Liked “<505 chars>”`, 513 chars over SMS.
        assertThat(longMessage.length).isGreaterThan(480)
        val result = IncomingReactionDecoder.decode("Liked “$longMessage”")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("👍")
        assertThat(result.previewPrefix).isEqualTo(longMessage)
        assertThat(result.wasTruncated).isFalse()
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    @Test fun `decodes an iPhone Reacted form quoting a message over the cap`() {
        val result = IncomingReactionDecoder.decode("Reacted 👨‍👩‍👧 to “$longMessage”")
        assertThat(result!!.emoji).isEqualTo("👨‍👩‍👧")
        assertThat(result.previewPrefix).isEqualTo(longMessage)
    }

    @Test fun `decodes Google Messages quoting a message over the cap, hair spaces included`() {
        // Google Messages wraps the emoji and the quote in U+200A, seen on a real phone.
        val result = IncomingReactionDecoder.decode("\u200a🤔 to “\u200a$longMessage\u200a”\u200a")
        assertThat(result!!.emoji).isEqualTo("🤔")
        assertThat(result.previewPrefix).isEqualTo(longMessage)
    }

    @Test fun `a long quote ending with an ellipsis is marked truncated`() {
        val result = IncomingReactionDecoder.decode("Loved “$longMessage…”")
        assertThat(result!!.previewPrefix).isEqualTo(longMessage)
        assertThat(result.wasTruncated).isTrue()
    }

    @Test fun `long text that only looks like a quoted reaction stays text`() {
        val notReactions = listOf(
            "Talk to “$longMessage”", // not an emoji
            "Reacted to “$longMessage”", // Apple always names the emoji
            "Reacted hello to “$longMessage”", // ASCII is not an emoji
            "He said “$longMessage”",
            "Liked “$longMessage", // no closing quote
            "Liked “$longMessage” and more",
            "Liked “”" + " ".repeat(450), // empty quote, padded
            longMessage + " 👍 to “ok”", // the opening quote is far from the start
        )
        for (body in notReactions) {
            assertThat(body.length).isGreaterThan(400)
            assertThat(IncomingReactionDecoder.decode(body)).isNull()
        }
    }

    @Test fun `bodies far over the cap are read fast`() {
        val huge = 200_000
        val hostile = listOf(
            "Liked “" + "a".repeat(huge),
            "Reacted ❤️ to «" + "a".repeat(huge) + "»",
            "👍 to “" + " to “a".repeat(huge / 6) + "”",
            "Reacted" + " ".repeat(huge) + "”",
            "Reacted" + "\n \t".repeat(huge / 3) + "x to “a”",
            "“".repeat(huge) + "”",
        )
        for (body in hostile) {
            val start = System.currentTimeMillis()
            IncomingReactionDecoder.decode(body)
            assertThat(System.currentTimeMillis() - start).isLessThan(200L)
        }
    }

    @Test fun `decode stays fast on a malicious body just under the cap`() {
        // Many ` to “` and no closing quote : the worst case for the two lazy groups.
        val malicious = "Reacted ❤️" + " to “a".repeat(64)
        assertThat(malicious.length).isLessThan(400)
        val start = System.currentTimeMillis()
        assertThat(IncomingReactionDecoder.decode(malicious)).isNull()
        assertThat(System.currentTimeMillis() - start).isLessThan(200L)
    }

    /**
     * Pire cas de chaque motif cité, juste sous le plafond de 400, sans guillemet fermant : les
     * motifs d'iOS et de Google Messages sont nouveaux, les motifs français viennent de `main`.
     */
    @Test fun `every quoted pattern stays fast on a malicious body just under the cap`() {
        val malicious = listOf(
            "👍" + " to “a".repeat(65),
            "Loved “" + "a ".repeat(195),
            "X a réagi par ❤️" + " à votre message : «a".repeat(18),
            "Réagi par ❤️" + " à votre message : «a".repeat(18),
            "J'ai réagi par ❤️" + " à : «a".repeat(54),
            "❤️ «" + "a".repeat(390),
            // Une longue suite d'espaces que `\s+` et `(.+?)` se disputent : le pire cas des
            // motifs gourmands, que le plafond borne (cf. MAX_DECODE_INPUT_LENGTH).
            "Reacted" + " ".repeat(380) + "x",
            "Reacted x" + " ".repeat(380) + "y",
            "Réagi par" + " ".repeat(380) + "x",
            "X a réagi par" + " ".repeat(380) + "x",
            "J'ai réagi par" + " ".repeat(380) + "x",
            "Reacted" + "\n \t".repeat(128) + "x",
        )
        for (body in malicious) {
            assertThat(body.length).isLessThan(400)
            val start = System.currentTimeMillis()
            assertThat(IncomingReactionDecoder.decode(body)).isNull()
            assertThat(System.currentTimeMillis() - start).isLessThan(200L)
        }
    }

    @Test fun `decodes an iPhone reaction quoting a long message in full`() {
        // iOS quotes the whole message : a reaction to a 380-character message is that long,
        // and still fits under the cap.
        val long = "x".repeat(380)
        val result = IncomingReactionDecoder.decode("Loved “$long”")
        assertThat(result!!.previewPrefix).isEqualTo(long)
        assertThat(result.wasTruncated).isFalse()
    }

    @Test fun `decode accepts a realistic Tapback close to the cap`() {
        // A real Tapback with the longest preview SMS Tech ever emits stays under
        // 100 chars — confirm the cap doesn't reject legitimate inputs.
        val realistic = "Reacted ❤️ to «" + "x".repeat(50) + "»"
        val result = IncomingReactionDecoder.decode(realistic)
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("❤️")
    }

    // ──────────────── Apple's SMS fallback formats (iOS → us) ────────────────

    @Test fun `decodes Apple Reacted form with curly quotes`() {
        val result = IncomingReactionDecoder.decode("Reacted 😤 to “Also can you react to me?”")
        assertThat(result).isNotNull()
        assertThat(result!!.emoji).isEqualTo("😤")
        assertThat(result.previewPrefix).isEqualTo("Also can you react to me?")
        assertThat(result.wasTruncated).isFalse()
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
    }

    @Test fun `decodes Apple classic verbs`() {
        val disliked = IncomingReactionDecoder.decode("Disliked “message”")
        assertThat(disliked!!.emoji).isEqualTo("👎")
        assertThat(disliked.previewPrefix).isEqualTo("message")
        assertThat(disliked.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)

        val laughed = IncomingReactionDecoder.decode("Laughed at “x”")
        assertThat(laughed!!.emoji).isEqualTo("😂")
        assertThat(laughed.previewPrefix).isEqualTo("x")
    }

    @Test fun `decodes Apple reactions to an image without a preview`() {
        val reacted = IncomingReactionDecoder.decode("Reacted 😬 to an image")
        assertThat(reacted!!.emoji).isEqualTo("😬")
        assertThat(reacted.previewPrefix).isNull()
        assertThat(reacted.pieceJointe).isEqualTo(TapbackAttachment.IMAGE)
        assertThat(reacted.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)

        val loved = IncomingReactionDecoder.decode("Loved an image")
        assertThat(loved!!.emoji).isEqualTo("❤️")
        assertThat(loved.previewPrefix).isNull()
        assertThat(loved.pieceJointe).isEqualTo(TapbackAttachment.IMAGE)
        // Les autres formes ne visent pas une image.
        assertThat(IncomingReactionDecoder.decode("Loved “x”")!!.pieceJointe).isNull()

        val attachment = IncomingReactionDecoder.decode("Reacted 🙏 to an attachment")
        assertThat(attachment!!.emoji).isEqualTo("🙏")
        assertThat(attachment.pieceJointe).isEqualTo(TapbackAttachment.OTHER)
        assertThat(IncomingReactionDecoder.decode("Liked an attachment")!!.emoji).isEqualTo("👍")
    }

    @Test fun `decodes Apple reactions to a movie or an audio message`() {
        // Formes relevées dans un historique Messages réel (`chat.db`), y compris en SMS.
        mapOf(
            "Loved a movie" to "❤️",
            "Reacted 🔥 to a movie" to "🔥",
            "Liked an audio message" to "👍",
            "Reacted 💯 to an audio message" to "💯",
        ).forEach { (body, emoji) ->
            val decoded = IncomingReactionDecoder.decode(body)
            assertThat(decoded!!.emoji).isEqualTo(emoji)
            assertThat(decoded.previewPrefix).isNull()
            val genre = if ("movie" in body) TapbackAttachment.MOVIE else TapbackAttachment.AUDIO
            assertThat(decoded.pieceJointe).isEqualTo(genre)
        }
        assertThat(IncomingReactionDecoder.decode("Loved a moviegoer")).isNull()
    }

    @Test fun `ignores Reacted to an image without an emoji`() {
        assertThat(IncomingReactionDecoder.decode("Reacted to an image")).isNull()
    }

    @Test fun `tolerates non-breaking spaces from iOS, and keeps them in the quote`() {
        // Espaces entre les mots du motif ; la citation reste telle qu'envoyée, la comparaison
        // au message stocké les tient pour des espaces des deux côtés.
        val result = IncomingReactionDecoder.decode("Loved\u00A0“see you\u00A0soon”")
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isEqualTo("see you\u00A0soon")
    }

    @Test fun `a French quote keeps its narrow no-break space`() {
        val result = IncomingReactionDecoder.decode("Reacted 👍 to «Ça va\u202F?»")
        assertThat(result!!.previewPrefix).isEqualTo("Ça va\u202F?")
    }

    @Test fun `plain sentence starting with a verb is not a reaction`() {
        assertThat(IncomingReactionDecoder.decode("Loved the movie")).isNull()
    }

    @Test fun `decodes Apple classic verb with guillemets (non-English locales)`() {
        val result = IncomingReactionDecoder.decode("Loved «x»")
        assertThat(result!!.emoji).isEqualTo("❤️")
        assertThat(result.previewPrefix).isEqualTo("x")
    }

    // ──────────────── Google Messages (or Samsung) : `👍 to “…”` ────────────────

    @Test fun `decodes Google Messages emoji to quote with the whole message`() {
        val result = IncomingReactionDecoder.decode("👍 to “text here\nwith full newline quoted as well”")
        assertThat(result!!.emoji).isEqualTo("👍")
        assertThat(result.previewPrefix).isEqualTo("text here\nwith full newline quoted as well")
        assertThat(result.kind).isEqualTo(IncomingReactionDecoder.DecodedReaction.Kind.Tapback)
        assertThat(result.wasTruncated).isFalse()
        assertThat(result.pieceJointe).isNull()
    }

    @Test fun `decodes Google Messages form with other quotes and emoji`() {
        assertThat(IncomingReactionDecoder.decode("❤️ to \"ok\"")!!.emoji).isEqualTo("❤️")
        assertThat(IncomingReactionDecoder.decode("😂 to «ok»")!!.previewPrefix).isEqualTo("ok")
    }

    @Test fun `a sentence with to and a quote is not a reaction`() {
        assertThat(IncomingReactionDecoder.decode("Talk to “Bob”")).isNull()
        assertThat(IncomingReactionDecoder.decode("été to “x”")).isNull()
        assertThat(IncomingReactionDecoder.decode("👍 to “”")).isNull()
    }

    /** 2026-12-24 — un SMS ordinaire pris pour une réaction disparaît du fil : chacun de ceux-ci doit rester un texte. */
    @Test fun `an ordinary message is never taken for a reaction`() {
        val ordinaires = listOf(
            "Marie a réagi par téléphone à votre message",
            "Marie a réagi par téléphone à votre message : «Bonjour»",
            "Réagi par écrit à votre message",
            "J'ai réagi par réflexe",
            "J'ai réagi par téléphone à : «Bonjour»",
            "Reacted really badly to «I quit»",
            "Reacted badly to \"I quit\"",
            "Reacted énervé",
            "Reacted ❤️ and left to «Hello»",
            "été «Bonjour»",
            "Super👍 «Bonjour»",
            "É", "été", "да", "好的", "…", "¿?", "𠮷", "👍é",
            // Voisins d'emojis dans leurs blocs, mais du texte ; `○` veut dire « oui » en japonais.
            "○", "●", "✓", "★", "♪", "①", "■", "⌘", "↨", "🂡", "🄰", "Reacted ⌀ to «Hello»",
            // Du texte caché en lettres invisibles, hors d'un drapeau.
            "👍\uDB40\uDC61\uDB40\uDC62",
            // Les formes d'iPhone et de Google Messages (PR #164), courtes et longues.
            "Reacted badly to “I quit”", "Reacted énervé to “I quit”", "Reacted énervé to an image",
            "○ to “Hello”", "Super👍 to “Hello”",
            // Tapés à la main : un iPhone met toujours des guillemets courbes.
            "Loved \"Dune\"", "Liked \"Oppenheimer\"", "Loved \"${"a".repeat(450)}\"",
            // Un seul guillemet, à la fois ouvrant et fermant, puis des espaces.
            "👍 to \"" + " ".repeat(450), "Liked “" + " ".repeat(450), "\"" + " ".repeat(450),
            "Reacted énervé to “${"a".repeat(450)}”", "été to “${"a".repeat(450)}”", "○ to “${"a".repeat(450)}”",
        )
        for (texte in ordinaires) {
            assertWithMessage(texte).that(IncomingReactionDecoder.decode(texte)).isNull()
        }
    }

    @Test fun `every kind of emoji is still read, in every form`() {
        val emojis = listOf(
            "❤️", "❤", "👍🏽", "👨‍👩‍👧", "🏳️‍🌈", "🇫🇷",
            "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "‼️", "⁉️", "❓", "☹️", "✌🏻",
            "⭐", "⬆️", "↩️", "Ⓜ️", "⬛", "〰️",
            "🤷🏽‍♀️", "🀄", "🅰️", "🈶", "🫨", "ℹ️",
            "©️", "㊗️", "🫶", "❤️👍😂",
        )
        for (emoji in emojis) {
            val formes = listOf(
                "Reacted $emoji to «Hello»",
                "Reacted $emoji",
                "Marie a réagi par $emoji à votre message : «Hello»",
                "Marie a réagi par $emoji à votre message",
                "Réagi par $emoji à votre message : «Hello»",
                "Réagi par $emoji à votre message",
                "J'ai réagi par $emoji à : «Hello»",
                "J'ai réagi par $emoji",
                "$emoji «Hello»",
                "Reacted $emoji to “Hello”",
                "Reacted $emoji to an image",
                "$emoji to “Hello”",
                "$emoji to “${"a".repeat(450)}”",
                "Reacted $emoji to “${"a".repeat(450)}”",
                emoji,
            )
            for (forme in formes) {
                assertWithMessage(forme).that(IncomingReactionDecoder.decode(forme)?.emoji).isEqualTo(emoji)
            }
        }
        assertThat(IncomingReactionDecoder.decode("Reacted 1️⃣ to «Hello»")?.emoji).isEqualTo("1️⃣")
        assertThat(IncomingReactionDecoder.decode("1️⃣")).isNull()
    }
}
