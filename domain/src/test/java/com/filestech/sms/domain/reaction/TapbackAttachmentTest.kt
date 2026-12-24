package com.filestech.sms.domain.reaction

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Les mots d'iOS relevés dans `chat.db` : `an image`, `a movie`, `an audio message` ; tout le
 * reste, GIF et inconnu compris, est `an attachment`.
 */
class TapbackAttachmentTest {

    @Test fun `still images are an image`() {
        assertThat(tapbackAttachmentOf(listOf("image/jpeg"))).isEqualTo(TapbackAttachment.IMAGE)
        assertThat(tapbackAttachmentOf(listOf("image/png", "IMAGE/HEIC"))).isEqualTo(TapbackAttachment.IMAGE)
        assertThat(TapbackAttachment.IMAGE.designe(listOf("image/jpeg"))).isTrue()
    }

    @Test fun `videos are a movie and audio is an audio message`() {
        assertThat(tapbackAttachmentOf(listOf("video/mp4", "VIDEO/3gpp"))).isEqualTo(TapbackAttachment.MOVIE)
        assertThat(tapbackAttachmentOf(listOf("audio/amr", "audio/mp4"))).isEqualTo(TapbackAttachment.AUDIO)
        assertThat(TapbackAttachment.MOVIE.noun).isEqualTo("a movie")
        assertThat(TapbackAttachment.AUDIO.noun).isEqualTo("an audio message")
    }

    @Test fun `GIF, contact card and unknown types are an attachment`() {
        listOf("image/gif", "text/x-vcard", "application/octet-stream").forEach {
            assertThat(tapbackAttachmentOf(listOf(it))).isEqualTo(TapbackAttachment.OTHER)
        }
        listOf("image/gif", "video/mp4", "audio/amr", "text/x-vcard").forEach {
            assertThat(TapbackAttachment.IMAGE.designe(listOf(it))).isFalse()
        }
    }

    @Test fun `mixed types are an attachment`() {
        assertThat(tapbackAttachmentOf(listOf("image/jpeg", "video/mp4"))).isEqualTo(TapbackAttachment.OTHER)
        assertThat(tapbackAttachmentOf(listOf("video/mp4", "audio/amr"))).isEqualTo(TapbackAttachment.OTHER)
        assertThat(TapbackAttachment.IMAGE.designe(listOf("image/jpeg", "video/mp4"))).isFalse()
    }

    @Test fun `no attachment is nothing`() {
        assertThat(tapbackAttachmentOf(emptyList())).isNull()
        assertThat(TapbackAttachment.IMAGE.designe(emptyList())).isFalse()
    }

    @Test fun `a word names its own kind, and an attachment anything but a still image`() {
        assertThat(TapbackAttachment.MOVIE.designe(listOf("video/mp4"))).isTrue()
        assertThat(TapbackAttachment.MOVIE.designe(listOf("audio/amr"))).isFalse()
        assertThat(TapbackAttachment.AUDIO.designe(listOf("video/mp4"))).isFalse()
        listOf("image/gif", "video/mp4", "audio/amr", "text/x-vcard").forEach {
            assertThat(TapbackAttachment.OTHER.designe(listOf(it))).isTrue()
        }
        assertThat(TapbackAttachment.OTHER.designe(listOf("image/jpeg"))).isFalse()
        assertThat(TapbackAttachment.OTHER.designe(emptyList())).isFalse()
    }
}
