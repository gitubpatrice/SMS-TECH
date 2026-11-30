package com.filestech.sms.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.filestech.sms.R
import com.filestech.sms.domain.model.Attachment
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * 2026-11-30 (courriel d'un utilisateur, Fairphone 5, Android 15) — **une pièce jointe peut sortir de SMS Tech.**
 *
 * Un message vocal reçu ne s'entendait pas dans le lecteur de l'application, et rien ne permettait de l'essayer
 * ailleurs : un PDF ou un fichier s'ouvrait dans l'application du système ([ouvrirPieceJointe]), une photo avait
 * « Ouvrir avec une autre app » dans sa visionneuse, mais un message vocal n'avait que le lecteur intégré et
 * « Transférer », qui ne mène qu'à une autre conversation. Le menu ⋮ de chaque bulle à pièce jointe propose
 * maintenant trois gestes, pour toutes les pièces jointes : OUVRIR AVEC une autre application, PARTAGER (le menu
 * de partage d'Android) et ENREGISTRER (Android demande où, par le sélecteur de documents : aucune permission).
 *
 * Le fichier sort par le même chemin que l'ouverture d'aujourd'hui ([toShareableUri] : `FileProvider` borné aux
 * dossiers de l'application, droit de lecture accordé au seul destinataire). Dans le COFFRE, partager et
 * enregistrer demandent d'abord confirmation : la copie qui part n'est plus protégée par SMS Tech. Ouvrir avec une
 * autre application n'en demande pas, comme le toucher d'un fichier du coffre qui l'ouvre déjà sans confirmation.
 */

/** Ce que l'utilisateur veut faire d'une pièce jointe hors de SMS Tech. */
enum class GesteDeSortie { OUVRIR_AVEC, PARTAGER, ENREGISTRER }

/** Les trois entrées du menu ⋮ d'une bulle à pièce jointe ([BubbleMenuTrigger]). */
@Stable
class ActionsPieceJointe(
    val onOuvrirAvec: () -> Unit,
    val onPartager: () -> Unit,
    val onEnregistrer: () -> Unit,
)

/**
 * Tenue par l'écran ([rememberSortieDesPiecesJointes]) : le choix d'une pièce jointe parmi plusieurs et la
 * confirmation du coffre sont des fenêtres, qu'une bulle sortie de la composition au défilement aurait fermées.
 */
@Stable
class SortieDesPiecesJointes internal constructor(
    private val context: Context,
    private val lancerEnregistrement: (piece: Attachment, nomPropose: String) -> Unit,
    private val signalerFichierAbsent: () -> Unit,
) {
    /** Un geste, ses pièces jointes, et l'heure du message (qui nomme un fichier sans nom). */
    data class Demande(val geste: GesteDeSortie, val pieces: List<Attachment>, val horodatage: Long)

    /** La conversation affichée est dans le coffre ; posé par l'écran à chaque composition. */
    internal var dansLeCoffre: Boolean = false

    /** Ouvrir ou enregistrer UNE pièce jointe d'un message qui en a plusieurs : laquelle ? */
    var choix: Demande? by mutableStateOf(null)
        private set

    /** Partager ou enregistrer depuis le coffre : en attente de confirmation. */
    var confirmation: Demande? by mutableStateOf(null)
        private set

    fun demander(geste: GesteDeSortie, pieces: List<Attachment>, horodatage: Long) {
        if (pieces.isEmpty()) return
        val demande = Demande(geste, pieces, horodatage)
        // Partager emporte toutes les pièces jointes d'un coup ; ouvrir et enregistrer en visent une.
        if (geste != GesteDeSortie.PARTAGER && pieces.size > 1) choix = demande else confirmerPuisExecuter(demande)
    }

    fun choisir(piece: Attachment) {
        val demande = choix ?: return
        choix = null
        confirmerPuisExecuter(demande.copy(pieces = listOf(piece)))
    }

    fun confirmer() {
        val demande = confirmation ?: return
        confirmation = null
        executer(demande)
    }

    fun annuler() {
        choix = null
        confirmation = null
    }

    private fun confirmerPuisExecuter(demande: Demande) {
        if (dansLeCoffre && demande.geste != GesteDeSortie.OUVRIR_AVEC) confirmation = demande else executer(demande)
    }

    private fun executer(demande: Demande) {
        val parti = when (demande.geste) {
            GesteDeSortie.OUVRIR_AVEC -> ouvrirPieceJointe(context, demande.pieces.single())
            // Toutes, ou on le dit : une pièce jointe absente parmi plusieurs ne disparaît pas du partage en silence.
            GesteDeSortie.PARTAGER -> partagerPiecesJointes(context, demande.pieces) == demande.pieces.size
            GesteDeSortie.ENREGISTRER -> {
                val piece = demande.pieces.single()
                // Vérifié AVANT le sélecteur : il crée le fichier de destination dès qu'on le valide, et un
                // fichier vide resterait dans le dossier choisi si la source manquait.
                if (piece.toShareableUri(context) == null) {
                    false
                } else {
                    lancerEnregistrement(piece, nomDeFichier(piece, demande.horodatage))
                    true
                }
            }
        }
        if (!parti) signalerFichierAbsent()
    }
}

/**
 * [onEnregistrer] reçoit la pièce jointe et le document que l'utilisateur vient de créer ; la copie se fait hors
 * du fil principal, par l'appelant ([copierPieceJointe]). [onEnregistrementOrphelin] reçoit un document créé
 * alors que la pièce jointe visée a été perdue (processus tué pendant le sélecteur) : il est à effacer.
 */
@Composable
fun rememberSortieDesPiecesJointes(
    dansLeCoffre: Boolean,
    onEnregistrer: (piece: Attachment, destination: Uri) -> Unit,
    onEnregistrementOrphelin: (destination: Uri) -> Unit,
    onFichierAbsent: () -> Unit,
): SortieDesPiecesJointes {
    val context = LocalContext.current
    val surEnregistrer by rememberUpdatedState(onEnregistrer)
    val surOrphelin by rememberUpdatedState(onEnregistrementOrphelin)
    val surFichierAbsent by rememberUpdatedState(onFichierAbsent)
    val enAttente = remember { mutableStateOf<Attachment?>(null) }
    val lanceur = rememberLauncherForActivityResult(CreerDocument()) { destination ->
        val piece = enAttente.value
        enAttente.value = null
        when {
            destination == null -> Unit // sélecteur fermé sans choisir
            piece == null -> surOrphelin(destination)
            else -> surEnregistrer(piece, destination)
        }
    }
    val sortie = remember(context) {
        SortieDesPiecesJointes(
            context = context,
            lancerEnregistrement = { piece, nom ->
                enAttente.value = piece
                lanceur.launch(nom to piece.mimeType)
            },
            signalerFichierAbsent = { surFichierAbsent() },
        )
    }
    SideEffect { sortie.dansLeCoffre = dansLeCoffre }
    return sortie
}

/** Les deux fenêtres de [SortieDesPiecesJointes] : le choix d'une pièce jointe, la confirmation du coffre. */
@Composable
fun FenetresDeSortie(sortie: SortieDesPiecesJointes) {
    val context = LocalContext.current
    sortie.choix?.let { demande ->
        AlertDialog(
            onDismissRequest = sortie::annuler,
            title = { Text(stringResource(R.string.attachment_choose_title)) },
            text = {
                Column {
                    demande.pieces.forEach { piece ->
                        TextButton(onClick = { sortie.choisir(piece) }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(
                                    R.string.attachment_choice_line,
                                    piece.fileName?.takeIf { it.isNotBlank() } ?: stringResource(libelleDeType(piece)),
                                    Formatter.formatShortFileSize(context, piece.sizeBytes),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = sortie::annuler) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (sortie.confirmation != null) {
        AlertDialog(
            onDismissRequest = sortie::annuler,
            title = { Text(stringResource(R.string.attachment_vault_leave_title)) },
            text = { Text(stringResource(R.string.attachment_vault_leave_body)) },
            confirmButton = {
                TextButton(onClick = sortie::confirmer) { Text(stringResource(R.string.action_continue)) }
            },
            dismissButton = { TextButton(onClick = sortie::annuler) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun libelleDeType(piece: Attachment): Int = when {
    piece.isAudio -> R.string.attachment_audio_label
    piece.isImage -> R.string.attachment_image_label
    piece.mimeType.startsWith("video/", ignoreCase = true) -> R.string.attachment_video_label
    else -> R.string.attachment_file_label
}

/**
 * Le menu « Partager » d'Android, pour une ou plusieurs pièces jointes. Rend le nombre de pièces jointes parties :
 * celles qui ne sont plus sur le téléphone sont laissées, 0 si aucune n'y est (ou si rien n'a pu être lancé). Au
 * lancement, Android range lui-même chaque `EXTRA_STREAM` dans le `ClipData` de l'intention
 * et y accorde la lecture (`Intent.migrateExtraStreamToClipData`) : c'est ce droit, fichier par fichier, que le
 * destinataire reçoit à travers le sélecteur. Un `ClipData` posé ici ferait double emploi (contrôle négatif du
 * 2026-11-30 : le retirer ne changeait rien à l'intention lancée). Le drapeau de lecture ci-dessous est celui
 * qu'Android poserait aussi ; il reste écrit, comme dans la documentation de `FileProvider` et l'export PDF
 * ([com.filestech.sms.ui.screens.thread.FenetrePdfPret]).
 */
internal fun partagerPiecesJointes(context: Context, pieces: List<Attachment>): Int {
    val partageables = pieces.mapNotNull { piece -> piece.toShareableUri(context)?.let { piece to it } }
    if (partageables.isEmpty()) return 0
    val uris = partageables.map { it.second }
    val envoi = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }.apply {
        type = typeCommun(partageables.map { it.first.mimeType })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val lance = runCatching {
        context.startActivity(Intent.createChooser(envoi, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Timber.w(it, "Partage d'une pièce jointe impossible") }.isSuccess
    return if (lance) partageables.size else 0
}

/** Le type annoncé au menu de partage : le type commun, sinon la famille commune (`image/` + étoile), sinon tout type. */
internal fun typeCommun(types: List<String>): String {
    val propres = types.map { it.lowercase(Locale.ROOT).substringBefore(';').trim() }
    val familles = propres.map { it.substringBefore('/') }.distinct()
    return when {
        propres.distinct().size == 1 -> propres.first()
        familles.size == 1 -> familles.first() + "/*"
        else -> "*/*"
    }
}

/**
 * Le nom proposé au sélecteur de documents : celui de la pièce jointe, nettoyé (pas de dossier, pas de caractère
 * qu'un système de fichiers refuse, pas de caractère invisible de mise en forme, comme l'inversion de sens d'écriture
 * qui ferait lire « photo.jpg » un « gpj.exe »), sinon « SMS Tech » et l'heure du message ; l'extension de son type
 * s'ajoute à un nom qui n'en a pas.
 */
internal fun nomDeFichier(piece: Attachment, horodatage: Long): String {
    val propre = piece.fileName
        ?.substringAfterLast('/')
        ?.substringAfterLast(Char(BARRE_INVERSE))
        ?.filter { it >= ' ' && it !in CARACTERES_INTERDITS && Character.getType(it) != Character.FORMAT.toInt() }
        ?.trim()
        ?.trim('.') // ni fichier caché (« .x »), ni point final sans extension (« x. »), ni « .. »
        ?.take(LONGUEUR_MAX_DU_NOM)
        ?.takeIf { it.isNotBlank() }
    if (propre != null && propre.substringAfterLast('.', "").isNotBlank()) return propre
    val type = piece.mimeType.lowercase(Locale.ROOT).substringBefore(';').trim()
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
    val base = propre ?: ("SMS Tech " + SimpleDateFormat(FORMAT_DU_NOM, Locale.ROOT).format(Date(horodatage)))
    return if (extension.isNullOrBlank()) base else "$base.$extension"
}

/**
 * Copie [piece] dans [destination], un document que l'utilisateur vient de créer. À appeler hors du fil
 * principal. En cas d'échec, le document (vide ou incomplet) est effacé : rien ne reste dans le dossier choisi.
 */
internal fun copierPieceJointe(context: Context, piece: Attachment, destination: Uri): Boolean {
    val source = piece.toShareableUri(context)
    val copie = source != null && runCatching {
        val resolver = context.contentResolver
        requireNotNull(resolver.openInputStream(source)).use { entree ->
            requireNotNull(resolver.openOutputStream(destination, "w")).use { sortie -> entree.copyTo(sortie) }
        }
    }.onFailure { Timber.w(it, "Enregistrement d'une pièce jointe impossible") }.isSuccess
    if (!copie) effacerDocument(context, destination)
    return copie
}

/** Efface un document créé par le sélecteur ; sans effet s'il n'existe plus. */
internal fun effacerDocument(context: Context, document: Uri) {
    runCatching { DocumentsContract.deleteDocument(context.contentResolver, document) }
        .onFailure { Timber.w(it, "Document vide non effacé") }
}

/** « Enregistrer » : `ACTION_CREATE_DOCUMENT` avec un nom proposé et le type de la pièce jointe. */
internal class CreerDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.second)
            .putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}

private const val BARRE_INVERSE = 92
private const val LONGUEUR_MAX_DU_NOM = 100
private const val FORMAT_DU_NOM = "yyyy-MM-dd HH.mm.ss"
private val CARACTERES_INTERDITS = setOf('<', '>', ':', '"', '|', '?', '*')
