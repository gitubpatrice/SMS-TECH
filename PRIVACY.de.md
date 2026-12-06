# Datenschutzerklärung — SMS Tech

_Zuletzt aktualisiert: 5. Dezember 2026_ · 🇬🇧 [English](PRIVACY.md) · 🇫🇷 [Français](PRIVACY.fr.md) · 🇮🇹 [Italiano](PRIVACY.it.md) · 🇪🇸 [Español](PRIVACY.es.md)

> **Übersetzung.** Diese deutsche Fassung ist eine Übersetzung, die zur Information bereitgestellt
> wird. Verbindlich sind die [englische](PRIVACY.md) und die [französische](PRIVACY.fr.md) Fassung
> dieser Erklärung; bei Abweichungen gehen diese beiden Fassungen vor.

SMS Tech (`com.filestech.sms`) gehört zur Suite **Files Tech**, herausgegeben von **Patrice
Haltaya**. Siehe auch die [Nutzungsbedingungen](TERMS.de.md).

## Was wir erheben

**Nichts.** SMS Tech erhebt und aggregiert keinerlei personenbezogene Daten und sendet nichts an den
Entwickler. Eine Nachricht verlässt Ihr Telefon nur, wenn Sie sie senden, oder über eine Funktion,
die Sie eingeschaltet oder bestätigt haben: die Notfallfunktionen und die Meldung an 33700, beide
unten beschrieben.

Kein Analyse-SDK, kein Absturzmelder, kein Telemetrie-Endpunkt, keine Werbe-ID, keine
Fingerprinting-Bibliothek. Die Binärdatei enthält keinen Tracking-Code von Dritten.

## Was auf Ihrem Gerät bleibt

- Ihre SMS und MMS, in einer verschlüsselten Room-Datenbank (SQLCipher), geschützt durch einen
  Schlüssel, der vom AndroidKeyStore umhüllt wird.
- Die Metadaten der Unterhaltungen (Entwürfe, Anheften, Archivieren, Tresor, Präferenzen pro
  Unterhaltung).
- Die Einstellungen, in Android DataStore Preferences.
- Ein gesalzener PBKDF2-HMAC-SHA512-Hash Ihrer PIN (die PIN wird nie im Klartext gespeichert).
- Etwaige MMS-Anhänge, in `<files>/mms_attachments/`.
- Etwaige lokal erzeugte PDF-Dateien von Unterhaltungen, in `<files>/exports/`.
- Sofern Sie sie einrichten, Ihre Notfallkontakte sowie die Einstellungen des Notfallmodus und von
  Safety call.

Wie jede Standard-SMS-App schreibt SMS Tech Ihre Nachrichten außerdem in den Nachrichtenspeicher des
Android-Systems, der sie unabhängig von der App aufbewahrt.

Die Android-Systemsicherung ist **deaktiviert**: Ohne Ihre ausdrückliche Zustimmung werden diese
Daten weder auf Google Drive übertragen noch bei einer Geräteübertragung mitgenommen.

## Netzwerk

SMS Tech sendet keine Netzwerkanfragen. Seit Version 1.28.13 besitzt die App nicht einmal mehr die
Berechtigung `INTERNET`: Der Prozess der App kann keine Netzwerkverbindung öffnen. MMS werden über
den MMS-Dienst von Android übertragen, der das MMSC Ihres Mobilfunkanbieters kontaktiert, wenn Sie
eine MMS senden oder empfangen. Keine Update-Prüfung, keine Fernkonfiguration, kein Analyse-Ping.

Die Nachrichten, die Sie senden, laufen wie bei jeder SMS-App über das Netz Ihres
Mobilfunkanbieters. Der Entwickler erhält sie nie.

## Notfallfunktionen (inaktiv, solange Sie sie nicht aktivieren)

- **Notfallmodus.** Wenn Sie die Notruf-Schaltfläche drei Sekunden lang gedrückt halten, sendet SMS
  Tech eine SMS an die Notfallkontakte, die **Sie** ausgewählt haben. Wenn Sie die
  Standortberechtigung erteilt haben, genau oder ungefähr, und „GPS in die Notfall-SMS aufnehmen“
  eingeschaltet gelassen haben (in diesem Modus standardmäßig aktiviert), fragt die App Android in
  diesem Moment nach **einem** Standort: Sie übernimmt einen Standort, der weniger als fünf Minuten
  alt ist, sofern Android einen hat; andernfalls wartet sie höchstens acht Sekunden auf eine neue
  Standortbestimmung, und gelingt das nicht, übernimmt sie den letzten bekannten Standort, sofern er
  weniger als dreißig Minuten alt ist. Keine Ortung im Hintergrund und keine fortlaufende Ortung. Der
  Standort wird der SMS als Link `https://maps.google.com/?q=…` hinzugefügt; ist er nur ungefähr,
  verschiebt Android ihn um etwa zwei Kilometer, und die SMS weist darauf mit „(+/-N km)“ nach dem
  Link hin. Öffnet ein Kontakt diesen Link, ist es sein Browser, der Google Maps kontaktiert; die App
  selbst sendet nichts an Google. Wird der Standort verweigert oder ist er nicht verfügbar, weist die
  SMS darauf hin und wird ohne Koordinaten gesendet.
- **Safety call.** Wenn Sie die App nicht vor Ablauf der von Ihnen festgelegten Frist verwenden,
  sendet SMS Tech eine Kontroll-SMS an dieselben Kontakte. Sie enthält keinen Standort.
- **Notruf.** Die Anrufkacheln der Notrufseite bieten die Notrufnummern des Landes an, in dem Ihr
  Telefon im Netz registriert ist (die 112 ist immer dabei). Eine Kachel öffnet die Telefon-App mit
  bereits eingetragener Nummer, wofür keine Berechtigung nötig ist: Android erlaubt nur der
  Telefon-App, eine Notrufnummer direkt anzurufen. Die Anrufberechtigung (`CALL_PHONE`) wird nur für
  „Angehörige anrufen“ erfragt, das Ihren Safety-call-Kontakt dann direkt anruft; verweigern Sie sie,
  öffnet sich stattdessen die Telefon-App. Die Verknüpfung auf dem Sperrbildschirm öffnet immer die
  Telefon-App.
- Keine dieser Funktionen läuft im Tarnmodus, der durch die Tarn-PIN geöffnet wird.
- Diese Nachrichten sind gewöhnliche SMS: Ihr Mobilfunkanbieter kann sie gemäß Ihrem Tarif
  berechnen.

## Meldung einer Betrugs-SMS an 33700 (Frankreich)

33700 ist der Dienst der französischen Mobilfunkanbieter gegen unerwünschte SMS. Bei einer SMS, die
auf einer französischen SIM-Karte empfangen wurde (Überseegebiete eingeschlossen), bieten das Menü ⋮
der Nachricht und das Fenster „Warum diese Warnung?“ des Banners „Möglicherweise betrügerisch“
**An 33700 melden** an. Nichts wird von selbst gesendet:

- Eine Bestätigung zeigt zuerst, was gesendet wird. Erst nach Ihrer Bestätigung sendet SMS Tech den
  Text dieser SMS an 33700, über die SIM-Karte, die sie empfangen hat (über die SMS-SIM von
  Android, wenn diese nicht bekannt ist), ohne Ihre Signatur.
- 33700 fragt danach die Nummer des Absenders ab, dann Datum und Uhrzeit des Empfangs. SMS Tech
  bereitet diese drei Antworten über dem Eingabefeld vor; jede wird nur gesendet, wenn Sie sie
  antippen und selbst senden. Die vorbereiteten Antworten werden nur im Arbeitsspeicher gehalten,
  nie auf dem Telefon gespeichert, und verschwinden nach „Fertig“, nach 24 Stunden oder wenn Android
  die App beendet.
- Meldung und Antworten sind gewöhnliche SMS: Sie laufen über das Netz Ihres Mobilfunkanbieters zu
  33700, der sie nach den Bedingungen der Anbieter bearbeitet. Der Entwickler erhält sie nie. Die
  Unterhaltung mit 33700 bleibt wie jede andere in SMS Tech, und Sie können sie löschen.
- Laut CNIL ist 33700 bei Bouygues Telecom, Orange und SFR kostenlos; bei anderen Anbietern kann
  jede SMS wie eine gewöhnliche SMS berechnet werden. Außerhalb des französischen Mutterlands kann
  Android zuerst fragen, ob an eine möglicherweise kostenpflichtige Kurznummer gesendet werden soll.
- Nicht verfügbar im Tresor, im Tarnmodus, für eine MMS oder für eine Nachricht, die Sie gesendet
  haben.

## Berechtigungen

Die Begründung jeder Berechtigung finden Sie in [PERMISSIONS.md](PERMISSIONS.md).

## Ihre Rechte

Der Entwickler erhält keine personenbezogenen Daten aus der App: Bei ihm gibt es nichts einzusehen,
zu berichtigen oder zu löschen. Eine Meldung, die Sie an 33700 gesendet haben, wird von diesem
Dienst nach den Bedingungen der Anbieter aufbewahrt. So löschen Sie Ihre Daten in SMS Tech:
Deinstallieren Sie die App (Android löscht ihre Daten automatisch) oder verwenden Sie
**Einstellungen → Alle meine Daten löschen**; dies löscht die verschlüsselte Datenbank, die
Keystore-Aliase, die zwischengespeicherten Anhänge und die exportierten PDF-Dateien. Die im
Nachrichtenspeicher des Android-Systems aufbewahrten Nachrichten verwalten Sie über Android oder
über jede SMS-App.

## Kontakt

Bei allen Fragen: **contact@files-tech.com**.

Der Herausgeber erhält keine Daten von der App. Ihn erreicht nur eine E-Mail, die Sie ihm schreiben
möchten: Sie dient nur dazu, Ihnen zu antworten, wird für die Dauer des Austauschs aufbewahrt und
dann gelöscht. Sie können unter derselben Adresse Auskunft darüber oder ihre Löschung verlangen und
sich bei der CNIL, der französischen Datenschutzbehörde (www.cnil.fr), beschweren, wenn Sie Ihre
Rechte nicht gewahrt sehen.
