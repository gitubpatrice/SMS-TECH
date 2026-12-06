# Privacy Policy — SMS Tech

_Last updated: 5 December 2026_ · 🇫🇷 [Français](PRIVACY.fr.md) · 🇩🇪 [Deutsch](PRIVACY.de.md) · 🇮🇹 [Italiano](PRIVACY.it.md) · 🇪🇸 [Español](PRIVACY.es.md)

> **Reference versions.** The English and [French](PRIVACY.fr.md) versions of this policy are both
> authoritative. The German, Italian and Spanish translations are provided for information; in case
> of discrepancy, the English and French versions prevail.

SMS Tech (`com.filestech.sms`) is part of the **Files Tech** suite, published by **Patrice
Haltaya**. See also the [terms of use](TERMS.md).

## What we collect

**Nothing.** SMS Tech does not collect or aggregate any personal data, and sends nothing to the
developer. A message leaves your phone only when you send it, or through a feature that you turned
on or confirmed: the emergency features and the report to 33700, both described below.

There is no analytics SDK, no crash reporter, no telemetry endpoint, no advertising identifier, no
fingerprinting library. The binary contains no third-party tracking code.

## What stays on your device

- SMS & MMS messages, stored in an encrypted Room database (SQLCipher) protected by a key wrapped
  by the AndroidKeyStore.
- Conversation metadata (drafts, pinning, archiving, vault flag, per-conversation overrides).
- Settings, in Android DataStore Preferences.
- A salted PBKDF2-HMAC-SHA512 hash of your app-lock PIN (the PIN itself is never stored).
- Optional MMS attachments, in `<files>/mms_attachments/`.
- Optional locally-generated PDF exports of conversations, in `<files>/exports/`.
- If you set them up, your emergency contacts and the settings of the emergency mode and of Safety
  call.

Like any default SMS app, SMS Tech also writes your messages to Android's own message store, which
keeps them independently of the app.

The Android system backup is **disabled** so this data does not get synced to Google Drive or to a
device transfer without your explicit consent.

## Network use

SMS Tech makes no network call. Since 1.28.13 it does not even hold the `INTERNET` permission, so
its process cannot open a network connection. MMS are carried by Android's own MMS service, which
talks to your carrier's MMSC when you send or receive one. No update check, no remote configuration,
no analytics ping.

The messages you send travel through your carrier's network, as with any SMS app. The developer
never receives them.

## Emergency features (off until you turn them on)

- **Emergency mode.** When you hold the emergency button for three seconds, SMS Tech sends an SMS
  to the emergency contacts **you** chose. If you granted the location permission, precise or
  approximate, and left "include my location" on (it is on by default in this mode), the app asks
  Android for **one** position at that moment: it reuses a position less than five minutes old if
  Android has one, otherwise it waits at most eight seconds for a new fix, and failing that reuses
  the last known position if it is less than thirty minutes old. No background or continuous
  tracking. The position is added to the SMS as a `https://maps.google.com/?q=…` link; when it is
  only approximate, Android shifts it by about two kilometres and the SMS says so with "(+/-N km)"
  after the link. If a contact opens that link, their browser contacts Google Maps; the app itself
  sends nothing to Google. If location is refused or unavailable, the SMS says so and leaves without
  coordinates.
- **Safety call.** If you do not use the app before the delay you set, SMS Tech sends a check-in
  SMS to the same contacts. It carries no location.
- **Emergency call.** The call tiles of the Emergency screen offer the emergency numbers of the
  country where your phone is registered on the network (112 is always there). A tile opens the
  phone dialer pre-filled, which needs no permission: Android lets only the Phone app call an
  emergency number directly. The call permission (`CALL_PHONE`) is asked only by "Call a relative",
  which then calls your Safety call contact directly; if you refuse, the dialer opens instead. The
  lock-screen shortcut always opens the dialer.
- None of these run in the decoy session opened by the panic code.
- These messages are ordinary SMS: your carrier may charge them according to your plan.

## Reporting a scam SMS to 33700 (France)

33700 is the service of the French mobile operators against unwanted SMS. On an SMS received on a
French SIM (overseas departments included), the ⋮ menu of the message and the "Why this warning?"
window of the "Possibly fraudulent" banner offer **Report to 33700**. Nothing is sent on its own:

- A confirmation first says what will leave. Only once you confirm does SMS Tech send the text of
  that SMS to 33700, from the SIM that received it (from Android's SMS SIM if that one is not
  known), without your signature.
- 33700 then asks for the sender's number, then the date and the time you received the message.
  SMS Tech prepares these three answers above the message box; each one leaves only when you tap it
  and send it yourself. The prepared answers are kept in memory only, never written to storage, and
  are gone after "Done", after 24 hours, or if Android stops the app.
- The report and the answers are ordinary SMS: they travel through your carrier's network to 33700,
  which handles them under the operators' own terms. The developer never receives them. The
  conversation with 33700 stays in SMS Tech like any other, and you can delete it.
- According to the CNIL, 33700 is free with Bouygues Telecom, Orange and SFR; with other operators,
  each SMS may be charged as an ordinary SMS. Outside mainland France, Android may first ask whether
  to send to a short number that may cost money.
- Not offered in the vault, in the decoy session, nor for an MMS or a message you sent.

## Permissions

See [PERMISSIONS.md](PERMISSIONS.md) for the justification of every permission used.

## Your rights

The developer receives no personal data from the app, so there is nothing to access, rectify,
transfer or delete on his side. A report you sent to 33700 is held by that service, under the
operators' terms. To remove data from SMS Tech, either uninstall the app (Android wipes its data
automatically) or use **Settings → Delete all my data** which performs a panic-wipe of the encrypted
database, Keystore aliases, cached attachments and PDF exports. Messages kept by Android's own
message store are managed from Android or from any SMS app.

## Contact

For any privacy-related question: **contact@files-tech.com**.

The publisher receives no data from the app. Only an e-mail you choose to write to him reaches him:
it is used only to answer you, kept for the time of the exchange, then erased. You can ask for
access to it or its erasure at the same address, and complain to the CNIL, the French data
protection authority (www.cnil.fr), if you think your rights are not respected.
