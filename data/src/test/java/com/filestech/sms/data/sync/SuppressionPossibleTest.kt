package com.filestech.sms.data.sync

import com.filestech.sms.data.sms.TelephonyReader.SmsFingerprint
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 (point L4 de l'audit de la 1.32.0) — **quand le rapprochement des suppressions peut se passer de tout
 * relire** ([DeletionReconciliation.suppressionPossible]).
 *
 * Chaque insertion dans la table `sms` prend « plus grand identifiant + 1 » : sans suppression, le nombre de lignes
 * et le plus grand identifiant montent du même écart. Le bord dangereux est de déclarer « aucune suppression » à
 * tort — le message effacé ailleurs resterait affiché ; l'autre bord ne coûte qu'une relecture de trop.
 */
class SuppressionPossibleTest {

    private val avant = SmsFingerprint(count = 10, maxId = 20)

    private fun possible(apres: SmsFingerprint, depuis: SmsFingerprint? = avant) =
        DeletionReconciliation.suppressionPossible(depuis, apres)

    @Test fun `rien ne change, ou seulement des insertions, ne relit pas`() {
        // Un message lu ou marqué : ni le nombre ni le plus grand identifiant ne bougent.
        assertThat(possible(SmsFingerprint(count = 10, maxId = 20))).isFalse()
        // Deux messages reçus ou envoyés : +2 et +2.
        assertThat(possible(SmsFingerprint(count = 12, maxId = 22))).isFalse()
    }

    @Test fun `toute suppression relit`() {
        // Un message ancien supprimé.
        assertThat(possible(SmsFingerprint(count = 9, maxId = 20))).isTrue()
        // Un message ancien supprimé, un nouveau reçu : le nombre ne bouge pas, l'identifiant si.
        assertThat(possible(SmsFingerprint(count = 10, maxId = 21))).isTrue()
        // Le plus récent supprimé : l'identifiant maximal baisse avec le nombre.
        assertThat(possible(SmsFingerprint(count = 9, maxId = 19))).isTrue()
        // Deux anciens supprimés, deux reçus : le nombre revient, l'identifiant a monté de deux.
        assertThat(possible(SmsFingerprint(count = 10, maxId = 22))).isTrue()
        // Un ancien et le plus récent supprimés, trois reçus.
        assertThat(possible(SmsFingerprint(count = 11, maxId = 22))).isTrue()
    }

    @Test fun `sans empreinte de depart, illisible ou vide, on relit`() {
        // Un processus qui démarre n'a pas d'empreinte : il relit une fois.
        assertThat(possible(SmsFingerprint(count = 10, maxId = 20), depuis = null)).isTrue()
        // Une requête qui échoue rend (0, 0), comme un fournisseur vide : les deux font relire, même deux fois de
        // suite (relecture GPT), le chemin complet distingue l'un de l'autre.
        assertThat(possible(SmsFingerprint(count = 0, maxId = 0))).isTrue()
        assertThat(possible(SmsFingerprint(count = 0, maxId = 0), depuis = SmsFingerprint(count = 0, maxId = 0)))
            .isTrue()
    }

    @Test fun `un ecart que rien n explique relit aussi`() {
        // Une ligne invisible pour cet utilisateur (la SIM d'un autre) a pris un identifiant : +1 et +2.
        assertThat(possible(SmsFingerprint(count = 11, maxId = 22))).isTrue()
    }

    @Test fun `les angles morts ecrits`() {
        // Le plus récent supprimé PUIS un nouveau reçu, entre deux passes : il reprend le même identifiant, et
        // l'empreinte ne bouge pas. Le rapprochement ne le voyait pas non plus — l'identifiant existe de nouveau.
        assertThat(possible(SmsFingerprint(count = 10, maxId = 20))).isFalse()
        // Un ancien supprimé, compensé au même instant par une restauration à identifiant explicite dans un AUTRE
        // trou (relecture GPT) : même empreinte. Retardé seulement : la relecture complète suivante voit l'absence.
        // (Au MÊME identifiant, c'est l'identifiant redonné ci-dessus, que le rapprochement ne voit pas non plus.)
        assertThat(possible(SmsFingerprint(count = 10, maxId = 20))).isFalse()
    }
}
