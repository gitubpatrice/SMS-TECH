package com.filestech.sms.system.scheduler

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 (relecture GPT) — le worker de douze heures n'avance le curseur SMS que si personne ne l'a déplacé depuis
 * sa lecture ([curseurApresLImport]).
 *
 * Le cas qui perdait un SMS : il lit 7, voit jusqu'à 8 ; entre-temps le fournisseur est vidé et la synchronisation pose
 * -1 ; réécrire 8 remettait sous le curseur le SMS suivant, d'identifiant 1.
 */
class CurseurApresLImportTest {

    @Test
    fun personneNAToucheLeCurseur_ilAvance() {
        assertThat(curseurApresLImport(actuel = 7L, lu = 7L, vu = 8L)).isEqualTo(8L)
    }

    @Test
    fun redescenduEntreTemps_ilResteOuLaSynchronisationLAMis() {
        assertThat(curseurApresLImport(actuel = -1L, lu = 7L, vu = 8L)).isEqualTo(-1L)
        assertThat(curseurApresLImport(actuel = 5L, lu = 7L, vu = 8L)).isEqualTo(5L)
    }

    @Test
    fun avanceEntreTemps_ilNeRecuLePas() {
        assertThat(curseurApresLImport(actuel = 9L, lu = 7L, vu = 8L)).isEqualTo(9L)
    }

    @Test
    fun rienDeNouveau_ilNeBougePas() {
        assertThat(curseurApresLImport(actuel = 7L, lu = 7L, vu = 7L)).isEqualTo(7L)
        // Un fournisseur vidé, lu depuis -1 : rien au-dessus, le curseur reste -1.
        assertThat(curseurApresLImport(actuel = -1L, lu = -1L, vu = -1L)).isEqualTo(-1L)
    }
}
