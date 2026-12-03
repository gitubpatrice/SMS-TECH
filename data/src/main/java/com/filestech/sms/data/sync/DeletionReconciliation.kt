package com.filestech.sms.data.sync

import com.filestech.sms.data.sms.TelephonyReader

/**
 * v1.27.2 (audit Codex du 2026-08-05, C-03 / C-04) — **la décision d'effacer**, isolée du monde.
 *
 * # Pourquoi cette extraction
 *
 * `reconcileDeletions` est le **seul chemin automatique de l'application qui supprime des
 * messages**. Il vivait entier dans [TelephonySyncManager], donc derrière un `ContentResolver`,
 * donc hors de portée de tout test JVM — et c'est précisément là que deux défauts ont vécu :
 *
 *  - le garde-fou de proportionnalité ne se déclenchait qu'**au-dessus** de 50 %. Une lecture
 *    partielle rendant 60 identifiants sur 100 donnait 40 % de manquants : aucune vérification, et
 *    **40 messages parfaitement valides étaient effacés définitivement** ;
 *  - la « seconde lecture » censée confirmer une suppression massive n'était pas une observation
 *    indépendante. Même fournisseur, même projection, même processus, quelques millisecondes
 *    d'écart : une troncature déterministe se reproduit à l'identique et validait l'effacement.
 *
 * Les deux venaient de la même erreur de raisonnement : **déduire une suppression de l'absence
 * dans une liste**. Une liste peut être incomplète ; c'est même le mode de défaillance normal
 * d'une lecture paginée.
 *
 * # Le protocole
 *
 *  1. **Candidats** — les lignes miroitées absentes de la lecture globale. À ce stade, ce ne sont
 *     que des *soupçons*, jamais des preuves.
 *  2. **Preuve individuelle** — chaque candidat est interrogé par son identifiant, via [probe].
 *     C'est une question fermée, insensible à la pagination : « celle-ci existe-t-elle ? ».
 *     `null` = on n'a pas pu savoir, et l'on ne touche alors à rien.
 *  3. **Deux passes** — l'absence doit être constatée **deux fois de suite** avant l'effacement.
 *     Ceinture par-dessus les bretelles : un fournisseur momentanément aveugle sur une passe ne
 *     détruit rien.
 *
 * Ne rien supprimer se rattrape toujours à la passe suivante ; supprimer à tort, jamais. Toute
 * ambiguïté penche donc vers la conservation.
 */
internal object DeletionReconciliation {

    /**
     * v1.27.2 (audit Codex final, F-04) — sondes unitaires autorisees par passe.
     *
     * 300 : assez pour absorber d'un coup toute suppression realiste faite depuis une autre
     * application, assez peu pour qu'une lecture globale defaillante sur un historique de plusieurs
     * dizaines de milliers de messages ne bloque pas la synchronisation.
     */
    const val MAX_PROBES_PER_PASS = 300

    /**
     * 2026-12-02 (point L4 de l'audit de la 1.32.0) — **une suppression a-t-elle pu avoir lieu dans le fournisseur
     * entre deux empreintes** ([TelephonyReader.snapshotSmsFingerprint]) ? `false` permet de sauter le rapprochement,
     * qui relit TOUS les identifiants de SMS, de la base comme du fournisseur.
     *
     * La table `sms` d'AOSP (`_id INTEGER PRIMARY KEY`) numérote chaque insertion « plus grand identifiant + 1 ».
     * Quand toutes les insertions sont ainsi numérotées et visibles de cet utilisateur, le nombre de lignes et le plus
     * grand identifiant montent donc du même écart ; supprimer une ligne rompt l'égalité, ou fait baisser le plus
     * grand identifiant. Un message lu, envoyé ou reçu ne relance plus la relecture : dans un profil secondaire, chaque
     * écriture du profil principal déclenchait une passe, et chaque passe la relisait entière.
     *
     * Toute autre forme d'écart (une ligne invisible pour cet utilisateur, filtrée par `sub_id`, qui prend un
     * identifiant) fait relire : l'erreur va du côté sûr. Un fournisseur vu vide aussi, parce qu'une lecture
     * impossible rend la même empreinte `(0, 0)` : le chemin complet sait les distinguer. Sans empreinte de départ
     * ([avant] `null`, un processus qui démarre), on relit.
     *
     * Deux angles morts, écrits et testés :
     *  - un identifiant supprimé puis REDONNÉ à un autre message — en haut de la table par le fournisseur, ou par une
     *    restauration qui écrit l'identifiant elle-même. Le rapprochement ne le voit pas non plus (l'identifiant
     *    existe de nouveau), ni l'import (il est sous le curseur) : [IdentifiantsRedonnes] le rattrape avant l'import ;
     *  - une suppression compensée au même instant par une insertion à identifiant explicite dans un AUTRE trou.
     *    Celle-là n'est que retardée : la relecture complète suivante compare des listes entières et la trouve —
     *    une autre suppression, un processus qui démarre, et au plus tard au bout d'un jour
     *    (`TelephonySyncManager.RELECTURE_COMPLETE_MAX_MS`).
     */
    fun suppressionPossible(avant: TelephonyReader.SmsFingerprint?, apres: TelephonyReader.SmsFingerprint): Boolean =
        avant == null || apres.count == 0 || apres.maxId < avant.maxId ||
            (apres.count - avant.count).toLong() != apres.maxId - avant.maxId

    /**
     * @param toDelete les URI dont l'absence est **prouvée individuellement et confirmée** sur deux
     *   passes. C'est la seule liste qu'il soit légitime d'effacer.
     * @param nextPending les URI vues absentes à cette passe, à reporter à la suivante.
     * @param unverified nombre de candidats dont l'absence n'a **pas** pu être prouvée. Un nombre
     *   élevé est la signature d'une lecture globale incomplète — à tracer, jamais à ignorer.
     */
    data class Decision(
        val toDelete: List<String>,
        val nextPending: Set<String>,
        val unverified: Int,
        /**
         * Candidats **non sondes** a cette passe, faute de budget. Ils reviendront au tour suivant.
         * Toujours a tracer : un nombre non nul signifie que la reconciliation n'a pas fini.
         */
        val deferred: Int,
    )

    /**
     * @param mirrored URI SMS présentes dans notre miroir.
     * @param aliveUris URI reconstituées depuis la lecture globale du fournisseur.
     * @param pending URI vues absentes à la passe **précédente**.
     * @param probe preuve individuelle : `true` = existe encore, `false` = réellement supprimée,
     *   `null` = indéterminable.
     */
    fun decide(
        mirrored: List<String>,
        aliveUris: Set<String>,
        pending: Set<String>,
        probe: (String) -> Boolean?,
    ): Decision {
        val candidates = mirrored.filterNot { it in aliveUris }
        if (candidates.isEmpty()) return Decision(emptyList(), emptySet(), 0, 0)
        // 🔴 v1.27.2 (audit Codex final du 2026-08-05, F-04) — LE NOMBRE DE SONDES EST BORNE.
        //
        // La preuve individuelle est une requete `ContentResolver` par candidat. Sur un historique
        // de 50 000 messages et un fournisseur vide — ou une lecture globale fortement tronquee —
        // c'etaient 50 000 requetes sequentielles, PUIS 50 000 de plus a la passe suivante, dans
        // le chemin normal de chaque synchronisation. Le mutex retenait les demandes suivantes, et
        // un processus tue en cours de balayage recommencait tout sans jamais converger.
        //
        // On en traite donc un lot par passe. La convergence est plus lente, jamais compromise :
        // les candidats restants sont recalcules au tour suivant. Une reconciliation qui prend
        // quelques passes de plus est sans consequence ; une synchronisation qui bloque plusieurs
        // minutes en a.
        // 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-06) — LES CANDIDATS DEJA EN ATTENTE PASSENT
        // EN PREMIER, sans quoi la regle des deux passes ne converge JAMAIS au-dela du budget.
        //
        // `candidates.take(300)` prenait les 300 premiers de l'instantane courant, et la requete
        // SQL n'avait aucun `ORDER BY`. Avec 600 candidats et un ordre qui alterne entre `[A, B]`
        // et `[B, A]` : la passe 1 memorise A, la passe 2 sonde B et OUBLIE A, la passe 3 sonde A
        // et oublie B. Aucune intersection, donc **aucune suppression, indefiniment**. SQLite ne
        // promet aucun ordre sans `ORDER BY` — et une ecriture concurrente suffit a le changer.
        //
        // Deux corrections, et il faut les deux : un ordre stable cote SQL, et la priorite aux
        // URI dont l'absence est deja attestee. Ce sont elles qui peuvent etre CONFIRMEES ; les
        // sonder en dernier revenait a ne jamais rien conclure.
        val prioritaires = candidates.filter { it in pending }
        val probed = (prioritaires + candidates.filterNot { it in pending })
            .take(MAX_PROBES_PER_PASS)
        val absent = probed.filter { probe(it) == false }
        val probedSet = probed.toSet()
        return Decision(
            toDelete = absent.filter { it in pending },
            // ⚠️ On CONSERVE l'attente des candidats qu'on n'a pas eu le budget de re-sonder.
            // Les ecraser reviendrait a perdre la preuve de premiere absence a chaque passe, et
            // c'est exactement le mecanisme de non-convergence ci-dessus.
            nextPending = absent.toSet() + candidates.filter { it in pending && it !in probedSet },
            unverified = probed.size - absent.size,
            deferred = candidates.size - probed.size,
        )
    }
}
