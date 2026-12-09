package com.filestech.sms.ui.screens.thread

import com.filestech.sms.ui.screens.thread.LectureALEcran.Marquage
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-09 (courriel d'un utilisateur, Galaxy S26 sous Android 17) — la règle de [LectureALEcran], seule. Son câblage
 * dans le ViewModel est tenu par `LectureALEcranViewModelTest`.
 */
class LectureALEcranTest {

    private val lecture = LectureALEcran()

    @Test
    fun `a l'ouverture, la conversation est marquee lue et ses notifications retirees, meme a zero non-lu`() {
        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 0))
            .isEqualTo(Marquage.AVEC_NOTIFICATIONS)
    }

    @Test
    fun `un message arrive fil affiche est marque lu, sa notification laissee`() {
        lecture.decider(visible = true, appOuverte = true, nonLus = 0)

        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 1))
            .isEqualTo(Marquage.SANS_NOTIFICATIONS)
    }

    @Test
    fun `fil affiche sans non-lu, rien a faire`() {
        lecture.decider(visible = true, appOuverte = true, nonLus = 3)

        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 0)).isNull()
    }

    @Test
    fun `ecran cache, un message qui arrive reste non lu`() {
        lecture.decider(visible = true, appOuverte = true, nonLus = 0)

        assertThat(lecture.decider(visible = false, appOuverte = true, nonLus = 0)).isNull()
        assertThat(lecture.decider(visible = false, appOuverte = true, nonLus = 1)).isNull()
    }

    @Test
    fun `le fil qui redevient visible est marque lu, notifications retirees`() {
        lecture.decider(visible = true, appOuverte = true, nonLus = 0)
        lecture.decider(visible = false, appOuverte = true, nonLus = 2)

        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 2))
            .isEqualTo(Marquage.AVEC_NOTIFICATIONS)
    }

    @Test
    fun `application verrouillee, rien n'est lu, meme fil compose`() {
        assertThat(lecture.decider(visible = true, appOuverte = false, nonLus = 0)).isNull()
        assertThat(lecture.decider(visible = true, appOuverte = false, nonLus = 4)).isNull()
    }

    @Test
    fun `le deverrouillage qui laisse le fil visible compte comme un retour`() {
        lecture.decider(visible = true, appOuverte = false, nonLus = 4)

        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 4))
            .isEqualTo(Marquage.AVEC_NOTIFICATIONS)
    }

    @Test
    fun `un retour ne compte qu'une fois`() {
        lecture.decider(visible = true, appOuverte = true, nonLus = 0)

        // Un autre changement (compteur inchangé, verrou toujours ouvert) n'est pas un retour.
        assertThat(lecture.decider(visible = true, appOuverte = true, nonLus = 0)).isNull()
    }
}
