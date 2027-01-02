package com.filestech.sms.data.contacts

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.LruCache
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.ContactPhone
import com.filestech.sms.domain.model.PhoneAddress
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight cache around the system contact provider.
 *
 * We resolve `phoneNumber → displayName` lazily. There is no ContentObserver: the cache is emptied ([invalidate]) when
 * [derniereModification] has moved since the last pass (`ConversationRepositoryImpl.rafraichirNomsDesContacts`, at the
 * list's opening and return to the foreground), and per number by [oublier] and [oublierLesInconnus].
 *
 * **Thread-safety.** This is a Hilt `@Singleton` consumed concurrently from receiver threads
 * (SmsDeliverReceiver, MmsDownloadedReceiver), Worker threads (TelephonySyncWorker), and
 * viewModelScopes (ConversationsViewModel.refreshContactNames).
 *
 * **v1.6.1 (audit PERF-07).** Le précédent `ConcurrentHashMap` non-borné laissait le
 * cache grossir indéfiniment : chaque numéro inconnu rencontré (SMS spam, codes 2FA,
 * livraisons) s'accumulait pour la durée de vie du processus. Sur deux ans d'usage =
 * potentiellement 10 000+ entrées ≈ 3 Mo heap permanent. Remplacé par [LruCache] (qui
 * est thread-safe et déjà disponible via `android.util` — pas de dep additionnelle).
 * Bornes choisies pour rester sous ~500 KB heap dans le pire cas : 500 entrées
 * positives × ~250 B = 125 KB ; 1000 entrées négatives × 50 B = 50 KB.
 */
@Singleton
class ContactsReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val resolver: ContentResolver get() = context.contentResolver
    private val cache = LruCache<String, Contact>(CONTACT_CACHE_MAX)
    private val negativeCache = LruCache<String, Boolean>(NEGATIVE_CACHE_MAX)

    private val _revision = MutableStateFlow(0)

    /** 2027-01-02 — avance après chaque oubli, cf. `ContactRepository.revision`. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** 2027-01-02 — la photo du contact de [rawPhone], si ce contact est en mémoire. */
    fun photoConnue(rawPhone: String): String? = cache.get(cleDuCarnet(rawPhone))?.photoUri

    /** 2027-01-02 — le nombre de fois où le carnet a réellement changé, cf. [daterLaPhoto]. */
    @Volatile private var changements = 0

    fun lookupByPhone(rawPhone: String): Contact? {
        val key = cleDuCarnet(rawPhone)
        cache.get(key)?.let { return it }
        if (negativeCache.get(key) != null) return null
        // 2026-12-11 — un numéro reçu sans « + » (`1808…`) que le fournisseur ne rapproche pas du contact, hors du pays
        // du numéro : cf. [formeInternationale]. Le contact rendu garde le numéro tel qu'il est arrivé.
        val resolved = chercherAvecRepli(rawPhone) { numero -> interroger(numero, rawPhone) }
        if (resolved != null) cache.put(key, resolved) else negativeCache.put(key, true)
        return resolved
    }

    /** Une recherche `PhoneLookup` de [numero] ; le contact trouvé porte [rawPhone], le numéro de l'appelant. */
    private fun interroger(numero: String, rawPhone: String): Contact? {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero))
        val proj = arrayOf(
            ContactsContract.PhoneLookup._ID,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            // 2027-01-02 — la photo, et non sa vignette (96 px, floue dans un avatar) ; Android rend la vignette
            // quand elle est seule. Aucune image périmée en mémoire : cf. [daterLaPhoto].
            ContactsContract.PhoneLookup.PHOTO_URI,
        )
        var contact: Contact? = null
        resolver.query(uri, proj, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                contact = Contact(
                    id = c.getLong(0),
                    displayName = c.getString(1),
                    phones = listOf(ContactPhone(PhoneAddress.of(rawPhone))),
                    photoUri = c.getString(2)?.let { daterLaPhoto(it, changements) },
                )
            }
        }
        return contact
    }

    /**
     * Read all visible contacts that have at least one phone number. Used by the new-message picker.
     *
     * 2026-11-27 (issue #109) — chaque numéro, avec son type, le numéro par défaut en tête et sans doublon : cf.
     * [regrouperParContact], où vit la règle (testable sans fournisseur).
     *
     * 2027-01-01 (Santiago) — les favoris d'abord, puis l'ordre alphabétique de la langue du téléphone. Trier par
     * `DISPLAY_NAME` comparait des octets : « alice » et « Élodie » passaient après « Zoe » (mesuré, Android 14).
     */
    fun listAll(): List<Contact> {
        val proj = arrayOf(
            Phone.CONTACT_ID,
            Phone.DISPLAY_NAME,
            Phone.NUMBER,
            Phone.PHOTO_URI,
            Phone.NORMALIZED_NUMBER,
            Phone.TYPE,
            Phone.LABEL,
            Phone.IS_SUPER_PRIMARY,
            Phone.STARRED,
        )
        val lignes = ArrayList<LigneDeNumero>()
        resolver.query(Phone.CONTENT_URI, proj, null, null, TRI_ALPHABETIQUE)?.use { c ->
            while (c.moveToNext()) {
                val numero = c.getString(2) ?: continue
                lignes += LigneDeNumero(
                    contactId = c.getLong(0),
                    nom = c.getString(1),
                    numero = numero,
                    photo = c.getString(3)?.let { daterLaPhoto(it, changements) },
                    e164 = c.getString(4),
                    type = if (c.isNull(5)) ContactPhone.TYPE_LIBRE else c.getInt(5),
                    libelle = c.getString(6),
                    parDefaut = !c.isNull(7) && c.getInt(7) != 0,
                    favori = !c.isNull(8) && c.getInt(8) != 0,
                )
            }
        }
        return regrouperParContact(lignes)
    }

    fun invalidate() {
        changements++
        cache.evictAll()
        negativeCache.evictAll()
        _revision.update { it + 1 }
    }

    /**
     * 2026-12-12 (courriel de Jovanna) — la date de la dernière modification d'un contact
     * (`CONTACT_LAST_UPDATED_TIMESTAMP`, que le fournisseur avance à chaque changement d'un contact, son nom compris) ;
     * `0` s'il n'y a aucun contact ; `null` si les contacts sont illisibles (permission refusée). Une seule ligne lue.
     *
     * 2027-01-02 — ou celle de la dernière SUPPRESSION, si elle est plus récente : supprimer un contact ne change la
     * date d'aucun de ceux qui restent, et sa photo serait restée dans la liste.
     */
    fun derniereModification(): Long? {
        val modifies = ContactsContract.Contacts.CONTENT_URI.buildUpon()
            .appendQueryParameter(ContactsContract.LIMIT_PARAM_KEY, "1")
            .build()
        val modification = plusRecente(modifies, ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP) ?: return null
        val supprimes = ContactsContract.DeletedContacts.CONTENT_URI
        val suppression = plusRecente(supprimes, ContactsContract.DeletedContacts.CONTACT_DELETED_TIMESTAMP) ?: 0L
        return maxOf(modification, suppression)
    }

    /** La plus grande date de [colonne] dans [uri] : `0` sans aucune ligne, `null` si elles sont illisibles. */
    private fun plusRecente(uri: Uri, colonne: String): Long? = runCatching {
        resolver.query(uri, arrayOf(colonne), null, null, "$colonne DESC")?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
    }.getOrNull()

    /**
     * 2026-12-01 — oublie [rawPhone], trouvé ou introuvable : la recherche suivante relit le fournisseur. Le fil de
     * conversation l'appelle pour chacun de ses expéditeurs, à l'ouverture et au retour au premier plan (où l'on
     * revient souvent de « Ajouter aux contacts ») : qu'ils soient des contacts décide de l'avertissement « nouveau
     * numéro » et du bandeau d'arnaque. Seuls ces numéros sont oubliés, pas les noms de toute la liste.
     */
    fun oublier(rawPhone: String) {
        val key = cleDuCarnet(rawPhone)
        cache.remove(key)
        negativeCache.remove(key)
        _revision.update { it + 1 }
    }

    /**
     * 2026-12-06 (courriel de Nicole) — oublie tous les numéros INTROUVABLES. La liste des conversations l'appelle avant
     * de refaire le titre des groupes, au retour au premier plan : un membre enregistré entre-temps dans l'application
     * Contacts doit y entrer. Les contacts trouvés restent : un numéro inconnu relu coûte une recherche, un contact
     * connu n'en coûte aucune.
     */
    fun oublierLesInconnus() {
        negativeCache.evictAll()
        _revision.update { it + 1 }
    }

    private companion object {
        /** L'ordre alphabétique du carnet, sans égard aux majuscules ni aux accents, cf. [listAll]. */
        const val TRI_ALPHABETIQUE = Phone.SORT_KEY_PRIMARY + " COLLATE LOCALIZED ASC"

        /** Max positive entries kept in RAM ; ~500 × 250 B = 125 KB ceiling. */
        const val CONTACT_CACHE_MAX = 500

        /** Max "no contact" entries kept in RAM ; bornes le pire cas SMS spam / 2FA. */
        const val NEGATIVE_CACHE_MAX = 1000
    }
}
