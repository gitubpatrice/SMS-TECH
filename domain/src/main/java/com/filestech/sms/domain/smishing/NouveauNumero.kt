package com.filestech.sms.domain.smishing

import com.filestech.sms.domain.model.Message
import java.text.Normalizer

/**
 * 2026-12-01 — **l'arnaque « Coucou maman, j'ai changé de numéro »**, en règles pures.
 *
 * Un numéro inconnu se fait passer pour un enfant ou un proche (« mon téléphone est cassé, voici mon nouveau numéro »),
 * puis demande vite de l'argent, un virement ou un code reçu par SMS. Active en 2026 en France, en Suisse, aux Pays-Bas
 * (*hulpvraagfraude*), en Italie, en Espagne, au Brésil (*golpe do falso parente*) et au Royaume-Uni ; en baisse en
 * Allemagne. Le premier message n'a d'ordinaire ni lien, ni mot d'urgence, ni numéro surtaxé : [SmishingDetector] ne
 * le voit pas, et ne doit pas le voir — c'est le CONTEXTE qui le rend suspect (un numéro absent des contacts, qui ouvre
 * une conversation), pas le texte seul.
 *
 * L'avertissement est un **conseil**, jamais une accusation : quelqu'un qui change vraiment de numéro (un enfant, une
 * infirmière, un artisan) remplit exactement les mêmes conditions — un nouveau numéro est inconnu et ouvre une
 * conversation par construction. Le bandeau dit donc de vérifier par un appel au numéro habituel avant d'envoyer de
 * l'argent ou un code, ce qui vaut aussi pour eux. Rien n'est bloqué.
 *
 * Comme [SmishingDetector], les formules de TOUTES les langues s'appliquent à chaque message, quelle que soit la langue
 * de l'application : un Français reçoit aussi des arnaques en anglais. Le portugais du Brésil est déjà là, avant même
 * que l'application le parle. Le polonais s'y ajoute avec la langue, le 2026-12-12 (« Cześć mamo, to mój nowy numer »).
 *
 * **Audit adverse du 2026-12-01** (`regles-faux-positifs-auditor`) : la première version prenait 64 SMS légitimes sur
 * 69. D'où, ci-dessous : les verbes FAIBLES (« mort », « tombé », « died ») qui ne comptent qu'avec un autre indice, le
 * sujet exigé avant « got », la suite exclue (« numéro DE COMPTE ») sur toutes les formules, la négation, le parent
 * DÉSIGNÉ (« votre maman », « your dad's ») qui n'est pas un parent interpellé, et la conversation ouverte par
 * l'utilisateur (une petite annonce) qui n'est pas l'arnaque. Restent, sans correction étroite possible : l'annonce
 * d'un vrai changement de numéro (le cas même du conseil), « nieuw nummer » au sens musical, un message de prévention
 * qui cite l'arnaque.
 */
object NouveauNumero {

    /** Au-delà, la conversation n'est plus « nouvelle » : l'expéditeur écrit depuis longtemps à ce numéro. */
    const val FENETRE_DU_NOUVEAU_FIL_MS: Long = 7L * 24 * 60 * 60 * 1000

    /** Un numéro court (« 38000 », « 33700 ») n'est pas celui d'un proche ; un mobile a au moins huit chiffres. */
    private const val CHIFFRES_D_UN_NUMERO = 8

    /** Même borne que [SmishingDetector] : un SMS de plusieurs segments tient dedans. */
    private const val LONGUEUR_LUE = 1000

    /**
     * Faut-il afficher l'avertissement sous [message] ?
     *
     * @param groupe la conversation a plusieurs participants (l'arnaque s'adresse à une seule personne) ; `true`
     *   aussi tant que la conversation n'est pas chargée.
     * @param expediteurHorsContacts l'expéditeur est ABSENT des contacts, lus avec succès. `false` quand ils sont
     *   illisibles (permission refusée) : ne pas savoir n'est pas « inconnu », et l'on préfère alors se taire.
     * @param debutDuFil la date du premier message de toute la conversation, `null` si inconnue (le message est alors
     *   pris pour le premier).
     * @param ouverteParLExpediteur le premier message de la conversation est REÇU. L'arnaque commence toujours par un
     *   message de l'escroc ; une conversation que l'utilisateur a ouverte (il répond à une annonce, il écrit à un
     *   artisan) n'est pas elle. `false` quand on ne le sait pas.
     */
    fun avertir(
        message: Message,
        groupe: Boolean,
        expediteurHorsContacts: Boolean,
        debutDuFil: Long?,
        ouverteParLExpediteur: Boolean,
    ): Boolean =
        message.isIncoming &&
            !groupe &&
            ouverteParLExpediteur &&
            expediteurHorsContacts &&
            estUnNumeroDeTelephone(message.address) &&
            message.date - (debutDuFil ?: message.date) <= FENETRE_DU_NOUVEAU_FIL_MS &&
            annonce(message.body)

    /**
     * Un vrai numéro de téléphone, pas un nom d'expéditeur (« AMELI », « Free ») ni un numéro court. Seuls ceux-là
     * peuvent être le « nouveau numéro » d'un proche.
     */
    fun estUnNumeroDeTelephone(adresse: String): Boolean {
        val brut = adresse.trim()
        return brut.count { it.isDigit() } >= CHIFFRES_D_UN_NUMERO &&
            brut.all { it.isDigit() || it in Signalement33700.SEPARATEURS }
    }

    /**
     * Le texte annonce-t-il un nouveau numéro ou un téléphone hors d'usage, et de quelle façon ?
     *  - à la PREMIÈRE personne (« j'ai changé de numéro », « mein Handy ist kaputt ») : suffit ;
     *  - un téléphone mort, tombé, en panne (verbes FAIBLES : le même numéro peut s'excuser d'un retard) : seulement
     *    avec un parent interpellé ou le mot « numéro » ;
     *  - « nouveau numéro » sans première personne : seulement avec un parent interpellé (« Hoi mam, nieuw nummer »).
     *
     * La première personne écarte les SMS d'opérateur (« VOTRE nouveau numéro ») ; la suite exclue écarte les numéros
     * qui ne sont pas de téléphone (« mon nouveau numéro DE CLIENT », « il numero DELLA PRENOTAZIONE »). Le parent
     * s'apparie par langue : une formule polonaise veut un parent polonais ([PARENT_POLONAIS]), les autres [PARENT].
     */
    fun annonce(corps: String): Boolean {
        if (corps.isBlank()) return false
        val texte = normaliser(if (corps.length > LONGUEUR_LUE) corps.substring(0, LONGUEUR_LUE) else corps)
        if (PREMIERE_PERSONNE.any { it.containsMatchIn(texte) }) return true
        val parent = PARENT.containsMatchIn(texte) || PARENT_COURT.containsMatchIn(texte)
        val parentPolonais = PARENT_POLONAIS.containsMatchIn(texte)
        val numero = MOT_NUMERO.containsMatchIn(texte)
        return TELEPHONE_HORS_D_USAGE.any { it.containsMatchIn(texte) } && (parent || numero) ||
            TELEPHONE_HORS_D_USAGE_PL.any { it.containsMatchIn(texte) } && (parentPolonais || numero) ||
            parent && NOUVEAU_NUMERO_NU.any { it.containsMatchIn(texte) } ||
            parentPolonais && NOUVEAU_NUMERO_NU_PL.any { it.containsMatchIn(texte) }
    }

    /**
     * Minuscules, sans accents, apostrophe droite, espaces réduits : « J’ai changé » → « j'ai change ». Les espaces
     * insécables comprises (`\p{Z}`) : l'ICU d'Android les lit comme des espaces, le JVM des tests non — les deux
     * doivent rendre le même verdict.
     */
    private fun normaliser(texte: String): String =
        Normalizer.normalize(texte.lowercase(), Normalizer.Form.NFD)
            .replace(DIACRITIQUES, "")
            .replace(APOSTROPHES, "'")
            .replace(ESPACES, " ")

    private val DIACRITIQUES = Regex("""\p{Mn}+""")
    private val APOSTROPHES = Regex("""[’‘ʼ´`]""")
    private val ESPACES = Regex("""[\s\p{Z}]+""")

    // ─── Ce qui suit le mot « numéro » : un numéro de TÉLÉPHONE, pas de client, de compte ni de dossier ───
    //
    // « mon nouveau numéro de portable » passe ; « mon nouveau numéro de client » non. L'allemand et le néerlandais
    // n'en ont pas besoin : leurs composés (« Kundennummer », « klantnummer ») ne contiennent pas « neue Nummer ».
    // Pas de liste d'INCLUSION (« numéro » suivi de ponctuation seulement) : l'audit a mesuré qu'elle perd les
    // arnaques écrites sans ponctuation (« voici mon nouveau numéro sauvegarde-le »). Le polonais, sans préposition,
    // est l'exception : voir [SUITE_PL].
    private const val SUITE_FR = """(?!\s*(?:de |du |d')(?!(?:telephone|tel|portable|mobile|gsm|whatsapp)\b))"""
    private const val SUITE_IT =
        """(?!\s*(?:di |del |dell'|della |dello |dei |degli |delle |d')(?!(?:telefono|cellulare|cell|whatsapp)\b))"""
    private const val SUITE_ES = """(?!\s*(?:de |del )(?!(?:telefono|movil|celular|whatsapp)\b))"""
    private const val SUITE_PT = """(?!\s*(?:de |do |da )(?!(?:telefone|celular|cel|whatsapp|zap)\b))"""
    private const val SUITE_EN = """(?!\s*(?:of |plate|one\b))"""

    /**
     * 2026-12-12 — le polonais n'a pas de préposition : le nom au génitif suit « numer » directement (« numer konta »,
     * « numer zamówienia », « numer PIN », « numer startowy »), et ces noms ne s'énumèrent pas — la première liste
     * d'exclusion avait douze trous sur douze essais (audit adverse du jour). À l'inverse du français, c'est donc une
     * liste d'INCLUSION : après « numer » viennent la fin, une ponctuation, un chiffre, le téléphone (« numer
     * telefonu », WhatsApp), ou un mot de liaison, un pronom, un impératif, un vocatif de l'arnaque (« to mój nowy
     * numer zapisz go », « mam nowy numer bo stary się zepsuł »). Forme sans accents de [normaliser]. Perdu : une
     * arnaque où « numer » est suivi, sans ponctuation, d'un mot absent de la liste.
     */
    private const val SUITE_PL =
        """(?=\s*(?:$|[^\p{L}\s]|(?:telefonu|telefon|tel|komorki|komorkowy|komorkowego|whatsapp\p{L}*|wa|to|jest|""" +
            """i|a|ale|bo|wiec|teraz|juz|od|tu|tutaj|ten|tego|jak|jakby|prosze|pls|zapisz|zapamietaj|dodaj|usun|""" +
            """napisz|odpisz|pisz|zadzwon|dzwon|odezwij|stary|starego|poprzedni|mam|moj|mamo|mamus|mamusiu|tato|""" +
            """tatus|tatusiu|babciu|dziadku|kochanie|tymczasow\p{L}*|na nowy|na whatsapp\p{L}*)(?!\p{L})))"""

    /** Ce qui suit une forme en `ł` : `\b` ne la lit pas pareil sur la JVM (ASCII) et dans l'ICU d'Android. */
    private const val FIN = """(?!\p{L})"""

    /** « Phone charger », « phone case » : l'objet n'est pas le téléphone. */
    private const val SUITE_PHONE = """(?! (?:charger|case|cover|screen|bill|number))"""

    /** Les formules à la première personne, langue par langue : une seule suffit. */
    private val PREMIERE_PERSONNE: List<Regex> = listOf(
        // Français — « j'ai changé de numéro », « voici mon nouveau numéro », « mon portable est cassé ».
        """\bj(?:'| )?ai change de (?:numero|num)\b$SUITE_FR""",
        """\bmon nouveau (?:numero|num)\b$SUITE_FR""",
        """\bj(?:'| )?ai (?:un )?nouveau (?:numero|num)\b$SUITE_FR""",
        """\bmon (?:telephone|portable|tel|phone|iphone) (?:est |s'est |a ete )(?:casse|perdu|vole)\b""",
        """\bj(?:'| )?ai (?:casse|perdu) mon (?:telephone|portable|tel|phone|iphone)\b""",
        // Allemand — « das ist meine neue Nummer », « ich habe eine neue Nummer », « mein Handy ist kaputt ».
        """\bmeine neue (?:handy)?nummer\b""",
        """\b(?:habe|hab) (?:eine |ne |'ne )?neue (?:handy)?nummer\b""",
        """\b(?:habe|hab) meine (?:handy)?nummer (?:gewechselt|geandert)\b""",
        """\bmein (?:handy|telefon|smartphone) (?:ist |wurde )?(?:kaputt(?:gegangen)?|defekt|gestohlen)\b""",
        // Néerlandais — « dit is mijn nieuwe nummer », « ik heb een nieuw nummer », « mijn telefoon is kapot ».
        """\bmijn nieuwe? (?:telefoon|06-?)?nummer\b""",
        """\bheb (?:een )?nieuwe? (?:telefoon|06-?)?nummer\b""",
        """\bmijn (?:telefoon|mobiel|gsm) is (?:kapot|stuk|gestolen)\b""",
        // Italien — « questo è il mio nuovo numero », « ho cambiato numero », « il mio telefono si è rotto ».
        """\bmio nuovo numero\b$SUITE_IT""",
        """(?<!\bnon )\bho cambiato (?:il |il mio )?numero\b$SUITE_IT""",
        """\bho un nuovo numero\b$SUITE_IT""",
        """\bil mio (?:telefono|cellulare|cell) (?:si e |e )(?:rotto|guasto)\b""",
        """\bmi si e rotto il (?:telefono|cellulare)\b""",
        // Espagnol — « este es mi nuevo número », « he cambiado de número », « se me ha roto el móvil ».
        """\bmi (?:nuevo numero|numero nuevo)\b$SUITE_ES""",
        """(?<!\bno )\b(?:he|ya) cambiado (?:de|el) numero\b$SUITE_ES""",
        // « cambié » sans son accent se lit comme le subjonctif « (cuando) cambie » : pas après ces mots-là.
        """(?<!\b(?:cuando|si|que|no) )\bcambie de numero\b$SUITE_ES""",
        """\btengo (?:un )?(?:nuevo numero|numero nuevo)\b$SUITE_ES""",
        """\bse me (?:ha )?(?:roto|rompio|estropeado) el (?:movil|telefono|celular)\b""",
        """\bmi (?:movil|telefono|celular) se (?:ha )?(?:roto|rompio|estropeado)\b""",
        // Portugais du Brésil — « troquei de número », « esse é meu número novo », « meu celular quebrou ».
        """(?<!\bnao )\b(?:troquei|mudei) (?:de|o|meu) numero\b$SUITE_PT""",
        """\bmeu (?:novo numero|numero novo)\b$SUITE_PT""",
        """\bmeu (?:novo zap|zap novo)\b""",
        """\bmeu (?:celular|telefone|cel) (?:quebrou|estragou|foi roubado)\b""",
        // Anglais — « this is my new number », « I've got a new number », « my phone is broken ».
        """\bmy new (?:phone |mobile )?number\b$SUITE_EN""",
        // « got » seul seulement en tête de proposition (« Hi mum, got a new number ») : pas « we've got », « have you
        // got », « haven't got », « our office got ».
        """(?:\bi(?:'ve|ve| have)? got|\bi've|\bive|\bi have|(?<![a-z'] )\bgot) (?:a )?new (?:phone |mobile )?number\b$SUITE_EN""",
        """\bi(?:'ve| have)? changed (?:my )?(?:phone |mobile )?number\b$SUITE_EN""",
        """\bmy phone(?: is|'s| got)? (?:broken|broke|smashed|stolen)\b""",
        """\bi(?:'ve| have)? (?:broke|broken|smashed|lost) my phone\b$SUITE_PHONE""",
        // Polonais (2026-12-12) — « to mój nowy numer », « mam nowy numer », « zmieniłam numer », « piszę z nowego
        // numeru », « zepsuł mi się telefon », « zgubiłem telefon ». Après une négation, le polonais met le nom au
        // génitif (« nie zmieniłem numeru », « nie zgubiłem telefonu ») : ces formes ne correspondent donc pas.
        """\bmoj nowy numer\b$SUITE_PL""",
        """\bmam (?:teraz )?nowy numer\b$SUITE_PL""",
        """(?<!\bnie )\bzmieni[lł](?:em|am) (?:moj |swoj )?numer\b$SUITE_PL""",
        """\bpisze (?:do ciebie |do was |do pani |do pana )?z nowego numeru\b""",
        """\b(?:zepsu[lł]|popsu[lł]|rozbi[lł]|ukrad[lł])a? mi sie (?:telefon|smartfon|komorka)\b""",
        """\bukradli mi (?:telefon|smartfon|komorke)\b""",
        // « mój » ou « mi » : la première personne. « Twój telefon się zepsuł? » est une question à l'autre.
        """\bmoj (?:telefon|smartfon) (?:mi )?sie (?:zepsu[lł]|popsu[lł])$FIN""",
        """\b(?:telefon|smartfon) mi sie (?:zepsu[lł]|popsu[lł])$FIN""",
        """\bmoj (?:telefon|smartfon) (?:jest )?(?:zepsuty|popsuty|rozbity|skradziony)\b""",
        """(?<!\bnie )\b(?:zgubi[lł]|rozbi[lł]|zepsu[lł]|popsu[lł])(?:em|am) (?:moj |swoj )?(?:telefon|smartfon|komorke)\b""",
    ).map { Regex(it) }

    /**
     * Le téléphone mort, tombé, en panne, à l'eau : le même numéro s'en excuse aussi (« désolé, mon téléphone est mort,
     * le vélo est dispo ? »). Ne compte qu'avec un parent interpellé ou le mot « numéro » dans le message.
     */
    private val TELEPHONE_HORS_D_USAGE: List<Regex> = listOf(
        """\bmon (?:telephone|portable|tel|phone|iphone) (?:est |s'est )(?:tombe|hs|en panne|mort)\b""",
        """\bmein (?:handy|telefon|smartphone) (?:ist )?ins wasser gefallen\b""",
        """\bmijn (?:telefoon|mobiel|gsm) is (?:gevallen|in het water gevallen)\b""",
        """\bil mio (?:telefono|cellulare|cell) e caduto\b""",
        """\bse me (?:ha )?(?:caido|cayo) el (?:movil|telefono|celular)\b""",
        """\bmeu (?:celular|telefone|cel) (?:caiu|molhou)\b""",
        """\bmy phone(?: has| is|'s)? (?:died|dead)\b""",
        """\bi(?:'ve| have)? dropped my phone\b$SUITE_PHONE""",
    ).map { Regex(it) }

    /**
     * Les mêmes en polonais : « telefon mi padł » (mort), « wpadł mi do wody », « rozładował mi się » (batterie vide).
     * Ne comptent qu'avec un parent interpellé EN POLONAIS ([PARENT_POLONAIS]) ou le mot « numer ».
     */
    private val TELEPHONE_HORS_D_USAGE_PL: List<Regex> = listOf(
        """\b(?:moj )?(?:telefon|smartfon) mi pad[lł]$FIN""",
        """\bmoj (?:telefon|smartfon) pad[lł]$FIN""",
        """\b(?:telefon|smartfon) (?:mi )?wpad[lł] (?:mi )?do wody\b""",
        """\bwpad[lł] mi (?:telefon|smartfon) do wody\b""",
        """\broz[lł]adowa[lł] mi sie (?:telefon|smartfon)\b""",
    ).map { Regex(it) }

    /**
     * Le mot « numéro » dans une langue couverte (« zap » : le numéro WhatsApp, au Brésil ; « numer », « numeru »,
     * « numerem » : le polonais, décliné, mais pas « numer konta », « numer mieszkania » : [SUITE_PL]).
     */
    private val MOT_NUMERO = Regex("""\b(?:numero|num|nummer|number|zap)\b|\bnumer(?:u|em)?\b$SUITE_PL""")

    /**
     * Un parent DÉSIGNÉ n'est pas un parent interpellé : « votre maman a changé de chambre », « le papa de Hugo »,
     * « your dad's new number », « seu pai ». Un article ou un possessif de la 2e ou 3e personne juste avant le mot
     * l'écarte ; le possessif de la 1re personne (« coucou ma maman », « my mum ») reste.
     */
    private const val PAS_DESIGNE =
        """(?<!\b(?:le|la|les|ta|ton|tes|sa|son|ses|votre|vos|the|your|his|her|their|el|su|sus|tu|seu|sua|teu|tua|""" +
            """o|a|do|da|de|di|del|della|il|lo|of|der|die|des|dem|den|ihre|ihr|deine|seine|je|uw|het|zijn|haar|""" +
            """twoja|twoj|twojej|twojego|jego|jej|ich|wasza|wasz|pana|pani) )""" +
            """(?<!'s )"""

    /** Un parent interpellé : « Hoi mam, nieuw nummer » n'a pas de première personne, mais c'est la même arnaque. */
    private val PARENT = Regex(
        """$PAS_DESIGNE\b(?:maman|papa|mamie|papy|mama|mam|mutti|mami|mamma|mamae|papai|mum|mom|dad|mummy|mommy)\b""",
    )

    /**
     * 2026-12-12 — le parent des formules POLONAISES, et lui seul : le polonais l'interpelle au VOCATIF (« mamo »,
     * « tato », « babciu »), une forme qui ne sert qu'à cela. Les mots de [PARENT] y sont d'autres mots : « mam »
     * (« j'ai » : « Telefon mi padł, ładowarki nie mam »), « papa » (« au revoir »), « mama » au nominatif (« mama Kuby
     * z tej strony »), « mamie » au datif (« proszę przekazać mamie ») — l'audit adverse du jour les a tous vus
     * avertir. Apparier les parents par langue garde aussi au néerlandais son « mam » sans condition. « dziadku » est
     * aussi le locatif (« zegarek po dziadku ») : pas après « o », « po », « przy », « w », « na ».
     */
    private val PARENT_POLONAIS = Regex(
        """$PAS_DESIGNE(?<!\b(?:o|po|przy|w|we|na) )\b(?:mamo|mamus|mamusiu|tato|tatus|tatusiu|babciu|dziadku)\b""",
    )

    /**
     * « pap », « pai », « mae » ont des homographes (le frottis « Pap test », « Dia dos Pais », le prénom Mae) : ils ne
     * comptent qu'en tête du message, là où l'on interpelle (« Oi pai », « Bom dia mãe »).
     */
    private val PARENT_COURT = Regex("""^(?:\S+ ){0,2}$PAS_DESIGNE(?:pap|pai|mae)\b""")

    /** Le numéro de L'AUTRE (« tu número nuevo », « your new number ») n'est pas un nouveau numéro annoncé. */
    private const val PAS_LE_SIEN =
        """(?<!\b(?:tu|su|seu|teu|your|votre|ton|je|uw|deine|ihre|ihr|tuo|tua|vostro|vuestro|twoj|twojego|pana|""" +
            """pani|jego|jej) )"""

    /** « Nouveau numéro » sans première personne : ne compte qu'avec un parent interpellé ([PARENT], [PARENT_COURT]). */
    private val NOUVEAU_NUMERO_NU: List<Regex> = listOf(
        """$PAS_LE_SIEN\bnouveau (?:numero|num)\b$SUITE_FR""",
        """$PAS_LE_SIEN\bneue (?:handy)?nummer\b""",
        """$PAS_LE_SIEN\bnieuwe? (?:telefoon|06-?)?nummer\b""",
        """$PAS_LE_SIEN\bnuovo numero\b$SUITE_IT""",
        """$PAS_LE_SIEN\b(?:nuevo numero|numero nuevo)\b$SUITE_ES""",
        """$PAS_LE_SIEN\b(?:novo numero|numero novo)\b$SUITE_PT""",
        """$PAS_LE_SIEN\bnew (?:phone |mobile )?number\b$SUITE_EN""",
    ).map { Regex(it) }

    /** Les mêmes en polonais, qui ne comptent qu'avec [PARENT_POLONAIS] : « Hej mamo, nowy numer! Zapisz sobie ». */
    private val NOUVEAU_NUMERO_NU_PL: List<Regex> = listOf(
        """$PAS_LE_SIEN\bnowy numer\b$SUITE_PL""",
        """$PAS_LE_SIEN\bz nowego numeru\b""",
    ).map { Regex(it) }
}
