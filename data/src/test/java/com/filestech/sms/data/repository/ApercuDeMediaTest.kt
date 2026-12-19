package com.filestech.sms.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-19 (Santiago, Galaxy S25, 1.34.0) — la forme exacte que [ApercuDeMedia.sansNomDeFichier] ramène au libellé.
 *
 * La passe réécrit des aperçus au démarrage : ce qu'elle reconnaît à tort, elle l'efface. Les cas négatifs comptent
 * donc autant que les positifs, et chacun est une forme qu'une personne peut réellement écrire.
 */
class ApercuDeMediaTest {

    @Test
    fun `chaque nom que l'appli fabrique est retire, le libelle reste`() {
        val cas = mapOf(
            // Le cas de Santiago : une photo rangée pour l'envoi.
            "🖼️ out-1797647140292-1941ab2c.jpg" to "🖼️",
            "🎞️ out-1797647140292-0f1e2d3c.mp4" to "🎞️",
            "🎤 voice-1797647140292-a1b2c3d4.3gp" to "🎤",
            "👤 out-1797647140292-a1b2c3d4.vcf" to "👤",
            "📎 out-1797647140292-a1b2c3d4.pdf" to "📎",
            // Une pièce reçue, telle que l'import la lisait dans le fournisseur.
            "🖼️ in-1797647140292-a1b2c3d4.jpeg" to "🖼️",
            // Une pièce préparée que le rangement n'a pas pu renommer : pas de préfixe.
            "🖼️ 1797647140292-a1b2c3d4.png" to "🖼️",
            // La même, compressée avant l'envoi (`ThreadViewModel`) : le nom de toute photo compressée jusqu'à la
            // 1.23.2, avant que le rangement existe.
            "🖼️ 1797647140292-1941ab2c-compressed.jpg" to "🖼️",
            // L'extension prise du type quand le fichier n'en avait pas.
            "📎 out-1797647140292-a1b2c3d4.bin" to "📎",
        )
        for ((apercu, attendu) in cas) {
            assertThat(ApercuDeMedia.sansNomDeFichier(apercu)).isEqualTo(attendu)
        }
    }

    @Test
    fun `un texte ecrit par quelqu'un n'est pas touche`() {
        val textes = listOf(
            "📎 files-tech.com",
            "🖼️ IMG_20261218_181500.jpg",
            "🖼️ photo-de-noel.jpg",
            "🖼️",
            "🖼️ ",
            "",
            "salut",
            "Ok gracias",
            // Le nom fabriqué, mais suivi d'un texte : c'est une phrase.
            "🖼️ out-1797647140292-1941ab2c.jpg et voilà",
            // Un autre emoji devant.
            "✅ out-1797647140292-1941ab2c.jpg",
            // Trop peu de chiffres pour une heure en millisecondes.
            "🖼️ out-179764-1941ab2c.jpg",
            // L'UUID de l'appli est en minuscules.
            "🖼️ out-1797647140292-1941AB2C.jpg",
            // Deux espaces.
            "🖼️  out-1797647140292-1941ab2c.jpg",
            // Un autre mot que « compressed » derrière le nom fabriqué.
            "🖼️ 1797647140292-1941ab2c-copie.jpg",
        )
        for (texte in textes) {
            assertThat(ApercuDeMedia.sansNomDeFichier(texte)).isNull()
        }
    }
}
