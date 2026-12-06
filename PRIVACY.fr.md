# Politique de confidentialité — SMS Tech

_Dernière mise à jour : 5 décembre 2026_ · 🇬🇧 [English](PRIVACY.md) · 🇩🇪 [Deutsch](PRIVACY.de.md) · 🇮🇹 [Italiano](PRIVACY.it.md) · 🇪🇸 [Español](PRIVACY.es.md)

> **Versions de référence.** Les versions française et anglaise de cette politique font foi. Les
> traductions allemande, italienne et espagnole sont fournies à titre d'information ; en cas de
> divergence, ce sont les versions française et anglaise qui prévalent.

SMS Tech (`com.filestech.sms`) fait partie de la suite **Files Tech**, éditée par **Patrice
Haltaya**. Voir aussi les [conditions d'utilisation](TERMS.fr.md).

## Ce que nous collectons

**Rien.** SMS Tech ne collecte ni n'agrège aucune donnée personnelle, et n'envoie rien au
développeur. Un message ne quitte votre téléphone que si vous l'envoyez, ou par une fonction que
vous avez activée ou confirmée : les fonctions d'urgence et le signalement au 33700, décrits
ci-dessous.

Aucun SDK d'analytique, aucun rapporteur de crash, aucun endpoint de télémétrie, aucun identifiant
publicitaire, aucune bibliothèque de fingerprinting. Le binaire ne contient aucun code de pistage
tiers.

## Ce qui reste sur votre appareil

- Vos SMS et MMS, dans une base Room chiffrée (SQLCipher) protégée par une clé enrobée par
  l'AndroidKeyStore.
- Les métadonnées de conversation (brouillons, épinglage, archivage, coffre-fort, préférences par
  conversation).
- Les réglages, dans Android DataStore Preferences.
- Un hash salé PBKDF2-HMAC-SHA512 de votre code PIN (le PIN n'est jamais stocké en clair).
- Les pièces jointes MMS éventuelles, dans `<files>/mms_attachments/`.
- Les éventuels PDF de conversation générés localement, dans `<files>/exports/`.
- Si vous les configurez, vos contacts d'urgence et les réglages du mode urgence et du Safety call.

Comme toute application de SMS par défaut, SMS Tech écrit aussi vos messages dans la messagerie
système d'Android, qui les conserve indépendamment de l'application.

La sauvegarde Android système est **désactivée** : ces données ne partent ni sur Google Drive ni
lors d'un transfert d'appareil sans votre accord explicite.

## Réseau

SMS Tech n'émet aucune requête réseau. Depuis la 1.28.13, elle ne détient même plus la permission
`INTERNET` : son processus ne peut ouvrir aucune connexion réseau. Les MMS sont acheminés par le
service MMS d'Android, qui contacte le MMSC de votre opérateur lorsque vous en envoyez ou en recevez
un. Aucune vérification de mise à jour, aucune configuration distante, aucun ping analytique.

Les messages que vous envoyez passent par le réseau de votre opérateur, comme avec toute application
de SMS. Le développeur ne les reçoit jamais.

## Fonctions d'urgence (inactives tant que vous ne les activez pas)

- **Mode urgence.** Quand vous maintenez le bouton d'urgence trois secondes, SMS Tech envoie un SMS
  aux contacts d'urgence que **vous** avez choisis. Si vous avez accordé la permission de
  localisation, exacte ou approximative, et laissé « inclure ma position » (activé par défaut dans
  ce mode), l'application demande à Android **une** position à cet instant : elle reprend une
  position datant de moins de cinq minutes si Android en a une, sinon elle attend un nouveau relevé
  pendant huit secondes au plus, et à défaut reprend la dernière position connue si elle date de
  moins de trente minutes. Aucun suivi en arrière-plan ni continu. La position est ajoutée au SMS
  sous forme de lien `https://maps.google.com/?q=…` ; quand elle n'est qu'approximative, Android la
  décale d'environ deux kilomètres et le SMS l'indique par « (+/-N km) » après le lien. Si un contact
  ouvre ce lien, c'est son navigateur qui contacte Google Maps ; l'application, elle, n'envoie rien
  à Google. Si la position est refusée ou indisponible, le SMS le dit et part sans coordonnées.
- **Safety call.** Si vous n'utilisez pas l'application avant le délai que vous avez fixé, SMS Tech
  envoie un SMS de vérification aux mêmes contacts. Il ne contient aucune position.
- **Appel d'urgence.** Les tuiles d'appel de l'écran Urgence proposent les numéros d'urgence du pays
  où votre téléphone est enregistré sur le réseau (le 112 figure toujours). Une tuile ouvre le
  composeur pré-rempli, qui ne demande aucune permission : Android ne laisse que l'app Téléphone
  appeler directement un numéro d'urgence. La permission d'appel (`CALL_PHONE`) n'est demandée que
  par « Appeler un proche », qui appelle alors directement votre contact Safety call ; si vous la
  refusez, le composeur s'ouvre à la place. Le raccourci de l'écran verrouillé ouvre toujours le
  composeur.
- Aucune de ces fonctions ne s'exécute dans la session leurre ouverte par le code panique.
- Ces messages sont des SMS ordinaires : votre opérateur peut les facturer selon votre forfait.

## Signalement d'un SMS d'arnaque au 33700 (France)

Le 33700 est le service des opérateurs mobiles français contre les SMS indésirables. Sur un SMS reçu
sur une carte SIM française (outre-mer compris), le menu ⋮ du message et la fenêtre « Pourquoi cet
avertissement ? » du bandeau « Possiblement frauduleux » proposent **Signaler au 33700**. Rien ne
part tout seul :

- Une confirmation dit d'abord ce qui va partir. Ce n'est qu'après votre confirmation que SMS Tech
  envoie le texte de ce SMS au 33700, par la carte SIM qui l'a reçu (par la SIM des SMS d'Android si
  elle n'est pas connue), sans votre signature.
- Le 33700 demande ensuite le numéro de l'expéditeur, puis la date et l'heure de réception du
  message. SMS Tech prépare ces trois réponses au-dessus de la zone de saisie ; chacune ne part que
  si vous la touchez et l'envoyez vous-même. Les réponses préparées ne sont gardées qu'en mémoire,
  jamais écrites sur le téléphone, et disparaissent après « Terminé », au bout de 24 heures, ou si
  Android arrête l'application.
- Le signalement et les réponses sont des SMS ordinaires : ils passent par le réseau de votre
  opérateur jusqu'au 33700, qui les traite selon les conditions des opérateurs. Le développeur ne
  les reçoit jamais. La conversation avec le 33700 reste dans SMS Tech comme les autres, et vous
  pouvez la supprimer.
- Selon la CNIL, le 33700 est gratuit chez Bouygues Telecom, Orange et SFR ; chez les autres
  opérateurs, chaque SMS peut être facturé comme un SMS ordinaire. Hors de France métropolitaine,
  Android peut d'abord demander s'il faut envoyer vers un numéro court susceptible d'être payant.
- Non proposé dans le coffre, dans la session leurre, ni pour un MMS ou un message que vous avez
  envoyé.

## Permissions

Voir [PERMISSIONS.md](PERMISSIONS.md) pour la justification de chaque permission.

## Vos droits

Le développeur ne reçoit aucune donnée personnelle de l'application : il n'y a rien à consulter,
rectifier ou supprimer de son côté. Un signalement que vous avez envoyé au 33700 est conservé par ce
service, selon les conditions des opérateurs. Pour effacer vos données dans SMS Tech : désinstallez
l'application (Android purge ses données automatiquement) ou utilisez **Réglages → Supprimer toutes
mes données**, qui efface la base chiffrée, les alias Keystore, les pièces jointes en cache et les
PDF exportés. Les messages conservés par la messagerie système d'Android se gèrent depuis Android ou
depuis toute application de SMS.

## Contact

Pour toute question : **contact@files-tech.com**.

L'éditeur ne reçoit aucune donnée de l'application. Seul un e-mail que vous choisissez de lui écrire
lui parvient : il sert uniquement à vous répondre, il est gardé le temps de l'échange, puis effacé.
Vous pouvez en demander l'accès ou l'effacement à la même adresse, et saisir la CNIL (www.cnil.fr)
si vous estimez que vos droits ne sont pas respectés.
