package com.filestech.sms.ui.screens.thread

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 2026-12-09 (1.34.0, courriel de Jim) — **le décodeur réel lit l'en-tête d'une vraie photo**, et pas celui d'un
 * fichier qu'il ne connaît pas.
 *
 * C'est la moitié que la JVM ne peut pas mesurer (`PhotoPriseOuIllisibleTest`) : sans elle, une photo lisible mais
 * trop lourde pourrait être déclarée « illisible », et l'utilisateur ne saurait plus qu'il suffit de retirer une
 * pièce. Témoins positifs : JPEG et PNG ; négatifs : octets quelconques, fichier vide, fichier absent.
 */
@RunWith(AndroidJUnit4::class)
class EnTeteDImageTest {

    private val dossier = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "test-en-tete")
        .apply { mkdirs() }

    @After
    fun nettoie() {
        dossier.deleteRecursively()
    }

    private fun image(nom: String, format: Bitmap.CompressFormat): File {
        val bitmap = Bitmap.createBitmap(LARGEUR, HAUTEUR, Bitmap.Config.ARGB_8888)
        return File(dossier, nom).also { f ->
            f.outputStream().use { bitmap.compress(format, QUALITE, it) }
            bitmap.recycle()
        }
    }

    @Test
    fun un_jpeg_et_un_png_sont_lisibles() {
        assertThat(enTeteDImageLisible(image("photo.jpg", Bitmap.CompressFormat.JPEG))).isTrue()
        assertThat(enTeteDImageLisible(image("capture.png", Bitmap.CompressFormat.PNG))).isTrue()
    }

    @Test
    fun des_octets_quelconques_un_fichier_vide_ou_absent_ne_le_sont_pas() {
        val quelconque = File(dossier, "photo.heic").apply { writeBytes(ByteArray(4_096) { (it % 251).toByte() }) }
        val vide = File(dossier, "vide.jpg").apply { writeBytes(ByteArray(0)) }

        assertThat(enTeteDImageLisible(quelconque)).isFalse()
        assertThat(enTeteDImageLisible(vide)).isFalse()
        assertThat(enTeteDImageLisible(File(dossier, "absente.jpg"))).isFalse()
    }

    private companion object {
        const val LARGEUR = 64
        const val HAUTEUR = 48
        const val QUALITE = 80
    }
}
