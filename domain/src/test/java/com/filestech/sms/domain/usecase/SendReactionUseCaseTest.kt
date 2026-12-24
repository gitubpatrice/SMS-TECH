package com.filestech.sms.domain.usecase

import com.filestech.sms.domain.reaction.IncomingReactionDecoder
import com.filestech.sms.domain.reaction.TapbackAttachment
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * Garde de format : [buildTapbackBody] doit produire EXACTEMENT ce qu'iOS envoie
 * lui-même en repli SMS (`Reacted 😤 to “…”`, `Reacted 😬 to an image`),
 * faute de quoi l'iPhone du correspondant affiche une bulle texte au lieu d'un Tapback.
 *
 * `buildTapbackBody` est top-level dans le module domain (testable sans mocks).
 */
class SendReactionUseCaseTest {

    @Test fun `heart uses the Reacted form and curly quotes`() {
        assertThat(buildTapbackBody("❤️", "Salut on se voit demain ?"))
            .isEqualTo("Reacted ❤️ to “Salut on se voit demain ?”")
    }

    @Test fun `classic emoji are never turned into Apple verbs`() {
        listOf("❤", "👍", "👎", "😂", "‼️", "❓").forEach {
            assertThat(buildTapbackBody(it, "x")).isEqualTo("Reacted $it to “x”")
        }
    }

    @Test fun `other emoji use the Reacted form`() {
        assertThat(buildTapbackBody("😤", "Also can you react to me?"))
            .isEqualTo("Reacted 😤 to “Also can you react to me?”")
    }

    @Test fun `a long message is quoted in full, over several SMS`() {
        val long = "Salut, on se voit demain à 15h pour le café avec Jeanne et Pierre ? ".repeat(5)
        assertThat(buildTapbackBody("🔥", long)).isEqualTo("Reacted 🔥 to “${long.trim()}”")
    }

    @Test fun `a message up to 400 characters is quoted in full`() {
        // "Reacted 🔥 to “" + "”" = 14 + 2 (🔥 = 2 UTF-16 units) : 384 left.
        val fits = "x".repeat(384)
        val out = buildTapbackBody("🔥", fits)
        assertThat(out).isEqualTo("Reacted 🔥 to “$fits”")
        assertThat(out.length).isEqualTo(400)
    }

    @Test fun `past 400 characters the quote is cut and another SMS Tech still reads it`() {
        val out = buildTapbackBody("🔥", "x".repeat(385))
        assertThat(out).isEqualTo("Reacted 🔥 to “" + "x".repeat(383) + "…”")
        assertThat(out.length).isEqualTo(400)
        // Même limite que la lecture : la réaction coupée se décode encore.
        val decoded = IncomingReactionDecoder.decode(out)
        assertThat(decoded!!.wasTruncated).isTrue()
        assertThat(decoded.previewPrefix).isEqualTo("x".repeat(383))
    }

    @Test fun `a cut quote never splits an emoji`() {
        val out = buildTapbackBody("❤️", "x".repeat(382) + "😀😀😀")
        assertThat(out.length).isAtMost(400)
        assertThat(out).isEqualTo("Reacted ❤️ to “" + "x".repeat(382) + "…”")
    }

    @Test fun `inner whitespace and new lines are kept so iOS can match the message`() {
        assertThat(buildTapbackBody("❤️", "line one\nline  two"))
            .isEqualTo("Reacted ❤️ to “line one\nline  two”")
    }

    @Test fun `empty body without image falls back to short form`() {
        assertThat(buildTapbackBody("👍", "")).isEqualTo("Reacted 👍")
        assertThat(buildTapbackBody("🎉", " \n\t  ")).isEqualTo("Reacted 🎉")
    }

    @Test fun `empty body on an image uses Apple's image wording`() {
        assertThat(buildTapbackBody("❤️", "", TapbackAttachment.IMAGE)).isEqualTo("Reacted ❤️ to an image")
        assertThat(buildTapbackBody("😬", "", TapbackAttachment.IMAGE)).isEqualTo("Reacted 😬 to an image")
    }

    @Test fun `empty body on a video or audio uses Apple's movie and audio wording`() {
        assertThat(buildTapbackBody("❤️", "", TapbackAttachment.MOVIE)).isEqualTo("Reacted ❤️ to a movie")
        assertThat(buildTapbackBody("👍", "", TapbackAttachment.AUDIO)).isEqualTo("Reacted 👍 to an audio message")
    }

    @Test fun `empty body on another attachment uses Apple's attachment wording`() {
        assertThat(buildTapbackBody("👍", "", TapbackAttachment.OTHER)).isEqualTo("Reacted 👍 to an attachment")
        assertThat(buildTapbackBody("🙏", "", TapbackAttachment.OTHER)).isEqualTo("Reacted 🙏 to an attachment")
    }

    @Test fun `image with a caption quotes the caption`() {
        assertThat(buildTapbackBody("❤️", "beach day", TapbackAttachment.IMAGE)).isEqualTo("Reacted ❤️ to “beach day”")
    }

    @Test fun `leading and trailing whitespace is trimmed`() {
        assertThat(buildTapbackBody("😢", "   bonjour   ")).isEqualTo("Reacted 😢 to “bonjour”")
    }

    @Test fun `control characters other than new lines are neutralised`() {
        val out = buildTapbackBody("🙏", "Hello\u0000world\u0007")
        assertThat(out).doesNotContain("\u0000")
        assertThat(out).doesNotContain("\u0007")
        assertThat(out).isEqualTo("Reacted 🙏 to “Hello world”")
    }

    @Test fun `Y1 — bidi overrides, line separators and BOM are stripped`() {
        // Retirés, pas remplacés par une espace : la réception SMS Tech les retire du message stocké.
        assertThat(buildTapbackBody("👍", "‮Hello‬ World"))
            .isEqualTo("Reacted 👍 to “Hello World”")
        assertThat(buildTapbackBody("🔥", "foo bar")).isEqualTo("Reacted 🔥 to “foo bar”")
        assertThat(buildTapbackBody("🙏", "﻿hello")).isEqualTo("Reacted 🙏 to “hello”")
    }

    @Test fun `direction marks of Arabic, Hebrew and Persian text stay in the quote`() {
        // iOS compare la citation au message reçu, marques comprises ; SMS Tech les ignore des deux côtés.
        assertThat(buildTapbackBody("❤️", "\u200Fשלום\u200F abc"))
            .isEqualTo("Reacted ❤️ to “\u200Fשלום\u200F abc”")
        assertThat(buildTapbackBody("❤️", "سلام\u061C abc"))
            .isEqualTo("Reacted ❤️ to “سلام\u061C abc”")
        assertThat(buildTapbackBody("❤️", "abc\u200Edef"))
            .isEqualTo("Reacted ❤️ to “abc\u200Edef”")
    }

    // ──────────────── Guillemets selon la langue ────────────────

    @Test fun `guillemets wrap the quote, wording unchanged`() {
        val g = TapbackQuotes.GUILLEMETS
        assertThat(buildTapbackBody("❤️", "x", quotes = g)).isEqualTo("Reacted ❤️ to «x»")
        assertThat(buildTapbackBody("😤", "x", quotes = g)).isEqualTo("Reacted 😤 to «x»")
        assertThat(buildTapbackBody("❤️", "", TapbackAttachment.IMAGE, quotes = g)).isEqualTo("Reacted ❤️ to an image")
    }

    @Test fun `English, Dutch and Brazilian Portuguese use curly quotes`() {
        listOf(Locale.US, Locale.UK, Locale("en"), Locale("nl", "NL"), Locale("pt", "BR")).forEach {
            assertThat(tapbackQuotesFor(it)).isEqualTo(TapbackQuotes.CURLY)
        }
    }

    @Test fun `French, German, Italian, Spanish and European Portuguese use guillemets`() {
        listOf(Locale.FRANCE, Locale.GERMANY, Locale("it"), Locale("es"), Locale("pt", "PT")).forEach {
            assertThat(tapbackQuotesFor(it)).isEqualTo(TapbackQuotes.GUILLEMETS)
        }
    }
}
