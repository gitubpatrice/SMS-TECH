package com.filestech.sms.domain.smishing

/**
 * 2026-12-01 — qui envoie le message, du point de vue de [SmishingDetector] (décision de Patrice, « avec l'entre-deux »
 * pour les contacts).
 *
 * Le type est lu sur l'ADRESSE technique du SMS, jamais sur un nom affiché, et il ne sert qu'à une chose : décider si
 * les mots de PROMOTION (« dernière chance », « vos points expirent ») comptent comme une urgence. Les mots de menace,
 * les faux domaines et les numéros surtaxés comptent toujours, quel que soit l'expéditeur — un nom d'expéditeur peut
 * être usurpé, et le SMS n'authentifie rien.
 */
enum class Expediteur {
    /** Un numéro ordinaire de huit chiffres ou plus : une personne, ou la ferme de cartes SIM d'une campagne d'arnaque. */
    NUMERO,

    /**
     * Un numéro court (six chiffres au plus, sans indicatif) ou un nom d'expéditeur (« LIVELO », « CLARO ») : un
     * émetteur commercial, en apparence — un nom s'usurpe, un numéro court se loue.
     */
    COMMERCIAL,

    /** Un expéditeur enregistré dans les contacts. */
    CONTACT,

    /**
     * Rien ne permet de trancher (adresse absente, sept chiffres, adresse e-mail, adresse d'un MMS importé
     * « …/TYPE=PLMN », forme inattendue) : le détecteur fait comme avant.
     */
    INCONNU,
    ;

    companion object {
        /** Un numéro court a six chiffres au plus (cinq en France et au Brésil, cinq ou six au Royaume-Uni). */
        private const val CHIFFRES_D_UN_NUMERO_COURT = 6

        /**
         * Un nom d'expéditeur tient en onze caractères : c'est la taille d'une adresse alphanumérique dans un SMS
         * (3GPP TS 23.040, adresse de l'émetteur en alphabet 7 bits). Plus long, ce n'est pas un nom.
         */
        private const val CARACTERES_D_UN_NOM = 11

        /** Ce qu'un nom d'expéditeur peut contenir en plus des lettres et des chiffres (« SFR 123 », « La-Poste »). */
        private const val PONCTUATION_D_UN_NOM = " .-_&'!"

        /**
         * Le type de l'expéditeur d'après l'adresse technique du message. [estUnContact] l'emporte : c'est ce que
         * l'utilisateur sait de lui. Un numéro ordinaire suit la même règle que l'avertissement « nouveau numéro »
         * ([NouveauNumero.estUnNumeroDeTelephone]) : une seule définition dans l'application. Les caractères invisibles
         * (marque de sens U+200E qu'ajoutent certains fournisseurs) sont retirés d'abord.
         */
        fun de(adresse: String?, estUnContact: Boolean): Expediteur {
            if (estUnContact) return CONTACT
            val brut = adresse.orEmpty().filterNot { it.category == CharCategory.FORMAT }.trim()
            return when {
                brut.isEmpty() -> INCONNU
                brut.any { it.isLetter() } -> if (estUnNom(brut)) COMMERCIAL else INCONNU
                NouveauNumero.estUnNumeroDeTelephone(brut) -> NUMERO
                !brut.all { it.isDigit() || it in Signalement33700.SEPARATEURS } -> INCONNU
                '+' in brut -> INCONNU
                brut.count { it.isDigit() } in 1..CHIFFRES_D_UN_NUMERO_COURT -> COMMERCIAL
                else -> INCONNU
            }
        }

        private fun estUnNom(brut: String) =
            brut.length <= CARACTERES_D_UN_NOM && brut.all { it.isLetterOrDigit() || it in PONCTUATION_D_UN_NOM }
    }
}
