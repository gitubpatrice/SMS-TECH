package com.filestech.sms.domain.adresse

/**
 * Les mots dont [AdressesPostales] a besoin, pour les pays des langues de l'application. Tous sont PLIÉS (cf.
 * [plier]) : sans accents, sans points, en minuscules.
 */
internal object VocabulaireDAdresse {

    private fun mots(texte: String): Set<String> = texte.trim().split(Regex("[ \n]+")).toSet()

    private fun lignes(texte: String): Set<String> =
        texte.split(',').map { it.trim().replace('\n', ' ') }.filter { it.isNotEmpty() }.toSet()

    // Partout dans ce fichier, un mot « courant » dit aussi autre chose qu'une voie (« Blood Drive », « 1 place »,
    // « Spring 2027 », « via PayPal ») : il ne fait une adresse qu'avec un CODE POSTAL. Un mot « franc » se contente
    // d'un État ou d'une grande ville (audit adverse du 2027-01-02 : la ville seule était le défaut commun).

    /** Type de voie écrit APRÈS le nom, franc : « 123 Main Street ». */
    val TYPES_APRES_NOM: Set<String> = mots(
        """
        street st avenue ave av boulevard blvd road rd drive dr lane ln court ct way terrace circle cir parkway pkwy
        highway hwy trail trl alley aly turnpike tpke expressway expy crescent cres broadway
        """,
    )

    /** Le même, courant. */
    val TYPES_APRES_NOM_COURANTS: Set<String> = mots(
        """
        run walk row loop square sq place pl plaza plz crossing xing cove point pointe ridge path close mews wharf
        gardens grove pike bend bnd hollow trace trce landing lndg view hill hills glen center ctr centre gate park
        green parade rise embankment ter
        """,
    )

    /** Devant « Drive » ou « Court », ils font un événement ou un tribunal : « Blood Drive », « Municipal Court ». */
    val NOMS_DEVENEMENT: Set<String> = mots(
        "blood toy food coat book clothing test home municipal superior crown supreme district small circuit tennis " +
            "wheel hard flash pledge membership registration one two each claims probate county traffic federal",
    )

    /** Écrits en entier, ce sont aussi des noms : « 1 Adult One Way, Dallas, TX », « 2 TB Hard Drive, Austin, TX ». */
    val TYPES_A_GRAND_NUMERO: Set<String> = mots("drive way court circle")

    /** « 5500 US-290 », « 13000 I-35 » ; mais « 2018 F-150, Dallas, TX » est une voiture. */
    val PREFIXES_DE_ROUTE_COLLES: Set<String> = mots("us i ih sr cr fm rm rr")

    /** Type de voie suivi d'un numéro : « 1234 Highway 50 », « 500 FM 1960 » ; ou d'une lettre : « 350 Avenue B ». */
    val VOIES_NUMEROTEES: Set<String> = mots("highway hwy route rte road rd fm rm rr ih interstate avenue ave")
    val VOIES_A_LETTRE: Set<String> = mots("avenue ave")

    val ORIENTATIONS: Set<String> =
        mots("n s e w ne nw se sw north south east west northeast northwest southeast southwest")

    /** « Apt 4B », « Suite 200 ». */
    val LOGEMENTS: Set<String> = mots(
        "apt apartment suite ste unit floor fl room rm bldg building flat lot space spc ph penthouse trailer trlr",
    )

    /** Type de voie écrit juste après le numéro, qui ne veut rien dire d'autre : « 12 rue des Lilas ». */
    val TYPES_FRANCS: Set<String> = mots(
        "rue avenue av ave boulevard bd blvd bld impasse imp allee allees chemin faubourg fg ruelle chaussee quai " +
            "route rte boul",
    )

    /** Les mêmes, courants : code postal ET ville. */
    val TYPES_COURANTS: Set<String> = mots(
        """
        place pl ch square sq cours crs passage sentier esplanade promenade rond-point lotissement residence hameau
        cite voie montee venelle parvis all chem
        """,
    )

    /** Noms de voie espagnols des États-Unis : « 123 Camino Real, San Diego, CA 92101 ». */
    val TYPES_HISPANIQUES: Set<String> = mots("camino avenida calle via paseo")

    /** Type de voie suivi du nom, PUIS du numéro, franc : « Viale Monza 12 », « Calle Mayor, 5 », « ul. Długa 5 ». */
    val TYPES_AVANT_NOM: Set<String> = mots(
        """
        viale vle piazza pza pzza piazzale ple vicolo lungomare lungotevere
        calle avenida avda avd av paseo carrer avinguda passeig
        rua travessa alameda praca pca rodovia
        ulica ul aleja aleje plac
        rue avenue boulevard chaussee quai impasse
        """,
    )

    /** Le même, courant. « via » y est, sauf « Via » avec sa capitale et « in via ». */
    val TYPES_AVANT_NOM_COURANTS: Set<String> = mots(
        """
        via corso cso largo strada contrada salita borgo galleria
        cl plaza plza carretera ctra camino ronda rda travesia glorieta rambla callejon cuesta pasaje gran pg
        rod estrada ladeira beco
        osiedle rondo bulwar
        bd place chemin route allee
        """,
    )

    /** Ceux qui ne comptent qu'avec leur point (« al. Jana Pawła II »), et ceux qui demandent encore le code. */
    val TYPES_POINTES: Set<String> = mots("c r al os pl tv")
    val TYPES_POINTES_COURANTS: Set<String> = mots("c r os")

    /** Fin d'un nom de voie allemand ou néerlandais d'un seul tenant, franche : « Hauptstraße », « Kerkstraat ». */
    val FINS_ALLEMANDES: Set<String> = mots("strasse str allee gasse damm ufer chaussee")
    val FINS_NEERLANDAISES: Set<String> =
        mots("straat laan plein gracht kade dijk singel steeg dreef burgwal plantsoen")

    /** Les mêmes, courantes : « Spring », « Bahnsteig », « Arbeitsplatz ». */
    val FINS_COURANTES: Set<String> = mots("weg platz ring steig baan")

    /** Écrits à part : « Kölner Straße 12 », « Potsdamer Platz 1 ». */
    val VOIES_A_PART: Set<String> = mots("strasse str allee gasse damm ufer chaussee weg platz ring")

    /** Des mots qui finissent comme une voie, et qu'un code postal peut suivre. */
    val FAUSSES_VOIES: Set<String> = mots(
        """
        parkplatz sitzplatz stellplatz arbeitsplatz spielplatz stehplatz liegeplatz umweg heimweg ausweg ruckweg hinweg
        bahnsteig bussteig semestr arkade dekade blockade snelweg terugweg heenweg onderweg
        """,
    )

    /** Finissent comme une voie franche, mais la ville seule n'en fait pas une adresse. */
    val VOIES_ENTIERES_COURANTES: Set<String> = mots(
        """
        bundesstrasse landstrasse kreisstrasse waschstrasse impfstrasse einbahnstrasse sackgasse rettungsgasse milaan
        magistraat
        """,
    )

    /** Ce qui précède un nom de voie allemand ou néerlandais et en fait partie : « Nieuwe Kerkstraat ». */
    val EPITHETES: Set<String> = mots(
        """
        alte alter neue neuer grosse grosser kleine kleiner obere oberer untere unterer lange langer kurze kurzer
        aussere innere hohe hoher
        nieuwe oude korte grote eerste tweede derde vierde vijfde 1e 2e 3e 4e 5e
        """,
    )

    /** Particules : permises en minuscules dans un nom de voie ou de ville. */
    val PARTICULES: Set<String> = mots(
        """
        de del della delle dei degli di da do das dos du des la las los el les le lo van von den der den ten ter am
        an im aan sur sous en les nad ks gen sw the of and
        """,
    )

    /** Entre les deux mots d'une ville : « Frankfurt am Main », « Ivry sur Seine ». */
    val LIAISONS_DE_VILLE: Set<String> = mots("am an im bei der den aan sur sous en de del di da do nad les ob upon on")

    /** Un premier mot de ville qui en appelle un autre : « Saint Denis », « New York ». */
    val DEBUTS_DE_VILLE: Set<String> = mots(
        """
        saint sainte st ste san santa santo sao sankt new los las le la les den bad ciudad porto belo rio ribeirao
        nowy nowa nowe villeneuve mont fort castel reggio el l'hospitalet sesto campo joao zielona jelenia gorzow
        boulogne maisons issy cesson
        """,
    )

    /** « Bâtiment B », « scala A », « piso 2 » : entre le numéro et le code postal. */
    val COMPLEMENTS: Set<String> = mots(
        """
        bat batiment apt appt app appartement etage esc escalier residence porte bp cs hall
        int interno scala piano
        piso puerta bajo planta local portal escalera
        apto apartamento sala bloco andar casa conjunto cj loja
        m mieszkanie lok lokal
        hs ii iii
        """,
    )

    val RANGS: Set<String> = mots("bis ter quater")

    val MARQUES_DE_NUMERO: Set<String> = mots("n nr no n° nº num numero")

    /** « à Paris », « in Berlin », « w Warszawie » : devant une ville connue. */
    val DEVANT_VILLE: Set<String> = mots("a in en em te w")

    /** Un nombre suivi d'un de ces mots compte ou mesure quelque chose : ce n'est pas un code postal. */
    val MESURES: Set<String> = mots(
        """
        euro euros eur dollar dollars usd bucks pounds gbp reais zl zloty zlotych pln chf francs
        people person persons personnes personne guests gens personen leute mensen persone personas pessoas osob
        min mins minute minutes minuten minuti minutos minuut minut h hr hrs hour hours heure heures uhr uur ore horas
        godz godzin am pm
        km kms kg miles mile metres metros meter meters feet ft sqft m2 steps points punkte punti puntos pontos items
        pieces stuck views followers inhabitants habitants abitanti habitantes habitants einwohner besucher zuschauer
        teilnehmer inwoners
        """,
    )

    /** Des mots qu'un nom de voie ou de ville ne contient pas : la phrase a repris. */
    val MOTS_DE_PHRASE: Set<String> = MESURES + mots(
        """
        i you he she we they is are was were be been at on to for with or my your his our their this that it its
        have has had need call text meet see order code pin ref reference invoice ticket tickets number please thanks
        thank hi hello hey tomorrow today tonight yes ok from in when where what will can come bring then there here if
        so but not just about around between before after until behind near next beside across opposite leaving heading
        bus thru free
        commande colis merci bonjour salut bisous rdv pour avec je tu il elle on nous vous ils elles puis vais suis est
        ou vers chez demain ce cette montant facture digicode interphone sonnez
        ordine codice grazie ciao domani fattura pedido codigo gracias hola manana factura obrigado obrigada ola amanha
        falar chama com
        bestellung rechnung danke hallo morgen bitte und bestelling factuur bedankt zamowienie kod dziekuje jutro
        warmmiete kaltmiete kaution einlass
        """,
    )

    val JOURS: Set<String> = mots(
        """
        mon monday tue tues tuesday wed wednesday thu thur thurs thursday fri friday sat saturday sun sunday
        lundi mardi mercredi jeudi vendredi samedi dimanche
        montag dienstag mittwoch donnerstag freitag samstag sonntag
        lunedi martedi mercoledi giovedi venerdi sabato domenica
        lunes martes miercoles jueves viernes sabado domingo
        segunda terca quarta quinta sexta
        maandag dinsdag woensdag donderdag vrijdag zaterdag zondag
        poniedzialek wtorek sroda czwartek piatek sobota niedziela
        """,
    )

    val MOIS: Set<String> = mots(
        """
        jan january feb february mar march apr april may jun june jul july aug august sep sept september oct october
        nov november dec december
        janvier fevrier mars avril mai juin juillet aout septembre octobre novembre decembre
        januar februar marz juni juli oktober dezember
        gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre dicembre
        enero febrero abril mayo junio julio septiembre octubre noviembre diciembre
        janeiro fevereiro marco maio junho julho setembro outubro novembro dezembro
        januari februari maart mei augustus
        stycznia lutego marca kwietnia maja czerwca lipca sierpnia wrzesnia pazdziernika listopada grudnia
        """,
    )

    /** Devant un nombre, ils en font un jour : « le 12 », « el 12 », « dia 12 ». */
    val ARTICLES_DE_DATE: Set<String> = mots("le el il dia day den")

    /** Devant un nombre, ils disent ce qu'il compte : « Bus 73 », « Exit 15 », « Courtroom 5 ». */
    val PORTEURS_DE_NOMBRE: Set<String> = mots(
        """
        bus line ligne linie linea lijn linia route tram tramway metro rer ter tgv train zug treno tren trem trein
        pociag vol flight gate exit sortie sec section seat seats row courtroom room ward table booth game match track
        platform voie quai salle sala place places code codice codigo kod gleis aisle stop entree porte cta
        mile mm zone pier spot lot suite apt unit station phase top div case doors show etape arret halte
        dept department precinct chapter chapitre kapitel season saison episode terminal trail driver tome page need
        """,
    )

    /** « du 10 au 24 rue Nationale » : le second nombre d'un intervalle. */
    val INTERVALLES: Set<String> = mots("au a to al bis tot do")
    val JUSQU_A: Set<String> = mots("jusqu'au jusqu'a")

    /** « Via Satispay 20, Roma » : le moyen, pas la rue. */
    val CANAUX: Set<String> = mots(
        """
        satispay paypal bizum pix sms mms whatsapp telegram signal email mail zoom teams skype blik lydia venmo zelle
        tikkie revolut wero sedex correios bancomat iban dhl ups
        """,
    )

    /** « in via Roma 12 » : la rue, pas le moyen (« via PayPal »). */
    val DEVANT_VIA: Set<String> = mots("in di da presso")

    /** Après une ville sans code postal, la phrase peut reprendre par ces mots ; sinon, « Nice » est un adjectif. */
    val APRES_VILLE: Set<String> = mots(
        """
        at by around near on tonight tomorrow now please pls plz asap thanks for
        a vers demain ce pour stp svp merci
        um ab heute morgen gegen bitte alle ore domani stasera per las hoy manana para as hoje amanha om vanavond o
        jutro dzis
        """,
    )

    val PAYS: Set<String> = lignes(
        "usa, us, united states, uk, united kingdom, canada, france, deutschland, germany, italia, italy, espana, " +
            "spain, brasil, brazil, portugal, nederland, netherlands, polska, poland, belgique, belgie, suisse, " +
            "schweiz, svizzera, osterreich, austria, switzerland, belgium",
    )

    /** Après ces mots, un point n'achève pas la phrase. */
    val ABREGES: Set<String> = mots(
        """
        st ste ave av blvd bd bld rd dr ln ct pl ter cir pkwy hwy sq trl plz cres aly rte apt fl rm bldg jr sr mt ft ne
        nw se sw
        imp bat appt esc fg res ch gal gen all chem boul pg rda
        ul al os ks sw lok
        avda avd pza plza ctra cl dra num nr no
        tv rod pca apto cj
        vle cso pzza ple int
        """,
    )

    /**
     * Les États des États-Unis : leur code, et le premier chiffre de leurs codes postaux — un nombre de cinq chiffres
     * qui suit un code d'État sans s'accorder avec lui n'est pas un code postal.
     */
    val ETATS: Map<String, String> = mapOf(
        "al" to "3", "ak" to "9", "az" to "8", "ar" to "7", "ca" to "9", "co" to "8", "ct" to "0", "de" to "1",
        "dc" to "2", "fl" to "3", "ga" to "3", "hi" to "9", "id" to "8", "il" to "6", "in" to "4", "ia" to "5",
        "ks" to "6", "ky" to "4", "la" to "7", "me" to "0", "md" to "2", "ma" to "0", "mi" to "4", "mn" to "5",
        "ms" to "3", "mo" to "6", "mt" to "5", "ne" to "6", "nv" to "8", "nh" to "0", "nj" to "0", "nm" to "8",
        "ny" to "1", "nc" to "2", "nd" to "5", "oh" to "4", "ok" to "7", "or" to "9", "pa" to "1", "pr" to "0",
        "ri" to "0", "sc" to "2", "sd" to "5", "tn" to "3", "tx" to "7", "ut" to "8", "vt" to "0", "va" to "2",
        "wa" to "9", "wv" to "2", "wi" to "5", "wy" to "8",
    )

    /**
     * Ceux qui sont aussi un mot, un prénom ou un titre : « Bob OR Jim », « CALL ME », « Jane Doe, MD », « Virginia ».
     * Sans code postal, il leur faut une ville connue ([VILLES_ANGLAISES], [VILLES_AVEC_ETAT]).
     */
    val ETATS_MOTS: Set<String> = mots("al co ct dc de hi id in la ma md me mo oh ok or pa on nb pe georgia virginia")

    val NOMS_DETATS: Map<String, String> = mapOf(
        "alabama" to "al", "alaska" to "ak", "arizona" to "az", "arkansas" to "ar", "california" to "ca",
        "colorado" to "co", "connecticut" to "ct", "delaware" to "de", "florida" to "fl", "georgia" to "ga",
        "hawaii" to "hi", "idaho" to "id", "illinois" to "il", "indiana" to "in", "iowa" to "ia", "kansas" to "ks",
        "kentucky" to "ky", "louisiana" to "la", "maine" to "me", "maryland" to "md", "massachusetts" to "ma",
        "michigan" to "mi", "minnesota" to "mn", "mississippi" to "ms", "missouri" to "mo", "montana" to "mt",
        "nebraska" to "ne", "nevada" to "nv", "new hampshire" to "nh", "new jersey" to "nj", "new mexico" to "nm",
        "new york" to "ny", "north carolina" to "nc", "north dakota" to "nd", "ohio" to "oh", "oklahoma" to "ok",
        "oregon" to "or", "pennsylvania" to "pa", "rhode island" to "ri", "south carolina" to "sc",
        "south dakota" to "sd", "tennessee" to "tn", "texas" to "tx", "utah" to "ut", "vermont" to "vt",
        "virginia" to "va", "washington" to "wa", "west virginia" to "wv", "wisconsin" to "wi", "wyoming" to "wy",
    )

    val PROVINCES: Set<String> = mots("ab bc mb nb nl ns nt nu on pe qc sk yt")

    val NOMS_DE_PROVINCES: Set<String> =
        lignes("ontario, quebec, british columbia, alberta, manitoba, saskatchewan, nova scotia, new brunswick")

    val ETATS_DU_BRESIL: Set<String> =
        mots("ac al ap am ba ce df es go ma mt ms mg pa pb pr pe pi rj rn rs ro rr sc sp se to")

    /**
     * Les grandes villes, reconnues sans code postal. N'y figurent pas celles dont le nom est aussi un prénom ou un
     * mot courant (Charlotte, Nancy, Nice, Essen, Reading, Bath, Mobile, Tours, Zug) : « 12 rue des Lilas, Nancy »
     * pourrait être signé. Les anglaises ne valent qu'après une voie anglaise : « Spring 2027, London » n'en est pas
     * une.
     */
    val VILLES_ANGLAISES: Set<String> = lignes(
        """
        new york, new york city, nyc, ft worth, brooklyn,
        manhattan, los angeles, chicago, houston, philadelphia, san antonio,
        san diego, dallas, san jose, austin, jacksonville, fort worth, columbus, indianapolis, san francisco, seattle,
        denver, boston, nashville, detroit, oklahoma city, portland, las vegas, memphis, louisville, baltimore,
        milwaukee, albuquerque, tucson, fresno, sacramento, kansas city, atlanta, omaha, colorado springs, raleigh,
        miami, oakland, minneapolis, tulsa, tampa, new orleans, cleveland, honolulu, pittsburgh, cincinnati, st louis,
        orlando, salt lake city, washington, washington dc,
        toronto, montreal, vancouver, calgary, ottawa, edmonton, winnipeg, quebec,
        london, birmingham, manchester, liverpool, leeds, sheffield, bristol, glasgow, edinburgh, cardiff, belfast,
        leicester, nottingham, newcastle, brighton, oxford, cambridge, dublin
        """,
    )

    /** Des villes que leur État suit : « 123 main st plano tx », « Norman, OK », « Bethesda, MD ». */
    val VILLES_AVEC_ETAT: Set<String> = VILLES_ANGLAISES + lignes(
        """
        arlington, plano, irving, frisco, mckinney, garland, el paso, corpus christi, lubbock, laredo, round rock,
        waco, denton, lewisville, sugar land, katy, pflugerville, georgetown, galveston, amarillo, mckinney,
        long beach, anaheim, santa ana, riverside, irvine, pasadena, glendale, burbank, bakersfield, stockton, berkeley,
        palo alto, sunnyvale, santa clara, fremont, hayward, santa monica, san bernardino, chula vista, santa barbara,
        phoenix, mesa, chandler, scottsdale, gilbert, tempe, peoria, flagstaff, henderson, reno,
        tacoma, spokane, bellevue, everett, olympia, eugene, salem, gresham, hillsboro, beaverton, bend, medford,
        aurora, boulder, fort collins, lakewood, thornton, pueblo, greeley, longmont, arvada, boise, meridian, nampa,
        fort lauderdale, hialeah, st petersburg, tallahassee, hollywood, gainesville, naples, sarasota, clearwater,
        savannah, augusta, macon, athens, marietta, roswell, alpharetta, charlotte, durham, greensboro, winston-salem,
        cary, asheville, charleston, columbia, greenville, virginia beach, norfolk, richmond, chesapeake, alexandria,
        bethesda, rockville, silver spring, annapolis, frederick, gaithersburg, columbia, germantown,
        buffalo, rochester, syracuse, albany, yonkers, queens, bronx, staten island, newark, jersey city, paterson,
        hoboken, trenton, princeton, hartford, new haven, stamford, bridgeport, waterbury, norwalk, danbury,
        cambridge, worcester, springfield, lowell, quincy, newton, somerville, framingham, providence, manchester,
        nashua, portland, bangor, burlington, pittsburgh, allentown, erie, scranton, lancaster, harrisburg, reading,
        bethlehem, york, akron, toledo, dayton, canton, youngstown, dublin, parma,
        ann arbor, grand rapids, lansing, flint, dearborn, warren, fort wayne, evansville, south bend, bloomington,
        carmel, fishers, naperville, rockford, joliet, evanston, peoria, madison, green bay, kenosha, racine,
        st paul, saint paul, duluth, saint louis, springfield, independence, columbia, wichita, overland park, topeka,
        lawrence, lincoln, des moines, cedar rapids, iowa city, davenport, sioux falls, fargo, bismarck,
        norman, edmond, broken arrow, lawton, stillwater, little rock, fayetteville, baton rouge, shreveport,
        lafayette, metairie, jackson, biloxi, knoxville, chattanooga, franklin, murfreesboro, lexington,
        huntsville, mobile, montgomery, tuscaloosa, hoover, auburn, hilo, kailua, santa fe, provo, ogden, orem,
        mississauga, brampton, hamilton, markham, vaughan, kitchener, london, windsor, oshawa, barrie, guelph, kingston,
        surrey, burnaby, victoria, moncton, fredericton, saint john, charlottetown
        """,
    )

    /** Les autres : elles ne valent pas après une voie anglaise. */
    val VILLES: Set<String> = lignes(
        """
        montreal, quebec,
        paris, marseille, lyon, toulouse, nice, tours, nantes, montpellier, strasbourg, bordeaux, lille, rennes, reims,
        toulon, saint-etienne, saint etienne, le havre, grenoble, dijon, angers, nimes, clermont-ferrand,
        clermont ferrand, le mans, brest, limoges, amiens, annecy, perpignan, metz, besancon, orleans, rouen, mulhouse,
        caen, avignon, poitiers, versailles, pau, la rochelle, villeurbanne, montreuil, boulogne-billancourt,
        boulogne billancourt, saint-denis, argenteuil, aix-en-provence, aix en provence, roubaix, tourcoing, nanterre,
        creteil, antibes, cannes, colmar, troyes, chambery, valence, bayonne, dunkerque, calais, beziers,
        bruxelles, brussel, liege, namur, charleroi, antwerpen, anvers, gent, gand, brugge, leuven, geneve, lausanne,
        zurich, basel, bern, luzern, lugano, winterthur, luxembourg, vevey, montreux, fribourg, neuchatel, sion, bienne,
        biel, st gallen, thun, chur, zermatt, davos, mechelen, aalst, hasselt, kortrijk, oostende, mons, tournai,
        mouscron, verviers, klagenfurt, villach, wels, st polten, dornbirn,
        berlin, hamburg, munchen, koln, frankfurt, frankfurt am main, stuttgart, dusseldorf, leipzig, dortmund,
        bremen, dresden, hannover, nurnberg, duisburg, bochum, wuppertal, bielefeld, bonn, munster, mannheim,
        karlsruhe, augsburg, wiesbaden, monchengladbach, aachen, braunschweig, kiel, chemnitz, freiburg, mainz, erfurt,
        rostock, kassel, potsdam, magdeburg, oldenburg, osnabruck, heidelberg, darmstadt, regensburg, wurzburg, ulm,
        heilbronn, ingolstadt, wolfsburg, gottingen, trier, jena, saarbrucken, krefeld, oberhausen, lubeck, solingen,
        wien, graz, linz, salzburg, innsbruck,
        roma, milano, napoli, torino, palermo, genova, bologna, firenze, bari, catania, venezia, verona, messina,
        padova, trieste, brescia, parma, modena, reggio emilia, reggio calabria, perugia, livorno, cagliari, rimini,
        monza, bergamo, ravenna, pisa, lucca, salerno, trento, udine, varese, ferrara, piacenza, vicenza, treviso,
        foggia, lecce, pescara, ancona,
        madrid, barcelona, sevilla, zaragoza, malaga, murcia, palma, palma de mallorca, las palmas, bilbao, alicante,
        cordoba, valladolid, vigo, gijon, a coruna, la coruna, granada, oviedo, pamplona, almeria, san sebastian,
        santander, salamanca, getafe, leganes, mostoles, alcala de henares, badalona, sabadell, terrassa, elche,
        cartagena, burgos, albacete, logrono, badajoz, huelva, tarragona, cadiz, lleida, marbella,
        sao paulo, rio de janeiro, brasilia, fortaleza, belo horizonte, manaus, curitiba, recife, goiania, belem,
        porto alegre, guarulhos, campinas, sao luis, maceio, campo grande, teresina, joao pessoa, florianopolis,
        uberlandia, ribeirao preto, santos, niteroi, osasco, sorocaba, londrina, joinville,
        cuiaba, aracaju, lisboa, porto, braga, coimbra,
        amsterdam, rotterdam, den haag, utrecht, eindhoven, groningen, tilburg, almere, breda, nijmegen, apeldoorn,
        haarlem, arnhem, enschede, amersfoort, zwolle, leiden, maastricht, delft,
        dordrecht, zoetermeer, leeuwarden, hilversum, deventer, alkmaar, zeist,
        warszawa, krakow, lodz, wroclaw, poznan, gdansk, szczecin, bydgoszcz, lublin, bialystok, katowice, gdynia,
        czestochowa, radom, torun, sosnowiec, kielce, rzeszow, gliwice, zabrze, olsztyn, bielsko-biala, opole
        """,
    )
}
