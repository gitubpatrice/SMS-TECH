package com.filestech.sms.ui.screens.thread

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.filestech.sms.R
import com.filestech.sms.ui.components.AttachmentKind
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream

/**
 * 2026-12-09 (1.34.0, courriel de Jim) — **prendre une photo depuis l'application**, et **une photo illisible n'est
 * plus prise pour une photo trop lourde**.
 *
 * Prise de vue : la photo écrite par l'appareil photo rejoint le message, puis son fichier disparaît ; abandonnée,
 * elle disparaît aussi. Le contrôle négatif : une pièce venue d'un sélecteur ne supprime jamais la prise de vue en
 * cours, qui peut encore être terminée.
 *
 * Photo illisible : sur la JVM, le décodeur d'Android ne lit rien (`isReturnDefaultValues`) — exactement le cas d'un
 * format que le téléphone ne connaît pas. Le contrôle négatif est la vidéo trop lourde, qui garde le message du
 * plafond. Qu'une photo LISIBLE et trop lourde le garde aussi tient au décodeur réel : `EnTeteDImageTest`
 * (instrumenté) vérifie que l'en-tête d'un vrai JPEG est lu.
 */
class PhotoPriseOuIllisibleTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @TempDir
    lateinit var cache: File

    private val uriDeLaPriseDeVue: Uri = mockk(relaxed = true)
    private val uriChoisie: Uri = mockk(relaxed = true)

    /** Ce que le fournisseur de contenu rend pour chaque URI : son type et son contenu. */
    private val types = mutableMapOf<Uri, String>()
    private val contenus = mutableMapOf<Uri, () -> InputStream>()

    /** Les fichiers confiés au FileProvider, dans l'ordre. */
    private val confies = mutableListOf<File>()

    private val resolver: ContentResolver = mockk(relaxed = true) {
        every { getType(any()) } answers { types[firstArg()] }
        every { openInputStream(any()) } answers { contenus[firstArg()]?.invoke() }
        every { query(any(), any(), any(), any(), any()) } returns null
    }

    private val context: Context = mockk(relaxed = true) {
        every { cacheDir } answers { cache }
        every { packageName } returns "com.filestech.sms"
        every { contentResolver } returns resolver
        every { getString(R.string.snack_thread_attach_cap_reached) } returns "plafond"
        every { getString(R.string.snack_thread_photo_unreadable) } returns "illisible"
        every { getString(R.string.snack_thread_attach_copy_failed) } returns "copie impossible"
        every { getString(R.string.snack_thread_no_camera) } returns "pas d'appareil photo"
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(FileProvider::class)
        every { FileProvider.getUriForFile(any(), any(), capture(confies)) } returns uriDeLaPriseDeVue
        types[uriDeLaPriseDeVue] = "image/jpeg"
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(FileProvider::class)
        Dispatchers.resetMain()
    }

    private fun vm() =
        threadViewModelDeTest(dispatcher = dispatcher, envoyer = mockk(relaxed = true), context = context)

    /** L'appareil photo écrit la photo dans le fichier qu'on lui a confié. */
    private fun lAppareilPhotoEcrit(): File {
        val fichier = confies.last()
        fichier.writeBytes(ByteArray(PETITE_PHOTO) { 7 })
        contenus[uriDeLaPriseDeVue] = { fichier.inputStream() }
        return fichier
    }

    private fun TestScope.ecoute(vm: ThreadViewModel): List<ThreadViewModel.Event> =
        mutableListOf<ThreadViewModel.Event>().also { recus -> backgroundScope.launch { vm.events.toList(recus) } }

    /** Les messages montrés à l'utilisateur, avec leur marque d'erreur. */
    private fun List<ThreadViewModel.Event>.messages() =
        filterIsInstance<ThreadViewModel.Event.ShowSnackbar>().map { it.message to it.isError }

    @Test
    fun `la photo prise rejoint le message, puis son fichier de prise de vue disparait`() = runTest(dispatcher) {
        val vm = vm()

        assertThat(vm.preparerPriseDeVue()).isSameInstanceAs(uriDeLaPriseDeVue)
        val prise = lAppareilPhotoEcrit()
        assertThat(prise.parentFile).isEqualTo(File(cache, "media_outgoing"))
        vm.onPriseDeVueTerminee(reussie = true)

        val piece = vm.state.value.pendingAttachments.single()
        assertThat(piece.mimeType).isEqualTo("image/jpeg")
        assertThat(piece.file).isNotEqualTo(prise)
        assertThat(piece.file.length()).isEqualTo(PETITE_PHOTO.toLong())
        assertThat(prise.exists()).isFalse()
    }

    @Test
    fun `une prise de vue abandonnee disparait, et rien ne rejoint le message`() = runTest(dispatcher) {
        val vm = vm()
        vm.preparerPriseDeVue()
        val prise = lAppareilPhotoEcrit()

        vm.onPriseDeVueTerminee(reussie = false)

        assertThat(prise.exists()).isFalse()
        assertThat(vm.state.value.pendingAttachments).isEmpty()
    }

    @Test
    fun `sans appareil photo, le fichier prepare disparait et l'utilisateur le lit`() = runTest(dispatcher) {
        val vm = vm()
        val recus = ecoute(vm)
        vm.preparerPriseDeVue()
        val prise = lAppareilPhotoEcrit()

        vm.onAppareilPhotoIntrouvable()
        // Un retour tardif de l'appareil photo ne joint plus rien : la prise de vue est close.
        vm.onPriseDeVueTerminee(reussie = true)

        assertThat(prise.exists()).isFalse()
        assertThat(recus.messages()).containsExactly("pas d'appareil photo" to false)
        assertThat(vm.state.value.pendingAttachments).isEmpty()
    }

    @Test
    fun `une piece choisie ne supprime jamais la prise de vue en cours`() = runTest(dispatcher) {
        val vm = vm()
        vm.preparerPriseDeVue()
        val prise = lAppareilPhotoEcrit()
        types[uriChoisie] = "image/jpeg"
        contenus[uriChoisie] = { ByteArray(PETITE_PHOTO) { 3 }.inputStream() }

        vm.onAttachmentPicked(uriChoisie, AttachmentKind.PHOTO)

        assertThat(prise.exists()).isTrue()
        assertThat(vm.state.value.pendingAttachments).hasSize(1)

        vm.onPriseDeVueTerminee(reussie = true)

        assertThat(vm.state.value.pendingAttachments).hasSize(2)
        assertThat(prise.exists()).isFalse()
    }

    @Test
    fun `une photo illisible trop lourde est dite illisible, pas trop lourde`() = runTest(dispatcher) {
        val vm = vm()
        val recus = ecoute(vm)
        types[uriChoisie] = "image/heic"
        contenus[uriChoisie] = { ByteArray(AU_DELA_DU_PLAFOND) { 1 }.inputStream() }

        vm.onAttachmentPicked(uriChoisie, AttachmentKind.PHOTO)

        assertThat(recus.messages()).containsExactly("illisible" to true)
        assertThat(vm.state.value.pendingAttachments).isEmpty()
        assertThat(File(cache, "media_outgoing").listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun `une video trop lourde garde le message du plafond`() = runTest(dispatcher) {
        val vm = vm()
        val recus = ecoute(vm)
        types[uriChoisie] = "video/mp4"
        contenus[uriChoisie] = { ByteArray(AU_DELA_DU_PLAFOND) { 1 }.inputStream() }

        vm.onAttachmentPicked(uriChoisie, AttachmentKind.VIDEO)

        assertThat(recus.messages()).containsExactly("plafond" to false)
        assertThat(vm.state.value.pendingAttachments).isEmpty()
    }

    private companion object {
        /** Sous le plafond MMS : jointe telle quelle, sans réduction. */
        const val PETITE_PHOTO = 10_000

        /** Au-delà des 280 Ko du plafond MMS. */
        const val AU_DELA_DU_PLAFOND = 400_000
    }
}
