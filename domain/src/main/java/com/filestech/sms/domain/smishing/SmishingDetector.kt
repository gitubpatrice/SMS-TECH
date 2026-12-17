package com.filestech.sms.domain.smishing

/**
 * v1.11.0 — Sujet 3 : détecteur d'arnaque locale (anti-smishing) 100 % offline.
 *
 * Combine 4 heuristiques composables sur le corps d'un SMS entrant pour
 * estimer la probabilité d'une arnaque (smishing : SMS phishing). Le résultat
 * ([SmishingVerdict]) porte un score numérique et une liste de raisons
 * lisibles côté UI ([SmishingReason]) afin d'afficher un bandeau "⚠️
 * Possiblement frauduleux" + le pourquoi sous chaque message suspect.
 *
 * **Politique de design** :
 *  - **Pure function** : entrée = texte brut, sortie = verdict. Aucune
 *    dépendance Android, aucun I/O, aucun network. Testable en JVM pur.
 *  - **Allow-list philosophique** : on préfère un faux NÉGATIF (rate un
 *    smishing rare) à un faux POSITIF (bandeau rouge sur un SMS légitime
 *    de la banque ou des impôts). Le seuil par défaut [DEFAULT_THRESHOLD]
 *    est calibré conservateur (2 heuristiques positives minimum).
 *  - **Pas d'IA, pas de modèle** : 100 % règles déterministes, auditables
 *    et FLOSS-compatibles. Pas de modèle bundlé, pas de cloud.
 *  - **Six pays, tous vérifiés en même temps** (v1.28.12). Les listes couvraient la
 *    France seule, ce qui n'a plus tenu le jour où l'application a parlé allemand,
 *    italien et espagnol : la version allemande annonçait détecter `e1ster.de` alors
 *    qu'`elster.de` n'était nulle part dans la liste. Les mots d'urgence, les numéros
 *    surtaxés et les domaines officiels de la France, de l'Allemagne, de l'Italie, de
 *    l'Espagne et du Royaume-Uni sont désormais là, plus les domaines officiels
 *    irlandais — et ils sont TOUS appliqués à chaque message, quel que soit le pays de
 *    l'utilisateur. Les Pays-Bas et le Brésil s'y sont ajoutés en 2026-12, avec leurs langues, puis la
 *    Pologne le 2026-12-12 (mots d'arnaque, menaces en phrase, domaines officiels ; aucun numéro surtaxé).
 *
 *    L'anglais est la langue SOURCE de l'application et n'avait, jusque-là, aucune liste
 *    à lui. L'Irlande a ses domaines mais pas ses numéros surtaxés : c'est une lacune
 *    connue et écrite, pas un oubli.
 *
 *    Ce n'est pas la même règle que pour les numéros d'urgence, et la différence est
 *    délibérée : là-bas il FAUT choisir un pays, puisqu'on compose un seul numéro. Ici
 *    on ne compose rien, on reconnaît des motifs — et une liste de plus ne coûte qu'un
 *    risque de faux positif. Choisir serait même nuisible : un Français en déplacement
 *    en Allemagne reçoit encore des arnaques françaises, et perdrait sa protection.
 *
 * **Limites acceptées** :
 *  - Un attaquant qui maîtrise les heuristiques peut écrire un SMS qui les
 *    contourne (pas de mot d'urgence, pas d'URL, etc.). Mais ce serait
 *    aussi un SMS moins efficace côté arnaque — gain marginal sécurité.
 *  - Pas de détection de typosquatting punycode (IDN homograph). Out of
 *    scope pour cette release ; à reprendre si les remontées le justifient.
 */
/**
 * v1.11.0 audit Q1 — visibilité `public` minimum requise car l'enum
 * [SmishingReason] est exposée dans la signature publique de
 * [com.filestech.sms.ui.components.MessageBubble]. Si SmishingReason
 * passe internal un jour, ce détecteur peut redevenir internal aussi.
 */
object SmishingDetector {

    /**
     * Seuil de déclenchement du bandeau "Possiblement frauduleux". Calibré
     * à 2 (≥ 2 heuristiques positives) pour limiter les faux positifs :
     *  - 1 seul URL raccourci dans un SMS d'ami partageant un lien — pas
     *    de bandeau (autre heuristique manquante).
     *  - 1 mot d'urgence isolé ("urgent") sans URL ni numéro premium — idem.
     *  - URL raccourci + mot d'urgence = bandeau. URL + numéro premium = idem.
     */
    const val DEFAULT_THRESHOLD: Int = 2

    /**
     * Cap de longueur du body inspecté pour éviter tout coût pathologique
     * sur un SMS hyper long (cas exotique : message structuré, débordement
     * de buffer). 1000 caractères couvrent largement le multi-segment SMS
     * (160 × 7 = 1120 max théorique) tout en gardant les regex bornés.
     */
    private const val MAX_BODY_LENGTH = 1000

    /**
     * v1.11.0 audit S4 — cap dur sur le nombre de matches inspectés par les
     * regex URL / domain-like. Le cap 1000c du body évite le ReDoS, mais
     * sans cap matches le pire cas pathologique `a.b c.d e.f g.h…` répété
     * dans 1000c donne ~150 matches × [LABELS_OFFICIELS] ×
     * Levenshtein O(20×20). Cap ici réduit le pire cas d'un ordre de grandeur.
     *
     * ⚠️ Le chiffrage écrit ici parlait de **22** labels officiels. Ils sont **54**
     * (56 domaines dédoublonnés) depuis l'élargissement à cinq pays, et l'on examine
     * désormais TOUS les labels d'un hôte au lieu du premier — jusqu'à quatre. Pire cas
     * mesuré le 2026-09-17 : ~55 000 cellules de programmation dynamique par message,
     * contre ~1 400 avec l'ancienne forme. **Ce n'est pas un déni de service** : le calcul
     * tourne sur le dispatcher IO, il est mis en cache par `message.id` et le job
     * précédent est annulé — de l'ordre de 0,3 ms sur ART. Le défaut était documentaire,
     * et c'est cette borne qu'un relecteur futur aurait crue.
     */
    private const val MAX_URL_MATCHES = 20
    private const val MAX_DOMAIN_MATCHES = 30

    /**
     * @param expediteur qui envoie le message (2026-12-01, décision de Patrice) : il ne décide QUE si une PROMOTION
     *   (une [DERNIERES_CHANCES] avec [MARQUEURS_DE_REMISE], ou un [MOTS_DE_PROMOTION]) ou, depuis le 2026-12-02, une
     *   menace écrite en phrase ([MENACES_AU_PASSIF]) compte comme urgence, cf. [urgenceCompte].
     *   [Expediteur.INCONNU] par défaut : le comportement d'avant, sans rien perdre.
     */
    fun analyze(
        body: String,
        threshold: Int = DEFAULT_THRESHOLD,
        expediteur: Expediteur = Expediteur.INCONNU,
    ): SmishingVerdict {
        if (body.isBlank()) return SmishingVerdict(score = 0, reasons = emptyList(), threshold = threshold)
        val capped = if (body.length > MAX_BODY_LENGTH) body.substring(0, MAX_BODY_LENGTH) else body
        val lower = capped.lowercase()

        val raccourci = containsUrlShortener(lower)
        val surtaxe = containsPremiumNumber(capped)
        val domaine = containsTyposquattedDomain(lower)
        val reasons = mutableListOf<SmishingReason>()
        if (raccourci) reasons += SmishingReason.UrlShortener
        if (urgenceCompte(urgenceDe(lower), expediteur, surtaxe || domaine)) reasons += SmishingReason.UrgencyKeyword
        if (surtaxe) reasons += SmishingReason.PremiumNumber
        if (domaine) reasons += SmishingReason.TyposquattedDomain

        return SmishingVerdict(
            score = reasons.size,
            reasons = reasons.toList(),
            threshold = threshold,
        )
    }

    // ──────────────── Heuristique 1 : URL shorteners ────────────────

    /**
     * Liste fermée des raccourcisseurs d'URL les plus utilisés par les
     * campagnes de smishing FR (et plus largement). Volontairement courte
     * pour limiter les faux positifs : un SMS contenant `t.co/abc123`
     * (Twitter/X) déclenche, mais c'est rarement le cas dans un SMS
     * personnel légitime aujourd'hui — la plupart des partages perso
     * passent par messageries chiffrées, pas SMS.
     *
     * Les TLD très courts (`.co`, `.io`) sont aussi suspects car ils
     * permettent une URL très courte qui camoufle le domaine final.
     */
    private val URL_SHORTENER_HOSTS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "ow.ly", "goo.gl", "lnkd.in",
        "buff.ly", "rebrand.ly", "is.gd", "cli.gs", "tiny.cc",
        "shorturl.at", "cutt.ly", "rb.gy", "s.id", "v.gd",
        // FR-specific : raccourcisseurs souvent vus dans campagnes de smishing
        // se faisant passer pour des opérateurs ou des services publics.
        "n9.cl", "url.cn",
    )

    /**
     * URL avec scheme `http(s)://` explicite — utilisé pour l'heuristique
     * URL shortener (qui ne s'applique qu'aux vrais liens cliquables).
     */
    private val URL_REGEX = Regex("""https?://([a-z0-9.\-]+)(?:[/?#][^\s]*)?""", RegexOption.IGNORE_CASE)

    /**
     * Pattern domain-like (sans scheme obligatoire) — utilisé pour la
     * détection de typosquatting qui doit capturer les bare hostnames du
     * type `paypa1.fr/update` ou `amel1.fr` cités dans le corps d'un SMS
     * sans nécessairement de préfixe `http://`. Le `\b` initial évite de
     * matcher au milieu d'un mot.
     */
    private val DOMAIN_LIKE_REGEX = Regex(
        """\b([a-z0-9\-]{2,}(?:\.[a-z0-9\-]{2,}){1,3})\b""",
        RegexOption.IGNORE_CASE,
    )

    private const val PARTAGE_GOOGLE_MAPS = "maps.app.goo.gl"

    /** L'ancien format de partage de Google Maps, `goo.gl/maps/…` : il ne mène lui aussi qu'à Google Maps. */
    private fun estLAncienPartageGoogleMaps(host: String, url: String): Boolean =
        host == "goo.gl" && url.substringAfter("goo.gl").startsWith("/maps/")

    /**
     * 2026-12-01 — [url] (avec son scheme) passe-t-il par un raccourcisseur ? Même liste et mêmes exceptions (Google
     * Maps) que l'heuristique 1, pour le garde-fou au toucher d'un lien ([LienTouche]) : une seule définition.
     */
    internal fun estUnLienRaccourci(url: String): Boolean = containsUrlShortener(url.lowercase())

    private fun containsUrlShortener(lowerBody: String): Boolean {
        URL_REGEX.findAll(lowerBody).take(MAX_URL_MATCHES).forEach { match ->
            val host = match.groupValues[1].lowercase()
            // 2026-12-01 — `maps.app.goo.gl` est le lien de partage de Google Maps : il ne mène qu'à Google Maps et
            // ne cache donc aucune destination. « Como chegar: https://maps.app.goo.gl/… » sous une promotion
            // prenait la place d'un lien raccourci. `goo.gl` lui-même reste un raccourcisseur.
            if (host == PARTAGE_GOOGLE_MAPS || estLAncienPartageGoogleMaps(host, match.value)) return@forEach
            // host exact OU host à suffixe court suspect (ex: foo.bit.ly).
            if (URL_SHORTENER_HOSTS.contains(host)) return true
            val maybeRoot = host.split(".").takeLast(2).joinToString(".")
            if (URL_SHORTENER_HOSTS.contains(maybeRoot)) return true
        }
        return false
    }

    // ──────────────── Heuristique 2 : mots d'urgence ────────────────

    /**
     * Mots-clés typiques des SMS de phishing FR + quelques EN. Choix
     * conservateur — pas de "merci", "rappelle", "pense à". Les patterns
     * incluent les variantes courantes ("urgent", "immédiat", "expire").
     * On limite à un set fermé pour la maintenance et l'auditabilité.
     */
    private val URGENCY_KEYWORDS = setOf(
        // ─────────────────────────────── ALLEMAND ───────────────────────────────
        // v1.28.12 — ajoutés avec la livraison de l'allemand. Un SMS d'arnaque allemand
        // n'écrit pas « urgent » : sans ces mots, l'heuristique ne voyait rien.
        //
        // ⚠️ CE QUI A ÉTÉ ÉCRIT PUIS RETIRÉ, et pourquoi : `versandkosten`, `zollgebühr`,
        // `kontodaten`, `spese di spedizione`, `spese doganali`, `gastos de envío`,
        // `tasas de aduana`, `immediato`, `inmediato`. Tous sont écrits par de VRAIS
        // transporteurs et de VRAIES banques — « bonifico immediato » est un virement
        // instantané légitime, les frais de port figurent dans toute confirmation de
        // commande. Relecture externe du 2026-09-17. Ce fichier préfère rater une
        // arnaque à teinter de rouge la confirmation de commande de tout le monde.
        "dringend", "sofort handeln", "umgehend",
        "innerhalb von 24", // `letzte chance` : voir [DERNIERES_CHANCES].
        "konto gesperrt", "konto wurde gesperrt", "karte gesperrt",
        "verdächtige transaktion", "verdachtige transaktion", "betrugsversuch",
        "jetzt handeln", "bestätigen sie ihre", "bestatigen sie ihre",
        "verifizieren sie ihre",
        "paket konnte nicht", "mahnschreiben", "inkasso",
        // ──────────────────────────────── ITALIEN ────────────────────────────────
        "scade oggi", "scadrà", "scadra",
        // `ultima possibilità` : voir [DERNIERES_CHANCES].
        "conto bloccato", "conto sospeso", "carta bloccata",
        "confermi i suoi", "verifichi i suoi",
        "transazione sospetta", "tentativo di frode", "accesso anomalo",
        "pacco in attesa", "pacco in giacenza", "pacco bloccato",
        // ──────────────────────────────── ESPAGNOL ───────────────────────────────
        "caduca hoy", "caducará", "caducara",
        // `última oportunidad` : voir [DERNIERES_CHANCES].
        "cuenta bloqueada", "cuenta suspendida", "tarjeta bloqueada",
        "confirme sus", "verifique sus",
        "transacción sospechosa", "transaccion sospechosa", "intento de fraude",
        "paquete retenido", "paquete bloqueado",
        "multa no pagada", "pago pendiente", "actualizar sus datos",
        // ─────────────────────────────── NÉERLANDAIS ──────────────────────────────
        // 2026-12 — ajoutés avec la livraison du néerlandais. `dringend` et `urgent`, déjà
        // dans les listes allemande et française, sont aussi néerlandais.
        //
        // ⚠️ Volontairement ABSENTS, parce que de vrais expéditeurs les écrivent tous les
        // jours : `incasso` (le prélèvement automatique néerlandais, à ne pas confondre avec
        // l'`inkasso` allemand du recouvrement), `openstaand bedrag`, `laatste herinnering`,
        // `uw pakket ligt klaar`, `betaalverzoek` (Tikkie), `deurwaarder`.
        //
        // ⚠️ RETIRÉS après l'audit adverse du 2026-12-01, mesurés sur de vrais formats :
        //  - `actie vereist` vit dans « trans**actie vereist** » et dans « geen actie vereist » ;
        //  - `binnen 24 uur` est la formule ordinaire du service client et de la livraison ;
        //  - `verifieer uw` / `verifieer je` seuls précèdent un vrai code de vérification
        //    (« Verifieer je telefoonnummer met code 3471 ») ;
        //  - `pas geblokkeerd` seul : `pas` veut aussi dire « seulement » (« wordt pas
        //    geblokkeerd na drie foute pincodes »).
        "rekening geblokkeerd", "rekening is geblokkeerd", "rekening wordt geblokkeerd",
        "uw pas is geblokkeerd", "je pas is geblokkeerd", "bankpas geblokkeerd", "betaalpas geblokkeerd",
        "bankpas verloopt", "betaalpas verloopt", "digid verloopt",
        "account geblokkeerd", "account is geblokkeerd", "account opgeschort",
        "verdachte transactie", "verdachte activiteit", "verdachte inlogpoging",
        "verifieer uw gegevens", "verifieer je gegevens", "verifieer uw identiteit",
        "verifieer je identiteit", "bevestig uw gegevens", "bevestig je gegevens",
        // `laatste kans` : voir [DERNIERES_CHANCES].
        "pakket kon niet", "pakket wordt geretourneerd",
        // ─────────────────────────── PORTUGAIS DU BRÉSIL ───────────────────────────
        // 2026-12-01 — ajoutés avec la livraison du portugais du Brésil. `urgente` est déjà là
        // (espagnol, italien, portugais : la même forme).
        //
        // ⚠️ Volontairement ABSENTS, parce que de vrais expéditeurs les écrivent tous les jours :
        // `compra aprovada` (chaque alerte de carte), `não reconhece` (la formule des VRAIES alertes
        // de fraude : « Não reconhece? Ligue para a central »), `regularize` (Serasa Limpa Nome),
        // `taxa de importação` (les vrais avis des Correios), `fatura vence`, `pendência`, `token`
        // seul (« seu token foi ativado »).
        "conta bloqueada", "conta foi bloqueada", "conta suspensa",
        "conta será bloqueada", "conta sera bloqueada",
        "cartão bloqueado", "cartao bloqueado", "cartão foi bloqueado", "cartao foi bloqueado",
        "compra suspeita", "transação suspeita", "transacao suspeita", "tentativa de fraude",
        "cpf irregular", "cpf suspenso", "cpf bloqueado", "cpf será cancelado", "cpf sera cancelado",
        "benefício suspenso", "beneficio suspenso", "benefício bloqueado", "beneficio bloqueado",
        // ⚠️ `último aviso` a été écrit puis RETIRÉ après l'audit adverse du 2026-12-01 : c'est la formule
        // ordinaire des relances de facture (« Último aviso: sua fatura venceu… », avec le lien raccourci
        // de l'opérateur), et la même en espagnol (« Último aviso: tu factura vence mañana »).
        // `última chance` : voir [DERNIERES_CHANCES].
        // `pontos expiram` & co : voir [MOTS_DE_PROMOTION].
        "encomenda taxada", "encomenda foi taxada", "encomenda retida", "objeto retido", "objeto taxado",
        "atualize seus dados", "confirme seus dados", "verifique seus dados",
        // `token expira` / `token expirado` : voir [MOTS_URGENCE_A_FRONTIERE] (sous-chaîne d'« expiration »).
        // ──────────────────────────────── POLONAIS ────────────────────────────────
        // 2026-12-12 : voir [MENACES_POLONAISES], des expressions régulières, parce que le polonais
        // s'écrit aussi bien sans ses lettres propres qu'avec.
        // FR — urgence / pression temporelle
        //
        // ⚠️ `immédiat` / `immediat` isolés ont été RETIRÉS le 2026-09-17. Deux raisons,
        // et la seconde n'a été vue que par un contrôle négatif :
        //  - « virement immédiat » est un virement instantané parfaitement légitime ;
        //  - la forme sans accent `immediat` est un PRÉFIXE de l'italien `immediato`, si
        //    bien qu'un « bonifico immediato ricevuto » — un vrai message de banque
        //    italienne — était signalé par la liste FRANÇAISE. Retirer le mot italien
        //    n'y changeait rien : c'est le français qui mordait.
        // `action immédiate` reste : la formule complète n'est employée que par l'arnaque.
        "urgent", "urgente",
        // `expire` : voir [MOTS_URGENCE_A_FRONTIERE] — en sous-chaîne, il vivait dans le subjonctif
        // portugais « (antes que) expirem », un rappel de points ordinaire (2026-12-01).
        "expirera", "expirent", // `dernière chance` : voir [DERNIERES_CHANCES].
        "avant minuit", "dans 24h", "dans 24 h",
        // FR — compte / blocage / suspension
        "compte bloqué", "compte bloque", "compte suspendu", "compte gelé", "compte gele",
        // ⚠️ `rib` a été RETIRÉ le 2026-09-17 : cherché comme sous-chaîne, il vit dans des
        // mots ordinaires — **distribution**, **contribution**. « Votre colis est en cours
        // de distribution » avec un lien raccourci affichait donc un bandeau d'arnaque sur
        // l'un des SMS les plus banals qui soient. Trois lettres sont trop peu pour qu'une
        // frontière de mot le sauve : `\brib\b` ne signalerait plus rien d'utile.
        // `iban`, lui, est dans [MOTS_URGENCE_A_FRONTIERE] : sa seule collision est
        // « Taliban », et `\biban\b` la ferme sans rien perdre. Il avait été retiré avec
        // `rib` le même jour, alors que le mécanisme qui le sauvait était écrit dans le
        // même commit — relevé par un audit de sécurité le 2026-09-17.
        "carte bloquée", "carte bloquee",
        // `action requise` et `action immédiate` : voir [MOTS_URGENCE_EN_CONTEXTE].
        "confirmez", "confirmer votre", "vérifier votre", "verifier votre",
        // FR — anti-fraude (l'arnaque se déguise en alerte anti-fraude)
        "tentative de fraude", "tentative suspecte", "transaction suspecte",
        // FR — colis / livraison (campagnes massives 2024-2025)
        "colis en attente", "colis bloqué", "colis bloque",
        "frais de livraison", "frais de port", "redevance douaniere", "redevance douanière",
        // FR — administration usurpée
        "impots impayés", "impôts impayés", "majoration",
        // EN — common phishing
        "click here", "click below", "verify your", "your account has been",
        // `limited time` : voir [MOTS_DE_PROMOTION].
    )

    /**
     * Les mots qui ne peuvent PAS être cherchés comme simple sous-chaîne, parce qu'ils
     * vivent à l'intérieur de mots parfaitement innocents.
     *
     * `amende` est dans **amendement** ; `act now` est la fin de **contact now**. Cherchés
     * sans frontière, ils affichaient un bandeau d'arnaque sur « L'amendement a été adopté »
     * et sur « You can contact now our support team ». Relevé le 2026-09-17.
     *
     * Le `s?` final garde les pluriels (`amendes`), que `\b…\b` seul aurait perdus — c'est
     * pour cela que ces mots ont leur propre mécanisme plutôt qu'un `\b` posé partout : sur
     * `dringend` ou `inkasso`, la sous-chaîne est VOULUE (`dringende`, `Inkassobüro`).
     */
    // ⚠️ `iban` a été remis ici le 2026-09-17, puis RETIRÉ le même jour. La frontière de
    // mot réglait bien sa collision avec « Taliban » — mais le raisonnement était mené sur
    // une application française, et elle parle cinq langues. **En espagnol, « iban » est
    // l'imparfait du verbe `ir`** : « Los paquetes iban en el coche » veut dire « les colis
    // étaient dans la voiture ». Avec n'importe quel second indice, un SMS espagnol
    // parfaitement banal recevait un bandeau rouge. Trouvé par deux relectures externes
    // indépendantes. Une frontière de mot protège d'une SOUS-CHAÎNE, pas d'un HOMOGRAPHE
    // dans une autre langue — et c'est précisément ce que ce chantier doit apprendre à voir.
    // 2026-12-01 (portugais du Brésil) : `expire` (et `expired`, que la sous-chaîne couvrait), `token expira`,
    // `token expirado` — en sous-chaîne, « expire » vivait dans « expirem » et « token expira » dans « token
    // expiration ».
    private val MOTS_URGENCE_A_FRONTIERE = listOf(
        "amende",
        "act now",
        "expire",
        "expired",
        "token expira",
        "token expirado",
    ).map { mot ->
        Regex("""\b${Regex.escape(mot)}s?\b""")
    }

    /**
     * Les formules d'urgence qui ne disent l'urgence que dans un CONTEXTE, mesurées le
     * 2026-12-01 (audit adverse du néerlandais, défauts déjà présents) :
     *  - `action requise`, `azione richiesta`, `acción requerida`, `action immédiate` vivent dans
     *    « trans**action requise** », « trans**azione richiesta** », « trans**acción requerida** »,
     *    « trans**action immédiate** » — un virement instantané. D'où « pas de lettre devant » ;
     *  - la négation les retournait : « Paiement reçu, aucune action requise », « nessuna azione
     *    richiesta », « ninguna acción requerida » sont les phrases d'un vrai reçu ;
     *  - `läuft ab` veut dire « expire » en FIN de proposition (« Ihr Konto läuft ab! ») mais
     *    « court à partir de » devant un mot : « Die Abholfrist läuft ab morgen 7 Tage ».
     */
    private val MOTS_URGENCE_EN_CONTEXTE = listOf(
        Regex("""(?<!aucune )(?<!\p{L})action (?:requise|imm[ée]diate)"""),
        Regex("""(?<!nessuna )(?<!\p{L})azione richiesta"""),
        Regex("""(?<!ninguna )(?<!\p{L})acci[óo]n requerida"""),
        Regex("""l[äa]uft ab(?=\p{Zs}*(?:[.!?,;:]|$))"""),
    )

    /**
     * 2026-12-12 — les formules d'arnaque POLONAISES, ajoutées avec la langue. À part, et en expressions régulières,
     * parce que le polonais s'écrit aussi SANS ses lettres propres (ą ć ę ł ń ó ś ź ż) : une seule d'entre elles fait
     * passer le SMS en UCS-2, 70 caractères par segment au lieu de 160, et l'arnaque comme bien de vrais expéditeurs
     * les retire. Chaque formule accepte donc les deux écritures (`[łl]`, `[ąa]`…), sans lettre ni devant ni derrière.
     * Ce sont des MENACES : elles comptent quel que soit l'expéditeur, comme [URGENCY_KEYWORDS].
     *
     * Le compte et la carte bloqués ou suspendus, sous la forme collée seulement (« konto zablokowane ») : la phrase
     * (« Twoje konto zostało / zostanie / jest zablokowane ») est dans [MENACES_AU_PASSIF], qui pèse selon l'expéditeur,
     * parce qu'elle énonce aussi une règle (« po 3 błędnych próbach konto zostanie zablokowane » : Librus, la
     * bibliothèque, la salle de sport ; audit adverse du 2026-12-12). La transaction ou la connexion suspecte, sauf
     * annoncée par une mise en garde (« oszuści wysyłają SMS O podejrzanej transakcji », « uważaj NA podejrzane
     * logowania »), la tentative de fraude, « vérifiez / confirmez / mettez à jour vos données », le supplément à payer
     * sur un colis (l'arnaque InPost, DPD, Poczta Polska) — pas sur le colis-cadeau de Noël de l'école, du comité
     * d'entreprise ou de Szlachetna Paczka (« dopłata do paczki świątecznej / mikołajkowej / dla rodziny ») —, le colis
     * « qui n'a pas pu être livré », l'amende impayée. La coupure d'électricité est à part ([COUPURES_DE_COURANT]).
     *
     * ⚠️ Volontairement ABSENTS, parce que de vrais expéditeurs les écrivent tous les jours : `pilne` (« urgent » : la
     * note d'une école, d'un syndic), `wymagana dopłata` seul (le supplément d'un changement de réservation),
     * `nieopłacona faktura` (les relances des opérateurs), `ostatnie wezwanie` (la formule légale du recouvrement),
     * `nie udało się doręczyć` (le vrai avis de passage des transporteurs), `zwrot podatku` (le remboursement d'impôt,
     * que l'administration annonce elle-même), `paczka zatrzymana` collé (un vrai statut de douane), `próby oszustwa`
     * au pluriel (« uważaj na próby oszustwa », la mise en garde des banques).
     */
    private val MENACES_POLONAISES: List<Regex> = listOf(
        """konto(?: bankowe)? (?:zablokowane|zawieszone|zamro[żz]one)""",
        """karta(?: p[łl]atnicza)? (?:zablokowana|zawieszona)""",
        """(?<!(?:^|[^\p{L}])(?:o|na|przed) )podejrzan(?:a|ą|e|ej|ego) """ +
            """(?:transakcj\p{L}*|operacj\p{L}*|logowani\p{L}*|pr[óo]b\p{L}* logowania)""",
        """pr[óo]b[aęe] oszustwa""",
        """(?:zweryfikuj|potwierd[źz]|zaktualizuj) (?:swoje|twoje) dane""",
        """dop[łl]at(?:a|ę|e|y) do (?:przesy[łl]ki|paczki(?! (?:[śs]wi[ąa]teczn|miko[łl]aj|prezent|""" +
            """[żz]ywno[śs]ciow|na [śs]wi[ęe]t|dla (?:rodzin|dzieci|dziecka|pracownik|uczni))))""",
        """(?:paczka|przesy[łl]ka) czeka na dop[łl]at[ęe]""",
        """(?:paczka|przesy[łl]ka) nie mog[łl]a zosta[ćc] (?:dor[ęe]czona|dostarczona)""",
        """nieop[łl]acon\p{L}* (?:e-?)?mandat\p{L}*""",
    ).map { Regex("""(?<!\p{L})""" + it + """(?!\p{L})""") }

    /**
     * 2026-12-12 — la coupure d'électricité de l'arnaque PGE ne compte qu'avec un mot de dette ([INDICES_DE_DETTE]) :
     * « prąd zostanie odłączony », « planowane odłączenie energii » est aussi l'avis d'un syndic, d'une coopérative
     * d'habitation ou du distributeur pour des travaux (audit adverse du jour). Perdu : une arnaque qui annoncerait la
     * coupure sans aucun mot de paiement.
     */
    private val COUPURES_DE_COURANT: List<Regex> = listOf(
        """od[łl][ąa]czeni[ea] (?:pr[ąa]du|energii)""",
        """pr[ąa]d (?:zostanie|b[ęe]dzie) od[łl][ąa]czony""",
    ).map { Regex("""(?<!\p{L})""" + it + """(?!\p{L})""") }

    /** Impayé, arriéré, facture, compte à régler, « payez » : la dette qui fait d'une coupure une menace. */
    private val INDICES_DE_DETTE = Regex(
        """(?<!\p{L})(?:nieop[łl]acon|niezap[łl]acon|zaleg[łl]|faktur|rachun|nale[żz]no|op[łl]a[ćc]|zap[łl]a[ćc]|uregul)""",
    )

    private fun coupureImpayee(lowerBody: String): Boolean =
        COUPURES_DE_COURANT.any { it.containsMatchIn(lowerBody) } && INDICES_DE_DETTE.containsMatchIn(lowerBody)

    /**
     * 2026-12-02 — la menace AU PASSIF. [URGENCY_KEYWORDS] ne connaît que la forme collée (« compte bloqué », « konto
     * gesperrt ») ; l'arnaque écrit une phrase : « Votre compte a été suspendu », « Ihr Konto wurde vorübergehend
     * gesperrt », « Su cuenta ha sido bloqueada », « Your card has been blocked ». Mesuré le jour même : 40 formes de
     * ce genre, dans les sept langues, passaient toutes avec un lien raccourci ; 38 sont faites de ces paires, et la
     * règle les voit. Les deux autres (« Ihr Paket wird zurückgehalten », « Your parcel is on hold ») n'en sont pas.
     *
     * Le même jour, le vocabulaire que son audit avait vu manquer (`SmishingMenacesVocabulaireTest`), mais seulement ce
     * qu'un second audit adverse, sur 80 SMS légitimes construits pour le prendre en défaut, n'a pas su retourner :
     * l'`account` italien et allemand, l'Online-Banking, « espace client » et « chave Pix » (les deux mots ensemble). Et
     * « in sospeso », « en attente » en italien, n'est plus « suspendu ». REJETÉS, mesurés :
     *  - l'accès, dans les sept langues : c'est d'abord le vocabulaire de l'accès PHYSIQUE (« votre accès au parking
     *    sera bloqué pendant les travaux », « Ihr Zugang zur Tiefgarage », la salle de sport), écrit d'un numéro
     *    ordinaire par une résidence ou un club : 41 des 80 messages, qu'aucune forme ne sépare d'une arnaque ;
     *  - « limité », « limited » : le nom (« dans la limite des stocks »), l'adjectif (« édition limitée »), la raison
     *    sociale britannique (« your account with Acme Limited ») ;
     *  - « on hold » : le colis qui attend à l'accueil d'une résidence, le forfait de voyage, la parcelle de terrain ;
     *  - « espace » seul : l'espace d'un exposant, « bloqué » veut dire réservé ;
     *  - cinq mots avant le participe en allemand et en néerlandais : la phrase qui énonce une règle (« deine
     *    Mitgliedskarte wird nach zwei offenen Beiträgen gesperrt »). « Ihr Konto wurde aufgrund verdächtiger
     *    Aktivitäten vorübergehend gesperrt » reste donc ratée.
     *
     * Les mêmes paires sujet / participe que la liste (plus l'anglais), et ces exigences :
     *  - un possessif de la DEUXIÈME personne devant le sujet, à deux mots près (« your bank account ») : « Mon compte
     *    est bloqué, tu peux m'aider ? » n'est pas une menace ;
     *  - ni verbe ni article entre le possessif et le sujet : dans « uw betaalpas wordt pas geblokkeerd na drie foute
     *    pincodes » (seulement après trois codes faux), le second `pas` passait sinon pour le sujet, et dans « habt ihr
     *    die Mensakarte eures Kindes gesperrt », `ihr` veut dire « vous » ;
     *  - au plus quatre mots entre le sujet et le participe, séparés de blancs, d'apostrophes ou de traits d'union
     *    (« n'est », « Sparkassen-Karte ») ; une virgule ou un point arrête la règle : la phrase suivante ne compte pas ;
     *  - aucune négation parmi eux ni avant le sujet (« n'est pas », « nicht », « niemals », « non », « no », « jamás »,
     *    « não », « jamais », « niet », « not », « isn't », « cannot »), ni le `pas` néerlandais (« seulement »).
     * « débloqué », « entsperrt », « desbloqueada », « unblocked » ne sont pas le participe : il suit un séparateur.
     * « gelé » ne vaut que pour un compte ou une carte : « votre colis de gelée royale ».
     *
     * **Elle pèse selon l'expéditeur, comme une promotion** ([urgenceCompte]). L'audit adverse du jour même a construit 24
     * SMS légitimes qu'elle rendait rouges avec un vrai second indice, dont douze vrais blocages qu'aucune forme ne
     * sépare d'une arnaque : la carte de la médiathèque, le compte de la cantine, la carte d'un magasin, le forfait
     * d'un opérateur, la salle de sport, un renouvellement de carte avec un `0892`. Ils viennent d'un nom d'expéditeur
     * ou d'un numéro court ; l'arnaque, d'un numéro ordinaire. Rien n'est perdu par rapport à avant : ces phrases
     * n'étaient pas vues du tout. Les formes collées de [URGENCY_KEYWORDS] comptent toujours, elles. Les 24 messages
     * de l'audit sont dans `SmishingMenacesAuPassifTest`, chacun avec son verdict.
     */
    private val MENACES_AU_PASSIF: List<Regex> = run {
        val nonFr = "n|ne|pas|plus|jamais"
        // « in sospeso » veut dire « en attente » (un certificat à fournir, un paiement à valider), pas « suspendu ».
        val pasEnAttente = "(?<![\\s\\p{Z}]in[\\s\\p{Z}])"
        listOf(
            FormePassive(
                possessifs = "votre|ton|ta",
                sujets = "compte|carte|espace[\\s\\p{Z}]+client",
                participes = "bloqu[ée]e?s?|suspendue?s?|gel[ée]e?s?",
                negations = nonFr,
            ),
            FormePassive("votre|ton|ta", "colis", "bloqu[ée]e?s?|suspendue?s?", nonFr),
            FormePassive(
                possessifs = "ihr|ihre|dein|deine",
                sujets = "\\p{L}*(?:konto|karte|banking)|account",
                participes = "gesperrt",
                negations = "nicht|kein|keine|nie|niemals|keinesfalls",
            ),
            FormePassive(
                possessifs = "suo|sua|tuo|tua",
                sujets = "conto|carta|pacco|account",
                participes = "bloccat[oa]|${pasEnAttente}sospes[oa]",
                negations = "non|mai",
            ),
            FormePassive(
                possessifs = "su|tu",
                sujets = "cuenta|tarjeta|paquete",
                participes = "bloquead[oa]|suspendid[oa]|retenid[oa]",
                negations = "no|nunca|ya|jam[áa]s",
            ),
            FormePassive(
                possessifs = "sua|seu|tua|teu",
                sujets = "conta|cart[ãa]o|encomenda|cpf|benef[íi]cio|chave[\\s\\p{Z}]+pix",
                participes = "bloquead[oa]|suspens[oa]|retid[oa]|taxad[oa]",
                negations = "n[ãa]o|nunca|jamais",
            ),
            FormePassive(
                possessifs = "uw|je|jouw",
                sujets = "\\p{L}*(?:rekening|pas)|account",
                participes = "geblokkeerd|opgeschort",
                negations = "niet|geen|nooit|pas",
            ),
            FormePassive("your", "account|card", "locked|suspended|blocked", "not|never|no|t|cannot"),
            // 2026-12-12, polonais : « Twoje konto zostało zablokowane », « Twoja paczka została wstrzymana », avec
            // ou sans les lettres polonaises ; le vouvoiement (« Pana / Pani / Państwa konto ») est aussi une 2e
            // personne. Le participe s'accorde (`-a`, `-e`, `-y`) : les trois sont pris. « Zatrzymana » ne vaut que
            // pour un colis, où c'est aussi le vrai statut d'une retenue en douane : la règle pèse selon l'expéditeur.
            FormePassive(
                possessifs = "tw[oó]j|twoj(?:a|ą|e|ej|ego|emu|im)|pana|pani|pa[nń]stwa",
                sujets = "konto|karta",
                participes = "zablokowan[aey]|zawieszon[aey]|zamro[żz]on[aey]",
                negations = "nie|nigdy",
            ),
            FormePassive(
                possessifs = "tw[oó]j|twoj(?:a|ą|e|ej|ego|emu|im)|pana|pani|pa[nń]stwa",
                sujets = "paczka|przesy[łl]ka",
                participes = "wstrzyman[aey]|zatrzyman[aey]|zablokowan[aey]",
                negations = "nie|nigdy",
            ),
        ).map { forme ->
            val sep = """[\s\p{Z}'’\-]+"""
            val avant = """$sep(?!(?:${forme.negations}|$AVANT_LE_SUJET)(?!\p{L}))\p{L}+"""
            val apres = """$sep(?!(?:${forme.negations})(?!\p{L}))\p{L}+"""
            Regex(
                """(?<!\p{L})(?:${forme.possessifs})(?:$avant){0,2}?$sep(?:${forme.sujets})""" +
                    """(?:$apres){0,4}?$sep(?:${forme.participes})(?!\p{L})""",
            )
        }
    }

    /** Une langue de [MENACES_AU_PASSIF] : chaque champ est une alternative de regex (`a|b|c`). */
    private class FormePassive(
        val possessifs: String,
        val sujets: String,
        val participes: String,
        val negations: String,
    )

    /** Les auxiliaires et les articles des huit langues, jamais entre le possessif et le sujet ([MENACES_AU_PASSIF]). */
    private const val AVANT_LE_SUJET =
        "est|a|été|ete|sera|va|être|etre|ist|wird|wurde|hat|habt|hast|è|e|ha|stato|stata|sarà|está|esta|sido|será|" +
            "foi|é|teve|is|wordt|werd|zijn|was|has|been|be|will|are|were|had|" +
            "jest|by[łl][oa]?|zosta[łl][oa]?|zostanie|b[ęe]dzie|ma|masz|" +
            "der|die|das|den|dem|des|ein|eine|einer|eines|eure|eures|euer|le|la|les|l|un|une|il|lo|el|los|las|o|os|as|" +
            "um|uma|het|een|the|an"

    /**
     * 2026-12-01 (question posée à GPT et Gemini, puis mesurée) — la DERNIÈRE chance, jamais l'avant-dernière.
     * Cherchées en sous-chaîne, ces formules vivaient dans « avant-dernière chance », « vorletzte Chance »,
     * « voorlaatste kans », « penultima possibilità », « penúltima oportunidad », « penúltima chance » — des
     * promotions ordinaires, qu'un lien raccourci suffisait alors à teinter de rouge. Une lettre ou un tiret juste
     * devant les écarte (y compris les tirets Unicode U+2010 et U+2011), ainsi que « avant » suivi d'une espace —
     * « avant dernière chance », la faute courante. Sauf « aller- » en allemand et en néerlandais : « allerletzte
     * Chance », « allerlaatste kans » RENFORCENT la dernière chance (audit adverse du 2026-12-01).
     * `\b` n'est pas employé : la JVM 19+ le lit en ASCII, Android (ICU) en Unicode, et la lettre accentuée de
     * « penúltima » les ferait diverger.
     */
    private val DERNIERES_CHANCES = listOf(
        "dernière chance", "derniere chance",
        "letzte chance",
        "laatste kans",
        "ultima possibilità", "ultima possibilita",
        "última oportunidad", "ultima oportunidad",
        "última chance", "ultima chance",
        // 2026-12-12, polonais, avec et sans ses lettres : « przedostatnia » (l'avant-dernière) est écartée par la
        // lettre qui précède, comme « penultima ».
        "ostatnia szansa", "ostatnią szansę", "ostatnia szanse", "ostatnią szanse",
        "ostatnia okazja", "ostatnią okazję", "ostatnia okazje", "ostatnią okazje",
    ).map { Regex("""(?:(?<![\p{L}\-‐‑])(?<!avant\p{Zs})|(?<=aller))""" + Regex.escape(it)) }

    /**
     * 2026-12-01 — les mots de PROMOTION toujours commerciaux : les points de fidélité brésiliens qui expirent, « limited
     * time ». Une vraie campagne les écrit tous les jours, une arnaque aussi (l'arnaque aux points Livelo) — d'où
     * [urgenceCompte], qui laisse l'expéditeur décider. À frontière gauche : « limited time » vivait dans « unlimited
     * time ». « Vos points expirent », « your points expire » n'y sont pas : « expire » est aussi le mot d'une menace
     * (« votre abonnement expire ce soir ») et reste dans [URGENCY_KEYWORDS].
     */
    private val MOTS_DE_PROMOTION: List<Regex> = listOf(
        "pontos expiram",
        "pontos vão expirar",
        "pontos vao expirar",
        "limited time",
    ).map { Regex("""(?<!\p{L})""" + Regex.escape(it)) }

    /**
     * 2026-12-01 (audit adverse du classement des expéditeurs) — ce qui fait d'une [DERNIERES_CHANCES] une PROMOTION :
     * une remise (un pourcentage, un montant « off »), des soldes, la livraison offerte. Sans elle, « dernière chance »
     * est la formule d'un faux avis (« DHL: Letzte Chance, Ihr Paket abzuholen », « ING: laatste kans om uw bankpas te
     * activeren »), envoyé sous le nom usurpé d'une enseigne : elle reste une MENACE, quel que soit l'expéditeur, comme
     * en 1.32.0. Ces marqueurs ne font qu'ÉTEINDRE une urgence, et seulement d'un nom, d'un numéro court ou d'un contact
     * ([urgenceCompte]) : ils ne peuvent rendre aucun message rouge.
     */
    private val MARQUEURS_DE_REMISE = listOf(
        Regex("""\d[\s\p{Z}]?%"""),
        Regex("""\d[\s\p{Z}]*off(?!\p{L})"""),
        Regex(
            """(?<!\p{L})(?:soldes|saldi|rebajas|uitverkoop|schlussverkauf|liquida[çc][ãa]o|wyprzeda[żz]\p{L}*)""" +
                """(?!\p{L})""",
        ),
        Regex(
            """(?<!\p{L})(?:frete gr[áa]tis|livraison (?:offerte|gratuite)|env[íi]o gratis|spedizione gratuita|""" +
                """gratis verzending|versandkostenfrei|kostenloser versand|free (?:shipping|delivery)|""" +
                """(?:darmow|bezp[łl]atn)(?:a|ą) (?:dostaw|wysy[łl]k)[aęe])""",
        ),
        // 2026-12-12 — la remise polonaise sans pourcentage : « rabat 50 zł », « zniżka », « promocja », « taniej ».
        Regex("""(?<!\p{L})(?:rabat\p{L}*|zni[żz]k\p{L}*|promocj\p{L}*|taniej)(?!\p{L})"""),
    )

    /**
     * Ce que dit le texte : rien, une promotion seule, une MENACE (compte bloqué, colis taxé, vérifiez vos données…), ou
     * une menace écrite en phrase ([MENACES_AU_PASSIF]), qui pèse comme une promotion selon l'expéditeur.
     */
    private enum class Urgence { AUCUNE, PROMOTION, MENACE, MENACE_EN_PHRASE }

    private fun urgenceDe(lowerBody: String): Urgence = when {
        URGENCY_KEYWORDS.any { kw -> lowerBody.contains(kw) } -> Urgence.MENACE
        MOTS_URGENCE_EN_CONTEXTE.any { it.containsMatchIn(lowerBody) } -> Urgence.MENACE
        MENACES_POLONAISES.any { it.containsMatchIn(lowerBody) } || coupureImpayee(lowerBody) -> Urgence.MENACE
        MOTS_URGENCE_A_FRONTIERE.any { it.containsMatchIn(lowerBody) } -> Urgence.MENACE
        DERNIERES_CHANCES.any { it.containsMatchIn(lowerBody) } ->
            if (MARQUEURS_DE_REMISE.any { it.containsMatchIn(lowerBody) }) Urgence.PROMOTION else Urgence.MENACE
        MENACES_AU_PASSIF.any { it.containsMatchIn(lowerBody) } -> Urgence.MENACE_EN_PHRASE
        MOTS_DE_PROMOTION.any { it.containsMatchIn(lowerBody) } -> Urgence.PROMOTION
        else -> Urgence.AUCUNE
    }

    /**
     * 2026-12-01 (décision de Patrice, « avec l'entre-deux » pour les contacts) — une urgence compte-t-elle ?
     *  - une MENACE compte toujours : un nom d'expéditeur peut être usurpé, et le SMS n'authentifie rien ;
     *  - une PROMOTION d'un numéro ordinaire ou d'un expéditeur inconnu compte, comme avant ;
     *  - une PROMOTION d'un émetteur commercial (numéro court, nom) ne compte qu'à côté d'un faux domaine ou d'un numéro
     *    surtaxé : « Dernière chance -50 % : bit.ly/… » d'une vraie enseigne n'affiche plus le bandeau ;
     *  - une PROMOTION d'un contact ne compte jamais : la promotion qu'un ami transfère.
     * Ce qui est perdu, en connaissance de cause : une arnaque qui n'emploie qu'une promotion (une dernière chance AVEC
     * remise, des points qui expirent) et un lien raccourci, sans faux domaine ni numéro surtaxé, envoyée sous un nom
     * usurpé, depuis un numéro court loué, depuis le numéro usurpé d'un contact ou par le téléphone infecté d'un contact.
     *
     * 2026-12-02 — une MENACE_EN_PHRASE ([MENACES_AU_PASSIF]) pèse comme une PROMOTION : « Votre carte est suspendue »
     * de la médiathèque, avec son lien raccourci, n'affiche pas le bandeau ; de la part d'un numéro ordinaire, si.
     */
    private fun urgenceCompte(urgence: Urgence, expediteur: Expediteur, autreIndiceFort: Boolean): Boolean =
        when (urgence) {
            Urgence.AUCUNE -> false
            Urgence.MENACE -> true
            Urgence.PROMOTION, Urgence.MENACE_EN_PHRASE -> when (expediteur) {
                Expediteur.NUMERO, Expediteur.INCONNU -> true
                Expediteur.COMMERCIAL -> autreIndiceFort
                Expediteur.CONTACT -> false
            }
        }

    // ──────────────── Heuristique 3 : numéros premium / surtaxés ────────────────

    /**
     * Numéros surtaxés / premium FR repérables dans le corps d'un SMS de
     * phishing qui invite à rappeler. Politique conservatrice :
     *  - plus AUCUN numéro court 3BPQ (32xx-36xx) depuis le 2026-12-01 : voir ci-dessous
     *  - 08 1x, 08 9x — numéros surtaxés (le 08 8x en a été retiré le 2026-12-01)
     *  - 0899 xxx xxx — toujours surtaxé (le plus cher catégorie 8)
     *
     * **NE matche PAS** un numéro 06/07 (mobile standard), 09 (VoIP),
     * 01-05 (géographique), 080 (gratuit), 0800 (vert). Le filtrage
     * sur ces ranges spécifiques évite les faux positifs courants.
     *
     * Le numéro peut être présent avec des espaces, tirets, ou points
     * comme séparateurs visuels (le regex normalise via `replace` avant
     * le match).
     *
     * ⚠️ **Les numéros courts 3200-3699 ont été RETIRÉS le 2026-12-01**, après trois corrections qui ne faisaient que
     * déplacer le problème. La décision ARCEP n° 2021-0532 les range parmi les numéros courts GÉNÉRALISTES : appel au
     * tarif normal, supplément de service plafonné à 0,667 €/min et souvent nul (3646 Assurance Maladie, 3230 Caf,
     * 3631 La Poste, 3639 La Banque Postale, 3635 SNCF, 3624 SOS Médecins). Ce ne sont pas les numéros MAJORÉS où se
     * concentre la fraude au rappel (081, 082, 089, ci-dessous). Lus comme surtaxés, ils mettaient le bandeau rouge sur
     * les vrais SMS de ces services (« … expire le 31/12, appelez le 3646 »), sur les codes de vérification à quatre
     * chiffres (« Votre code est 3456, il expire dans 10 minutes » : un code sur vingt tombe dans la plage), sur des
     * adresses (« au 3450, rue Drummond »), des postes et des codes postaux — tout mesuré. Exiger un indice d'appel
     * (« appelez le ») ne fermait ni les services publics ni les adresses, et exclure les vrais numéros un à un aurait
     * laissé exposés ceux de toutes les entreprises. Ce qui est perdu, et c'est assumé : une arnaque qui demanderait de
     * rappeler un 3BPQ à supplément — peu rentable, puisque le supplément est plafonné.
     */
    /**
     * La frontière des numéros LONGS : ni chiffre, ni LETTRE de part et d'autre.
     *
     * ⚠️ Elle ne regardait que les chiffres, et les lettres passaient donc au travers :
     * « Action immédiate : G-3211 est votre code de validation » et
     * « commande réf. AB08-99-123-456CD » réunissaient un mot d'urgence et un faux numéro
     * surtaxé, sur deux des SMS les plus courants qui soient — un code de validation et une
     * référence de commande. Relevé par deux relectures externes le 2026-09-17. Un vrai
     * numéro est entouré d'espaces ou de ponctuation, jamais de lettres.
     *
     * ⚠️ **Le TIRET ne fait plus frontière à lui seul — il la faisait, et c'était une porte de
     * sortie.** « Rappelez le -0899123456 » n'était pas signalé : un caractère collé devant le
     * numéro suffisait à neutraliser l'heuristique 3, et le même tour marchait derrière.
     *
     * ⚠️ **Mais le retirer purement et simplement a ouvert un faux positif, releve le même jour
     * par DEUX relectures externes** : « commande Réf-0899123456 », « Facture INV-0899123456 ».
     * Le regard arrière ne voyait qu'UN caractère — le tiret — et la lettre qui le précède
     * restait hors de portee. Le commentaire de la premiere version affirmait que « la
     * référence AB08-99-123-456CD est fermée par la LETTRE » : vrai pour CETTE forme-là, où la
     * lettre touche le chiffre, faux dès qu'un tiret s'intercale.
     *
     * La règle exacte est donc : **ni lettre, ni chiffre collé ; ni tiret PRÉCÉDÉ d'une lettre
     * ou d'un chiffre.** « Réf-0899… » est fermé, « le -0899… » et un numéro en tête de
     * message restent ouverts. Symétrique à droite, pour ne pas laisser de jumeau.
     */
    private const val BORD_GAUCHE =
        """(?<![\p{L}\p{N}])(?<![\p{L}\p{N}]-)"""
    private const val BORD_DROIT =
        """(?![\p{L}\p{N}])(?!-[\p{L}\p{N}])"""

    private val PREMIUM_PATTERNS = listOf(
        // ───────────────────────────────── FRANCE ─────────────────────────────────
        // 0899 xxx xxx — toujours surtaxé.
        Regex(BORD_GAUCHE + """0899\d{6}""" + BORD_DROIT),
        // 081x / 089x — surtaxés.
        //
        // ⚠️ Le 088x y figurait, et à tort : l'ARCEP ne range parmi les surtaxés que les racines
        // 081, 082 et 089 (décision 2018-0881 modifiée, 2021-0532). Le 088 est en revanche la
        // plage des numéros d'ENTREPRISE aux Pays-Bas, au tarif normal — Rabobank, DigiD, ANWB.
        // « Rabobank: … verdachte transactie … Bel ons op 088 722 67 67 », une vraie alerte de
        // la banque, affichait un bandeau rouge. Retiré le 2026-12-01 après l'audit adverse du
        // néerlandais. Le 082 n'est volontairement PAS ajouté : 0821 est l'indicatif d'Augsbourg.
        Regex(BORD_GAUCHE + """08(?:1[0-9]|9[0-9])\d{6}""" + BORD_DROIT),
        // ──────────────────────────────── ALLEMAGNE ───────────────────────────────
        // v1.28.12 — ajoutés avec l'allemand, l'italien et l'espagnol.
        // 0900 = la seule plage premium allemande, 0137 = trafic de masse (votes,
        // jeux) souvent utilisée en arnaque. Le 118xx (renseignements) est
        // VOLONTAIREMENT absent : cinq chiffres seulement, il se confondrait avec
        // un montant ou une référence dans un SMS parfaitement légitime.
        Regex(BORD_GAUCHE + """0900\d{6,7}""" + BORD_DROIT),
        Regex(BORD_GAUCHE + """0137\d{6,7}""" + BORD_DROIT),
        // ───────────────────────────────── ITALIE ─────────────────────────────────
        // 899 et 895 = les plages les plus chères, neuf chiffres.
        //
        // ⚠️ Le 892xxx / 894xxx (renseignements surtaxés) a été écrit ici puis RETIRÉ :
        // six chiffres, c'est exactement le format d'un code de vérification. « Il tuo
        // codice è 892456 » aurait affiché un bandeau d'arnaque sur le SMS le plus banal
        // et le plus quotidien qui soit. Relevé par une relecture externe le 2026-09-17.
        Regex(BORD_GAUCHE + """89[59]\d{6}""" + BORD_DROIT),
        // ───────────────────────────────── ESPAGNE ────────────────────────────────
        // 803 (adultes), 806 (loisirs), 807 (services), 905/907 (appels de masse).
        Regex(BORD_GAUCHE + """80[367]\d{6}""" + BORD_DROIT),
        Regex(BORD_GAUCHE + """90[57]\d{6}""" + BORD_DROIT),
        // ──────────────────────────────── PAYS-BAS ────────────────────────────────
        // 2026-12 — AUCUN motif ajouté, et c'est voulu. Le 0900 néerlandais à sept chiffres
        // (`0900 1234567`) est déjà lu par le motif allemand `0900\d{6,7}`. Restent hors de
        // portée : le 0900 à quatre chiffres (`0900 1234`, huit chiffres en tout, la forme
        // d'une référence ou d'un code) et les 0906 / 0909, qui sont des indicatifs
        // GÉOGRAPHIQUES allemands (0906 Donauwörth, 09090 Rain, 09091 Monheim) — la même
        // collision que celle qui a écarté les motifs britanniques ci-dessous.
        // ──────────────────────────────── POLOGNE ─────────────────────────────────
        // 2026-12-12 — AUCUN motif ajouté, et c'est voulu. Les surtaxés polonais (70x, et les
        // 30x / 40x moins chers) ont NEUF chiffres sans préfixe, comme tous les numéros du pays,
        // mobiles compris : rien ne les sépare d'un numéro de commande ou de colis à neuf
        // chiffres, ni d'un mobile italien à neuf chiffres (3xx xxxxxx), et cette collision n'a pas
        // été balayée pays par pays. Les arnaques polonaises que décrit CERT Polska passent par un
        // lien, que les trois autres heuristiques voient.
        // ────────────────────────── ROYAUME-UNI ET IRLANDE ────────────────────────
        // L'application est livrée EN ANGLAIS d'abord, et n'avait aucune liste pour les
        // pays anglophones : un utilisateur britannique n'était protégé par rien.
        //
        // ⚠️ **AUCUN motif britannique n'a survécu, et c'est mesuré, pas supposé.**
        //
        // Première écriture : `09\d{9}` et `08[47]\d{8}`. Ils décrivent mot pour mot le fixe
        // allemand — 0911 Nuremberg, 0921 Bayreuth, 0981 Ansbach, 0841 Ingolstadt, 0871 Landshut,
        // suivis de sept chiffres — donc un bandeau rouge sur le SMS d'un commerçant nurembergeois
        // dès qu'un mot d'urgence traîne dans le message.
        //
        // Deuxième écriture : rétrécie à `090\d{8}`, en n'assumant qu'un seul angle mort, le 0906
        // de Donauwörth. **Deux relectures externes indépendantes l'ont démolie le même jour**, et
        // elles avaient raison : `090` est l'indicatif géographique de **Messine**, en Sicile —
        // « confermi l'appuntamento allo 090 12345678 » — et l'Allemagne en compte toute une
        // famille de plus (09071 Dillingen, 09081 Nördlingen, 09090 Rain, 09091 Monheim).
        //
        // Aucun chiffre ne sépare un 09xx britannique surtaxé d'un 09xx allemand ou italien
        // géographique : seul le PAYS les distingue, et l'anti-smishing applique délibérément
        // toutes les listes à tout le monde. La collision n'est donc pas un accident de motif,
        // elle est structurelle, et un troisième rétrécissement ne ferait que déplacer la ville.
        //
        // Arbitré comme le 118xx allemand et le 892xxx italien, pour la même raison écrite en
        // tête de ce fichier : mieux vaut rater une arnaque que coller un bandeau rouge sur un
        // SMS légitime. **Ce que cela coûte, et il faut le dire : un utilisateur britannique ou
        // irlandais n'a AUCUNE couverture sur les numéros surtaxés** — ni 09xx, ni 084x, ni 087x.
        // Les trois autres heuristiques (mots d'urgence, raccourcisseurs, domaines usurpés) le
        // couvrent toujours, et il en faut deux pour afficher quoi que ce soit.
    )

    /**
     * Le séparateur visuel d'un numéro : UN seul caractère, et seulement s'il est
     * directement ENTRE DEUX CHIFFRES.
     *
     * L'ancienne version retirait tous les espaces, points et tirets du message entier.
     * Elle ne normalisait donc pas un numéro : elle **fusionnait des nombres voisins**.
     * « résultat du match, 32 - 11 » devenait `3211`, un numéro court surtaxé français ;
     * « commande réf. 08-99-123-456 » devenait un `0899 xxx xxx`. Signalé par une
     * relecture externe le 2026-09-17.
     *
     * Avec la contrainte « entre deux chiffres », « 32 - 11 » garde ses espaces (celui qui
     * précède le tiret n'est pas suivi d'un chiffre) et ne correspond plus à rien, tandis
     * que « 08 99 12 34 56 » et « 08-12-345-678 » se compactent toujours correctement.
     *
     * `\p{Zs}` plutôt qu'une espace ordinaire : il couvre l'insécable U+00A0 et la fine
     * insécable U+202F, que les claviers et les traitements de texte posent entre les
     * groupes d'un numéro de téléphone français. `\s` de Java ne les contient PAS — la
     * forme d'origine les manquait déjà.
     *
     * ⚠️ **Ce que cette règle NE voit PAS, et c'est assumé.** Exiger un séparateur UNIQUE
     * entre deux chiffres abandonne trois écritures réelles : « 08 - 99 - 12 - 34 - 56 »
     * (espace + tiret + espace), le retour à la ligne au milieu d'un numéro, et la
     * tabulation. Un attaquant qui connaît la règle neutralise l'heuristique 3 en écrivant
     * son numéro avec `" - "`. Les réintroduire ramènerait mécaniquement le faux positif
     * « résultat du match, 32 - 11 » → `3211`, un numéro court surtaxé français tant que ces numéros étaient lus
     * (jusqu'au 2026-12-01), et, toujours, la fusion de nombres voisins en faux 08 9x : la même
     * forme, au caractère près, sert les deux cas. Arbitré le 2026-09-17 selon la doctrine
     * de l'en-tête — mieux vaut rater une arnaque que coller un bandeau rouge sur un SMS
     * légitime. L'heuristique 3 n'est pas la seule, et il en faut deux pour afficher quoi
     * que ce soit.
     */
    private val SEPARATEUR_DE_NUMERO = Regex("""(?<=\d)[\p{Zs}.\-](?=\d)""")

    /**
     * Un numéro GÉOGRAPHIQUE allemand écrit à l'allemande : indicatif, séparateur, puis l'abonné
     * d'un seul bloc — « 089 1234567 » (Munich), « 0811 123456 » (Hallbergmoos). Compacté, il a
     * exactement la forme d'un surtaxé français 089x / 081x, et « Dringend: Bitte rufen Sie uns
     * an unter 089 1234567 », le message d'une régie munichoise, affichait un bandeau. Relevé par
     * l'audit adverse du néerlandais le 2026-12-01 ; le défaut était là avant lui.
     *
     * Le français n'écrit jamais ainsi un 08 : il groupe par deux (« 08 99 12 34 56 ») ou par
     * trois (« 0899 123 456 »), et ne coupe jamais après « 089 ». Ces numéros sont donc retirés
     * AVANT le compactage, sans rien perdre des écritures françaises. Restent lus comme
     * surtaxés, faute de quoi les distinguer : un numéro de Munich écrit d'un seul bloc
     * (`0891234567`).
     */
    private val ECRITURE_GEOGRAPHIQUE_ALLEMANDE =
        Regex("""(?<![\p{L}\p{N}])0(?:89|81\d{1,2})[\p{Zs}\-]\d{5,8}(?!\p{N})""")

    /**
     * 2026-12-12 (audit adverse du polonais) — un fixe d'Olsztyn et de sa région, indicatif 89, écrit à la polonaise :
     * « 89 527 12 34 », « 89-527-12-34 », « 89 5271234 ». Compacté, il a la forme d'un surtaxé italien 895 / 899, et
     * la vraie alerte de fraude d'une banque coopérative (« podejrzana transakcja… zadzwoń: 89 527 12 34 ») devenait
     * rouge. L'italien n'écrit jamais « 89 » détaché du chiffre suivant : rien n'est perdu de ses écritures. Reste lu
     * comme surtaxé, faute de quoi les distinguer : le même numéro d'un seul bloc (`895271234`).
     */
    private val ECRITURE_GEOGRAPHIQUE_POLONAISE =
        Regex("""(?<![\p{L}\p{N}])89[\p{Zs}\-]\d{3}(?:[\p{Zs}\-]?\d{2}){2}(?!\p{N})""")

    private fun containsPremiumNumber(body: String): Boolean {
        val compact = body.replace(ECRITURE_GEOGRAPHIQUE_ALLEMANDE, " ").replace(ECRITURE_GEOGRAPHIQUE_POLONAISE, " ")
            .replace(SEPARATEUR_DE_NUMERO, "")
        return PREMIUM_PATTERNS.any { it.containsMatchIn(compact) }
    }

    // ──────────────── Heuristique 4 : typosquatting de domaines officiels ────────────────

    /**
     * Domaines officiels souvent usurpés par les campagnes de smishing.
     * Pour chaque domaine officiel, on accepte le domaine exact ; on
     * flagge tout host qui RESSEMBLE à un officiel (distance Levenshtein
     * ≤ 2 sur la partie sans TLD) sans être strictement égal. Sans chiffre dans
     * le label, la ressemblance est plus étroite : voir [estUneFauteSansChiffre].
     *
     * **Pourquoi TOUS les pays sont vérifiés à la fois, et pas celui de l'utilisateur.**
     * Ce n'est pas la même question que pour les numéros d'urgence, où il FAUT choisir un
     * pays parce qu'on compose un seul numéro. Ici on ne compose rien : on reconnaît des
     * motifs, et vérifier une liste de plus ne coûte rien d'autre qu'un risque de faux
     * positif. Choisir un pays serait même nuisible — un Français en déplacement en
     * Allemagne reçoit encore des arnaques françaises, et perdrait sa propre protection.
     *
     * **Ce qui manque est aussi délibéré que ce qui est là.** `telekom.de` et `anpost.com`
     * ont été écrits puis retirés : leur nom est à une seule faute d'un autre nom bien
     * réel — `telecom`, `inpost` — et les garder aurait signalé des SMS légitimes. Ce
     * fichier préfère explicitement un faux NÉGATIF à un faux POSITIF (voir l'en-tête) :
     * un bandeau rouge sur le SMS d'une vraie banque coûte plus cher qu'une arnaque ratée.
     *
     * À l'inverse, `inps.it`, `bbva.es`, `dhl.de` et `hmrc.gov.uk` — les cibles les plus
     * usurpées de leur pays — ont pu ENTRER grâce à [distanceToleree], qui resserre la
     * tolérance sur les noms courts. Ils étaient exclus tant que la distance valait 2.
     *
     * Exemples qui devraient trigger :
     *  - `1mpots.gouv.fr` (1 au lieu de i)
     *  - `amel1.fr` (1 au lieu de i, sur `ameli`)
     *  - `colissimo-track.fr` (faux site colissimo)
     *
     * ⚠️ Cette liste portait `arnel1.fr` depuis l'origine, donné pour un « lookalike
     * ameli ». Sa distance à `ameli` vaut **3** : il n'a JAMAIS été détecté, à aucune
     * tolérance, ni avant ni après le resserrement. Corrigé le 2026-09-17 — un KDoc qui
     * annonce une propriété de sécurité que le code n'a pas est pire que pas de KDoc.
     *
     * Exemples qui ne doivent PAS trigger :
     *  - `impots.gouv.fr` (domaine exact officiel)
     *  - `ameli.fr` (domaine exact officiel)
     */
    private val DOMAINES_OFFICIELS = setOf(
        // ───────────────────────────────── FRANCE ─────────────────────────────────
        "impots.gouv.fr", "ameli.fr", "laposte.fr", "colissimo.fr",
        "chronopost.fr", "ants.gouv.fr", "service-public.fr",
        "paypal.fr", "paypal.com",
        "amazon.fr", "amazon.com",
        "edf.fr", "engie.fr",
        "orange.fr", "sfr.fr", "free.fr", "bouyguestelecom.fr",
        "crediagricole.fr", "creditagricole.fr",
        // ⚠️ Le domaine canonique de la banque porte un TIRET. Absent de cette liste, il
        // etait a distance 1 de `creditagricole` et donc signale comme usurpation — le
        // vrai site de la banque, sur un SMS de la banque. Releve par une relecture
        // externe le 2026-09-17.
        "credit-agricole.fr", "bnpparibas.fr", "societegenerale.fr",
        "labanquepostale.fr", "caisse-epargne.fr", "cic.fr", "lcl.fr", "boursorama.com",
        // ──────────────────────────────── ALLEMAGNE ───────────────────────────────
        // v1.28.12 — ajoutés avec les trois langues.
        //
        // ⚠️ `telekom.de` a été écrit ici puis RETIRÉ : `telekom` est à une faute de
        // `telecom`, et un SMS légitime citant `telecom.it` aurait été signalé.
        // `deutsche-post.de` (2026-12-02) : la poste allemande l'a enregistré, il redirige vers `deutschepost.de`.
        // Absent, son tiret le mettait à distance 1 de `deutschepost` : son propre domaine lu comme une usurpation.
        "elster.de", "deutschepost.de", "deutsche-post.de", "sparkasse.de", "commerzbank.de",
        "postbank.de", "volksbank.de", "bahn.de", "dhl.de",
        // ───────────────────────────────── ITALIE ─────────────────────────────────
        // `poste.it` est le domaine réellement usurpé, bien plus que posteitaliane.it ;
        // `inps.it` est la première cible du pays. Les deux ne tiennent que grâce à la
        // tolérance dépendant de la longueur — voir [distanceToleree].
        "agenziaentrate.gov.it", "poste.it", "posteitaliane.it", "inps.it",
        "intesasanpaolo.com", "unicredit.it", "enel.it",
        // ───────────────────────────────── ESPAGNE ────────────────────────────────
        "agenciatributaria.gob.es", "seg-social.es", "correos.es",
        "santander.es", "caixabank.es", "iberdrola.es", "endesa.es", "bbva.es",
        // ──────────────────────────────── PAYS-BAS ────────────────────────────────
        // 2026-12 — ajoutés avec le néerlandais : le fisc, l'identité numérique de l'État
        // (DigiD, première cible du pays), le recouvrement des amendes, la poste, les deux
        // grandes banques. `ing.nl` est absent : trois lettres, à distance 1 de trop de mots.
        "belastingdienst.nl", "digid.nl", "cjib.nl", "postnl.nl", "rabobank.nl", "abnamro.nl",
        // ───────────────────────────────── BRÉSIL ─────────────────────────────────
        // 2026-12-01 — d'abord pour FERMER un faux positif : la poste brésilienne (`correios`) est à
        // une lettre de `correos`, la sécurité sociale (`inss`) à une lettre d'`inps`, et
        // « URGENTE: sua encomenda aguarda retirada. Acompanhe em rastreamento.correios.com.br »
        // — `urgente` est aussi portugais — affichait un bandeau sur un vrai suivi de colis.
        // Un nom officiel n'est jamais lu comme l'usurpation d'un autre. Les deux noms sont
        // aussi dans [LABELS_TROP_COMMUNS] : `correio` (le courrier) et `insa` en sont trop près.
        "correios.com.br", "inss.gov.br",
        // Puis, avec la livraison du portugais du Brésil : les banques et services les plus usurpés.
        // `mercadolibre.com` (l'Amérique latine hispanophone) est là parce qu'il est à UNE lettre de
        // `mercadolivre` : sans lui, le vrai site argentin ou mexicain passait pour une usurpation.
        // `detran` n'a pas de domaine national : un DETRAN par État (`detran.<uf>.gov.br`), et un
        // label égal à un nom officiel n'est jamais lu comme usurpation, donc un seul suffit.
        // `bb.com.br` est absent : deux lettres, à distance 1 de tout.
        "bradesco.com.br", "itau.com.br", "nubank.com.br", "caixa.gov.br", "serasa.com.br",
        // Portugal, que l'application sert en portugais du Brésil : la banque Crédito Agrícola est à DEUX
        // lettres de `credit-agricole` (tolérance 2) — sa propre alerte de fraude était lue comme une usurpation.
        "creditoagricola.pt",
        "mercadolivre.com.br", "mercadolibre.com", "santander.com.br", "detran.sp.gov.br",
        // ───────────────────────────────── POLOGNE ─────────────────────────────────
        // 2026-12-12 — ajoutés avec le polonais, chacun résolu en DNS le jour même : le fisc (portail
        // e-Urząd Skarbowy), l'identité numérique de l'État (mObywatel), le dossier patient, le péage
        // e-TOLL, la sécurité sociale (ZUS), la poste (ses DEUX domaines, qui mènent au même site,
        // comme `deutsche-post.de`), InPost, Allegro et OLX (les
        // places de marché que les arnaques imitent le plus), puis les grandes banques — PKO BP et
        // son accès en ligne `ipko`, mBank, Pekao, Santander, Millennium, Alior.
        // Aucun dans [CONCATENATION_FIABLE] : `inpost-group.com` est un vrai domaine d'InPost, et
        // `podatki`, `zus` vivent dans les noms de calculateurs privés (« kalkulator-zus »).
        // `ing.pl` et `pge.pl` sont absents pour la raison d'`ing.nl` : trois lettres.
        "podatki.gov.pl", "mobywatel.gov.pl", "pacjent.gov.pl", "etoll.gov.pl", "zus.pl",
        "poczta-polska.pl", "pocztapolska.pl", "inpost.pl", "allegro.pl", "olx.pl",
        "pkobp.pl", "ipko.pl", "mbank.pl", "pekao.com.pl", "santander.pl", "bankmillennium.pl", "aliorbank.pl",
        // ────────────────────────── ROYAUME-UNI ET IRLANDE ────────────────────────
        // L'anglais est la langue SOURCE de l'application et n'avait aucune liste.
        //
        // ⚠️ `anpost.com` (la poste irlandaise) est volontairement absent : `anpost` est
        // à une faute d'`inpost`, un service de casiers à colis bien réel et répandu.
        // 2026-12-12 : `inpost.pl` est désormais dans la liste ; `anpost` n'en est pas lu comme
        // l'usurpation, sa première lettre diffère ([estUneFauteSansChiffre]).
        "hmrc.gov.uk", "dvla.gov.uk", "royalmail.com", "postoffice.co.uk", "evri.com",
        "revenue.ie", "eflow.ie",
    )

    /**
     * Liste des "labels racines" (partie sans TLD) pour la comparaison
     * Levenshtein. On ne compare PAS le domaine complet (sinon `.gouv.fr`
     * crée des matches parasites) mais seulement le label le plus significatif.
     * Ex: `impots.gouv.fr` → "impots", `paypal.fr` → "paypal".
     */
    private val LABELS_OFFICIELS = DOMAINES_OFFICIELS.map { host ->
        host.substringBefore(".")
    }.toSet()

    /**
     * Les noms officiels qui sont AUSSI des mots ordinaires, ou qui appartiennent à des
     * opérateurs dont les vrais domaines portent un tiret. Exclus SEULEMENT de la faute de
     * frappe sans chiffre ([estUneFauteSansChiffre]), hors `l` pour `i` — la faute avec un
     * chiffre et le nom exact sur un domaine de tête à bas coût continuent de les protéger,
     * donc `0range.fr`, `lmpots.gouv.fr` et `poste.top` sont toujours vus. (Ce KDoc disait
     * « exclus de [porteLeNomOfficiel] » : faux depuis l'origine, corrigé le 2026-12-02.)
     *
     * `free` est un mot anglais courant, `orange` une couleur, `bahn` un chemin de fer,
     * `ants` des fourmis, `poste` un poste ou un bureau de poste, `amazon` un fleuve,
     * `revenue` un revenu, `santander` une ville espagnole, `engie` est à une lettre de
     * `engine`, `elster` une pie et deux rivières allemandes, `impots` un nom commun.
     *
     * Mesuré le 2026-09-17, sur les motifs réels : `france.com` était lu comme une
     * usurpation d'`orange`, `ma-porte.fr` comme `poste`, `engine.com` comme `engie`,
     * `avenue.com` comme `revenue`, `imports.example` comme `impots`, `easter` comme
     * `elster`, `barn` comme `bahn`, `tree` comme `free`, `arts` comme `ants`. Onze mots
     * innocents sur onze essayés. Avec n'importe quel second indice — et « action requise »
     * en est un — c'était un bandeau rouge.
     *
     * Fermer ces onze coûte quelques vraies détections et c'est le bon sens du compromis :
     * voir l'en-tête du fichier. Elles restent couvertes par la voie HOMOGLYPHE ci-dessous
     * et par le nom exact sur un domaine de tête à bas coût.
     */
    private val LABELS_TROP_COMMUNS = setOf(
        "free",
        "orange",
        "poste",
        "amazon",
        "bahn",
        "ants",
        "revenue",
        "santander",
        "engie",
        "elster",
        "impots",
        // 2026-12-01, audit adverse du néerlandais : `postnl` (six lettres, tolérance 2) est à
        // distance 2 de `post` — post.ch, post.at, post.lu, les postes suisse, autrichienne et
        // luxembourgeoise — et de `portal` (portal.office.com) ; `digid` à distance 1 de `digi`
        // et `digit`. `p0stnl`, `d1gid` et `postnl.top` restent vus. Ce qui est perdu, et c'est
        // assumé : `post-nl.com`, `postnll.nl`, `digld.nl`.
        "postnl",
        "digid",
        // 2026-12-01 — voir le bloc BRÉSIL de [DOMAINES_OFFICIELS]. `c0rreios` et `1nss` restent vus.
        "correios",
        "inss",
        // 2026-12-01, portugais du Brésil : `caixa` est « la boîte, la caisse » et `baixa` (« basse
        // saison ») en est à une lettre ; `itau` est à une lettre d'`ital` ; `serasa` à deux de
        // `sereia` ; `detran` à deux de `veteran`. `c4ixa`, `1tau`, `s3rasa`, `d3tran` restent vus.
        "caixa",
        "itau",
        "serasa",
        "detran",
        // 2026-12-12, polonais : `podatki` (« les impôts »), `pacjent` (« le patient »), `allegro` (« gai » en
        // italien, et le tempo en musique) sont des mots. `p0datki`, `pacj3nt`, `a11egro`, `aiiegro` restent vus.
        "podatki",
        "pacjent",
        "allegro",
    )

    /**
     * Les organismes pour lesquels un nom officiel collé à un mot par un tiret est un
     * signal FIABLE d'usurpation — voir [porteLeNomOfficiel].
     *
     * Le critère d'entrée est vérifiable et volontairement étroit : un organisme qui
     * publie UN domaine et ne le décline pas. Administrations fiscales, sécurité sociale,
     * opérateurs postaux. Une marque commerciale n'y a pas sa place, parce qu'elle a des
     * filiales, des espaces communautaires et des implantations régionales — et donc de
     * vrais domaines à tiret.
     *
     * Ajouter un nom ici demande de vérifier qu'il n'existe aucun domaine officiel de la
     * forme `<nom>-<mot>` ni `<mot>-<nom>`. Ce n'est pas une formalité : c'est ce contrôle
     * qui n'avait pas été fait pour `sparkasse` et `volksbank`.
     */
    private val CONCATENATION_FIABLE = setOf(
        "ameli",
        "impots",
        "colissimo",
        "chronopost",
        "laposte",
        "labanquepostale",
        "inps",
        "agenziaentrate",
        "posteitaliane",
        "agenciatributaria",
        "correos",
        "hmrc",
        "dvla",
        // 2026-12-01 — la poste et la sécurité sociale brésiliennes : un domaine chacune, aucun à
        // tiret (`correios.com.br`, `inss.gov.br` et leurs sous-domaines). `correios-rastreio.com`
        // et `inss-beneficio.com` sont la forme même des campagnes.
        "correios",
        "inss",
    )

    /**
     * Les domaines de tête à bas coût, ceux que les campagnes achètent par milliers.
     *
     * Ils servent à trancher un cas que ni Levenshtein ni la concaténation ne voyaient :
     * `paypal.top`, `hmrc.help`, `poste.support` portent le nom officiel **exact**, donc
     * une distance de zéro — et la garde « le nom doit être DIFFÉRENT du label » les
     * écartait explicitement. Relevé par une relecture externe le 2026-09-17.
     *
     * La liste est volontairement courte et ne contient AUCUN domaine de pays : signaler
     * le nom exact sur n'importe quel autre TLD ferait rougir `amazon.co.uk` ou
     * `paypal.be`, parfaitement légitimes et simplement absents de notre liste.
     */
    private val TLD_A_RISQUE = setOf(
        "top", "xyz", "click", "link", "help", "support", "live", "online", "site",
        "icu", "cyou", "rest", "quest", "monster", "sbs",
    )

    private fun containsTyposquattedDomain(lowerBody: String): Boolean {
        // On scanne TOUS les tokens domain-like (avec OU sans scheme) — un
        // smishing FR met souvent juste "paypa1.fr/update" en clair, sans
        // http:// devant. URL_REGEX seul raterait ce cas. Cap MAX_DOMAIN_MATCHES
        // (audit S4) pour borner le pire cas Levenshtein × matches sur low-end.
        DOMAIN_LIKE_REGEX.findAll(lowerBody).take(MAX_DOMAIN_MATCHES).forEach { match ->
            val host = match.groupValues[1].lowercase()
            // 2026-12-01 (audit adverse du portugais du Brésil) — un jeton qui suit un `/` (et pas `//`) est un
            // morceau du CHEMIN d'un lien, pas un hôte : le titre d'un article de presse
            // (« g1.globo.com/…/correios-alertam-para-golpe-do-falso-rastreio.ghtml »), un nom de fichier. Lu
            // comme un hôte, il réunissait la concaténation `correios-…` et le mot d'arnaque que l'article
            // CITE — un bandeau rouge sur une mise en garde contre l'arnaque. Ce qui est perdu, et c'est
            // assumé : un nom officiel caché dans le seul chemin d'un hôte quelconque.
            if (estDansLeChemin(lowerBody, match.range.first)) return@forEach
            // 2026-12-02 (second audit des faux positifs) — un jeton suivi de `@` est le nom d'une BOÎTE aux lettres,
            // pas un hôte : `john.engle@acme.com` (lu comme engie), `sarah.amell@gmail.com` (ameli),
            // `marie.laporte@gmail.com`. Sauf derrière le `//` d'un schéma : dans `https://paypa1.fr@site.com`, c'est
            // l'appât d'une arnaque, et il reste vu. Ce qui est perdu : une boîte nommée comme un faux domaine.
            if (estUnNomDeBoite(lowerBody, match.range)) return@forEach
            if (DOMAINES_OFFICIELS.contains(host)) return@forEach // domaine exact = légitime
            // Skip tokens qui ne ressemblent pas à un host plausible (au moins
            // 1 point, donc DOMAIN_LIKE_REGEX déjà filtre, mais on cap les
            // sous-domaines pour ne comparer que le label principal).
            // TOUS les labels de l'hôte, pas seulement le premier : `www.paypa1.fr` et
            // `secure.paypa1.fr` échappaient entièrement à la détection, alors que le `www.`
            // est la forme la plus courante d'une URL. Relevé le 2026-09-17.
            val tousLesLabels = host.split(".")
            // Le nom EXACT sur un domaine de tête à bas coût : `paypal.top`, `hmrc.help`,
            // `dhl.top`. Ce n'est pas une faute de frappe, donc Levenshtein ne le voyait
            // pas — et la garde `official != label` l'écartait explicitement.
            //
            // ⚠️ Cette règle est une ÉGALITÉ, pas une comparaison floue. Le filtre de
            // longueur ci-dessous n'existe que pour borner Levenshtein, et il était posé
            // DEVANT elle : les cinq noms officiels de trois lettres — `dhl`, `cic`, `lcl`,
            // `edf`, `sfr` — étaient donc invisibles sur un TLD jetable, alors qu'un nom
            // exact ne peut par construction pas créer de faux positif. Relevé par un audit
            // de sécurité le 2026-09-17 : même motif qu'ailleurs dans ce fichier, une garde
            // écrite pour une règle et laissée devant sa voisine.
            //
            // ⚠️ Sauf sous `app.link` (2026-12-01) : c'est le domaine PARTAGÉ des liens
            // d'application Branch, où chaque marque reçoit `<marque>.app.link`. « ABN AMRO:
            // download de app via abnamro.app.link » y lisait le nom exact d'une banque sur un
            // domaine de tête jetable. Le nom n'y est pas acheté par l'expéditeur : Branch
            // l'attribue à l'application.
            if (host.substringAfterLast(".") in TLD_A_RISQUE &&
                !host.endsWith(".app.link") &&
                tousLesLabels.any { it in LABELS_OFFICIELS }
            ) {
                return true
            }
            // Un label de trois lettres n'entre en comparaison floue que s'il porte un
            // chiffre (`dh1`, `sf4`) : sans cela, trois lettres sont trop peu pour que la
            // distance veuille dire quoi que ce soit.
            // ⚠️ Un label qui EST lui-même un nom officiel n'est pas une usurpation d'un
            // autre nom officiel. Sans cette ligne, `www.credit-agricole.fr` — le domaine
            // canonique de la banque — restait signalé : la sortie anticipée ci-dessus
            // compare l'hôte ENTIER, et le `www.` la manquait, puis `credit-agricole` se
            // retrouvait à distance 1 de `creditagricole`. Un SMS de la banque, vers le
            // site de la banque, avec un bandeau rouge dessus. Relevé le 2026-09-17.
            //
            // Le nom exact sur un domaine de tête à bas coût est traité AU-DESSUS, donc
            // `paypal.top` reste vu : cette ligne ne l'affaiblit pas.
            val labels = tousLesLabels
                .filter { it !in LABELS_OFFICIELS }
                .filter { it.length >= 4 || it.any(Char::isDigit) }
            val suspicious = labels.any { label ->
                // ⚠️ **La voie HOMOGLYPHE et la voie MOT, et la différence entre les deux
                // est ce qui sépare `1mpots` de `imports`.**
                //
                // Une vraie usurpation par faute de frappe substitue un CHIFFRE à une
                // lettre : `paypa1`, `1mpots`, `e1ster`, `p0ste`, `0range`, `amel1`. C'est
                // la technique dominante, parce qu'elle se voit mal dans un SMS.
                //
                // Un label fait uniquement de lettres, à distance 1 ou 2 d'un nom officiel,
                // est bien plus souvent un AUTRE MOT : `france` contre `orange`, `porte`
                // contre `poste`, `engine` contre `engie`, `imports` contre `impots`. Onze
                // mots innocents sur onze essayés, mesurés le 2026-09-17.
                //
                // On garde donc la comparaison floue entière pour les labels qui portent un
                // chiffre, et on écarte [LABELS_TROP_COMMUNS] pour ceux qui n'en portent
                // pas. `1mpots.gouv.fr` reste vu, `imports.example` ne l'est plus.
                val porteUnChiffre = label.any(Char::isDigit)
                LABELS_OFFICIELS.any { official ->
                    if (official == label) return@any false
                    // ⚠️ LA CONCATÉNATION D'ABORD, et l'ordre n'est pas cosmétique.
                    //
                    // La garde [LABELS_TROP_COMMUNS] ci-dessous était posée DEVANT les deux
                    // voies. Or `impots` est le SEUL nom présent à la fois dans cette liste et
                    // dans [CONCATENATION_FIABLE] : la règle de concaténation était donc MORTE
                    // pour lui. `mon-impots.fr` et `impots-remboursement.fr` n'étaient jamais
                    // signalés — la cible de smishing la plus usurpée du pays principal de
                    // l'application, sous sa forme la plus courante.
                    //
                    // Le test ne pouvait pas le voir : il asserte `porteLeNomOfficiel` EN
                    // ISOLATION, jamais à travers `analyze()`. L'aide fonctionnait ; personne
                    // ne l'atteignait. Relevé par un audit de sécurité le 2026-09-17, et c'est
                    // le cumul des deux leçons les plus chères de ce dépôt : une garde écrite
                    // pour une règle et laissée devant sa voisine, et un test vert sur un
                    // chemin que personne n'emprunte.
                    //
                    // La concaténation exige un nom EXACT délimité par un tiret ET une entrée
                    // dans [CONCATENATION_FIABLE] : elle ne peut pas produire le faux positif
                    // que la garde vise, donc rien ne justifiait de la mettre derrière.
                    if (porteLeNomOfficiel(label, official)) return@any true

                    // ─── À partir d'ici, la voie FLOUE seulement ───
                    //
                    // Le filtre de longueur était appliqué au LABEL et pas au nom OFFICIEL :
                    // les cinq noms de trois lettres (`cic`, `lcl`, `dhl`, `edf`, `sfr`)
                    // entraient donc en comparaison floue, à tolérance 1, contre n'importe quel
                    // label de quatre caractères. Mesuré : `chic.fr` était lu comme une
                    // usurpation de `cic`, `dahl.de` comme `dhl`. La même règle des deux côtés,
                    // et les noms courts restent couverts par le nom exact sur TLD à bas coût
                    // et par les labels porteurs de chiffre (`c1c`, `dh1`).
                    if (official.length < 4 && !porteUnChiffre) return@any false
                    if (estLeSingulierOuLePluriel(label, official)) return@any false
                    if (porteUnChiffre) return@any levenshteinAtMost(label, official, distanceToleree(official))
                    estUneFauteSansChiffre(label, official)
                }
            }
            if (suspicious) return true
        }
        return false
    }

    /**
     * La tolérance dépend de la LONGUEUR du nom officiel, et c'est ce qui permet d'y
     * mettre les cibles les plus usurpées.
     *
     * À distance 2, un nom de quatre lettres attrape des mots ordinaires : `inps` contre
     * `info`, `hmrc` contre `here`. C'est ce qui obligeait à écarter l'INPS italien et le
     * fisc britannique — précisément les deux organismes les plus imités de leur pays.
     * À distance 1, ces collisions disparaissent, et les usurpations réelles de ces noms
     * COURTS passent toujours : `1nps` contre `inps`, `amel1` contre `ameli`, `p0ste`
     * contre `poste`, `bbv4` contre `bbva` sont toutes à distance 1.
     *
     * ⚠️ La justification écrite ici citait `1mpots`, `paypa1`, `e1ster` et `correros`.
     * Ces quatre noms officiels font plus de cinq lettres : leur tolérance reste à 2, ils
     * ne sont pas concernés par ce seuil. L'argument ne portait donc pas sur les cas qu'il
     * changeait. Corrigé le 2026-09-17.
     *
     * Ce que le resserrement fait PERDRE, mesuré : les usurpations de noms courts à
     * distance 2 — `arneli` contre `ameli`, `p0st3` contre `poste`, `1nqs` contre `inps`,
     * `hrnrc` contre `hmrc`. C'est le prix assumé pour faire ENTRER `inps`, `hmrc`, `dhl`
     * et `bbva` dans la liste, qui en étaient exclus tant que la tolérance valait 2.
     */
    // Publique comme `levenshteinAtMost` ci-dessous, et pour la meme raison : les
    // tests vivent dans le module `app`, ou `internal` du module `domain` n'est pas
    // visible. Une propriete de securite qu'on ne peut pas tester n'en est pas une.
    //
    // ⚠️ 2026-12-01 (audit adverse du portugais du Brésil) — le suffixe générique `bank` ne compte PAS dans la
    // longueur : `nubank` (six lettres, donc tolérance 2) attrapait toute banque en « deux caractères + bank »
    // — c6bank, webank, inbank, snsbank, pibank, et le sous-domaine `bank.` de Barclays —, y compris sur leurs
    // propres alertes de fraude. Ce qui distingue une banque est ce qui PRÉCÈDE « bank ». `nub4nk` reste vu
    // (distance 1) ; `nub4nq` (distance 2) ne l'est plus, ni `r4b0bank` à distance 2 de `rabobank`, ni de même pour
    // `caixabank`, `postbank`, `volksbank`. Cette tolérance ne vaut plus que pour un label qui porte un chiffre :
    // sans chiffre, voir [estUneFauteSansChiffre] (2026-12-02), où `nubamk` reste vu (un `n` pour un `m`).
    fun distanceToleree(nomOfficiel: String): Int =
        if (nomOfficiel.removeSuffix("bank").length <= 5) 1 else 2

    /**
     * L'autre forme d'usurpation, que la distance de Levenshtein ne voit PAS.
     *
     * `inps-sicurezza.com` n'est pas une faute de frappe sur `inps` : c'est le nom exact,
     * augmenté d'un mot. La distance entre `inps` et `inps-sicurezza` vaut dix, donc
     * l'heuristique précédente ne voyait rien du tout. Signalé par une relecture externe
     * le 2026-09-17, et c'est la forme que les campagnes emploient aujourd'hui.
     *
     * On exige le nom officiel en PREMIER segment. Chercher une simple sous-chaîne
     * signalerait `mon-correos-perso` mais aussi n'importe quel mot qui contient le nom
     * par hasard ; exiger un segment délimité rend la règle plus précise : `mi-correo.es`
     * (courrier, en espagnol) n'est pas touché, parce que son premier segment vaut `mi`.
     *
     * ⚠️ La première écriture acceptait le nom officiel à N'IMPORTE QUELLE position
     * (`split('-').any { … }`), et c'était un faux positif plus large que les six que ce
     * commit corrigeait : neuf des noms officiels sont aussi des mots ordinaires, à
     * commencer par `free`. « Última oportunidad: 50% en todo el duty-free.es » réunissait
     * alors DEUX heuristiques — `duty-free` lu comme une usurpation de `free.fr`, et
     * « última oportunidad » — et affichait un bandeau rouge sur un SMS commercial
     * parfaitement légitime. Relevé par un audit de sécurité le 2026-09-17.
     *
     * ⚠️ **Cette règle est une liste d'INCLUSION, et deux tentatives d'exclusion ont
     * échoué avant d'en arriver là.** Le raisonnement mérite d'être gardé, parce qu'il vaut
     * pour toute heuristique de ce fichier.
     *
     * Première tentative : exiger le nom officiel en PREMIER segment. Le contrôle négatif
     * a montré qu'elle ne mesurait rien, et qu'elle perdait `mon-impots.fr`.
     *
     * Deuxième tentative : une liste des noms officiels qui sont aussi des mots ordinaires.
     * Deux relectures externes ont montré qu'elle ne pouvait pas suffire — le problème
     * n'est pas le vocabulaire, c'est que **les grandes marques ont de vrais domaines à
     * tiret** : `sparkasse-koelnbonn.de`, `volksbank-stuttgart.de`, `paypal-community.com`,
     * `engie-homeservices.fr`. L'Allemagne compte des CENTAINES de caisses d'épargne
     * régionales sur ce modèle : la règle aurait posé un bandeau rouge sur les SMS
     * bancaires les plus ordinaires du pays, c'est-à-dire exactement ce que l'en-tête de ce
     * fichier interdit.
     *
     * Une liste d'exclusion suppose qu'on puisse énumérer les exceptions. On ne peut pas :
     * toute marque ayant des filiales, des espaces communautaires ou des implantations
     * régionales en produit. La liste d'inclusion, elle, suppose seulement qu'on puisse
     * nommer les organismes qui publient UN domaine et n'en déclinent pas — administrations
     * fiscales, sécurité sociale, opérateurs postaux. C'est vérifiable, et c'est court.
     *
     * Le coût est écrit : `sparkasse-sicherheit.de` et `paypal-securite.com` ne sont plus
     * vus par cette règle. Ils restent couverts par la faute de frappe et par le nom exact
     * sur un domaine de tête à bas coût.
     */
    /**
     * Le SINGULIER ou le PLURIEL d'un nom officiel n'est pas une usurpation : c'est le mot
     * ordinaire dont la marque est tirée.
     *
     * `correo` est le courrier en espagnol, `correos` est la poste — et `correo.<université>.es`
     * est la forme canonique du webmail des universités et administrations espagnoles
     * (`correo.uned.es`, `correo.ugr.es`). Distance 1, donc Levenshtein ne les distingue pas, et
     * avec « verifique sus datos » dans le même message c'était le bandeau rouge sur un courriel
     * institutionnel. Relevé le 2026-09-17.
     *
     * ⚠️ Première tentative : mettre `correos` parmi les noms trop communs. Le test l'a refusée,
     * et il avait raison — elle tuait aussi `correros.es`, une vraie usurpation à la même
     * distance. La relation singulier/pluriel est étroite et vérifiable ; « mot trop commun »
     * était une approximation qui emportait les deux.
     */
    /** Le jeton qui commence en [debut] suit un `/` simple (pas le `//` d'un schéma) : il est dans le chemin. */
    private fun estDansLeChemin(texte: String, debut: Int): Boolean {
        val apresUneBarre = debut > 0 && texte[debut - 1] == '/'
        val apresDeuxBarres = debut > 1 && texte[debut - 2] == '/'
        return apresUneBarre && !apresDeuxBarres
    }

    /** Le jeton [plage] précède un `@` sans suivre le `//` d'un schéma : c'est le nom d'une boîte aux lettres. */
    private fun estUnNomDeBoite(texte: String, plage: IntRange): Boolean =
        texte.getOrNull(plage.last + 1) == '@' && !texte.startsWith("//", plage.first - 2)

    fun estLeSingulierOuLePluriel(label: String, nomOfficiel: String): Boolean =
        label + "s" == nomOfficiel || label == nomOfficiel + "s"

    /** Un nom officiel de cinq lettres ou moins (`ameli`, `inps`, `dvla`) : voir [estUneFauteSansChiffre]. */
    private const val NOM_COURT = 5

    /**
     * Un label SANS CHIFFRE (des lettres, et peut-être un tiret) n'est lu comme une faute de frappe sur [nomOfficiel]
     * que si la faute garde le nom à l'œil. Les deux sont en minuscules, comme tout le texte que lit la règle : un `I`
     * majuscule y est déjà un `i`.
     *
     * 2026-12-02, audit des faux positifs : sans chiffre, la distance d'édition ne distinguait pas une faute d'un
     * AUTRE MOT. De vrais domaines portaient la marque d'une usurpation : `amelie.fr` (ameli), `enelx.com` et
     * `enem.inep.gov.br` (enel), `inpi.fr` et `inpe.br` (inps), `evry.fr` (evri), `dvsa.gov.uk` (dvla),
     * `flow.microsoft.com` et `reflow.com` (eflow), `unicred.com.br` (unicredit) ; et des mots portugais ou
     * espagnols à deux lettres de `correos` (`correto`, `cores`, `cortes`, `torres`) dès qu'une phrase oublie
     * l'espace après un point.
     *
     * Le lien d'un SMS se LIT, il ne se tape pas : seule compte la ressemblance à l'œil. Trois règles, toutes pour un
     * label sans chiffre — un label qui porte un chiffre garde la comparaison entière :
     *  - **`l` et `i` sont la même lettre.** Sans empattement, `lnps` se lit `Inps` et `lmpots` se lit `Impots` :
     *    c'est le `1` de `1nps` écrit avec une lettre. Elle vaut aussi pour [LABELS_TROP_COMMUNS], parce qu'aucun
     *    mot ordinaire n'en sort (balayage de dictionnaires des sept langues) : `lmpots.gouv.fr` est vu.
     *  - **Sur un nom court, c'est la seule faute admise.** À quatre ou cinq lettres, une autre lettre fait un autre
     *    mot ou un autre sigle : `inns`, `crib`, `dvsa`, `enem`.
     *  - **Sur un nom plus long, la première et la dernière lettre en place, et une lettre du nom répétée
     *    (`correros`, `colisssimo`, `paypall`), une lettre double réduite à une seule (`colisimo`, `bnparibas`,
     *    `postofice`), un `n` pour un `m` (`nubamk`) ou deux lettres voisines inversées (`payapl`, `colsisimo`)** :
     *    ce que l'œil ne voit pas. Balayées contre des dictionnaires des sept langues (environ quinze millions de
     *    formes), ces quatre fautes ne rencontrent que trois formes rares, `correoes`, `correros` et `corroes`. On
     *    reconnaît un mot à ses bords, et changer un bord fait un autre nom : Amélie, Enel X, Unicredito, Sparkassen.
     *    Une autre lettre REMPLACÉE, ou une lettre étrangère au nom, aussi : Lacoste et Laporte contre `laposte` (le
     *    second audit du même jour : une promotion Lacoste affichait le bandeau rouge sans aucun lien raccourci, sa
     *    remise comptant à côté du faux domaine), `imposte` (les impôts, en italien), `papai` (papa, en portugais),
     *    `correas`, `corretos`, `corremos`. [LABELS_TROP_COMMUNS] restent hors de cette règle-ci, pas de la
     *    première.
     *
     * Ce qui est perdu, et c'est assumé (voir l'en-tête : mieux vaut une arnaque ratée qu'un bandeau sur un vrai
     * SMS) : une autre lettre remplacée sans chiffre (`bradezco`, `mercadolivfe`), une lettre retirée qui n'était
     * pas double (`commerzbnk`), deux fautes (`payapll`), un bord touché (`paypa`, `lapost`, `mypaypal`), une autre
     * lettre sur un nom court (`amelli`). Restent vus les chiffres, la concaténation ([porteLeNomOfficiel]) et le
     * nom exact sur un domaine de tête à bas coût. Ce qui peut encore être touché, avec un second indice : un nom
     * propre égal à un nom officiel à `l` pour `i` près (`engle` pour engie, `eister` pour elster, `amell` pour ameli,
     * `royalmall` pour royalmail, déjà signalé avant), et une lettre double réduite qui fait un mot (`coreos` pour
     * correos). Ils sont hors des 328 messages mesurés, et le test les écrit.
     *
     * Les noms officiels de trois lettres restent hors de cette règle : [containsTyposquattedDomain] ne lui passe pas
     * un label sans chiffre de moins de quatre caractères, et c'est voulu — `lci.fr`, la chaîne d'information, est
     * `lcl` à `l` pour `i` près.
     */
    fun estUneFauteSansChiffre(label: String, nomOfficiel: String): Boolean = when {
        label == nomOfficiel -> false
        label.replace('l', 'i') == nomOfficiel.replace('l', 'i') -> true
        nomOfficiel.length <= NOM_COURT || nomOfficiel in LABELS_TROP_COMMUNS -> false
        label.firstOrNull() != nomOfficiel.firstOrNull() || label.lastOrNull() != nomOfficiel.lastOrNull() -> false
        else -> uneLettreDuNomRepetee(label, nomOfficiel) || uneLettreDoubleReduite(label, nomOfficiel) ||
            uneConfusionDeMemeLongueur(label, nomOfficiel)
    }

    /**
     * [label] a la longueur de [nomOfficiel], avec UN `n` à la place d'un `m` ou l'inverse (`nubamk` : une bosse de
     * moins), ou DEUX lettres voisines inversées (`payapl`, `colsisimo` : le mot se lit entier).
     */
    private fun uneConfusionDeMemeLongueur(label: String, nomOfficiel: String): Boolean {
        if (label.length != nomOfficiel.length) return false
        val ecarts = label.indices.filter { label[it] != nomOfficiel[it] }
        return when (ecarts.size) {
            1 -> setOf(label[ecarts[0]], nomOfficiel[ecarts[0]]) == setOf('m', 'n')
            2 -> ecarts[1] == ecarts[0] + 1 && label[ecarts[0]] == nomOfficiel[ecarts[1]] &&
                label[ecarts[1]] == nomOfficiel[ecarts[0]]
            else -> false
        }
    }

    /** [label] est [nomOfficiel] avec UNE lettre de plus, qui est déjà une lettre du nom : `correros`, `paypall`. */
    private fun uneLettreDuNomRepetee(label: String, nomOfficiel: String): Boolean =
        label.length == nomOfficiel.length + 1 &&
            label.indices.any { i -> label[i] in nomOfficiel && label.removeRange(i, i + 1) == nomOfficiel }

    /** [label] est [nomOfficiel] avec UNE lettre double réduite à une seule : `colisimo`, `bnparibas`. */
    private fun uneLettreDoubleReduite(label: String, nomOfficiel: String): Boolean =
        nomOfficiel.length == label.length + 1 &&
            nomOfficiel.indices.any { i ->
                nomOfficiel[i] == nomOfficiel.getOrNull(i + 1) && nomOfficiel.removeRange(i, i + 1) == label
            }

    fun porteLeNomOfficiel(label: String, nomOfficiel: String): Boolean =
        nomOfficiel in CONCATENATION_FIABLE &&
            label.contains('-') &&
            label.split('-').any { it == nomOfficiel }

    /**
     * Distance de Levenshtein bornée — retourne true si la distance entre
     * [a] et [b] est ≤ [maxDistance]. Implémentation early-exit pour O(n)
     * dans le cas commun où les chaînes sont très différentes.
     */
    fun levenshteinAtMost(a: String, b: String, maxDistance: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > maxDistance) return false
        if (a == b) return true
        val n = a.length
        val m = b.length
        if (n == 0) return m <= maxDistance
        if (m == 0) return n <= maxDistance
        val prev = IntArray(m + 1) { it }
        val curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    prev[j] + 1,        // suppression
                    curr[j - 1] + 1,    // insertion
                    prev[j - 1] + cost, // substitution
                )
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            // Early-exit : si la ligne entière dépasse maxDistance, on peut
            // arrêter — la distance finale sera nécessairement supérieure.
            if (rowMin > maxDistance) return false
            for (k in 0..m) prev[k] = curr[k]
        }
        return prev[m] <= maxDistance
    }
}

/**
 * Verdict du détecteur. [score] = nombre d'heuristiques positives.
 * [shouldWarn] indique si le score atteint le seuil de bandeau UI.
 */
data class SmishingVerdict(
    val score: Int,
    val reasons: List<SmishingReason>,
    val threshold: Int,
) {
    val shouldWarn: Boolean get() = score >= threshold
}

/**
 * Raisons individuelles affichables côté UI. L'UI mappe chaque [SmishingReason]
 * vers une string ressource localisée FR/EN dans le bandeau "Pourquoi ?".
 */
enum class SmishingReason {
    UrlShortener,
    UrgencyKeyword,
    PremiumNumber,
    TyposquattedDomain,
}
