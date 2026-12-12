package com.filestech.sms.domain

import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.smishing.NouveauNumero
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — [NouveauNumero] : l'arnaque « Coucou maman, j'ai changé de numéro » dans les sept langues, et les SMS
 * légitimes qui disent « nouveau numéro » sans être elle.
 */
class NouveauNumeroTest {

    private val jour = 24L * 60 * 60 * 1000

    private fun message(
        corps: String = "Coucou maman, c'est moi, j'ai changé de numéro, enregistre celui-ci",
        adresse: String = "+33712345678",
        direction: Message.Direction = Message.Direction.INCOMING,
        date: Long = 10 * jour,
    ) = Message(
        id = 1L,
        conversationId = 1L,
        address = adresse,
        body = corps,
        type = Message.Type.SMS,
        direction = direction,
        date = date,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private fun avertir(
        m: Message = message(),
        groupe: Boolean = false,
        horsContacts: Boolean = true,
        debutDuFil: Long? = 10 * jour,
        ouverte: Boolean = true,
    ) = NouveauNumero.avertir(
        m,
        groupe = groupe,
        expediteurHorsContacts = horsContacts,
        debutDuFil = debutDuFil,
        ouverteParLExpediteur = ouverte,
    )

    @Test fun `les vraies arnaques, dans les sept langues, sont vues`() {
        listOf(
            // Français (formules relevées par Cybermalveillance et Signal-Arnaques).
            "Coucou maman, c'est moi, j'ai changé de numéro, enregistre celui-ci",
            "Bonjour papa, mon téléphone est tombé dans l'eau, voici mon nouveau numéro. Tu peux m'écrire sur WhatsApp ?",
            "Salut maman c moi jai changé de num",
            "Maman c'est moi, mon portable est cassé, j’ai un nouveau numéro",
            "Coucou mamie, nouveau numéro ! Bisous",
            // Allemand.
            "Hallo Mama, mein Handy ist kaputt. Das ist meine neue Nummer, du kannst die alte löschen.",
            "Hallo Papa, ich habe eine neue Nummer. Kannst du mir kurz helfen?",
            // Néerlandais (hulpvraagfraude).
            "Hoi mam, dit is mijn nieuwe nummer. Mijn telefoon is kapot.",
            "Hoi pap, ik heb een nieuw nummer, wil je deze opslaan?",
            "Hoi mam, nieuw nummer!",
            // Italien.
            "Ciao mamma, questo è il mio nuovo numero, il mio telefono si è rotto",
            "Ciao papà, ho cambiato numero, salvalo",
            // Espagnol.
            "Hola mamá, este es mi nuevo número, se me ha roto el móvil",
            "Hola papá, he cambiado de número, guárdalo",
            // Portugais du Brésil (golpe do falso parente).
            "Oi mãe, troquei de número, salva esse",
            "Oi pai, esse é meu número novo, meu celular quebrou",
            // Anglais.
            "Hi Mum, it's me, this is my new number. My phone is broken.",
            "Hello Dad, I've got a new number, can you save it?",
        ).let { arnaques ->
            assertWithMessage("arnaques manquées").that(arnaques.filterNot(NouveauNumero::annonce)).isEmpty()
        }
    }

    @Test fun `les SMS legitimes qui parlent de nouveau numero ne sont pas pris pour l arnaque`() {
        listOf(
            // L'opérateur parle à la deuxième personne.
            "Votre nouveau numéro est le 06 12 34 56 78. Il sera actif sous 24 h.",
            "Bienvenue chez nous ! Votre nouveau numéro de ligne est actif.",
            // Un numéro qui n'est pas de téléphone.
            "Bonjour, voici mon nouveau numéro de client : 4521 pour la commande.",
            "J'ai un nouveau numéro de dossier à la CAF, je te le transmets demain.",
            "Maman, le nouveau numéro de suivi du colis est 6A123",
            "Ciao mamma, il mio nuovo numero di pratica è 1234",
            "Hola mamá, mi nuevo número de pedido es 5544",
            "Oi mãe, meu novo número de protocolo é 778",
            "Hi Mum, my new number plate arrived today",
            "Ihre neue Kundennummer lautet 445566.",
            "Uw nieuwe klantnummer is 99812.",
            // « nouveau numéro » sans première personne ni parent interpellé.
            "Le cabinet du docteur Martin a un nouveau numéro : 01 23 45 67 89.",
            // Rien à voir.
            "Coucou maman, j'arrive à 18 h, tu peux sortir le gâteau ?",
            "Mon téléphone est en charge, je te rappelle.",
        ).let { legitimes ->
            val pris = legitimes.filter(NouveauNumero::annonce)
            assertWithMessage("SMS légitimes pris pour l'arnaque").that(pris).isEmpty()
        }
    }

    /**
     * Audit adverse du 2026-12-01 (`regles-faux-positifs-auditor`) : 64 SMS légitimes sur 69 déclenchaient la première
     * version. Ceux-ci, mesurés sur le Kotlin, doivent rester muets.
     */
    @Test fun `audit des faux positifs - les SMS legitimes qui declenchaient`() {
        listOf(
            // Le téléphone est mort, tombé, en panne — mais c'est le même numéro (petites annonces, artisans).
            "Bonjour, désolé pour le retard, mon téléphone est mort hier soir. Le vélo est toujours disponible ?",
            "Bonjour, mon portable est tombé en panne hier, je passe demain à 9 h",
            "Hi, sorry for the late reply, my phone died last night. Is the sofa still available?",
            "Sorry, my phone is dead, I'll call you tomorrow",
            "Hoi, mijn telefoon is gevallen maar hij doet het nog",
            "Perdona, se me ha caído el móvil y no vi tu mensaje",
            "Scusa, il mio telefono è caduto, ti rispondo dopo",
            "Desculpa, meu celular caiu, já te respondo",
            "Hi, it's Anna from the flat last weekend. I think I lost my phone charger in the bedroom, did you find it?",
            // « got » sans « I » : une entreprise, une question, une négation.
            "Bright Smiles Dental: Our office got a new phone number! Please save (555) 234-5678 for appointments.",
            "Hello from the bakery, we've got a new number",
            "Have you got a new number?",
            "No, I haven't got a new number, it's still the same one.",
            // Un numéro qui n'est pas de téléphone, après « j'ai changé de numéro » et ses équivalents.
            "Bonjour, j'ai changé de numéro de compte, je vous envoie mon nouveau RIB pour l'acompte.",
            "Ho cambiato il numero di conto, ti mando l'IBAN",
            "Ho cambiato il numero della prenotazione",
            "He cambiado el número de cuenta, te paso el nuevo IBAN",
            "Troquei o número do tênis, preciso do 40",
            "I've changed my number plate",
            "Coffee is my new number one priority",
            // La négation.
            "No, non ho cambiato numero, è sempre lo stesso.",
            "No, no he cambiado de número",
            "Não, não troquei de número",
            "Clínica Dental Sonrisa: cuando cambie de número, avísenos para actualizar su ficha.",
            // Un parent DÉSIGNÉ, pas interpellé ; un homographe.
            "Bonjour, l'EHPAD Les Tilleuls vous informe que votre maman a changé de chambre. Nouveau numéro : 214.",
            "Bonjour, c'est le papa de Hugo. Notez le nouveau numéro de portable de sa maman : 06 11 22 33 44",
            "Hi Emma, Olivia's mum here. New number for the party RSVPs",
            "Your dad's new number is 07700 900123",
            "Reminder: you're due for your annual Pap test. Call our new number (555) 123-4567 to book.",
            "Ihr PAP-Befund liegt vor, rufen Sie unsere neue Nummer an",
            "Hi, this is Mae from Bright Smiles Dental, we have a new number",
            "Dia dos Pais: presenteie seu pai! Nosso novo número é 11 99999-0000",
            // Le numéro de L'AUTRE.
            "Hola mami, ya tengo tu número nuevo, te escribo luego",
            "Hey mama, what's your new number?",
            // Texte collé d'une page web : espace insécable entre les mots. L'ICU d'Android la lit comme une espace,
            // le JVM des tests non : la normalisation doit rendre les deux identiques.
            "Voici mon nouveau numéro de client : 4521",
        ).let { legitimes ->
            val pris = legitimes.filter(NouveauNumero::annonce)
            assertWithMessage("SMS légitimes pris pour l'arnaque").that(pris).isEmpty()
        }
    }

    @Test fun `audit des faux positifs - les variantes de l arnaque restent vues`() {
        listOf(
            "Hallo Mama, mein Handy ist kaputtgegangen. Schreib mir hier.",
            "Hi Mum, my phone's broken, text me on this one",
            "Hi Dad, I've broken my phone, this is a friend's",
            "Hi mum, got a new number",
            "Hola mamá, se me rompió el celular, escríbeme aquí",
            "Hola, cambie de numero, soy yo",
            "Oi mãe, esse é meu zap novo",
            "Coucou ma maman, nouveau numéro !",
            "Maman, mon tel est tombé dans l'eau, voici mon nouveau numéro",
            "Hoi mam, mijn telefoon is in het water gevallen",
            "Hoi mam nieuw nummer, sla je hem op?",
            "Bom dia mãe, meu celular caiu na água",
        ).let { arnaques ->
            assertWithMessage("arnaques manquées").that(arnaques.filterNot(NouveauNumero::annonce)).isEmpty()
        }
    }

    /** 2026-12-12 — le polonais, avec et sans ses lettres (le `ł` survit à la normalisation, les autres non). */
    @Test fun `polonais - les variantes de l arnaque sont vues`() {
        listOf(
            "Cześć mamo, to mój nowy numer, zapisz go",
            "Czesc mamo, to moj nowy numer",
            "Mamo, zepsuł mi się telefon, piszę z nowego numeru",
            "Hej tato, mam nowy numer, stary możesz usunąć",
            "Tato, zgubiłem telefon, to mój nowy numer",
            "Mamo, zmieniłam numer, napisz na WhatsApp",
            "Hej mamo, nowy numer! Zapisz sobie",
            "Babciu, telefon mi wpadł do wody, to mój numer",
            "Mamusiu, telefon mi się zepsul, pisze z nowego numeru",
            "Cześć tato, rozbiłem telefon, odezwij się",
        ).let { arnaques ->
            assertWithMessage("arnaques manquées").that(arnaques.filterNot(NouveauNumero::annonce)).isEmpty()
        }
    }

    @Test fun `polonais - les SMS legitimes ne sont pas pris pour l arnaque`() {
        listOf(
            // Le numéro de l'autre, ou un numéro qui n'est pas de téléphone.
            "Twój nowy numer jest już aktywny. Witamy w sieci Play!",
            "Podaj mi proszę twój nowy numer",
            "Mamo, mój nowy numer konta to 12 1020 1234 0000 1234 5678 9012",
            "Mam nowy numer zamówienia: 12345678",
            "Tato, mam nowy numer buta, 43 zamiast 42",
            // La négation : le polonais passe au génitif.
            "Nie, nie zmieniłem numeru, to dalej ten sam",
            "Nie zgubiłem telefonu, był w samochodzie",
            // Un téléphone hors d'usage, sans parent ni « numer » : le même numéro s'excuse.
            "Przepraszam za spóźnienie, telefon mi padł. Rower jest jeszcze dostępny?",
            "Sorry, rozładował mi się telefon, oddzwonię jutro",
            // « mam » est aussi le verbe polonais « j'ai » : pas le « mam » (maman) néerlandais.
            "Telefon mi padł, a nie mam ładowarki. Odezwę się jutro",
            "Mam pytanie: telefon mi padł wczoraj, czy paczka doszła?",
            // La question à l'autre, un parent désigné, un message sans rapport.
            "Twój telefon się zepsuł? Napisz jak coś",
            "Twoja mama ma nowy numer, wyślę ci go wieczorem",
            "Cześć mamo, będę o 18, kupić chleb?",
            "Gabinet stomatologiczny: mamy nowy numer telefonu, 22 123 45 67",
        ).let { legitimes ->
            val pris = legitimes.filter(NouveauNumero::annonce)
            assertWithMessage("SMS légitimes pris pour l'arnaque").that(pris).isEmpty()
        }
    }

    /**
     * Audit adverse du 2026-12-12 : le parent s'apparie par langue. Une formule polonaise ne compte qu'avec un vocatif
     * polonais (« mamo », « tato »), pas avec « mam » (« j'ai »), « papa » (« au revoir »), « mama » au nominatif,
     * « mamie » au datif ni « dziadku » au locatif ; ce qui suit « numer » est une liste d'inclusion.
     */
    @Test fun `polonais - audit adverse, les homographes et les numeros qui ne sont pas de telephone`() {
        listOf(
            "Telefon mi padł, ładowarki nie mam. Będę o 18.",
            "Sorry, rozładował mi się telefon. Kluczy nie mam, czekam pod klatką.",
            "Mam! Telefon mi padł, ale już działa. Rower nadal aktualny?",
            "Rozładował mi się telefon, odezwę się wieczorem. Papa!",
            "Hej, tu Kasia z kursu. Zapisz nowy numer. Papa!",
            "Dzień dobry, mama Kuby z tej strony. Kuba ma nowy numer telefonu, proszę zapisać.",
            "Dzień dobry, opiekunka pani Zofii. Przychodnia ma nowy numer: 22 123 45 67, proszę przekazać mamie.",
            "Zegarek po dziadku zostawiłem u Pana. Telefon mi padł, odezwę się.",
            "Telefon mi padł, jestem przy dziadku w szpitalu.",
            "Przepraszam za brak odpowiedzi, rozładował mi się telefon. Proszę podać numer konta, zrobię przelew.",
            "Kurier InPost: telefon mi padł, proszę podać numer mieszkania.",
            "Dzień dobry, mam nowy numer zlecenia od klienta: 48291, proszę o wycenę.",
            "Mam nowy numer PIN do karty i nie działa.",
            "Mam nowy numer startowy na bieg, 1234.",
            "Zmieniłam numer na fakturze, proszę o korektę dokumentu.",
            "Zmieniłem numer paszportu w rezerwacji, czy jest OK?",
            "Mój nowy numer kierunkowy to 48, mieszkam teraz w Polsce.",
        ).let { legitimes ->
            val pris = legitimes.filter(NouveauNumero::annonce)
            assertWithMessage("SMS légitimes pris pour l'arnaque").that(pris).isEmpty()
        }
        listOf(
            // Le « mam » néerlandais garde toutes ses formes, que la première correction perdait.
            "Hi mam nieuw nummer, sla even op",
            "Mam nieuw nummer",
            "Mam mijn telefoon is in het water gevallen",
            // Le polonais, avec son vocatif, ou le mot « numer » suivi de ce que dit l'arnaque.
            "Mama, telefon mi padł, to mój numer tymczasowy",
            "Telefon mi padł, to mój numer, zapisz go",
        ).let { arnaques ->
            assertWithMessage("arnaques manquées").that(arnaques.filterNot(NouveauNumero::annonce)).isEmpty()
        }
    }

    @Test fun `l avertissement suit le contexte - numero inconnu, conversation nouvelle, a deux`() {
        assertWithMessage("numéro inconnu, premier message").that(avertir()).isTrue()
        assertWithMessage("expéditeur dans les contacts").that(avertir(horsContacts = false)).isFalse()
        assertWithMessage("conversation de groupe").that(avertir(groupe = true)).isFalse()
        assertWithMessage("conversation ouverte par l'utilisateur").that(avertir(ouverte = false)).isFalse()
        assertWithMessage("message envoyé").that(
            avertir(message(direction = Message.Direction.OUTGOING)),
        ).isFalse()
        assertWithMessage("texte sans annonce").that(avertir(message(corps = "Coucou, ça va ?"))).isFalse()
    }

    @Test fun `seul un vrai numero de telephone peut etre le nouveau numero d un proche`() {
        assertWithMessage("expéditeur alphanumérique").that(avertir(message(adresse = "AMELI"))).isFalse()
        assertWithMessage("numéro court").that(avertir(message(adresse = "38000"))).isFalse()
        val avecEspaces = message(adresse = "+33 7 12 34 56 78")
        assertWithMessage("numéro écrit avec des espaces").that(avertir(avecEspaces)).isTrue()
        assertWithMessage("numéro national").that(avertir(message(adresse = "0712345678"))).isTrue()
    }

    @Test fun `une conversation ancienne n est plus un nouveau numero`() {
        val debut = 10 * jour
        assertWithMessage("au 7e jour").that(
            avertir(message(date = debut + NouveauNumero.FENETRE_DU_NOUVEAU_FIL_MS), debutDuFil = debut),
        ).isTrue()
        assertWithMessage("au-delà du 7e jour").that(
            avertir(message(date = debut + NouveauNumero.FENETRE_DU_NOUVEAU_FIL_MS + 1), debutDuFil = debut),
        ).isFalse()
        assertWithMessage("début du fil inconnu : le message est le premier").that(avertir(debutDuFil = null)).isTrue()
    }
}
