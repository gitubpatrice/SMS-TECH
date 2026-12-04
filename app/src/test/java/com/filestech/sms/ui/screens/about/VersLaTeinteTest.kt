package com.filestech.sms.ui.screens.about

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Le fond des mains jointes du remerciement ramené à une teinte — blanc le 2026-11-18, OR depuis le 2026-12-04
 * (Patrice : « les mains couleur OR pas blanche », comme dans Notes Tech) —, son relief gardé en teintes plus claires et
 * plus sombres. La matrice est appliquée ici à la main, comme Android l'applique :
 * R' = m0·R + m1·G + m2·B + m3·A + m4, composantes et décalage en 0-255.
 */
class VersLaTeinteTest {

    private val plancher = 0.45f
    private val or = Color(0xFFB8860B)

    private fun applique(teinte: Color, couleur: FloatArray, plancher: Float = this.plancher): FloatArray {
        val m = versLaTeinte(teinte, plancher).values
        val en255 = FloatArray(4) { couleur[it] * 255f }
        return FloatArray(4) { ligne ->
            (0 until 4).sumOf { colonne -> (m[ligne * 5 + colonne] * en255[colonne]).toDouble() }.toFloat() +
                m[ligne * 5 + 4]
        }.map { it / 255f }.toFloatArray()
    }

    @Test
    fun `le blanc devient la teinte elle-meme`() {
        val r = applique(or, floatArrayOf(1f, 1f, 1f, 1f))
        assertThat(r[0]).isWithin(EPS).of(or.red)
        assertThat(r[1]).isWithin(EPS).of(or.green)
        assertThat(r[2]).isWithin(EPS).of(or.blue)
    }

    @Test
    fun `le noir devient la part plancher de la teinte, un or plus sombre, jamais noir`() {
        val r = applique(or, floatArrayOf(0f, 0f, 0f, 1f))
        assertThat(r[0]).isWithin(EPS).of(or.red * plancher)
        assertThat(r[1]).isWithin(EPS).of(or.green * plancher)
        assertThat(r[2]).isWithin(EPS).of(or.blue * plancher)
    }

    @Test
    fun `chaque pixel prend la nuance de la teinte, et le plus clair reste plus clair`() {
        val rouge = applique(or, floatArrayOf(1f, 0f, 0f, 1f))
        // Les proportions de l'or : les couleurs propres de l'émoji ont disparu.
        assertThat(rouge[1] / rouge[0]).isWithin(EPS).of(or.green / or.red)
        assertThat(rouge[2] / rouge[0]).isWithin(EPS).of(or.blue / or.red)
        val jaune = applique(or, floatArrayOf(1f, 0.85f, 0.3f, 1f))
        val orange = applique(or, floatArrayOf(0.9f, 0.5f, 0.1f, 1f))
        assertThat(jaune[0]).isGreaterThan(orange[0])
    }

    @Test
    fun `le blanc pour teinte redonne les mains du 18-11, blanches aux traits gris pale`() {
        val blanc = applique(Color.White, floatArrayOf(1f, 1f, 1f, 1f), plancher = 0.72f)
        for (i in 0 until 3) assertThat(blanc[i]).isWithin(EPS).of(1f)
        val trait = applique(Color.White, floatArrayOf(0f, 0f, 0f, 1f), plancher = 0.72f)
        for (i in 0 until 3) assertThat(trait[i]).isWithin(EPS).of(0.72f)
    }

    @Test
    fun `l alpha est garde tel quel`() {
        assertThat(applique(or, floatArrayOf(1f, 0.3f, 0.2f, 0.35f))[3]).isWithin(EPS).of(0.35f)
    }

    private companion object {
        const val EPS = 1e-3f
    }
}
