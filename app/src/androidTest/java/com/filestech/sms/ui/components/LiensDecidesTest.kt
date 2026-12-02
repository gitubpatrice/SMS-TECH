package com.filestech.sms.ui.components

import androidx.compose.ui.text.LinkAnnotation
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.domain.smishing.LienTouche
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-01 — **le garde-fou au toucher d'un lien, du texte du SMS au rappel** : `buildLinkifiedText` repère les liens
 * avec `android.util.Patterns` (d'où ce test instrumenté). Sans [onUrlClick], un lien s'ouvre de lui-même, comme
 * avant ; avec, il appelle le rappel avec sa cible sûre, que `LienTouche` juge. « \u0430 » est le « а » cyrillique.
 */
@RunWith(AndroidJUnit4::class)
class LiensDecidesTest {

    private fun lienTouche(texte: String): String? {
        var recu: String? = null
        val annote = buildLinkifiedText(texte, onUrlClick = { recu = it })
        val lien = annote.getLinkAnnotations(0, annote.length).single().item
        assertThat(lien).isInstanceOf(LinkAnnotation.Clickable::class.java)
        val clic = lien as LinkAnnotation.Clickable
        clic.linkInteractionListener?.onClick(clic)
        return recu
    }

    @Test
    fun sansRappelLeLienSOuvreDeLuiMeme() {
        val annote = buildLinkifiedText("Voir https://www.ameli.fr/assure merci")
        val lien = annote.getLinkAnnotations(0, annote.length).single().item
        assertThat((lien as LinkAnnotation.Url).url).isEqualTo("https://www.ameli.fr/assure")
    }

    @Test
    fun avecRappelLeLienAppelleLeRappelAvecSaCibleSure() {
        assertThat(lienTouche("Voir https://www.ameli.fr/assure merci")).isEqualTo("https://www.ameli.fr/assure")
        // Un domaine nu reçoit « https:// », comme pour un lien qui s'ouvre de lui-même.
        assertThat(lienTouche("Rendez-vous sur ameli.fr.")).isEqualTo("https://ameli.fr")
    }

    @Test
    fun lArobaseEtLesAlphabetsMelesArriventJusquALienTouche() {
        val arobase = lienTouche("Remboursement : https://www.ameli.fr@site-pirate.example/r")
        assertThat(LienTouche.avis(checkNotNull(arobase), messageSignale = false)?.motifs)
            .contains(LienTouche.Motif.AROBASE)
        val cyrillique = lienTouche("Connectez-vous : https://\u0430meli.fr/connexion")
        assertThat(LienTouche.avis(checkNotNull(cyrillique), messageSignale = false)?.motifs)
            .contains(LienTouche.Motif.ALPHABETS_MELES)
    }

    @Test
    fun laNotificationJugeExactementLesLiensDeLaBulle() {
        // Mêmes détection, ponctuation de queue et filtre de scheme que la bulle.
        assertThat(ciblesDesLiens("Voir ameli.fr, puis https://x.example/a. Merci"))
            .containsExactly("https://ameli.fr", "https://x.example/a")
            .inOrder()
        assertThat(ciblesDesLiens("Aucun lien ici, juste le 06 12 34 56 78.")).isEmpty()
    }
}
