package com.filestech.sms.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.filestech.sms.data.local.db.entity.ConversationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query(
        """
        SELECT * FROM conversations
        WHERE in_vault = 0
          AND archived = :includeArchived
        ORDER BY pinned DESC, last_message_at DESC
        """,
    )
    fun observe(includeArchived: Boolean = false): Flow<List<ConversationEntity>>

    /**
     * 2026-11-06 — le flux jumeau de [snapshotAllNonVault] : toutes les conversations hors coffre,
     * archivées ou non, en une requête. La liste des conversations les répartit elle-même entre ses
     * vues (cf. `ConversationRepository.observeAllNonVault`).
     */
    @Query(
        """
        SELECT * FROM conversations
        WHERE in_vault = 0
        ORDER BY pinned DESC, last_message_at DESC
        """,
    )
    fun observeAllNonVault(): Flow<List<ConversationEntity>>

    /**
     * One-shot **unfiltered** snapshot of every non-vault conversation (both archived and not).
     * Used by [com.filestech.sms.data.blocking.BlockedNumbersImporter.purgeMatchingConversations].
     *
     * v1.25.4 — le motif d'origine (« `observeAll` masque les conversations bloquées, la purge doit
     * pouvoir les voir ») a disparu avec le masquage : depuis la v1.25.3 elles restent listées et
     * portent simplement `Conversation.blocked`. L'instantané reste néanmoins la bonne source pour
     * la purge : il ne dépend d'aucun flux d'affichage et lui donne l'état brut de la base.
     */
    @Query(
        """
        SELECT * FROM conversations
        WHERE in_vault = 0
        ORDER BY pinned DESC, last_message_at DESC
        """,
    )
    suspend fun snapshotAllNonVault(): List<ConversationEntity>

    @Query(
        """
        SELECT * FROM conversations
        WHERE in_vault = 1
        ORDER BY last_message_at DESC
        """,
    )
    fun observeVault(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeById(id: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): ConversationEntity?

    /**
     * v1.28.8 — les conversations des résultats de recherche, en une lecture. `in_vault = 0` est
     * exigé ICI, dans le SQL : une conversation passée au coffre entre la recherche et cette
     * lecture ne doit pas apparaître.
     */
    @Query("SELECT * FROM conversations WHERE id IN (:ids) AND in_vault = 0")
    suspend fun findOutsideVaultByIds(ids: List<Long>): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE thread_id = :threadId LIMIT 1")
    suspend fun findByThreadId(threadId: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE addresses_csv = :csv LIMIT 1")
    suspend fun findByAddressesCsv(csv: String): ConversationEntity?

    /**
     * v1.3.3 — snapshot des conv **1-to-1** (zéro `;` dans `addresses_csv`, donc une seule
     * adresse stockée). Sert au fallback de matching par clé numérique dans
     * [com.filestech.sms.data.repository.ConversationMirror.ensureConversation] : un SMS
     * reçu en format national (`0612…`) doit retrouver la conversation existante créée
     * lors de l'import système en format international (`+33612…`), et inversement.
     *
     * On évite un `LIKE '%suffix'` SQL imprécis sur le CSV : ici on filtre les 1-to-1 puis
     * le matching exact se fait en mémoire via `blockKey()` — 9 chiffres significatifs
     * (v1.26.1 H13 côté réception, v1.27.2 côté composition `findOrCreate`, qui utilisait
     * encore `phoneSuffix8()`). Volume négligeable (qq centaines de conv max sur usage
     * normal).
     */
    @Query("SELECT * FROM conversations WHERE addresses_csv NOT LIKE '%;%'")
    suspend fun snapshotOneToOneConversations(): List<ConversationEntity>

    /** v1.28.4 — le jumeau pour les GROUPES : rapprochement par membres, cf. `matchGroupByIdentity`. */
    @Query("SELECT * FROM conversations WHERE addresses_csv LIKE '%;%'")
    suspend fun snapshotGroupConversations(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE display_name IS NULL OR display_name = ''")
    suspend fun findMissingDisplayName(): List<ConversationEntity>

    @Query("UPDATE conversations SET display_name = :displayName WHERE id = :id")
    suspend fun setDisplayName(id: Long, displayName: String?)

    /** Snapshot read for the backup pipeline (includes archived + in_vault rows). */
    @Query("SELECT * FROM conversations ORDER BY id ASC")
    suspend fun listAllIncludingArchived(): List<ConversationEntity>

    /**
     * v1.27.2 (audit externe 2026-08-04 #4) — nombre de conversations dans le coffre. Sert au
     * garde d'export de [com.filestech.sms.data.backup.BackupService.writeSmsbk] : la
     * sauvegarde lit TOUT (cf. [listAllIncludingArchived]) et ne doit donc partir que si la
     * session coffre est déverrouillée — ou si le coffre est vide, auquel cas il n'y a rien à
     * protéger et l'export reste sans friction.
     */
    @Query("SELECT COUNT(*) FROM conversations WHERE in_vault = 1")
    suspend fun countInVault(): Int

    /**
     * 2026-12-23 (Santiago) — une conversation du Coffre a-t-elle un message non lu ? Le point sur le cadenas de la
     * liste, quand l'utilisateur l'a demandé. Sourdine comprise (relecture Claude) : le Coffre ne notifie rien, la
     * sourdine n'y change donc rien d'autre, et il n'offre aucun moyen de la lever — une conversation mise en sourdine
     * avant d'y entrer n'aurait jamais allumé le point.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM conversations WHERE in_vault = 1 AND unread_count > 0)")
    fun observeVaultHasUnread(): Flow<Boolean>

    /**
     * v1.27.10 — identifiants des conversations du coffre, pour la porte de sortie destructive
     * « PIN du coffre oublie ». On rend des IDENTIFIANTS et non un `DELETE` de masse : la
     * suppression doit passer par `ConversationRepository.delete`, qui propage d'abord au
     * fournisseur SMS/MMS du systeme. Un `DELETE FROM conversations WHERE in_vault = 1` viderait
     * la base locale en laissant les messages dans le fournisseur, ou la prochaine
     * resynchronisation serait allee les rechercher — le coffre « detruit » serait reapparu en
     * clair dans la liste principale, ce qui est exactement l'inverse du but.
     */
    @Query("SELECT id FROM conversations WHERE in_vault = 1")
    suspend fun idsInVault(): List<Long>

    /**
     * v1.28.6 — le complément exact de [idsInVault] : ce qu'une session leurre voit. Sert à
     * « Supprimer toutes mes données » en leurre, qui n'efface que cela, par
     * `ConversationRepository.delete` comme toute suppression ordinaire, jamais par un `DELETE`
     * direct (même raison que ci-dessus : la copie système reviendrait à la resynchronisation).
     */
    @Query("SELECT id FROM conversations WHERE in_vault = 0")
    suspend fun idsHorsCoffre(): List<Long>

    /**
     * v1.28.6 — TOUTES les conversations, coffre compris, pour « Supprimer toutes mes données ».
     *
     * La purge détruisait le fichier de base directement, sans passer par
     * [com.filestech.sms.data.repository.ConversationEraser] : la copie de chaque message restait
     * donc dans `content://sms`, et la resynchronisation du lancement suivant les ramenait TOUS —
     * y compris ceux du coffre, dans la liste principale et en clair, le drapeau `in_vault`
     * n'ayant vécu que dans la base détruite. Le dialogue promettait « irréversible ».
     */
    @Query("SELECT id FROM conversations")
    suspend fun idsToutes(): List<Long>

    /**
     * v1.28.3 (F08) — conversations **du coffre** en tête-à-tête, pour savoir si une adresse dont
     * on ne connaît rien d'autre appartient à un correspondant protégé.
     *
     * Sert à [com.filestech.sms.system.notifications.MmsFailureNotifier] : quand le
     * téléchargement d'un MMS échoue, la ligne n'existe nulle part — ni en Room, ni côté
     * fournisseur — et l'expéditeur est la seule chose connue. Le rapprochement se fait donc en
     * mémoire par clé numérique, comme partout ailleurs dans le dépôt, et non par égalité de
     * chaîne : les formats diffèrent d'un chemin à l'autre (`0612…` reçu, `+33612…` importé), et
     * une comparaison stricte laisserait la garde inopérante précisément là où elle sert.
     */
    @Query("SELECT * FROM conversations WHERE in_vault = 1 AND addresses_csv NOT LIKE '%;%'")
    suspend fun snapshotVaultOneToOne(): List<ConversationEntity>

    /**
     * Insère une conversation **nouvelle**. Pour modifier une conversation existante, passer
     * par [update] ou par l'un des `set*` ciblés — jamais par ici.
     *
     * v1.28.3 — s'appelait `upsert` et portait `OnConflictStrategy.REPLACE`. Les deux étaient
     * faux, et ensemble ils ont produit F01 :
     *
     *  - `REPLACE` n'est pas une mise à jour. SQLite **supprime** la ligne en conflit avant
     *    d'insérer la nouvelle, ce qui déclenche `ForeignKey.CASCADE` sur `messages` puis sur
     *    `attachments`. Une conversation entière disparaissait pour laisser place à une autre.
     *  - le nom `upsert` promettait précisément le contraire, et c'est ce qui a rendu l'appel
     *    inoffensif à la lecture aux deux endroits qui l'utilisaient pour créer.
     *
     * `ABORT` (le défaut) lève désormais plutôt que de détruire. Les deux appelants de
     * création — `ConversationMirror.ensureConversation*` et
     * `ConversationRepositoryImpl.findOrCreate` — cherchent une conversation existante dans la
     * même transaction juste avant, donc un conflit ici signalerait un vrai défaut de logique
     * et doit remonter, pas être avalé.
     */
    @Insert
    suspend fun insert(entity: ConversationEntity): Long

    @Update
    suspend fun update(entity: ConversationEntity)

    @Query("UPDATE conversations SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    /** 2026-11-16 (v1.31.0) — rend le nombre de lignes modifiées : 0 si la conversation n'existe plus. */
    @Query("UPDATE conversations SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int

    /**
     * 2026-12-18 (courriel du 2026-12-17) — **un message qui arrive fait revenir sa conversation des Archives**, sauf si
     * elle est aussi en sourdine : archivée ET en sourdine, elle est rangée pour de bon (un expéditeur bavard qu'on ne
     * veut pas bloquer). Rend le nombre de lignes modifiées.
     *
     * Pour la réception en direct seulement (le receveur des SMS et celui des MMS) : jamais pour une synchronisation
     * ni une restauration, qui réécrivent des messages anciens et videraient les Archives.
     */
    @Query("UPDATE conversations SET archived = 0 WHERE id = :id AND archived = 1 AND muted = 0")
    suspend fun ressortirDesArchives(id: Long): Int

    @Query("UPDATE conversations SET muted = :muted WHERE id = :id")
    suspend fun setMuted(id: Long, muted: Boolean)

    /** 2026-12-24 — entrer au Coffre fait perdre sa sonnerie : le Coffre ne notifie rien, son canal doit disparaître. */
    @Query(
        """
        UPDATE conversations SET in_vault = :inVault,
            notification_channel_id = CASE WHEN :inVault THEN NULL ELSE notification_channel_id END
        WHERE id = :id
        """,
    )
    suspend fun setInVault(id: Long, inVault: Boolean)

    /** 2026-12-24 — le canal de la sonnerie propre à une conversation (`null` : aucune) ; jamais au Coffre. */
    @Query("UPDATE conversations SET notification_channel_id = :canal WHERE id = :id AND in_vault = 0")
    suspend fun setSonnerie(id: Long, canal: String?): Int

    @Query(
        """
        SELECT notification_channel_id FROM conversations
        WHERE notification_channel_id IS NOT NULL AND in_vault = 0
        """,
    )
    suspend fun sonneries(): List<String>

    @Query(
        """
        SELECT notification_channel_id FROM conversations
        WHERE notification_channel_id IS NOT NULL AND in_vault = 0
        """,
    )
    fun observeSonneries(): Flow<List<String>>

    @Query("UPDATE conversations SET draft = :draft WHERE id = :id")
    suspend fun setDraft(id: Long, draft: String?)

    /**
     * v1.11.0 — Apparence par contact. `bubbleColorArgb` = null pour reset au
     * thème, sinon ARGB Int issu de la palette WCAG-safe ([BubbleColorPalette]).
     * `avatarUri` = null pour reset au fallback contact natif, sinon URI
     * `content://` persistée via [takePersistableUriPermission].
     */
    @Query("UPDATE conversations SET bubble_color_argb = :bubbleColorArgb, avatar_uri = :avatarUri WHERE id = :id")
    suspend fun setAppearance(id: Long, bubbleColorArgb: Int?, avatarUri: String?)

    /** 2027-01-02 — combien de conversations montrent cette image : son accès durable est commun à toutes. */
    @Query("SELECT COUNT(*) FROM conversations WHERE avatar_uri = :avatarUri")
    suspend fun countByAvatar(avatarUri: String): Int

    /** v1.28.3 — nom choisi d'un groupe ; `null` retire le nom. */
    @Query("UPDATE conversations SET custom_name = :name WHERE id = :id")
    suspend fun setCustomName(id: Long, name: String?)

    @Query("UPDATE conversations SET unread_count = 0 WHERE id = :id")
    suspend fun clearUnread(id: Long)

    /**
     * v1.8.0 (post-audit fix badges après désinstallation) — retourne le
     * `threadId` système AOSP correspondant au `id` Room. Utilisé par
     * [com.filestech.sms.data.repository.ConversationRepositoryImpl.markRead]
     * pour propager `READ=1` vers `content://sms` + `content://mms` filtré
     * par `thread_id`.
     */
    @Query("SELECT thread_id FROM conversations WHERE id = :id LIMIT 1")
    suspend fun findThreadIdById(id: Long): Long?

    /**
     * v1.22.x — assigne le `thread_id` système AOSP d'un survivant de fusion (dédup même numéro).
     * Appelé UNIQUEMENT après suppression de la conversation source qui détenait ce `thread_id` :
     * l'index `conversations.thread_id` est UNIQUE, un doublon transitoire lèverait une contrainte.
     */
    @Query("UPDATE conversations SET thread_id = :threadId WHERE id = :id")
    suspend fun setThreadId(id: Long, threadId: Long)

    /**
     * 2026-11-06 — retire son `thread_id` à une conversation 1-à-1 qui tenait celui d'un fil de GROUPE (import
     * d'avant la 1.30.0), pour que la conversation du groupe puisse le prendre sous l'index UNIQUE.
     */
    @Query("UPDATE conversations SET thread_id = NULL WHERE id = :id")
    suspend fun clearThreadId(id: Long)

    /**
     * v1.8.0 (post-audit fix) — recalcule `unread_count` à partir des `messages.read=0`
     * réellement présents dans Room. Corrige l'état legacy hérité de v1.7.1 où les
     * syncs successifs incrémentaient le compteur même pour les rows déjà mirror-ées
     * (cf. fix dans `ConversationMirror.bulkImportFromTelephony`). Appelé une fois
     * au cold-start de v1.8.0 depuis `MainApplication.onCreate` pour purger les
     * compteurs inflated. Idempotent — coût négligeable (~10 ms pour 100 conv).
     *
     * Direction INCOMING = `0` (cf. [com.filestech.sms.domain.model.MessageDirection]).
     * Cap absolu à 999 pour éviter qu'un compteur explose visuellement même si
     * un edge case poserait des milliers de messages non lus (le badge UI tronque
     * à "999+" au-delà de toute façon).
     */
    @Query(
        """
        UPDATE conversations SET unread_count = (
          SELECT COUNT(*) FROM messages
          WHERE messages.conversation_id = conversations.id
            AND messages.direction = 0
            AND messages.read = 0
        )
        """,
    )
    suspend fun recomputeAllUnreadCounts()

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * v1.27.2 (test appareil du 2026-08-05) — recalcule le compteur de non-lus d'UNE conversation.
     *
     * ⚠️ Le defaut que ca ferme, trouve en supprimant une conversation depuis Google Messages sur
     * le S9 : `reconcileDeletions` effacait bien la ligne `messages` et rafraichissait l'apercu,
     * mais ne touchait JAMAIS `unread_count`. La conversation restait affichee avec une pastille
     * « 1 » alors que son unique message n'existait plus. Un badge qui affirme un message que
     * l'utilisateur ne peut pas ouvrir.
     *
     * Meme predicat de sentinelle que `refreshConversationPreview` : une reaction repliee ne
     * compte pas comme un message non lu.
     */
    @Query(
        """
        UPDATE conversations
        SET unread_count = (
            SELECT COUNT(*) FROM messages
            WHERE conversation_id = :conversationId
              AND read = 0
              AND direction = 0
              AND hidden = 0
        )
        WHERE id = :conversationId
        """,
    )
    suspend fun recomputeUnreadCount(conversationId: Long)

    /**
     * v1.27.2 (test appareil du 2026-08-05) — supprime une conversation devenue **entierement
     * vide**.
     *
     * ⚠️ Meme constat : apres suppression du dernier message depuis une autre application, il
     * restait une coquille sans apercu, datee du **1er janvier 1970** (`last_message_at = 0`) et
     * portant un faux badge. L'utilisateur avait supprime la conversation ailleurs ; la voir
     * survivre sous cette forme n'a aucun sens.
     *
     * `NOT EXISTS` porte sur TOUTES les lignes, sentinelles de reaction comprises : on ne supprime
     * que ce qui ne contient plus rien du tout. Une conversation dont il reste ne serait-ce qu'une
     * sentinelle est conservee — elle porte encore un etat que le miroir doit refleter.
     *
     * 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-02 / LP-03) — « AUCUN MESSAGE » N EST PAS
     * « CONVERSATION VIDE ».
     *
     * La premiere version ne testait que `messages`. Or une conversation sans message peut porter
     * un BROUILLON non envoye, et etre referencee par un ENVOI PROGRAMME — cette reference n a
     * meme pas de cle etrangere. Quelqu un qui laisse un brouillon dans un fil, puis supprime le
     * dernier SMS de ce fil depuis une autre application, perdait donc son texte non envoye et
     * laissait un envoi programme orphelin. Une suppression faite AILLEURS ne peut pas exprimer
     * l intention d effacer ces donnees, qui n existent que dans SMS Tech.
     *
     * Et `in_vault = 0` est exige ICI, dans le SQL : le fil a pu etre mis au Coffre entre la
     * photographie des URI et cette transaction.
     */
    @Query(
        """
        DELETE FROM conversations
        WHERE id = :conversationId
          AND in_vault = 0
          AND (draft IS NULL OR TRIM(draft) = '')
          AND NOT EXISTS (SELECT 1 FROM messages WHERE conversation_id = :conversationId)
          AND NOT EXISTS (
              SELECT 1 FROM scheduled_messages WHERE conversation_id = :conversationId
          )
        """,
    )
    suspend fun deleteIfEmpty(conversationId: Long): Int

    /**
     * 2026-12-23 (Santiago, v1.35.0) — la conversation que l'utilisateur vient de vider en supprimant son DERNIER message,
     * depuis SMS Tech (le fil, ou « Supprimer » sur la notification). Elle partait pas : une ligne sans aperçu, datée du
     * 1er janvier 1970, restait dans la liste.
     *
     * Les gardes de [deleteIfEmpty] (brouillon, envoi programmé, Coffre), plus une : **ses réglages**. Supprimer un message
     * n'est pas supprimer la conversation, et ce que l'utilisateur y a choisi (épinglée, en sourdine, nom, couleur, photo,
     * sonnerie) reviendrait sinon à son défaut au prochain message — un expéditeur mis en sourdine se remettrait à sonner.
     * [deleteIfEmpty] ne garde pas les réglages, et c'est voulu : la conversation y a été supprimée dans une autre
     * application.
     *
     * « Archivée » n'en est pas un : le prochain message la sortirait des Archives ([ressortirDesArchives]), sauf si elle
     * est aussi en sourdine — et la sourdine est gardée. Relevé par les deux relectures : si la suppression est défaite
     * (copie système restée, puis « Resynchroniser »), la conversation revient hors des Archives. Accepté : c'est la
     * suppression elle-même qui a échoué, et une ligne vide gardée dans les Archives serait le défaut corrigé ici.
     *
     * Ne compte que les lignes restantes, sentinelles de réaction comprises : l'effaceur retire d'abord celles qui ne
     * répondent plus à rien (cf. `ConversationEraser.eraseMessage`).
     */
    @Query(
        """
        DELETE FROM conversations
        WHERE id = :conversationId
          AND in_vault = 0
          AND (draft IS NULL OR TRIM(draft) = '')
          AND pinned = 0 AND muted = 0
          AND (custom_name IS NULL OR TRIM(custom_name) = '')
          AND bubble_color_argb IS NULL AND avatar_uri IS NULL AND notification_channel_id IS NULL
          AND NOT EXISTS (SELECT 1 FROM messages WHERE conversation_id = :conversationId)
          AND NOT EXISTS (
              SELECT 1 FROM scheduled_messages WHERE conversation_id = :conversationId
          )
        """,
    )
    suspend fun deleteIfEmptiedByUser(conversationId: Long): Int

    /**
     * 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-07) — REPRISE HISTORIQUE des coquilles **deja
     * creees**.
     *
     * [deleteIfEmpty] ne s applique qu aux conversations dont un message vient d etre supprime :
     * leur identifiant est releve dans le lot `gone` AVANT le `DELETE`. Une coquille deja vide n a
     * plus aucun message, donc ne peut plus apparaitre dans ce lot — elle etait condamnee a rester
     * affichee pour toujours, datee du 1er janvier 1970 et parfois porteuse d un faux badge.
     *
     * Cette requete est la passe de rattrapage, executee UNE fois au demarrage. Elle porte
     * exactement les memes gardes que [deleteIfEmpty] — brouillon, envoi programme, Coffre — parce
     * que « aucun message » ne veut pas dire « rien a perdre » : un fil vide peut porter un texte
     * non envoye, ou etre reference par un envoi programme sans cle etrangere.
     *
     * Rend le nombre de coquilles retirees, pour que l appelant ne memorise la completion que sur
     * une base reellement propre.
     *
     * 2026-12-23 (Santiago, v1.35.0) — rejouée une fois (`emptyConversationsPurgedV2`) pour les coquilles que « Supprimer »
     * sur la notification a laissées, et avec la garde de plus de [deleteIfEmptiedByUser] : **les réglages**. On ne sait
     * plus, au démarrage, qui a vidé la conversation ; une coquille épinglée, en sourdine ou renommée reste — visible, et
     * supprimable à la main —, plutôt que de rendre son expéditeur à la sonnerie par défaut sans que personne le voie.
     */
    @Query(
        """
        DELETE FROM conversations
        WHERE in_vault = 0
          AND (draft IS NULL OR TRIM(draft) = '')
          AND pinned = 0 AND muted = 0
          AND (custom_name IS NULL OR TRIM(custom_name) = '')
          AND bubble_color_argb IS NULL AND avatar_uri IS NULL AND notification_channel_id IS NULL
          AND NOT EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = conversations.id)
          AND NOT EXISTS (
              SELECT 1 FROM scheduled_messages sm WHERE sm.conversation_id = conversations.id
          )
        """,
    )
    suspend fun deleteAllEmptyConversations(): Int

    @Query("SELECT COUNT(*) FROM conversations WHERE unread_count > 0 AND in_vault = 0")
    fun observeUnreadConversationCount(): Flow<Int>

    /**
     * 2026-12-19 (Santiago) — les aperçus qui peuvent finir par un nom de fichier fabriqué par l'appli
     * (« 🖼️ out-1797647140292-1941ab2c.jpg »), Coffre compris. Le filtre écarte seulement ceux qui n'ont pas
     * d'espace suivi d'un tiret puis d'un point ; `ApercuDeMedia.sansNomDeFichier` tranche.
     */
    @Query("SELECT id, last_message_preview AS apercu FROM conversations WHERE last_message_preview LIKE '% %-%.%'")
    suspend fun findApercusANettoyer(): List<ApercuDeConversation>

    /**
     * 2026-12-19 — remplace l'aperçu de [id] par [nouveau] s'il vaut encore [ancien] : celui d'un message arrivé
     * depuis la lecture l'emporte. Rend le nombre de lignes réécrites (0 ou 1).
     */
    @Query("UPDATE conversations SET last_message_preview = :nouveau WHERE id = :id AND last_message_preview = :ancien")
    suspend fun remplacerApercu(id: Long, ancien: String, nouveau: String): Int
}
