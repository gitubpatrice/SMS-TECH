package com.filestech.sms.data.contacts

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-11 (courriel : dans un groupe, les numéros remplacent les noms) — **un numéro reçu sans « + » se cherche
 * aussi avec**, et seulement quand il ne trouve rien tel quel. Cf. [formeInternationale].
 */
class FormeInternationaleTest {

    @Test
    fun `un numero international prive de son plus le retrouve`() {
        assertThat(formeInternationale("18085550123")).isEqualTo("+18085550123")
        assertThat(formeInternationale("1 (808) 555-0123")).isEqualTo("+18085550123")
        assertThat(formeInternationale(" 447700900123 ")).isEqualTo("+447700900123")
        assertThat(formeInternationale("123456789012345")).isEqualTo("+123456789012345")
    }

    /** Contrôle négatif : chacune de ces formes est déjà complète, nationale, trop courte ou pas un numéro. */
    @Test
    fun `rien a essayer pour un numero deja international, national, court ou qui n'en est pas un`() {
        assertThat(formeInternationale("+18085550123")).isNull()
        assertThat(formeInternationale("0612345678")).isNull()
        assertThat(formeInternationale("00447700900123")).isNull()
        assertThat(formeInternationale("8085550123")).isNull()
        assertThat(formeInternationale("38600")).isNull()
        assertThat(formeInternationale("1234567890123456")).isNull()
        assertThat(formeInternationale("*#06#18085550123")).isNull()
        assertThat(formeInternationale("AMAZON")).isNull()
        assertThat(formeInternationale("")).isNull()
        // Chiffres arabo-indiens : `isDigit` les accepte, le fournisseur de contacts ne les compare pas.
        assertThat(formeInternationale("١٨٠٨٥٥٥٠١٢٣")).isNull()
    }

    @Test
    fun `la forme internationale n'est cherchee que si le numero tel quel ne trouve rien`() {
        val carnet = mapOf("+18085550123" to "Maman")
        val cherches = mutableListOf<String>()
        val chercher = { numero: String ->
            cherches += numero
            carnet[numero]
        }

        assertThat(chercherAvecRepli("18085550123", chercher)).isEqualTo("Maman")
        assertThat(cherches).containsExactly("18085550123", "+18085550123").inOrder()

        // Trouvé tel quel : pas de seconde recherche (contrôle négatif d'un repli qui passerait toujours).
        cherches.clear()
        assertThat(chercherAvecRepli("+18085550123", chercher)).isEqualTo("Maman")
        assertThat(cherches).containsExactly("+18085550123")

        // Rien à essayer : une seule recherche, et rien de trouvé.
        cherches.clear()
        assertThat(chercherAvecRepli("0612345678", chercher)).isNull()
        assertThat(cherches).containsExactly("0612345678")
    }
}
