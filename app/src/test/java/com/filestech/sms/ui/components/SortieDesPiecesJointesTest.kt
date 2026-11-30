package com.filestech.sms.ui.components

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.domain.model.Attachment
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * 2026-11-30 (courriel d'un utilisateur, Fairphone 5) — ouvrir avec une autre application, partager, enregistrer
 * une pièce jointe ([SortieDesPiecesJointes]). Ce qui part vraiment vers Android est lu sur l'activité lancée :
 * l'action, le type, le fichier, le droit de lecture.
 *
 * Depuis une ACTIVITÉ, comme dans l'app (cf. `OuvertureDesPiecesJointesTest`). Les pièces jointes ont une adresse
 * `content://mms/part/…`, comme un MMS importé du téléphone : rendue telle quelle, sans `FileProvider`, que
 * Robolectric n'enregistre pas. Le chemin réel par `FileProvider` est vérifié sur appareil
 * (`SortieDesPiecesJointesAppareilTest`). JUnit 4, exécuté par le moteur vintage.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SortieDesPiecesJointesTest {

    private val activite: Activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val enregistrements = mutableListOf<Pair<Attachment, String>>()
    private var absents = 0
    private lateinit var sortie: SortieDesPiecesJointes

    @Before
    fun preparer() {
        sortie = SortieDesPiecesJointes(
            context = activite,
            lancerEnregistrement = { piece, nom -> enregistrements += piece to nom },
            signalerFichierAbsent = { absents++ },
        )
        shadowOf(MimeTypeMap.getSingleton()).apply {
            addExtensionMimeTypeMapping("amr", "audio/amr")
            addExtensionMimeTypeMapping("jpg", "image/jpeg")
        }
    }

    private fun piece(numero: Long, type: String, nom: String? = "piece$numero") = Attachment(
        id = numero,
        messageId = 10,
        mimeType = type,
        fileName = nom,
        sizeBytes = 3,
        localUri = "content://mms/part/$numero",
        width = null,
        height = null,
        durationMs = null,
    )

    /** Une pièce jointe dont le fichier n'est plus sur le téléphone. */
    private fun absente() = piece(9, "audio/amr").copy(localUri = File(activite.filesDir, "mms_attachments/x").path)

    /** L'intention lancée, sortie du sélecteur d'Android ; `null` si rien n'a été lancé. */
    private fun lancee(): Intent? {
        val chooser = shadowOf(activite).nextStartedActivity ?: return null
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        @Suppress("DEPRECATION")
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)
    }

    @Test
    fun partager_unMessageVocal_parLeMenuDePartage() {
        sortie.demander(GesteDeSortie.PARTAGER, listOf(piece(1, "audio/amr")), horodatage = 0)

        val envoi = checkNotNull(lancee())
        assertThat(envoi.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(envoi.type).isEqualTo("audio/amr")
        @Suppress("DEPRECATION")
        val flux = checkNotNull(envoi.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertThat(flux.toString()).isEqualTo("content://mms/part/1")
        assertThat(checkNotNull(envoi.clipData).itemCount).isEqualTo(1)
        assertThat(checkNotNull(envoi.clipData).getItemAt(0).uri).isEqualTo(flux)
        assertThat(envoi.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
        assertThat(absents).isEqualTo(0)
    }

    @Test
    fun partager_plusieursPiecesJointes_partentEnsemble() {
        sortie.demander(GesteDeSortie.PARTAGER, listOf(piece(1, "audio/amr"), piece(2, "image/jpeg")), horodatage = 0)

        val envoi = checkNotNull(lancee())
        assertThat(envoi.action).isEqualTo(Intent.ACTION_SEND_MULTIPLE)
        assertThat(envoi.type).isEqualTo("*/*")
        @Suppress("DEPRECATION")
        assertThat(envoi.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).hasSize(2)
        assertThat(checkNotNull(envoi.clipData).itemCount).isEqualTo(2)
        assertThat(sortie.choix).isNull()
    }

    @Test
    fun typeCommun_typeIdentique_famille_ouTout() {
        assertThat(typeCommun(listOf("image/jpeg", "IMAGE/JPEG"))).isEqualTo("image/jpeg")
        assertThat(typeCommun(listOf("image/jpeg", "image/png"))).isEqualTo("image/*")
        assertThat(typeCommun(listOf("audio/amr", "image/png"))).isEqualTo("*/*")
        assertThat(typeCommun(listOf("text/plain; charset=utf-8"))).isEqualTo("text/plain")
    }

    @Test
    fun ouvrirAvec_unePieceParmiPlusieurs_demandeLaquelle() {
        val vocal = piece(1, "audio/amr")
        val photo = piece(2, "image/jpeg")
        sortie.demander(GesteDeSortie.OUVRIR_AVEC, listOf(vocal, photo), horodatage = 0)

        assertThat(checkNotNull(sortie.choix).pieces).containsExactly(vocal, photo).inOrder()
        assertThat(lancee()).isNull()

        sortie.choisir(photo)
        val vue = checkNotNull(lancee())
        assertThat(vue.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(vue.type).isEqualTo("image/jpeg")
        assertThat(vue.data.toString()).isEqualTo("content://mms/part/2")
        assertThat(vue.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
        assertThat(sortie.choix).isNull()
    }

    /** Relecture externe du 2026-11-30 : seule une partie de MMS sort, jamais l'adresse d'un autre fournisseur. */
    @Test
    fun adresseDUnAutreFournisseur_neSortPas() {
        val etrangere = piece(1, "audio/amr").copy(localUri = "content://autre.fournisseur/prive/1")
        val faussePartie = piece(2, "audio/amr").copy(localUri = "content://mms/part/2/../../autre")
        sortie.demander(GesteDeSortie.PARTAGER, listOf(etrangere), horodatage = 0)
        sortie.demander(GesteDeSortie.OUVRIR_AVEC, listOf(faussePartie), horodatage = 0)
        sortie.demander(GesteDeSortie.ENREGISTRER, listOf(etrangere), horodatage = 0)

        assertThat(lancee()).isNull()
        assertThat(enregistrements).isEmpty()
        assertThat(absents).isEqualTo(3)
    }

    /** Une pièce jointe absente parmi plusieurs : les autres partent, et l'utilisateur sait qu'il en manque une. */
    @Test
    fun partager_unePieceAbsenteParmiPlusieurs_estSignalee() {
        sortie.demander(GesteDeSortie.PARTAGER, listOf(piece(1, "audio/amr"), absente()), horodatage = 0)

        val envoi = checkNotNull(lancee())
        assertThat(envoi.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(absents).isEqualTo(1)
    }

    @Test
    fun enregistrer_proposeLeNomDeLaPieceJointe() {
        val vocal = piece(1, "audio/amr", nom = "voix.amr")
        sortie.demander(GesteDeSortie.ENREGISTRER, listOf(vocal), horodatage = 0)

        assertThat(enregistrements).containsExactly(vocal to "voix.amr")
        assertThat(sortie.confirmation).isNull()
        assertThat(lancee()).isNull()
    }

    @Test
    fun dansLeCoffre_partagerEtEnregistrer_attendentLaConfirmation() {
        sortie.dansLeCoffre = true
        val vocal = piece(1, "audio/amr")

        sortie.demander(GesteDeSortie.PARTAGER, listOf(vocal), horodatage = 0)
        assertThat(checkNotNull(sortie.confirmation).geste).isEqualTo(GesteDeSortie.PARTAGER)
        assertThat(lancee()).isNull()
        sortie.confirmer()
        assertThat(checkNotNull(lancee()).action).isEqualTo(Intent.ACTION_SEND)
        assertThat(sortie.confirmation).isNull()

        sortie.demander(GesteDeSortie.ENREGISTRER, listOf(vocal), horodatage = 0)
        assertThat(enregistrements).isEmpty()
        sortie.confirmer()
        assertThat(enregistrements).hasSize(1)
    }

    @Test
    fun dansLeCoffre_choisirPuisConfirmer() {
        sortie.dansLeCoffre = true
        val photo = piece(2, "image/jpeg")
        sortie.demander(GesteDeSortie.ENREGISTRER, listOf(piece(1, "audio/amr"), photo), horodatage = 0)

        sortie.choisir(photo)
        assertThat(sortie.choix).isNull()
        assertThat(checkNotNull(sortie.confirmation).pieces).containsExactly(photo)
        sortie.confirmer()
        assertThat(enregistrements.map { it.first }).containsExactly(photo)
    }

    @Test
    fun dansLeCoffre_annuler_neLaisseRienPartir() {
        sortie.dansLeCoffre = true
        sortie.demander(GesteDeSortie.PARTAGER, listOf(piece(1, "audio/amr")), horodatage = 0)
        sortie.annuler()
        sortie.confirmer()
        assertThat(sortie.confirmation).isNull()
        assertThat(lancee()).isNull()
    }

    @Test
    fun dansLeCoffre_ouvrirAvec_commeLeToucherDUnFichier_sansConfirmation() {
        sortie.dansLeCoffre = true
        sortie.demander(GesteDeSortie.OUVRIR_AVEC, listOf(piece(1, "audio/amr")), horodatage = 0)
        assertThat(sortie.confirmation).isNull()
        assertThat(checkNotNull(lancee()).action).isEqualTo(Intent.ACTION_VIEW)
    }

    @Test
    fun fichierAbsent_rienNePart_etLUtilisateurLeSait() {
        sortie.demander(GesteDeSortie.PARTAGER, listOf(absente()), horodatage = 0)
        sortie.demander(GesteDeSortie.OUVRIR_AVEC, listOf(absente()), horodatage = 0)
        sortie.demander(GesteDeSortie.ENREGISTRER, listOf(absente()), horodatage = 0)

        assertThat(lancee()).isNull()
        assertThat(enregistrements).isEmpty()
        assertThat(absents).isEqualTo(3)
    }

    @Test
    fun fichierHorsDeLApplication_estRefuseCommeAbsent() {
        val dehors = File.createTempFile("ailleurs", ".amr").apply { writeBytes(byteArrayOf(1)) }
        try {
            sortie.demander(GesteDeSortie.PARTAGER, listOf(piece(1, "audio/amr").copy(localUri = dehors.path)), 0)
            assertThat(lancee()).isNull()
            assertThat(absents).isEqualTo(1)
        } finally {
            dehors.delete()
        }
    }

    @Test
    fun nomDeFichier_nettoyeOuNommeParLHeureDuMessage() {
        val sansNom = piece(1, "audio/amr", nom = null)
        val instant = Calendar.getInstance(Locale.ROOT).apply {
            clear()
            set(2026, Calendar.NOVEMBER, 30, 21, 15, 3)
        }.timeInMillis
        assertThat(nomDeFichier(sansNom, instant)).isEqualTo("SMS Tech 2026-11-30 21.15.03.amr")
        assertThat(nomDeFichier(sansNom.copy(fileName = "../../secret.jpg"), 0)).isEqualTo("secret.jpg")
        assertThat(nomDeFichier(sansNom.copy(fileName = "a<b>:c?.jpg"), 0)).isEqualTo("abc.jpg")
        assertThat(nomDeFichier(sansNom.copy(fileName = "Message vocal"), 0)).isEqualTo("Message vocal.amr")
        assertThat(nomDeFichier(sansNom.copy(fileName = ".."), instant)).isEqualTo("SMS Tech 2026-11-30 21.15.03.amr")
        assertThat(nomDeFichier(sansNom.copy(fileName = "enregistrement."), 0)).isEqualTo("enregistrement.amr")
        assertThat(nomDeFichier(sansNom.copy(fileName = ".cache"), 0)).isEqualTo("cache.amr")
        // L'inversion du sens d'écriture (U+202E) ferait lire « photogpj.exe » comme « photoexe.jpg ».
        val inverse = "photo" + Char(INVERSION_DE_SENS) + "gpj.exe"
        assertThat(nomDeFichier(sansNom.copy(fileName = inverse), 0)).isEqualTo("photogpj.exe")
    }

    @Test
    fun copier_ecritLeFichierEntier() {
        val contenu = ByteArray(200_000) { (it % 251).toByte() }
        FauxMms.fichier = File(activite.cacheDir, "part1").apply { writeBytes(contenu) }
        Robolectric.buildContentProvider(FauxMms::class.java).create("mms")
        val destination = File(activite.cacheDir, "copie.amr")

        assertThat(copierPieceJointe(activite, piece(1, "audio/amr"), Uri.fromFile(destination))).isTrue()
        assertThat(destination.readBytes()).isEqualTo(contenu)
    }

    @Test
    fun copier_sourceAbsente_echoue() {
        val destination = File(activite.cacheDir, "copie.amr")
        assertThat(copierPieceJointe(activite, absente(), Uri.fromFile(destination))).isFalse()
    }

    private companion object {
        const val INVERSION_DE_SENS = 0x202E
    }

    /** Le stockage des MMS d'Android, réduit à une partie : son fichier. */
    class FauxMms : ContentProvider() {
        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(checkNotNull(fichier), ParcelFileDescriptor.MODE_READ_ONLY)
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

        companion object {
            var fichier: File? = null
        }
    }
}
