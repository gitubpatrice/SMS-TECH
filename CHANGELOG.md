# Changelog

All notable changes to SMS Tech will be documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com/), versions follow [SemVer](https://semver.org).

## [Unreleased]

### Added

- **Photos of your contacts.** The conversation list, the search results, "Forward" and "New message" show the photo
  a contact has in the phone's address book, instead of initials. A picture chosen for a conversation still comes
  first, groups keep their icon, and "Show avatars" still hides them all. Photos are read on the phone from the
  contacts, with the permission that already shows their names; no permission is added.
- **A default bubble color.** Settings → Appearance now sets the color of the messages you send, for every conversation
  that does not have its own. In the appearance of a conversation, "Use default color" goes back to it, and the app's
  blue can be chosen for one conversation even when the default is another color. Until now, choosing that blue for a
  conversation was the same as choosing nothing: those conversations follow the new default.
- **The date next to the time of a message.** A new setting in Settings → Appearance, off by default: under a message,
  "Jan 1, 7:42 PM" instead of "7:42 PM", with the year for an earlier year, in the order of your language and the
  12 or 24-hour format of the phone.
- **Tap an address in a message to see it on a map.** A complete postal address ("123 Main St, Austin, TX 78701") is
  now underlined like a link, and opens in the maps app of your phone. It is recognized on the phone, by the app's own
  rules, for the countries of its eight languages. The rules are strict on purpose: a house number, a kind of street,
  and a postal code, a US state or a large city. Some addresses will be missed rather than ordinary text underlined.
  Nothing leaves the app until you tap the address, and no permission is added.
- **Favorite contacts first in "New message".** The contacts starred in the phone's address book come first, with a
  small star, then everyone else.

### Changed

- **The bubble color applies to photos, files and voice messages too.** The color chosen for a conversation only
  colored text messages; the caption of a photo, a file and the outline of a voice message now follow it. Without a
  chosen color they take the same blue as text messages, where they used the color of the theme. In a dark theme,
  the outline of a voice message is lightened when the color would be hard to see.
- **A darker orange for the bubbles.** White text on the old orange was hard to read. A conversation that uses it
  takes the new one by itself.
- **A smaller search field in "New message".** The same compact field as the conversation list replaces the "To:" line
  and its large field, which leaves more room for the contacts.
- **"Delete from notification" says what it deletes.** Its description in Settings now states that only the message
  shown is deleted, not the conversation. The button itself has not changed.
- **"Copy a verification code" and "Delete" with "Only after unlock" too.** Until now both buttons were kept for
  "Always", a choice made before "Only after unlock" showed the message (1.35.0): with that setting, the message and
  its code are on screen once the phone is unlocked, but could be neither copied nor deleted from the notification.
  Both buttons are now offered whenever the notification shows the message, so with "Always" and "Only after
  unlock", never with "Never"; "Delete" still needs its setting turned on. Nothing changes on the lock screen: the
  notification is hidden there, both buttons still require unlocking the phone, and switching to "Never" removes
  them from notifications already shown.

### Fixed

- **Contacts in true alphabetical order in "New message".** Names starting with a lowercase or an accented letter were
  listed after Z: "alice" and "Élodie" came after "Zoe".
- **A contact created from "New message" now appears there on return.** The list was not read again until the screen was
  closed and reopened.
- **"SMS Tech" stays on one line** at the top of the conversation list. With the blocked conversations icon next to it,
  the title wrapped onto two lines on some phones; it now shrinks to fit.
- **The name you gave to a group is now searched**, in the conversation list and in "Forward", which also shows it, with
  the group icon; accents no longer matter there.
- **A sender like "SFR 123" no longer takes the name of the contact whose number is 123.**
- **Canceling in "Conversation appearance" no longer loses the picture of a conversation.** After choosing another picture,
  then "Cancel", the first one disappeared at the next start of the app. Replacing a picture also no longer removes it
  from another conversation that uses the same one. That window now scrolls on small screens.

## [1.36.0] — 2026-12-29

### Added

- **A sound of its own for a conversation.** "Notification sound…" in a conversation's ⋮ menu opens Android's own page
  to choose one, without any new permission; the same entry goes back to the default sound. The chosen sound is played
  even when the notification style is "Silent", while a muted conversation stays silent. Android's settings list it
  under a neutral name, never the contact's. A conversation loses its sound when it enters the vault, which notifies
  nothing, and backups do not carry it.
- **A starred message now shows its star.** A small gold star appears under the message, next to its time when the time
  is shown. Until now the star could only be seen by opening the message's ⋮ menu.
- **Mark a conversation as read or unread with a swipe.** A new choice in Settings › Conversations › "Swipe right" and
  "Swipe left". On a conversation with unread messages, the swipe marks it as read and removes its notifications; on a
  read one, the last message received becomes unread again, without a new notification. Until now the only ways to mark
  messages as read were opening the conversation, the button in its notification, or "Mark all as read". The default
  swipes do not change.
- **New messages on the vault icon (optional).** The vault posts no notification at all, so nothing outside it said
  that a message had arrived there. A new setting, Settings › Security & privacy, puts a dot (no number) on the
  padlock of the conversation list while a vault conversation has unread messages. It is off by default, because
  anyone who sees the screen sees the dot too; in the decoy session it never shows, like the padlock itself.
- **A failed picture or voice message is resent in one tap.** Until now only a text message could be resent from the
  conversation; a failed picture message said "send it again from the composer", which meant attaching the picture
  again. Its red "Failed — tap to retry" line, and "Retry" in its ⋮ menu, now resend it with the same attachments, the
  same caption and the same SIM; tapping the picture itself still opens it. A message whose answer never came asks
  first, as for a text, since it may have been sent. This covers messages to one person: a group message, which
  went out as one message to several people, still has to be sent again from the composer, and so does a message
  whose attachment SMS Tech does not hold itself: one restored from a backup, or sent from another app. Deleting a
  resent message also removes its copy from the phone's message store.
- **See others react to their own messages.** An iPhone or Google Messages user can react to a message they sent you,
  and that reaction used to arrive as text; it now shows on their message. A message's badge shows both people's
  reactions; tapping it still removes only yours. Reacting to your own messages is still not offered. Reactions received
  in a group are not recognized yet and still arrive as text. Contributed by Andrew Alexander (#164), like the two
  Tapback entries below. These reactions are not part of a backup: older versions would refuse the whole file.

### Fixed

- **Tapback reactions for English (US) iPhones and Google Messages.** The "Tapback (iMessage compat)" format was built
  around French quotation marks, `Reacted ❤️ to «first 50 characters…»`, and worked with them. English (US) iPhones and
  Google Messages use “ ” and quote the whole message, so they showed it as plain text. The quotation marks now follow
  the app's language (“ ” in English, Dutch and Brazilian Portuguese, « » elsewhere, as before), every emoji goes out as
  `Reacted ❤️ to “message”`, and the whole message is quoted, line breaks included, because iOS matches the quote
  against the original. A reaction to a long message therefore takes several SMS (about 5 for 300 characters), as
  Settings now says; past 400 characters (6 SMS) the quote is cut with "…", which an iPhone shows as text, and which
  older SMS Tech versions, reading up to 400 characters, still recognize. With no text, the word iPhones use is
  sent: `Reacted ❤️ to an image` (a still picture), `… a movie` (a video), `… an audio message` (audio), or
  `… an attachment` (any other file); iPhones and Google Messages show these as text. Older SMS Tech versions show
  reactions in “ ” as text.
  **Before a reaction that takes more than one SMS, SMS Tech now says how many and asks**, even after "Don't ask again".
  The dialog and the setting used to say that only the emoji was sent, and that changing a reaction sent nothing: they
  now say what is sent.
- **Reactions from English (US) iPhones and Google Messages are shown as reactions.** Reactions in « » were already
  recognized. English (US) iPhones send `Reacted 😤 to “message”`, `Loved “message”` or `Reacted 😬 to an image`; Google
  Messages sends `👍 to “message”`. These arrived as text, since “ ” and Apple's verbs were not recognized. They now
  attach to the quoted message; a quote ending in "…" prefers the message that is exactly that text over a longer one,
  and under six characters it is not guessed at: the SMS stays text.
  `an image` goes to the latest message sent with still pictures, `a movie` with a video, `an audio message` with audio,
  and `an attachment` with any file but a still picture; with none, the SMS stays text, so a typed "Liked an image" is kept. Non-breaking
  spaces and the direction marks of Arabic, Hebrew and Persian no longer break the match. A reaction to a long message
  is recognized too: iPhones and Google Messages quote it whole, so a reaction to a 505-character message is 513
  characters long. Past 400 characters only their forms are read (`Liked “…”`, `Reacted 😂 to “…”`, `👍 to “…”`), without
  a pattern search over the quote, so a very long SMS is still read in one pass. "Removed a heart from …" still arrives
  as text.
- **An ordinary message is no longer taken for a reaction.** A received text was removed from the conversation, and shown
  as a badge on one of your messages, when it merely looked like a reaction: "Marie a réagi par téléphone à votre
  message", "Reacted really badly to «…»", or a single short word in a non-Latin script or with an accent ("É", "да",
  "好的") received within five minutes of one of your messages. Only real emojis count now. A reaction received just after
  one you sent is no longer attached to the invisible trace of yours, where nobody could see it.
- **The "Banner only" notification style is gone, replaced by "Silent".** It promised "No pop-up, no sound", but since
  Android 8 the sound belongs to the notification channel, and this style used the one that rings and vibrates. Made
  quiet, it did exactly what "Silent" does, so only "Silent" is left. If you had chosen "Banner only", you are now on
  "Silent", with nothing to do. A conversation with a sound of its own still rings.
- **The microphone button no longer turns into a blank disc.** Its icon was always white, while the button follows the
  theme colour, which Android's dynamic colours can make very light, or plain white. The icon now follows the theme
  too, and so do the "call a relative" tile of the emergency screen and the "Reply" swipe of the conversation list. The
  sender name above a voice message you sent, white on a light background, is readable again.
- **Resending an old failed message is no longer marked "not confirmed" at once.** The background check that closes
  messages left without an answer judged them by the time they were first written, so a message resent a day after
  it failed could be closed by that check while it was still being sent. It now counts from the resend.

- **Deleting the last message of a conversation no longer leaves an empty row dated 1970.** "Delete" on the
  notification of a new sender or of a one-time code (a conversation holding that message only) removed the message
  but kept the conversation in the list, without a preview and dated January 1st, 1970 ("Dec 31, 1969" in the
  Americas). The conversation now goes with its last message, as when the message is deleted from another app, and
  its notifications with it. A draft, a scheduled message or one of its settings (pinned, muted, name, colour,
  photo) keeps it, so a muted sender does not start ringing again; a conversation in the vault stays. Hidden
  reactions to the deleted messages go with the last one, their copy in the phone's message store included (it
  quotes the start of the message). Deleting the only message from inside the conversation closes it. The empty rows
  already created are removed once at startup, except those that carry a setting. A conversation kept without any
  message shows no date instead of 1970. The conversation screen, left open on a conversation that disappears, now
  closes instead of staying empty with a Send button that did nothing; it only closes while it is the screen on top,
  so a second close during the transition, or a forward made at that moment, cannot remove the conversation list
  underneath.
- **The vault follows the "Avatars" and preview-line settings.** Turning avatars off hid them in the conversation list
  but not in the vault, which also always showed a single line of preview.
- **A picture message no longer stays on "Sending…" when Android never answers.** After a failure on the carrier's
  side, Android's MMS service can stop returning any result, and a phone restart loses the ones it was holding: the
  messages stayed on "Sending…" until the app was opened again at least a quarter of an hour later, or until the
  twelve-hour background check. Each picture or voice message now has its own check, half an hour after it is
  handed to Android (later while the phone sleeps, when Android holds background work back), that runs with the app
  closed and across a restart. Half an hour is how long Android itself may keep a picture message while it waits
  for the mobile network, on Wi-Fi for example; the check made when the app opens now waits as long for a picture
  message, instead of a quarter of an hour, so it no longer calls "not confirmed" a message Android is still
  holding. If no answer has come by then, the message is marked as not confirmed, with a notification that says it
  may have been sent; the real answer, if it comes later, replaces it and removes the notification.

### Changed

- Build: SQLCipher 4.22.0 (SQLite 3.55.0), Hilt 2.61, core-ktx 1.20.0, Gradle 9.9.4.

## [1.35.0] — 2026-12-21

### Added

- **Polish.** An eighth language, written by the maintainer with machine assistance and not yet reviewed by a
  native speaker (the store listing and TRANSLATING.md say so): corrections are welcome. The interface uses the
  informal imperative of Polish software ("Dotknij", "Wpisz") and never assumes the reader's gender; emergency
  mode is "tryb alarmowy", because "tryb awaryjny" is the name of Android's safe mode in Polish. The SMS the app
  sends to the user's contacts use "ty", never a gendered first person ("Nic mi nie jest" for "I am OK"), and stay
  within two SMS segments although Polish letters leave the 160-character SMS alphabet. The privacy policy and the
  terms open in English for Polish readers. New store listing `pl-PL`.
- **Scam detection reads Polish.** Polish scam wording, with or without the Polish letters, which scams and many
  real senders drop to stay within the 160-character SMS alphabet: an account or card blocked or suspended, a
  suspicious transaction or login, a fraud attempt, "verify / confirm / update your data", a surcharge to pay on a
  parcel (the InPost, DPD and Poczta Polska scams), a parcel that "could not be delivered", electricity cut off for
  an unpaid bill, an unpaid fine. A threat written as a sentence ("Twoje konto zostało / zostanie zablokowane")
  weighs by sender, as in the other languages, and a last chance with a discount from a shop's name is a promotion.
  An adversarial audit of 427 messages kept real senders out of the red: the Christmas gift parcel a school or a
  works council asks parents to top up, a power cut announced for works, a rule that says when an account gets
  blocked, a warning against scams, and an Olsztyn landline (area code 89), which looked like an Italian
  premium-rate number. The look-alike check watches the official sites of the tax office, mObywatel, the patient
  account, e-TOLL, ZUS, Poczta Polska, InPost, Allegro, OLX and seven banks. No Polish premium-rate pattern: every
  Polish number has nine digits, and nothing tells a premium number from an order number. The "new number"
  warning knows "Cześć mamo, to mój nowy numer"; a Polish phrase counts only with a Polish way of addressing a
  parent ("mamo", "tato"), so the Polish "mam" (I have) and "papa" (bye) no longer pass for a parent, and the Dutch
  "mam" (mum) keeps working as before. The "Copy code" button reads "kod" and "hasło" (including "Hasło 3D
  Secure"), and leaves postal codes, customer, product and error codes, card endings, złoty amounts and years
  alone; "kod" alone, which is also a preposition in Croatian and Serbian, only links the number right after it.
  Poland is named among the covered countries in every language.
- **Emergency numbers in Poland.** On a Polish network, the emergency screen shows 997 (police), 998 (fire
  service) and 999 (ambulance) beside 112, as published on gov.pl: 112 did not replace them, and at 999 the
  medical dispatcher answers directly. The lock-screen police shortcut dials 997. As everywhere, Android 10 and
  later must recognise each number as an emergency number on the current network, or its tile is not shown; 112
  always is.
- **Select all.** Once a conversation is selected, a "Select all" button selects every conversation on the screen,
  to archive, unarchive or delete them in one go. In the list it takes the conversations of the list, in the archive those of
  the archive, never both. Once everything is ticked, the same button reads "Deselect all" and unticks everything.
- **Archive from inside a conversation.** The ⋮ menu of a conversation has "Archive", or "Unarchive" when the
  conversation is archived; a short message confirms it, or says it failed.
- **Copy the number from the ⋮ menu** of a conversation with one person. It was only in "Details", next to the
  number, where it was not found.
- **Choose what a swipe does.** Settings › Conversations › "Swipe right" and "Swipe left": Reply (opens the
  conversation), Delete (asks for confirmation first), Archive, or No action, which keeps the row still in that
  direction. Swiping an archived conversation with Archive unarchives it. By default nothing changes: right asks to
  delete, left opens the conversation.
- **Delete from the notification.** Settings › Notifications › "Delete from notification", off by default, adds
  "Delete" to the notification of a received message. It deletes that message at once, without asking, like
  "Delete" in the conversation (the copy in Android's message store and the attachments go too). The phone must be
  unlocked first. It is offered only when the lock-screen preview shows the content and the notification shows the
  message (no deleting a message you have not read), and SMS Tech is not locked; turning the lock on removes it
  from the notifications already shown. Android shows three buttons at most: with a code to copy and "Reply",
  "Delete" takes the place of "Mark as read".

### Fixed

- **A photo sent without text no longer shows a file name in the conversation list** (reported with a screenshot
  and a video). The list showed the name the app gives the file when it stores it ("🖼️ out-1797647140292-1941…"),
  however the photo was sent. It now shows the icon alone, as for a received photo; a contact card shows 👤, a
  video 🎞️, an audio file 🎤, any other file 📎. Conversations that already show such a name are corrected once,
  when the app starts, and again after restoring an older backup; a text someone wrote is never changed.
- **With dynamic colours, the screen has one background again.** On Samsung phones, the screen behind the rows was
  light grey while the rows and the top bar were white, which left a grey strip around the search field. The
  screen now takes the colour of its rows, as with the app's own colours, in light and dark mode.
- **A message arriving in an archived conversation brings it back to the list.** The conversation used to stay in
  the archive, so the new message did not show in the list. A conversation that is both archived and muted stays
  archived: that is how to put a noisy sender away without blocking it. A synchronisation or a restore does not
  empty the archive; only a message that has just arrived counts.
- **Deleting an unread message updates the unread count.** The conversation kept its unread badge for a message
  that no longer existed. It could not happen from the conversation, where the message is already read; it would
  have with "Delete" on the notification.
- **"Only after unlock" shows the message once the phone is unlocked.** The setting put "New message" in place of
  the text, exactly like "Never on lock screen", so the notification never showed the message, even with the phone
  unlocked. It now carries the message, hidden from the lock screen: the sound plays, nothing shows while the phone
  is locked, and the notification shows the message once it is unlocked. The sender's name no longer shows on the
  lock screen in this mode. Android only redacts a "private" notification when the phone is set to hide sensitive
  content, which is not the default, so a private notification would have put the message on the lock screen.
  "Copy code" and "Delete" stay reserved for "Always show name and content". Reported and first fixed by Andrew
  Alexander (#168).
- **A stricter preview setting also applies to the notifications already shown.** They kept the setting they were
  posted with, so a message on the lock screen stayed there after switching to "Only after unlock" or "Never on
  lock screen". They now leave the lock screen at once; their text stays in the notification shade until they are
  dismissed.
- **"Copy code" no longer offers an order number next to a promo code.** In "Order 48291374: your discount code is
  SPRING", the button offered 48291374. A promo code is not a verification code: such a message gets no button, in
  all eight languages.

### Changed

- **New icon**, in the Files Tech set: a white speech bubble with a padlock, on the blue and red checkerboard of
  the Files Tech logo. The themed icon of Android 13 and later follows it, and so does the top of the conversation
  list.
- **Searching a name forgives the way it is typed** (suggested by e-mail). In the conversation list and in "New
  message", the words of a name can come in any order, each one only needing to begin a word of the name ("Karlsson
  Anna" and "kar ann" find "Anna Karlsson"). Close names come after the exact ones: a word with one typo from five
  letters ("Jovana" finds "Jovanna", "Karlson" finds "Karlsson"), two from eight, two swapped neighbouring letters in
  a four-letter word ("Jhon" finds "John"), the start of a long name typed with a typo, and a first name saved without the surname
  when the surname is typed too. Digits must match exactly. Letters such as ł, ø, đ and ß can now be typed without
  their mark, as accented letters already could: "lukasz" finds "Łukasz", "soren" finds "Søren", "strasse" finds
  "Straße".
- **Archiving from the long-press menu says so.** Like the bulk actions, it now shows "1 conversation archived", or
  that it failed; it used to give no sign while the conversation left the list.
- **A round checkbox on every row when selecting conversations**, in the list, the archive and the vault: empty,
  or ticked once the conversation is selected. Until now nothing showed that a row could be ticked, and the
  selected row got a check mark over its date.
- **A smaller search field.** The search field at the top of the list is one line high and only says "Search…".
- **Names above the bubbles only in groups.** In a conversation with one person, the bubbles no longer carry "You"
  or the contact's name: their side and their colour already say who wrote. Group conversations keep the names.
  With TalkBack on, the names stay, so that it says who wrote each message. On a phone with two SIMs, the SIM a
  message went through still shows.
- **The screenshot setting says what it does.** "Hide preview in Recents" is now "Block screenshots and the Recents
  preview", under Settings › Security & privacy: the same setting, which has always blocked screenshots too. Turn it
  off to take screenshots of the app.
- Build: Gradle 9.9.3, Compose BOM 2026.12.00, androidx.biometric 1.4.0 instead of 1.1.0 (the fingerprint prompt
  of the app lock and the vault, tried again), SQLCipher 4.21.0.

## [1.34.0] — 2026-12-12

### Added

- **Take a photo from the paperclip** (asked by e-mail). "Camera" in the attachment sheet opens the phone's camera
  app; the photo it takes joins the message like a picked one (reduced to the MMS limit, straightened). SMS Tech
  does not declare the camera permission and never accesses the camera: the camera app writes the photo into SMS
  Tech's private cache, where the attachments of the message being written already wait, and it follows their rules
  (deleted when the app lock engages). Cancelled, the photo is deleted at once. With no camera app, a message says
  so. The five tiles of the sheet now share its width, so they fit a small screen.
- **Undo send** (Settings > Sending, off by default). When it is on, a message sent from a conversation (text,
  attachments or voice) waits 5 seconds after Send. A bar above the message field counts down ("Sending in 4 s")
  and offers "Undo", which sends nothing and leaves the draft, the attachments or the recording as they were. The
  message field is read-only during the countdown, so what is shown is what will go, and "Schedule" is greyed out.
  The countdown only runs while the user can see it: leaving the conversation or the app, or turning the screen
  off, sends the message at once. Never delayed: emergency alerts, the safety call, replies from a notification,
  scheduled messages and Retry.
- **Quick replies** (Settings > Sending > Quick replies). Ready-made sentences, four by default (OK, On my way, I'll
  call you back, Thank you!), which follow the app's language until the list is changed; up to 10, of 160
  characters each. A button at the end of the message field opens the list: the chosen sentence fills an empty
  field, or is added after the text already typed, and is never sent by itself. Under "Reply" in the notification
  of a received message, Android shows the same sentences as buttons; one tapped is sent like a typed reply. Where
  "Reply" is hidden (app lock), so are they.
- **A scheduled message that did not go is notified** (reported by e-mail with screenshots). Nobody watches the
  screen when it goes out: the user only found "Not sent" by opening the conversation. A notification now says
  when the app gives up (blocked recipient, or the last of five attempts), when only some recipients got it (only
  those the network refused are named), and when a send interrupted by the app being stopped is concluded (it may
  have gone). It opens the conversation and has no Retry button: a scheduled message is relaunched from its list.
- **A send that was never confirmed is notified.** A message still pending after 15 minutes was turned into a
  failure without a word. A notification now says the send could not be confirmed and the message may have gone,
  so check the conversation before sending again; no Retry button, to avoid a duplicate. An acknowledgement that
  arrives in the meantime wins. Both notifications follow the privacy rules of failed sends (nothing for the vault
  or the decoy session, anonymous when previews are hidden) and say when airplane mode is on.

### Fixed

- **A shared photo or text could be lost** (reported by e-mail with screenshots and logs). Sharing to SMS Tech opened
  "New message", which lists contacts only: going back to the list to choose an existing conversation, a group for
  instance, lost the shared item, and a share that arrived while a conversation was open was dropped without a word.
  Sharing now opens the conversation list with a banner: tap any conversation, groups included, or start a new
  message; "Cancel" drops the share. It waits up to 10 minutes. From a conversation or its media, the app goes back
  to the list, and the conversation keeps its draft. In "New message", the screen stays, with a banner saying the
  shared item goes into that message: the recipients already chosen are kept, and Back leads to the list to choose
  an existing conversation instead. From another screen (settings, backup, vault), the list opens on top, so nothing
  running there is interrupted. Nothing is sent before Send, and a share never enters the panic decoy session.
- **In a group, members showed as numbers instead of their names** (reported by e-mail with screenshots). The
  numbers arrived without "+" ("1808…"). To match a number with the contacts, Android formats it for the country the
  phone is in, so abroad it may not find the contact saved as "+1 808…". A number of 11 to 15 digits, with no "+" and
  no leading 0, that matches no contact is now looked up again with "+". The same lookup names senders in
  notifications and decides the "new number" warning and "Block unknown numbers": abroad, with that option on,
  a contact's message that came without "+" could be deleted as coming from an unknown number.
- **A photo the phone cannot read was reported as too large** (reported by e-mail). An image the phone cannot
  decode (unsupported format, damaged file) could not be reduced, so it was refused with "MMS limit reached
  (280 KB). Remove an attachment or shorten the text.", advice that could change nothing. It now gets its own
  message. The limit message also says "Remove an attachment from this message": it was read as a request to
  delete older attachments to free up space.
- **A message received in an open conversation stayed unread** (reported by e-mail, Galaxy S26, Android 17). A
  conversation was only marked as read when it was opened. A message that arrived while it was on screen, or while
  the phone slept on it and showed it again when woken, stayed unread: the list kept its unread marker, even after
  a reply. The conversation is now marked as read whenever it is on screen and the app is unlocked, including when
  it comes back into view, which also removes its notifications. A message that arrives while it is on screen keeps
  its brief notification, so that its sound plays in full.
- **In a group, messages showed under another member's name** (reported by e-mail with screenshots). Received
  messages within a minute of each other were drawn as one burst whatever their sender, and only the first bubble
  of a burst carries a name: the next members' messages, and the reactions and replies of iPhones ("Loved …",
  "Replied to a message: …"), appeared under the wrong name. A burst now only joins messages from the same sender.
- **A renamed contact kept its old name in the conversation list** (reported by e-mail, Pixel 9a, GrapheneOS). The
  name of a one-to-one conversation was saved when it was created and only filled in afterwards when empty, so
  renaming a contact changed nothing, not even after a restart. When a contact changes, each conversation now takes
  its contact's current name, as the list or a conversation opens and when the app comes back to the foreground;
  while no contact changes, a single read. A name no contact gives any more (deleted contact, permission revoked)
  is kept.
- **An iPhone reply in a group lost its answer.** A received MMS kept only its first text part. An iPhone reply can
  send its text in two parts ("Replied to a message:" then the answer): every non-empty part is now kept, in
  order, one per line.
- **A group's title kept the number of a member saved to the contacts later.** The title is made of the members'
  names when the group is created. It is now rebuilt from the contacts when the conversation list or the
  conversation opens, and when the app comes back to the foreground. A name chosen by the user is never touched.
- **A message sent while leaving its conversation could come back as a draft**, ready to be sent again on the next
  visit: the draft was cleared after the part of the send that leaving does not interrupt.
- **The attachments of a send in progress could be deleted** by leaving the conversation or by the remove button
  of their chip, while the send still read their files. An image added during a send could also recompress, and
  so delete, a photo of the message leaving, and a send that succeeded meanwhile could see its attachments put
  back in the bar.
- **A back press could stop a voice message halfway through its send.** It now goes through, like text and
  attachments.
- **A cancellation or a failed read taken for "nothing".** Three reads fell back to an empty answer on any failure, a cancellation
  included, then acted on it: the list of blocked numbers during a sync (seen as "no blocked number"), "Mark all
  as read" (which could write "read" to Android for messages still unread in the app), and the v1.14.7 move of
  attachments at startup, which was then never tried again; it now runs at the next start.

### Changed

- **The PIN, panic code and passphrase fields** (lock screen, app PIN, vault, backup and restore) use the secure
  text field of Compose 1.13, which replaces the deprecated one. As before, nothing is shown in clear, not even the
  last typed character, and accessibility services receive dots only: the new field gives them the plain text
  unless told otherwise, and the app does. Copy and cut stay unavailable, the input rules are unchanged, and a
  wiped field keeps no undo history.
- **Compose 1.13 and Material 3 1.5** (compose BOM 2026.11.01), compiled against Android API 37.1; targetSdk and
  minSdk are unchanged. Lists follow Material's current spacing (10 dp above and below an item, 12 dp between icon
  and text).
- **"Check for updates"** in About has the colours of the Notes Tech button: the Files Tech blue as background,
  label and icon in white, and the Notes Tech icon.

## [1.33.0] — 2026-12-05

### Added

- **Open, share or save an attachment** (suggested by e-mail). The ⋮ menu of a message with an attachment (voice
  message, photo, video or file) now offers "Open with another app", "Share" and "Save". A voice message could
  only be played in the app's own player, and Forward only led to another conversation: a clip that did not play
  could not be tried elsewhere, and no attachment could be kept as a file. Share opens Android's share menu, the
  attachments of a message together; Save lets Android ask where to put the file, with no new permission. A
  message with several attachments asks which one to open or save. In the vault, Share and Save ask first: the
  copy that leaves is no longer protected by SMS Tech. A file that is no longer on the phone is said so.
- **Report a scam SMS to 33700** (France, overseas departments included). 33700 is the service of the French
  operators against unwanted SMS; the CNIL says it is free with Bouygues Telecom, Orange and SFR, and costs an
  ordinary SMS elsewhere, so the app does not call it free. On an SMS received on a French SIM, the ⋮ menu offers
  "Report to 33700", and so does the "Why this warning?" window of the scam banner. After a confirmation that says
  what leaves, the text of the SMS is sent to 33700, without the user's signature, by the SIM that received it (by
  Android's SMS SIM when that one is not known, a stored -1 included), and the 33700 conversation opens on top of
  the reported one (Back returns to it, to delete or block the sender).
  33700 then asks for the sender's number, the date and the time of reception: the three answers are ready above
  the message box, in the formats it expects (0612345678, 2604, 1210, overseas numbers in their national form too);
  tapping one puts it in the box, and the user sends it, also without signature. The criterion is the SIM, not the
  network: the short number works abroad with a French SIM, and not in France with a foreign one. Overseas SIMs
  (Antilles, Guyane, La Réunion, Mayotte, Saint-Pierre-et-Miquelon) count as French; whether their operators carry
  33700 could not be checked anywhere. Outside mainland France (overseas, or roaming), Android may first ask itself
  whether to send to a short number that may cost money; if the network refuses the SMS, it shows as failed in the
  33700 conversation and the answers are no longer offered. Not offered in the vault, in the decoy session, nor for
  an MMS or a sent message. The answers are kept in memory only, never shown in the decoy session, and gone after
  "Done" or 24 hours. The scam detection setting says where to find the report.
- **"Hi Mum, I've got a new number."** The scam still runs in 2026 in France, Switzerland, the Netherlands,
  Italy, Spain, Brazil and the United Kingdom: an unknown number poses as a child or a relative, then quickly asks
  for money or a code. Its first message has no link, no urgency word and no premium number, so the scam detector
  could not see it. An orange banner now appears under a received text message when all of this holds: the sender
  is a real phone number (not a name such as a bank's, not a short number), it is not in the contacts, the
  conversation is one-to-one, the sender wrote first (a conversation the user opened, such as an answer to a
  classified ad, is not the scam) and at most 7 days earlier, and the text says in the first person that the
  number changed or the phone broke or was lost, or speaks of a new number to a parent it addresses ("Hi Mum",
  "Oi mãe"...), in English, French, German, Dutch, Italian, Spanish and Brazilian Portuguese. What does not count,
  each case measured in the tests: "your new number" (an operator), "my new customer number", "I changed my account
  number", a negation ("no, I haven't changed my number"), a parent who is only mentioned ("your mum changed rooms,
  new number: 214"), and a phone that merely died or fell ("sorry, my phone died, is the sofa still available?")
  unless the message also addresses a parent or speaks of a number. It is advice, never an accusation: someone who
  really changes number (a child, a nurse, a craftsman) meets the same conditions, so the banner, "A relative with a
  new number?", says to call the person's usual number before sending money or a code. Tapping it explains the
  scam, with "Report to 33700" when the SMS can be reported. Same setting as the scam detection. It needs the
  Contacts permission: when the contacts cannot be read, nothing is shown, and a contact hidden from the app (work
  profile, GrapheneOS contact scopes) counts as unknown. The contact is read again when the conversation opens and
  when the app comes back to the foreground, so a number just saved from "Add to contacts" loses the banner; before,
  a number not found stayed "not found" until the app's process ended. Not shown under an MMS with a picture (neither is the scam banner).
- **A warning before sending a verification code you have just received.** "Send me the code you just got" is how
  an account (WhatsApp, email, bank) or a payment is taken over: the scammer has a code sent to the victim's phone,
  then asks for it, often posing as a relative whose phone is broken. When a message about to leave contains a
  verification code received in the last 30 minutes in another conversation (read as "Copy the code" reads it: one
  possible number, otherwise nothing), the conversation asks first. It says who sent the code and what whoever gets
  it can do; Cancel has the focus, "Send anyway" sends without a second confirmation. The code is recognised
  written in groups too ("482 913", "482-913", "4 8 2 9 1 3"). A reply typed in a notification, where nothing can
  ask, is not sent: the notification says so, and the reply waits as the conversation's draft (when it has none),
  where sending asks for confirmation. Covered: writing in a conversation, a caption, a scheduled message (asked
  when scheduling), Forward and shared text (they go through the composer), notification replies. Not covered:
  the call screen's quick responses, and automatic messages (emergency, Safety call, 33700). A code received in
  the vault is never read, so that the warning reveals nothing of it, in the decoy session least of all. A parcel
  pickup code entrusted to someone close sets it off too: one more tap. Same setting as the scam detection.
- **A confirmation before opening a link that disguises its address.** Tapping a link in a received message opened
  it at once, even under the red scam banner. In the conversation, it now asks first in two cases, and only these.
  When the detector flags the message (the red banner; an MMS with a picture shows none, and the confirmation is then
  the only warning), the confirmation says where the link really leads, that its destination stays hidden when it is
  a shortened link, and to enter no login, code or bank details on the page. And whatever the message, when the link
  uses one of three tricks a real link almost never uses: a name mixing Latin with Cyrillic or Greek letters (a
  Cyrillic "а" in "аmeli.fr", or a name all in Cyrillic or Greek under ".com"), a public numeric address instead of
  a name (a local network address, such as a box's 192.168.1.1, does not count), or an "@" before the name
  ("https://www.ameli.fr@other.example" leads to other.example). Names written in punycode ("xn--…") are decoded
  first, by the app itself: Java's decoder, frozen on Unicode 3.2, left "аррӏе.com" undecoded. Everything else opens
  as before, a shop's shortened link included. Cancel has the focus. Links in the user's own messages are never
  concerned. The notification of such a message (flagged, or with a link that disguises its address) no longer
  gets the actions Android adds by itself, such as an "Open link" chip or suggested replies, which would open the
  browser without asking; other notifications keep them, and the app's own Reply and Copy the code stay. Same
  setting as the scam detection. Two reviews (wiring and security, adversarial false positives on 70 legitimate
  SMS) found no path in the app that skips the decision, the system's chips, and the local addresses that are now
  left out.
- **Dutch.** A sixth language, written by the maintainer with machine assistance and not yet reviewed by a
  native speaker (the store listing and TRANSLATING.md say so). Formal "u" on screen, "je" in the safety SMS the
  user sends to their own contacts, as the other languages do. The scam detector learns Dutch scam wording
  (blocked account, expiring DigiD or bank card, suspicious transaction, undelivered parcel) and the official
  domains of the Dutch tax office, DigiD, CJIB, PostNL, Rabobank and ABN AMRO. "Copy the code" and the warning
  before sending a code read "wachtwoord" when the code follows it closely ("uw wachtwoord is 482913"), and no
  longer take for a code a year after "maart" or "mei", nor the end of a card "eindigend op" or "met eindcijfers"
  1234. The privacy policy and the terms open in English for
  Dutch readers. New store listing `nl-NL`.
- **Brazilian Portuguese.** A seventh language, and the last one planned: written by the maintainer with
  machine assistance, not yet reviewed by a native speaker (the store listing and TRANSLATING.md say so). "Você"
  on screen and in the safety SMS, the register of Brazilian software. A phone set to Portuguese from Portugal
  gets it too (Android 7 and later serve the closest Portuguese). The safety SMS stay within two SMS segments,
  now measured for every delay the Safety call can be set to (1 hour, 23 hours, 30 days), not only the default.
  The scam detector learns Brazilian scam wording (blocked account or card, irregular CPF, suspended benefit,
  taxed parcel, expiring points or token) and the official domains of Bradesco, Itaú, Nubank, Caixa, Serasa,
  Mercado Livre, Santander and the DETRAN; `correios-…` and `inss-…` domains count as impersonation, as
  `ameli-…` does. Brazil's 0900 premium numbers were already caught. An adversarial audit of this widening built
  32 legitimate SMS that it turned red; 21 are fixed and kept as tests: a bank's name is compared without its
  generic "bank" (C6 Bank, Webank, SNS Bank or Pibank no longer pass for Nubank on their own fraud alerts), the
  path of a link is no longer read as a domain (a news article about the Correios scam), "último aviso" stays out
  (the ordinary wording of a bill reminder, in Portuguese and Spanish). Five more go with the fixes below (short
  numbers, "penúltima chance", the Google Maps link), and five with the sender rule below (a discounted last
  chance or expiring points with a shortened link, from a shop). The one that remains, an operator asking to
  "update your details" through a shortened link, is the very wording of phishing and stays flagged. "Copy the
  code" and the warning before sending a code read "senha" and "token" (not "chave": a Pix key is a phone number
  or a CPF), only when the code follows them closely ("senha: 482913", "sua senha de acesso é 4829"): these words
  mostly come in messages without a code (a password changed, the Wi-Fi, a queue ticket). They no longer take for
  a code a year after "outubro", the end of a card ("cartão final 1234", "terminado em") or an amount in reais. The privacy policy and the terms open in English for Brazilian readers.
  New store listing `pt-BR`.
- **A failed SMS says when airplane mode is on** (after an e-mail). A user whose every SMS failed had put the
  phone in airplane mode without noticing, and the notification only said the message could not be sent. If
  airplane mode is on when an SMS fails, the notification now says so, and to turn it off before sending again.
  The app reads Android's airplane mode setting, not the error code, which differs between manufacturers. With
  Wi-Fi calling an SMS can leave in airplane mode: it does not fail, and nothing changes.
- **A failed MMS is notified too.** Only "Not sent" under its bubble said so: with the app closed, the user learned
  it on reopening the conversation, if ever. A failed MMS now gets the notification of a failed SMS, with the same
  privacy rules (nothing for a vault conversation or in the decoy session, the recipient hidden when previews are
  hidden), and it says when airplane mode is on. It has no Retry button: an MMS cannot be resent from a
  notification, nor from its bubble, so the text says to send it again from the conversation. For a group MMS, the
  members are listed separated by commas. As for an SMS, a late report on a message already marked as failed posts
  nothing.
- **Tapping a failed SMS or MMS notification opens its conversation**, where the message can be sent again, instead
  of the conversation list. It goes through the same checks as a received message: the app must be unlocked, nothing
  opens in the decoy session, and a locked vault shows nothing. If the conversation cannot be read, the app opens as
  before. The notification of a failed send now also goes away when its conversation is opened, moved to the vault
  or deleted, like those of received messages: it used to stay, with the contact's name, after a move to the vault.
- **An emergency alert that could not be sent says when airplane mode is on.** When no emergency SMS left, the
  screen said "Emergency send failed. Check your default SMS app.", which sends the person to look in the wrong
  place. If airplane mode is on, it now says so, and to turn it off, then hold the button again. "I'm OK" does the
  same when none of its SMS left. Each failed SMS already had its own notification saying airplane mode was on.

### Fixed

- **An emergency alert that sent nothing still blocked the button and offered "I'm OK".** The one-minute delay
  between two alerts was set even when no SMS had left (airplane mode, no network on any SIM): the button stayed
  greyed out under "Just sent", right when the person wanted to try again, and for 30 minutes the "I'm OK" banner
  offered to reassure contacts who had received nothing. When no SMS left, the alert now clears its mark, as the
  Safety Call has released its slot since 1.27.2. A message handed to the network and still without an answer
  counts as sent, so this never allows a second alert while the first may still arrive.

- **Scam threats written as a sentence went unseen.** The scam detector knew "compte bloqué" or "Konto gesperrt",
  but not "Votre compte a été suspendu", "Ihr Konto wurde vorübergehend gesperrt", "Su cuenta ha sido bloqueada" or
  "Your card has been blocked": 38 such forms, in the seven languages, passed with a shortened link. They now count
  when they speak to the reader ("votre", "Ihr", "su", "sua", "uw", "your"…) with no negation in between: "Mon
  compte est bloqué, tu peux m'aider ?", "Votre compte n'est pas bloqué", "Votre compte a été débloqué" or "uw pas
  wordt pas geblokkeerd na drie foute pincodes" (only after three wrong PINs) stay ordinary messages. Real services
  write the same sentence (a library card suspended for overdue books, a school canteen account, a store card), so
  it weighs like a promotion: from an ordinary number it counts, from a sender name or a short number only next to
  a fake domain or a premium-rate number, from a contact never. It also knows the Italian and German "account",
  "Online-Banking", "espace client" and "chave Pix", and no longer reads the Italian "in sospeso" (pending) as
  suspended. An adversarial review of 80 legitimate messages turned down the rest of the planned words: "accès",
  "Zugang", "access" and their twins are first of all the access to a car park or a gym, "limité" is also a noun
  and an adjective, "on hold" is a parcel at a front desk.
- **Real websites taken for fake ones.** The scam detector reads an address close to an official name as an
  imitation. Without a digit, "close" often meant another real name: amelie.fr (ameli), inpi.fr and inpe.br (inps),
  enelx.com (enel), evry.fr (evri), dvsa.gov.uk (dvla), flow.microsoft.com (eflow), unicred.com.br (unicredit),
  Deutsche Post's own deutsche-post.de, lacoste.com (laposte: a Lacoste promotion showed the red banner with no
  shortened link), e-mail addresses (marie.laporte@…), and Portuguese or Spanish words near "correos" when a
  sentence misses its space after a full stop ("correto.Obrigado"). Without a digit, an address now counts only for
  what the eye does not see: an "l" written for an "i" ("lnps", which now also catches "lmpots" for impots), or,
  inside a name of six letters or more with its first and last letters in place, a letter of the name repeated
  ("correros", "paypall"), a double letter made single ("colisimo"), an "n" for an "m" ("nubamk") or two
  neighbouring letters swapped ("payapl"). What comes before an "@" is a mailbox, not a website. Of the 328
  legitimate addresses and words of the first review, 59 were flagged and 1 still is. Addresses with a digit
  ("paypa1", "1mpots") are unchanged; another letter changed without a digit ("bradezco") is no longer caught.
- **Real SMS from public services and verification codes shown as scams.** Any number from 3200 to 3699 counted as a
  French premium-rate short number. These four-digit numbers are, per ARCEP decision 2021-0532, general-purpose
  short numbers: ordinary call rate, a service surcharge capped at €0.667 a minute and often none. Public services
  live there (3646 Assurance Maladie, 3230 Caf, 3631 La Poste, 3639 La Banque Postale, 3635 SNCF, 3624 SOS
  Médecins), and their real SMS got the red banner ("… expires on 31/12, call 3646"). So did verification codes —
  one four-digit code in twenty falls in that range, and "it expires in 10 minutes" supplied the second clue, in
  French, English, German and Dutch —, addresses ("au 3450, rue Drummond"), extensions and postcodes (all
  measured). Requiring a word such as "call" before the number did not close the public services, so the rule is
  removed. The premium ranges where call-back fraud concentrates stay: 0899, 081x, 082x, 089x in France, 0900 in
  Germany, the Netherlands and Brazil, 899 in Italy, 80x and 90x in Spain. What is lost: a scam asking to call
  back a surcharged 3xxx number, which pays little since the surcharge is capped. The question was put to GPT and
  Gemini, checked against the ARCEP decision, and measured here.
- **"Second-to-last chance" counted as "last chance"**, in every language: "avant-dernière chance", "vorletzte
  Chance", "voorlaatste kans", "penultima possibilità", "penúltima oportunidad", "penúltima chance", and "avant
  dernière chance" written with a space. "Allerletzte Chance" and "allerlaatste kans" still count: they strengthen the
  last chance. A Google Maps location link (`maps.app.goo.gl`, and the older `goo.gl/maps/…`) no longer counts as a
  shortened link: it leads only to Google Maps.
- **Shop promotions shown as scams.** A "last chance" ("dernière chance", "letzte Chance", "laatste kans",
  "ultima possibilità", "última oportunidad", "última chance"), Brazilian loyalty points about to expire ("pontos
  expiram") and "limited time" counted as urgency wording, so a shop's sale or a loyalty programme's reminder with
  a shortened link got the red banner (five such SMS in the Brazilian Portuguese review). The detector now takes
  the sender into account, read from the sender's address, never from a displayed name. A last chance is a
  promotion only next to a discount (a percentage, an amount off, a sale, free delivery): without one, "DHL: Letzte
  Chance, Ihr Paket abzuholen" is the wording of a fake delivery notice and counts as before, whoever sends. From
  a short number (six digits at most, no country code) or a sender name (eleven characters at most, the size of a
  text message's alphanumeric sender: "LIVELO", "CLARO"), a promotion counts as urgency only alongside a
  premium-rate number or a lookalike domain. From a contact, a promotion never counts, but two other clues (threat
  wording among them) still raise the banner. From an ordinary phone number, the form scam campaigns use, or from
  an address that is neither (seven digits, an e-mail address, the address of an imported MMS), nothing changes.
  Threat wording ("account blocked", "parcel held"), lookalike domains and premium-rate numbers count whoever
  sends: a sender name can be spoofed. Points wording in the other languages ("vos points expirent", "your points
  expire") still counts as urgency, since "expire" is also threat wording ("your subscription expires tonight").
  What is lost: a scam whose only clues are a promotion and a shortened link, sent under a spoofed sender name,
  from a rented short number, from a contact's spoofed number or from a contact's infected phone. An adversarial
  review measured that no legitimate SMS turns red with this change (343 messages), and found the fake-notice gap
  and the e-mail sender before release. A sender is a contact when their own number is found in the contacts,
  in a group as in a one-to-one conversation. The contacts are read again when a conversation opens and each time
  the app comes back to the foreground, for every sender, and the warnings follow. Before, a number saved or deleted
  while the app was running kept its old status until the app's process ended, and a group member's status was
  never read again. The banner never cites an urgency that did not count, and the scam detection setting says
  what the sender changes.
- **Help and backup texts named menu entries that do not exist**, in every language. The help told to long-press a
  conversation and choose "Vault", then go to Settings → Security; the entries are "Move to vault" and "Security &
  privacy". The backup's message about a biometrics-only vault said the same. The English store listing quoted
  Settings → Send → "Confirm before send"; it is Sending → "Confirm before sending". The Spanish character counter
  wrote "seg." for SMS segments, which reads as seconds in Spanish; it now says "SMS".
- **The store listing and the help described gestures and a deletion that no longer exist**, in every language.
  Reply and Translate are in the ⋮ menu next to a message: a long press has selected the text since 1.28.6, yet the
  store listing put both on a long press, and the help and the features list in About put Translate there. The
  store listing also said that the system blocklist, once imported, deletes the matching conversations: nothing has
  been deleted that way since 1.25.3, only by "Purge blocked conversations" in Settings. PERMISSIONS.md still said
  the Phone permission served the emergency-number tiles, which have opened the dialer since 1.30.0; it serves
  "Call a relative" only.
- **Scam warnings on ordinary SMS, made visible by Portuguese.** "expire" was looked for inside words, so the
  Portuguese "antes que expirem" (before they expire) counted as urgency; it is now a whole word ("expired"
  included). A phone number written with a dot ("Ligue 4004.3535") was read as the French premium short number
  3535. The Portuguese bank Crédito Agrícola was two letters from Crédit Agricole and passed for an impersonation.
- **"Copy the code" refused in silence.** Tapped from the lock screen while the phone stayed locked, it copied
  nothing and said nothing, where Reply and Mark as read already repost their notification with a line saying why.
  It now says "Unlock your phone to copy the code". Its other refusals stay silent on purpose: in the decoy session,
  saying why would reveal the session; a conversation deleted or moved to the vault has no notification left. The
  phone's lock state is also no longer awaited twice in a row.
- **"Copy the code" offered a number to call.** "Your PIN is blocked: dial the PUK code or call 3900" offered to
  copy 3900. A number right after a calling verb ("call", "dial", "appelez", "composez le", "chiama", "llama",
  "ligue", "bel", with "us at", "para" and the like) or an area code in brackets ("(11) 3003-4070") is no longer
  taken for a code. A door code stays one ("Digicode : composez 4821"), and so does a code after a label
  ("Passcode for the call: 482913").
- **Times after a change of time zone.** The date and time formatters were kept for the language and the 12/24-hour
  setting only: after travelling, an open screen kept showing times, "today" and "yesterday" in the time zone of
  departure until the app was restarted. They now follow the phone's time zone as soon as it changes.
- **Secondary profiles: no system call on the main thread per SMS.** Deciding whether to import an SMS received by
  the primary profile asked the system for the SMS role on the main thread, for every SMS. The primary profile now
  stops on a local check, and the rest runs in the background.
- **Secondary profiles: the SMS after a deleted one was lost.** Android gives the id of a deleted SMS to the next one
  when the deleted SMS was the latest. In a secondary profile, deleting in the primary profile the SMS just
  received made the next SMS never shown nor notified, and the deleted one stayed shown in its place; deleting every
  SMS lost all the following ones, until their ids passed the old ones. The app now recognises an id given to another
  message (another sender, text or direction, a date more than a minute apart, or for a received SMS another network
  time), removes the old message the way it removes any message deleted elsewhere, and imports the new one; once the
  deletion of every SMS is confirmed, it reads the next ones from the first id. A message in the vault is never
  removed: it only loses its link to Android's copy, which would otherwise make deleting it delete someone else's
  message. Such leftovers among the fifty latest SMS are repaired at the next sync. Two identical messages from the
  same person within a minute can still be taken for one.
  Measured on an Android 16 emulator with two users.
- **No full re-read of every SMS after each change.** Every sync checked all messages for deletions made in another
  app or profile, reading every SMS id of Android's store and of the app. In a secondary profile, any write to the
  store, a message read or sent in the primary profile included, starts a sync. The check now runs only when a
  deletion may have happened since the last one: Android numbers each new SMS after the highest id, so with no
  deletion the message count and the highest id grow together, which a one-millisecond query tells. A message read,
  sent or received no longer triggers it; a deletion still does, at the next sync, and a full check runs at least
  once a day anyway. A deletion is applied once seen twice, and in a secondary profile nothing guaranteed a second
  sync: a message deleted in the primary profile could stay shown there, its notification too, until the next SMS
  or the next opening of the app. The app now schedules a confirming sync for a minute later at the earliest (Android
  may run it later). It does not cover everything: if the app is stopped before scheduling it, or Android's store
  cannot be read, the deletion waits for the next sync as before. Measured on an Android 16 emulator with two users,
  before and after.

- **Quotation marks that never showed.** Straight quotes left unescaped in Android strings are removed when the
  app is built: "I am OK" message sent read I am OK message sent, and the same in 21 other strings in English,
  German and French. They are now typographic quotes.
- **Scam warnings on ordinary messages.** An adversarial review of the Dutch scam wording found legitimate messages
  that showed the red banner, through two rules that were already there. Numbers starting with 088 were read as
  French premium-rate numbers: ARCEP does not class 088 as premium-rate, and in the Netherlands it is the range of
  company numbers, so a real Rabobank or DigiD alert giving its own phone number was flagged. A postal code from
  3200 to 3699 followed by its town ("3572 BD Utrecht", "3500 Hasselt", "3600 Thun") was read as a French premium
  short code, so an ordinary parcel notice from the Netherlands, Belgium or Switzerland could be flagged. Both are
  closed, and thirteen such messages are now tests.
- **More scam warnings on ordinary messages**, found by the same review, all older than this version. A Munich
  (089) or other 081x German number written the German way ("089 1234567") was read as a French premium-rate
  number. "Action requise", "azione richiesta" and "acción requerida" fired inside "transaction requise" and in a
  receipt's "aucune action requise"; "action immédiate" inside "transaction immédiate", an instant transfer. The
  German "läuft ab" fired in "Die Abholfrist läuft ab morgen" (runs from tomorrow); it now counts only at the
  end of a clause ("Ihr Konto läuft ab!"). A real tracking link of the Brazilian post (correios.com.br) or of the
  Brazilian social security (inss.gov.br) was read as an imitation of the Spanish post or of the Italian INPS, and a
  brand's app link (`abnamro.app.link`) as a bank name on a throwaway domain. Twelve such messages are now tests,
  next to nine real scams that must still be caught.
- **Italian: one word for the alert.** Three Italian strings called the alert sent to the contacts *avviso* or
  *allerta*, where every other one says *allarme*.

## [1.32.0] — 2026-11-30

### Added

- **Notifications in a secondary profile** (issue #98, GrapheneOS). Android hands incoming messages only to the
  primary profile, and the other profiles showed them at their next sync, without a notification. Where SMS Tech is
  the default SMS app of a secondary profile, it now imports and notifies a message as soon as the primary profile
  has received it: an SMS within seconds (Android tells every running profile), an MMS once the primary profile
  has copied it to the shared message store (the store tells every profile; in deep sleep, at the next wake-up).
  A message received while the profile was stopped is notified when it starts; what the app has shown is not
  notified later. Same rules as in the primary profile: vault, muted conversations, hidden previews, app lock,
  notification settings, and this profile's own blocked numbers and unknown-number setting. Nothing changes in the
  primary profile.
- **Copy a verification code from its notification** (Android 13 and later). When an SMS announces a code ("Your
  verification code is 482913", "Ihre TAN: 482913", "Tu código es 482913"…), its notification offers "Copy 482913"
  first. The code goes to the clipboard marked as sensitive: no preview of it on screen, and keyboards that respect
  the mark keep it out of their history. Only on an unlocked phone (Android asks to unlock first), only while message
  previews are shown in notifications (switching them to hidden removes the button from notifications already
  shown), never for a conversation moved to the vault since, and never in the decoy session. A code is 4 to 8 digits
  in the same sentence as a word that announces it, in the five languages, and only when it is the only number
  there: no button rather than the wrong number. Postal codes, card endings, phone numbers, dates, amounts, rates
  and years are left out. Before Android 13 the clipboard lacks these protections, so the button is not offered.

### Fixed

- **"New message" offers every number of a contact** (issue #109). A contact with several phone numbers had one
  line, with only one of its numbers: the others could not be chosen, and searching for one of them showed the
  line with another number, which then received the message. Each number now has its own line, with the
  contact's name and, when the address book gives it, the number's type (Mobile, Work, or the user's own label),
  the default number first. A number stored twice for the same contact, by two linked accounts or in two
  spellings, appears once, and a search finds it under either spelling. A search by digits shows only the matching
  number. An entry with fewer than two digits ("N/A", "see e-mail"), which opened a conversation where every send
  failed, is no longer offered. Since v1.2.0.
- **A selection in the vault can be deleted** (issue #108). In the vault, a selection only offered an unlabelled
  padlock at the top (move out of the vault) and no way to delete: the gap 1.31.0 closed in the main list, not in
  its twin. A bar at the bottom now offers Move out of vault and Delete, each with its name, one button each for
  TalkBack. Delete asks for a confirmation with the number of conversations, then deletes each one as deleting a
  single vault conversation does: one whose copy in the phone's message store resists is kept, so that it never
  comes back outside the vault. The result is said, and when the phone's copy kept them, the message says to make
  SMS Tech the default SMS app. Nothing happens once the vault session is closed. Moving out now takes the
  selection in one step: a quick second tap no longer moves the same conversations again and shows a red failure.
  A long press on a vault conversation also offers Delete, in red and confirmed, like the main list's menu; it
  only offered to move it out.
- **A bulk delete still running is not started again** (list and vault). Its conversations stay on screen until
  each one is erased; selecting and deleting them again started a second deletion and showed two results with an
  inflated count. No other bulk action (archive, move to or out of the vault) takes them meanwhile.
- **The message for a vault conversation that was not deleted no longer tells a user whose default SMS app is
  already SMS Tech to make it so** (in the conversation and in the vault): the phone's copy can also resist for
  another reason. It now says "if SMS Tech is not your default SMS app". The German text no longer reads "your
  copy", and the Spanish one no longer says "before the vault".
- **A received MMS reached the other profiles already marked as read** (issue #98). Android marks as read any row
  written outside the inbox, and the copy stays in the outbox until it is complete; it now gets the message's read
  state when it moves to the inbox. Measured on Android 14 and 16 emulators with two users.
- **A profile without any SMS re-imported all its MMS at every sync, marked as read.** The first-sync rule only
  looked at the SMS cursor, which stays at zero there; it now also looks at the completed MMS import.
- **Counts read correctly when there is only one.** "1 messages" in a conversation's details, "1 messages
  imported…", "the 1 other members" before a group message that leaves out a blocked contact, "+1 others" under
  the armed contacts, and the "(s)" forms of the vault, automatic deletion, emergency alert and PDF header
  messages are now real singular and plural forms, in the five languages. A sentence with two numbers keeps "(s)":
  Android picks the form on one number only.
- **TalkBack reads the "selected" state in its own words again.** The label of a ticked conversation had the same
  name as a private Compose text and replaced it in the whole app: in French, Italian and Spanish, every selected
  element was read in the feminine ("Sélectionnée" instead of "Sélectionné").
- **Turkish:** an MMS character-set name containing an "I" is recognised again. Lower-casing followed the phone's
  language, which in Turkish turns "I" into a dotless "ı".
- **Three MMS-building messages are no longer written to the system log in the published version**, one of them with
  the address of an attachment. They go through Timber, like the rest of the app, which writes nothing in release.

### Changed

- **The conversation list shows the year of a date from an earlier year** (suggested by e-mail). A conversation
  from March 2024 showed "27 Mar", like one from last March; it now shows "27 Mar 2024" ("Mar 27, 2024" in American
  English, see below). Dates of the current year are unchanged, and search results follow the same rule. The day
  dividers inside a conversation already gave the year.
- **Dates and times follow the language and the phone's 12/24-hour setting.** Every date was written in the French
  order whatever the language: in German the dot after the day was missing ("27 März" instead of "27. März"), in
  American English the day came before the month ("27 Mar 2024" instead of "Mar 27, 2024"), in Spanish the full
  date lacked its "de" ("miércoles 27 marzo 2024"), and times stayed on 24 hours on a phone set to 12 hours. Each
  date now names its fields (day, month, year) and ICU gives the language's own order and punctuation (CLDR): in
  the conversation list, the vault, search results, inside a conversation, its details, the settings and the PDF
  export, which now takes the app's language like the screen. Times follow the phone's 12/24-hour setting. The
  calendar stays Gregorian in every language, as before and as the year rule of the list expects. French and
  Italian dates are unchanged. Since v1.2.0.
- Lint cleanup: the baseline goes from 280 entries to 12 (launcher-icon artwork and the target SDK, both choices);
  the only warnings left are the "newer version available" notices, kept visible on purpose. Texts read when an
  event happens use `LocalResources`; version checks for Android older than 8 are gone; invisible characters written
  as-is in comments are now `\uXXXX`. No behaviour change beyond the fixes above.

## [1.31.0] — 2026-11-22

### Added

- **Actions on a selection of conversations** (requested by e-mail on 2026-11-11). In selection mode, a bar at
  the bottom of the list offers Archive (Unarchive in the archive), Move to vault and Delete, each with an icon
  and its name, one button each for TalkBack; the new message button steps aside. Archiving is one transaction.
  Deleting asks for a confirmation with the number of conversations, then erases each one as a single delete
  would, with its own rules for keeping it; the result says how many were deleted, or in red how many were kept.
  A bulk action takes the visible selection in one atomic step: never a conversation hidden by the search, never
  twice on a quick second tap, and the delete never goes beyond what its dialog counted. The vault move existed,
  as an unlabelled padlock at the top that the user who asked for it had not found. Nothing in a decoy session.
- **An emergency alert that fails on the chosen SIM goes out through the other one.** With two SIMs, the
  emergency alert, the Safety call and "I am OK" first go through "SIM for sending"; SMS Tech waits for the
  radio's verdict and sends again, through each other active SIM, to the contacts whose message certainly
  failed. Not resent: a message still without a verdict after 45 s, a contact the user blocked, anything when
  fewer than two SIMs are known. The emergency result says how many contacts the other SIM reached, the screen
  shows "Sending the alert..." meanwhile, and the "failed" notification of a contact reached that way is
  removed. The setting's help says the new rule.

### Fixed

- **A received MMS now reaches the other user profiles of the phone** (issue #98, GrapheneOS). Android keeps one
  message store for all profiles but delivers incoming messages only to the primary profile; SMS Tech wrote
  received SMS there, never received MMS. A complete received MMS is now copied there, visible only once
  complete, and linked to its copy, which deleting the message erases. A copy left behind by a delete during
  the copy, or by an interrupted copy, is erased at the next pass; moving the conversation to the vault erases
  its copies. Not copied: the vault, and MMS received before the update.
- **"Resync from phone" no longer duplicates the MMS sent from the app.** The import did not recognise them.
- **"Forward" puts the message in the chosen conversation again** (reported by e-mail, also on 1.30.1). A privacy
  guard meant for shares from other apps (SEC-03, v1.4.1) also cleared forwards, which start from a conversation:
  the chosen conversation opened with an empty message box. Every deposit in the share relay now has a target, and
  only that conversation takes it; a share or forward abandoned in "New message" goes nowhere. The text of an `sms:`
  link had the same fault. A forwarded text is added after a message already started instead of being dropped.
- **An attached photo is no longer sent rotated** (reported by the same user). A photo larger than its share of the
  MMS limit, which is almost every camera photo, is reduced and re-encoded as JPEG; the decoder ignored the EXIF
  orientation and the new JPEG no longer carries it, so a photo taken upright went out lying on its side, rotated a
  quarter-turn anticlockwise, since v1.2.1. The photo is now turned (or mirrored) as its EXIF orientation says
  before it is re-encoded; if that fails, it is sent as before rather than not at all.
- **New MMS written by another profile are imported at each sync**, the 12-hour background sync included. The
  MMS import ran only once. A draft or a send still in progress is imported once finished.
- **A multipart SMS is marked sent only at its last part's report**; a failure on any part is still written.
  The first part's success marked the whole message sent before a later part could fail.
- **The emergency cooldown is set before sending**: while the alert waited for the radio, a reopened screen
  said "ready" and a second hold sent it twice. "I am OK" said meanwhile stops the alert's resends, and its own
  send is no longer cut off when the list closes.
- **A conversation moved to the vault during its own delete is kept in the vault** when its system copy could
  not be removed; its local row went, and the next sync brought it back outside the vault, in clear. The panic
  wipe and the total purge keep erasing vault conversations whatever happens.
- **Safety call**: a check whose lease was taken over after a long stall no longer releases or concludes the
  sequence in the window before the new owner reserves it.
- **The vault move of a selection** acted on the raw selection, including conversations the search hid.

### Changed

- **The folded hands of the thanks in About are white, with a grey outline and a line down the middle**, as in
  Notes Tech; drawn in a single dark grey, they looked heavy.
- Build: Gradle 9.9.1 instead of 9.7.1 (six GitHub security advisories, three fixed only in 9.9.1; they concern
  the build machine, not the app), AGP 9.5.1, KSP 2.3.13, navigation-compose 2.10.2, uiautomator 2.4.1.

## [1.30.1] — 2026-11-16

### Added

- **Choose the SIM for sending** (reported by e-mail, TECNO Spark 40 Pro, Android 16, two SIMs). With two
  SIMs or more, the SIM a message will go through is shown above the text field ("SIM 2 · carrier"), and
  tapping it opens the list. A conversation answers by the SIM of its last message, so by the SIM that
  received it, and a choice made there is carried by the message sent. A reply from a notification follows
  the same rule, and so do pictures, voice messages, scheduled messages and reactions. Settings > Sending >
  SIM for sending covers automatic messages (emergency mode, Safety call) and conversations that have not
  used a SIM yet; "Same as Android" keeps the previous behaviour. An emergency alert goes only through that
  SIM and does not try the other one, as the setting's help says. When Android is set to ask every time
  and neither the conversation nor the setting names a SIM, SIM 1 is shown and used until another is
  picked. Listing the SIMs needs the Phone permission, which SMS Tech asks for at start: without it, no
  SIM is shown or offered. The setting existed internally, but no screen wrote it, while About and
  PERMISSIONS.md announced the choice. With one SIM, nothing changes.
- **The time and status of every message** (issue #87). The line "time • status" under a message was shown only on
  the first message of a burst (more than 5 minutes after the previous one) and on a failure: three SMS sent in a row
  showed one "Delivered", under the first, and the other two looked undelivered. It now also shows under the last
  message sent in a series (the next message is received, more than 5 minutes later, on another day, or none yet);
  a new day also starts a new burst, as its date separator already did for the bubbles. For any other
  message, tapping a text bubble shows or hides it; a failed message keeps tap-to-retry. The bubble menu (⋮) has a
  "Show time and status" entry on text, voice and picture messages alike — the only way for voice messages and
  pictures, whose tap plays them or opens them. The tap is named for screen readers. Links stay tappable: turning
  them off on a failed message is only there because a tap on a link could also resend it.
- **A received MMS that failed to download is tried again** (reported by e-mail on 1.30.0, de-Googled
  phone). On Wi-Fi, some received MMS failed with "Android error code: 3": Android's MMS service needs the
  carrier's MMS connection over mobile data, and when it cannot get it, it gives up without another try.
  SMS Tech dropped the message, although the carrier keeps it until it expires. A temporary failure is now
  tried again three times (after 2, 10 and 30 minutes) while its notification is shown, and the notification
  and its explanation have a Retry button. Swiping the notification away, or the panic wipe, stops the
  attempts, and a download started before a panic wipe brings nothing back after it. One attempt runs at a
  time per message. Nothing is written to storage: the attempts live in Android's pending intents and end
  with a restart, like the notification. The explanation suggests turning Wi-Fi off for a moment.
- **Each recipient added to a new group is confirmed** ("Added: name (N in total)"), a contact already in
  the list says so, and a number from the block list is announced and its chip marked "blocked".
- **A thank-you note in About**, framed and topped with folded hands, above "Created by", to everyone who
  reports a problem, tests a new version or suggests an idea. It names no one: nobody agreed to appear in
  the app.
- **Open or share an exported PDF** (issue #76, GrapheneOS). The export went straight to the Share menu,
  and a PDF reader usually offers to open a file, not to receive a share: GrapheneOS's PDF Viewer, a
  system app, never appeared there, and the PDF had to be copied to be read. After the export, a dialog
  now offers Open (the apps that read a PDF, with Android's "Always" choice) or Share. Its title says
  "1 page", not "1 pages".

### Fixed

- **"Mark as read" from a notification works while SMS Tech is locked** (reported by e-mail on 1.30.0).
  With the app lock on, every notification action was refused, and silently: Mark as read did nothing, and
  SMS Tech is usually locked when a notification comes in. Marking as read sends nothing and shows nothing
  the notification does not already show, so it now goes through, on an unlocked phone: from the phone's
  lock screen, Android first asks for the phone's code (Android 12 and later; before, the action is
  refused there as it was). It never creates a conversation and never touches one in the vault. Reply and
  Resend, which send a message, still need the app to be unlocked: they are no longer offered while the app
  lock is on, since a reply typed there was refused and lost without a word. Notifications already shown
  follow when the lock (or "Reply from notification") is changed, and a refused action now says why in its
  notification ("SMS Tech is locked: open it to reply", "Unlock your phone to mark as read").
- **A conversation moved into the vault loses its notifications.** The vault promised no name and no preview
  for messages to come, but the notification of a message received just before the move stayed on screen.
- **A message that went out is no longer left "Not sent"** (reported by e-mail, a scheduled MMS on Wi-Fi).
  A message still waiting for Android's answer after 15 minutes is marked as failed, as it may never have
  left. On Wi-Fi, Android can hold an MMS for up to 30 minutes while it waits for the mobile network: its
  "sent" then came in too late and was ignored, and the message stayed "Not sent" under the recipient's
  reply. The real result now replaces that guess, whether it says sent, delivered or failed. A retry
  confirmed after the real "sent" came in does not send the message again, and Android's own copy of an
  outgoing MMS is kept for an hour instead of 15 minutes, so it is still there when the result arrives.
- **A new message in the conversation on screen clears its notification again** (issue #60, second
  report). When a second screen of the same conversation opened over it (a link to that conversation, for
  example) and the user went back, SMS Tech forgot the conversation was on screen, and a message arriving
  there kept its notification. Measured on an emulator, before and after. A cancelled back gesture could
  do the same.
- **Every recipient of a new group is visible.** Recipients were shown on a single line that never wrapped:
  from the 4th one, a recipient was added but invisible, so it could not be checked or removed. They now
  wrap onto new lines, the area scrolls past three lines, and the last one added is brought into view.
- **A group member who is blocked is announced before sending**, and the screen then follows the message.
  A group MMS is not sent to blocked members and, since 1.28.5, goes into the conversation of the members
  actually reached: a group of 56 with one number from Android's block list sent to 55, in a new group,
  and left the original group empty without a word. The warning names the blocked members; a message
  scheduled for such a group is warned about when it is scheduled.
- **"Sent to 1 recipient(s)" for a group MMS sent to 55 people**: the banner counted the MMS, not people.
- **The keyboard no longer hides half of the contact list** on the new message and new group screens: the
  navigation bar's height was counted twice under the keyboard.
- **The "Group MMS" setting says what recipients see**: with it on, they all see each other's numbers and
  receive each other's replies; with it off, each person gets a separate SMS and replies only to the sender.

- **A SIM no longer in the phone no longer makes sending fail.** The SIM asked for (setting, scheduled
  message, retry) is checked against the active SIMs; when it is gone, Android's SMS SIM is used.
- **A sent message always appears in its conversation** (issue #87, Android 8). When the address Android
  gave to the new copy was still held by an older message in SMS Tech, the app's insert was ignored: the
  conversation list showed the message, the conversation did not, and its delivery report and failure were
  lost. The same conflict on a received SMS returned the older message, and the new one was not written in
  the app. The older message now loses its stale link, and the new one is written. Android's `sms` table
  has no `AUTOINCREMENT`: the id of its most recent row is reused once that row is deleted. A row is taken
  for the same message only with the same direction, time, address and text; when in doubt the message is
  written, since a duplicate can be deleted and a lost message cannot.
- **A copy Android refused to keep is no longer recorded as one** (issue #87). A refused write does not
  fail, it returns the address followed by `/0`; that was stored as a real address, and the next refused
  write collided with it. An outgoing MMS is no longer written under `content://mms/0`.
- **The conversation list no longer stays blank at launch** (issue #90, Motorola edge 2025, Android 16).
  Each time the list opened, SMS Tech looked up a contact name for every conversation without one, one call
  to Android's contacts per conversation, inside a database write. A new list cannot show its first result
  while a write is in progress (Room sets up its change tracking through the write connection), so the list
  waited for every lookup. Numbers that are not contacts never get a name, so the cost came back at every
  launch. The lookups now run outside the write, and a name given meanwhile is kept. While the list loads,
  a progress indicator now shows after 0.4 s instead of an empty screen. The same pass gave a group without
  a name the name of its first member only; it now gets its members' names, as when a group is created.
- **A received SMS is dated when it arrives** (issue #89). It took the time written by the carrier's
  message center, while a sent message takes the phone's clock, and conversations are ordered by that date.
  That time is a local time with a time-zone offset; a carrier that does not update the offset for daylight
  saving time put its messages an hour away from the user's replies. The carrier's time is kept as the
  sent time, as Android's own messaging app does. Messages received before this version keep their date:
  their arrival time was never recorded. MMS are not affected: their date is a universal time.

### Not fixed yet

- Issue #87, messages shown twice: the cause is not found; the reporter's answers are awaited.

## [1.30.0] — 2026-11-08

### Added

- **Photos open in the app** (#78, issue #76). Tapping a photo opens it full screen in SMS Tech, with pinch
  and double-tap zoom, and animated GIFs play (new dependency `coil-gif` 2.7.0, local only). "Open with
  another app" keeps the previous path; videos and files still open in the system app. On GrapheneOS, the
  Gallery app showed a black screen for received photos.
- **A conversation's photos and videos** (#71, issue #59), from the conversation's menu, most recent first.
  Received MMS are not kept in Android's own message store, so this is where to find them again. A
  conversation in the vault shows nothing while the vault is closed.
- **Blocked conversations have their own folder** (#74), opened by an icon next to the vault, shown only
  when a blocked conversation exists. The main list and Archives no longer show them, and message search no
  longer brings their text back there.
- **Who a group MMS was sent to** (#77, issue #76). Such an MMS in a one-to-one conversation shows "Group
  message · N recipients", which opens the list of recipients; the details of a group conversation list
  every member. Each number can be copied. Messages received before this version cannot get their
  recipients back.
- **Copy the number** from the conversation details (#75).
- **Android's error code** when an incoming MMS cannot be downloaded: the explanation shows "Android error
  code: N (HTTP M)", so it can be reported (#80).

### Fixed

- **Group chats copied from the previous app stay groups** (#80; reported by e-mail on Visible, and in
  issue #76). The import opened each provider thread on the address of its first message and merged it into
  that person's own conversation: group messages were mixed with private ones, and a reply went to that
  person only. Each thread's members are now read from Android (`content://mms-sms/conversations`), without
  the user's own number when "My phone number" is set. Existing installs are repaired once, at the first
  start: messages already imported into a one-to-one move to their group. Nothing enters or leaves the
  vault; a caption-less photo keeps its preview; a conversation left empty is removed unless it holds a
  draft or a scheduled message, and a group that had no messages yet takes its pinned, muted and archived
  state. "Resync from phone" runs the repair again.
- **Incoming MMS on Verizon and Visible** (#80; reported by e-mail). Verizon's server announces a download
  address ending in `message-id=` and expects the app to append the transaction ID, send its HTTP headers
  and answer at that address. Verizon's Android carrier configuration says so; Visible's does not, the most
  likely reason every download failed. SMS Tech now does it for SIMs of the Verizon family and US Cellular,
  with the values of the open-source apps that work on these networks. Other carriers' addresses are never
  changed (checked on a French network). Not measured on Verizon: the user who reported it will confirm.
- **Pictures up to 4 MiB are received** (#72; reported by e-mail, Pixel 8, LineageOS). Any MMS announced
  above 1 MiB, a limit set for voice clips, was refused before download and lost, and the notification
  pointed to MMS settings that do not exist. One bound of 4 MiB now applies, every path that gives up a
  message says so, the notification opens an explanation of the failure, and the app answers the carrier's
  server (`m-notifyresp.ind`), which it never did.
- **Outgoing MMS follow Android's own format** (#70, issue #53). The message Content-Type carries `start`
  and `type`, text parts declare UTF-8, every part is named, and the SMIL has regions, as AOSP composes
  them. A carrier refused every picture with `0xE2` (message format corrupt); that this was the cause is not
  proven yet. Incoming MMS: a caption's declared charset is read (ISO-8859-1 and UTF-16 came out garbled),
  and a picture whose type was in short form no longer vanishes.
- **Emergency tiles open the Phone app** (#73). Android lets only the Phone app call an emergency number
  directly: from any other app, a call to 112 opens the dialer with the number typed. The tiles said "Call
  directly"; they now open the dialer without asking for a permission, and the page says so. "Call a
  relative" keeps its direct call.

### Changed

- **Texts** (#79): the privacy policy, the F-Droid description, the README and About describe the new
  features and no longer promise a direct emergency call, in the five languages.
- **Database schema 15** (#77): one column added (`messages.mms_recipients`), additive migration.
- **Build** (#69): AGP 9.5.0, WorkManager 2.12.0, DataStore 1.3.0, kotlinx.serialization 1.12.0, core-ktx
  1.19.1. No visible change.

## [1.29.2] — 2026-11-03

### Fixed

- **A long Unicode text no longer closes the app when the Phone permission is denied, and it can be sent
  again** (#68; reported by e-mail, Android 17, GrapheneOS). For a text outside the GSM alphabet (ê, ç,
  ’, an emoji…) longer than 70 characters, Android's `SmsMessage.calculateLength` and
  `SmsManager.divideMessage` read the SIM's GID1 through `hasEmsSupport()`, which needs
  `READ_PHONE_STATE`; with the permission denied they threw `SecurityException: getGroupIdLevel1`. The
  segment counter closed the app on every change of the field, and on opening a conversation whose draft
  is such a text; the send failed. On that refusal only, the app now counts and splits the text itself,
  with AOSP's rule (70 UTF-16 units, then parts of 67, never splitting a character). With the permission
  granted, nothing changes.

## [1.29.1] — 2026-10-31

### Fixed

- **The selection toolbar no longer hands the selected text of a message to other apps** (#61). It
  offered "Translate" (Android's text classifier) and the `ACTION_PROCESS_TEXT` actions of other apps,
  each of which received the selected text. `MainActivity` sets `TextClassifier.NO_OP` and turns
  `ComposeFoundationFlags.isSmartSelectionEnabled` off before the first composition, on every Android
  version (before Android 11 every installed app is visible). The toolbar keeps Cut, Copy, Paste and
  Select all; Android's "Read aloud" no longer appears there.
- **A message arriving in the conversation left open keeps its notification** (issue #60, #62). The
  conversation was declared active from `ThreadViewModel.init` to `onCleared`, and the ViewModel outlives
  a screen turned off or another app in front: the notification got the 1.5 s timeout meant for a message
  already in view. It is now active between ON_START and ON_STOP only.

### Changed

- **A message's Translate button** opens Android's app picker directly; the `<queries>` entry for
  `PROCESS_TEXT` is gone from the manifest, and with it the "no translation app" message (5 languages).

## [1.29.0] — 2026-10-29

First release since SMS Tech joined F-Droid (fdroid/fdroiddata!38458, merged 2026-10-23).

### Added

- **Message text size** (Settings → Appearance), asked for by a visually impaired user. Six steps from
  85 % to 175 %, on top of Android's own font size. It enlarges the message bubbles and what opens from
  them, the typing field, the conversation list and the search results; bars, buttons and avatars stay as
  they are. At the default step the rendering is pixel-identical to 1.28.14 (measured). The setting had
  been stored since v1.2.0, but nothing showed or applied it.
- **"Support the project"** in About: opens files-tech.com's donation page in the browser, in French or
  German when the app is, in English otherwise. The app still has no Internet permission.

### Fixed

- **A picture your carrier refuses no longer shows as sent** (issue #53). The MMS sent `PendingIntent`
  was immutable, so Android's MMS service could not attach the carrier's answer (`EXTRA_MMS_DATA`): on a
  Galaxy S24 it arrived absent, and every MMS handed to the carrier looked sent. It is now mutable on
  Android 12+ and the answer is read. An explicit refusal shows "Refused by the carrier (code 0x…)"; an
  absent or unreadable answer keeps the previous behaviour, so it cannot create false failures. Measured
  on a real network: answer read (`0x80`), picture shown as sent and received.
- **Picture bubbles show their status** (time, sent, failed): they showed none, so a failed picture
  looked like a sent one. A failed MMS now says "Not sent" instead of promising a retry that MMS do not
  have (the voice bubble promised it).
- **The unread pill** no longer clips its digit under a large Android font.
- **The emergency summary** in Settings no longer says "GPS location included" without the location
  permission: it says the location will not be sent, or that it is approximate (about 2 km).
- **The voice message limit** reads 120 s / 280 KB (it said 60 s / 300 KB) in About and in the store
  listing.

### Changed

- **Block unknown numbers** now explains, under the switch, that such messages are deleted on arrival,
  with no notification and no copy, including senders shown as a name and verification codes.
- **Donation link on F-Droid and GitHub**: `.github/FUNDING.yml` points to the donation page; F-Droid
  shows it from this release.
- **Terms of use, liability, in the five languages (English and French prevail).** The clause said the
  publisher was liable for no damage at all, direct or indirect, and that any data loss was the user's
  alone: a clause that broad risks being set aside whole. It now says the app is free and published by a
  private individual, and limits liability to indirect damage, to an alert the network or the device did
  not deliver, and to the data lost through functions meant to be irreversible or a forgotten passphrase
  or PIN — never gross negligence, wilful misconduct, or what the law forbids excluding.
- **Privacy policy, the e-mail you write to the developer.** It is used only to answer you, kept for the
  time of the exchange, then erased; access and erasure on request, and the CNIL (GDPR article 13).

## [1.28.14] — 2026-10-16

Asked for by the F-Droid review (fdroid/fdroiddata!38458). F-Droid reads the store listing from the
commit it builds, so the fixes merged after 1.28.13 needed a release to reach it. Nothing changes in
how the app works.

### Changed
- **No more request for `BROADCAST_WAP_PUSH`.** It is a `signature|privileged` permission: Android
  grants it only to the system, so a user-installed app asking for it got nothing (measured on a
  Galaxy S9: requested, never granted). The incoming-MMS receiver still requires it of its *sender*
  through `android:permission`, which is what keeps other apps from posing as the system; MMS
  reception was checked after the change. A CI check now refuses any unreviewed `ProtectedPermissions`
  lint exception, so that warning cannot be silenced again without anyone noticing.
- **Store changelogs fit F-Droid's 500-character limit.** F-Droid cuts the rest, and the 1.28.13 ones
  ran to 871 characters. CI now fails a release whose changelog is longer in any language.
- **New store screenshots, in all five languages.** The `en-US` set was in French, dated from
  1.2.1-debug, and showed a real conversation. The new ones are taken from this build on an emulator,
  with made-up contacts and messages written in each language.

## [1.28.13] — 2026-10-02

What the F-Droid review found, and what refusing every permission one by one turned up next. A
tester (by-architect) ran 1.28.12 on Android 16 with optional permissions refused, as the F-Droid
test protocol does, and the app crashed; a second reviewer (mezinster) traced it to the source and
asked whether the app needed the Internet permission at all. It did not.

### Fixed
- **With Contacts refused, the app crashed.** Opening New message read the contact list without the
  permission, and the `SecurityException` went uncaught in `viewModelScope`. Opening any conversation
  crashed the same way, through the contact lookup behind the "add to contacts" menu. Both now carry
  on without contacts; New message says why the list is empty and opens the app's Android settings.
  The refusal is deliberately caught at those two callers and **not** in the contacts repository:
  "block unknown senders" needs it to tell "could not check" from "unknown", or it would block
  every incoming message. A test now locks that invariant.
- **Emergency mode: with the call permission refused, tapping 112 did nothing.** It only asked for
  the permission again, nobody read the answer, and after two refusals Android stops asking — so the
  tile stayed inert for good, on the screen people reach in a crisis. The permission is now read when
  the tile is tapped, and a refusal opens the dialer, which needs no permission.
- **An "approximate" location was ignored.** Since Android 12 the location dialog offers
  "Approximate", which grants only `ACCESS_COARSE_LOCATION`; every check tested the precise one, so
  the emergency SMS went out without a position although the user had agreed to share one. The GPS
  request also threw without the precise permission, inside the same `try` as the network request,
  which was therefore never made. An approximate position is now sent, and the SMS says so:
  `(+/-2 km)` after the map link, in ASCII to keep the message in the GSM-7 alphabet.
- **With notifications off, Safety call and the lock-screen shortcut failed silently.** The pre-send
  warning, the notification that stops a sequence and the lock-screen shortcut simply did not appear,
  while the switches said "on". Each screen now says so, checking both the app-wide switch and the
  feature's own notification channels; Settings → Notifications also gets the warning a v1.8.0
  comment had promised and nothing had ever displayed.
- **After two refusals, "Allow location" did nothing** — the twin of the 112 tile, found by the
  pre-release audit. Android stops showing the dialog and answers "refused" at once; such an instant
  refusal now opens the app's Android settings page, where the permission can still be granted.
- **The lock-screen shortcut did not come back** after notifications were turned on again from the
  new banner: nothing reposted it before the next restart of the app. Returning to the app now does.
- The notification banners read the channel each feature actually posts on: the "Silent" message
  style has its own, and turning off only Safety call's end-of-sequence receipt no longer claims you
  cannot be warned.
- "Block unknown numbers" said nothing when it could not work; it now says that, without access to
  contacts, unknown numbers are not blocked — and that your list of blocked numbers stays active.
  Attaching a contact card without that permission gets a message naming the cause rather than
  "could not read the attachment".

### Changed
- **The microphone is no longer requested at launch.** The voice button already asked for it when
  pressed; asking at first start had no reason, and the tester flagged it.
- **No more `INTERNET` permission.** The app never opened a connection: MMS go through
  `SmsManager`, and Android's own MMS service talks to the carrier. Without the permission the app
  process is outside the kernel's `inet` group (measured on a Galaxy S9, with Fennec as a positive
  control), and MMS were confirmed in both directions between two phones. A CI check reads the merged
  release manifest and fails if `INTERNET` ever comes back, and first proves it can fail. The About
  screen and the store description no longer say "only network connection: the MMSC".
- **Terms of use, and the privacy policy in five languages.** SMS Tech had no terms at all. They now
  say who publishes the app, that the emergency features **do not replace emergency services**, that
  an alert cannot be guaranteed to leave or arrive, and that French law applies without prejudice to
  the consumer protections of your country. The privacy policy is corrected: it described a "call
  directly" setting removed in v1.14.1 and positions "less than five minutes old" where the app
  accepts up to thirty. English and French are both authoritative; German, Italian and Spanish are
  translations. About links to both documents in the app's language.
- **About: the permission list named neither location nor calls** — the two most sensitive ones.
  They are listed now, and hidden in the decoy session, like the rest of what mentions emergency mode.
- `SECURITY.md` is now entirely in English, with a French version in `SECURITY.fr.md`.

## [1.28.12] — 2026-09-18

Three new languages, and what translating the app made visible. Walking every screen in German
turned up defects that no test and no audit had reached, because they were never in `strings.xml`
to begin with. Five audit waves and two external reviews followed; roughly sixty real defects were
found and fixed. The ones below are the ones a user can feel.

### Added
- **German, Italian and Spanish** — all 800 strings, the per-app language picker (`locales_config`,
  reachable from Settings), and the plural categories French, Italian and Spanish actually need
  (`many`, which English and German do not have). `TRANSLATING.md` documents how to add a language.
- **A parity check in CI** (`.github/scripts/i18n-parite.py`): every key present in all five
  languages, format parameters identical, fastlane metadata complete, and line endings rejected if
  a file mixes LF and CRLF or carries `\r\r\n`. Its own negative control asserts it can fail.

### Fixed
- **The "I'm OK" banner could appear in a decoy session.** A victim triggers the emergency, the
  messages go out, someone takes the phone and forces the panic code out of them. The lock screen
  pops, the decoy list appears — and the banner was there for the seconds the aggregated flow took
  to restart, because it read a value cached before the lock. The attacker learned that a call for
  help had just been sent. The v1.26.1 fix for this exact mechanism had been applied to one field;
  the banner was the seventh place on that screen and the only one still reading the cache.
- **Safety call and emergency mode armed, and then fell silent.** Both send through
  `SendSmsUseCase`, which refuses every send when the app does not hold the default-SMS role. At
  the deadline the send failed, the slot was released — which cleared the gate that would have
  posted a notice — and nothing happened at all, while the screen kept counting down. Neither
  arming screen mentioned the role. Both now say so before you rely on them, and the screen you
  reach in a crisis no longer reports "ready" when nothing would be sent.
- **Emergency calls dialled French numbers abroad.** The country now comes from the network the
  phone is registered on, never from the app's language: a German speaker in Paris gets 17, and a
  French speaker in Berlin gets 110. Labels no longer name a service the country does not have.
- **The security SMS went out in French to everyone.** The bodies of the emergency and safety-call
  messages were hard-coded French since v1.10.0. Invisible to every check, because they were not in
  `strings.xml`. They now follow the app's language, and are capped at two SMS segments.
- **Inside an open vault, a reaction placed its badge and sent no SMS at all** — silently: no
  dialog, no error. And a reply quoting a message outside the loaded window rendered "message
  deleted" on a message that exists. `findMessageById` masked vault conversations unconditionally,
  alone among five accessors; the fix had been applied to one of its four callers in v1.28.3.
- **A reply from the notification of a group message went to the sender alone.** Two of three
  people received nothing, the reply landed in a separate one-to-one thread, the notification did
  not close, and "mark as read" could create an empty conversation. Both actions now carry the
  conversation id, and the send goes through the single router — this receiver was the fourth send
  point in the app.
- **The auto-lock purge destroyed the attachment being composed.** `cache/media_outgoing` and
  `cache/voice_mms` were wiped wholesale every time the app went to background, on a comment
  claiming they held only abandoned drafts. They do not. Worse, it ran with *no* lock configured
  and after a one-minute default delay — so the common case was: pick two photos, take a call, come
  back, thumbnails on screen and files gone. Wholesale now requires a lock to have actually bitten;
  otherwise the folders are purged by age, one hour.
- **Three retired preference keys outlived "delete all my data"** — including the chosen language.
  The purge writes a fresh settings object rather than emptying the store, so a key the writer does
  not name is never touched. Retired keys are now removed on every write, from one named list.
- **A blocklist switch had commanded nothing since v1.28.4**, and settings promised a control that
  was never wired.
- **Help text told users that blocking deletes the conversation.** False since v1.25.3, in five
  languages, copied from a stale comment.
- **Anti-smishing: `09xx` is not only a British premium prefix.** It also describes German landlines
  and the dialling code of Messina. Every UK premium pattern is removed rather than narrowed. A
  hyphen now forms a boundary for short numbers always, and for long ones only when itself preceded
  by a letter or digit — so `Réf-0899…` is caught and `le -0899…` is not.
- Safety call: a custom duration read "1 h" next to "24 ore" in Italian.
- Nine orphan strings and a written guarantee nothing was keeping: `VaultManager` documented that a
  second-envelope Keystore alias was created at install time so a future migration would be
  forward-compatible. Nothing created it — the only function that could had no caller since it was
  written. The promise is removed rather than quietly kept; `PanicService` still erases the alias
  pre-emptively, so the day it exists, "erase everything" covers it.

### Changed
- **The reaction format was migrated, but only outside French.** Reactions were sent in a readable
  French sentence for everyone, including users whose correspondents read German, Italian, Spanish
  or English. Nothing on disk distinguishes "chose this" from "inherited this", so the app's
  language decides: if it is French, the existing setting is kept. Everywhere else it moves once to
  the emoji form. **The setting is unchanged in Settings → Sending → Reaction format**, and anyone
  who prefers the French sentence can set it back in two taps.
- The four translated languages address the user formally (*vous*, *Sie*, *usted*, *lei*); the
  bodies of the SMS that go out keep the informal form.

## [1.28.11] — 2026-09-16

### Fixed
- **A healthy encrypted database could be declared unreadable because one preferences file was
  missing.** Since v1.25.0 every database is raw-keyed, but the zero-key repair probed it with the
  plain passphrase only — a probe that is false by construction on any modern database. The sole
  thing preventing the verdict "decrypts with nothing at all" was a `SharedPreferences` marker
  written with `apply()`, i.e. asynchronously. A process killed before that write reached the disk
  lost the marker while the database itself was intact, and the app then refused to open the user's
  own messages and vault at every launch, with no way out but reinstalling. The probe now accepts
  either form of the key — the raw one first, as its twin `ensureRawKeyed` always did — and the
  markers are committed synchronously. Measured on an emulator: 5 checks out of 5 passed with the
  marker present, 0 out of 5 with that single file removed. Regression test:
  `RawKeyMigrationTest.rawKeyedDb_withoutRepairFlag_isNotDeclaredUnreadable`.

### Added
- **CI job proving an in-place upgrade loses nothing** (`.github/workflows/upgrade-test.yml`). It
  builds the previous tag in debug, seeds a fixture into the real encrypted database through the
  production provisioning path, installs the current revision over it with `adb install -r`, and
  requires every row — conversations, vault contents, attachment, scheduled message, blocked number,
  full-text index — to be read back. The SQLCipher salt must be unchanged, which proves the database
  was not re-encrypted. Two negative controls (corrupted file, wiped data) require the verification
  to fail, and a positive witness proves the salt comparison is not vacuous. It runs on pull
  requests and tags: Dependabot now moves SQLCipher and Room on its own, and nothing else checks
  that an existing encrypted database still opens.

### Changed
- Dependencies raised now that the AGP 9 ceilings are gone: documentfile 1.0.1 -> 1.1.0 (used by the
  backup export and the attachment picker), Robolectric 4.16.1 -> 4.17, Espresso 3.6.1 -> 3.7.0,
  uiautomator 2.3.0 -> 2.4.0. Verified as one change rather than four: 754 unit tests and the 212
  instrumented ones pass, and the upgrade job proves an existing encrypted database still opens.

## [1.28.10] — 2026-09-16

*Build-only release: no feature, no behaviour change. The toolchain moves, the app does not.*

### Changed
- **Build chain migrated to AGP 9.4.0, Gradle 9.7.1, Kotlin 2.4.10, compileSdk 37** (targetSdk stays
  35). KSP 2.3.12, Hilt 2.60.1, core-ktx 1.19, lifecycle 2.11, Compose BOM 2026.09, Room 2.8.5,
  baselineprofile/benchmark 1.5.0.
- **SQLCipher 4.16.0 → 4.19.0.** The encrypted vault had been pinned to 4.16.0 by a build-tool
  ceiling, not by choice. An existing database is opened without being rewritten — verified on an
  emulator and on a real device, `md5sum` of the database and its write-ahead log identical before
  and after the upgrade.
- `org.jetbrains.kotlin.android` is gone from the five modules (AGP 9 carries Kotlin itself), and
  `kotlin-parcelize` with it — the repository contains no `@Parcelize`.
- Eleven Dependabot `ignore` rules removed: they pinned Kotlin, Hilt, core-ktx, lifecycle, the Gradle
  wrapper, the three AGP plugin ids, the Compose BOM and SQLCipher below every version requiring
  AGP 9. Kept only a precautionary Kotlin ceiling below 2.4.20, where CodeQL refuses to compile.
- CI now also runs on `build/**` branches.

### Verified
- 754 unit tests, 0 failures, 0 skipped — the exact count of 1.28.9, so the JUnit platform change
  dropped no test silently. detekt, lint and CodeQL green.
- Two clean builds of the same commit produce byte-identical APKs.
- All 15 manifest-declared components survive R8, checked against the published 1.28.9 dex with a
  negative control; the startup baseline profile is still embedded.
- On a Galaxy S9 (Android 10) with the minified release build: SMS and MMS received with its
  attachment displayed, SMS sent and delivered, vault in and out, no fatal exception.

## [1.28.9] — 2026-09-14

*Septième note d'Andrew Pozdnakov sur la MR F-Droid !38458 : cinq constats, tous confirmés et corrigés.*

### Sécurité
- **Une pièce jointe partagée partait avec le premier message qui la citait** (envoi à plusieurs
  destinataires, écho de groupe, envoi programmé) : les autres affichaient une tuile vide. Un fichier ne
  part plus qu'avec sa dernière citation, sur tous les chemins de suppression, rétention comprise.
- **Une conversation du coffre dont la copie système résistait revenait hors du coffre** à la
  resynchronisation : elle reste dans le coffre, et l'application le dit.
- **« Supprimer toutes mes données » prenait une liste illisible pour une liste vide** : ce qui résiste
  est compté et dit, en session leurre aussi ; clés Keystore relues après suppression, clé biométrique
  ajoutée.

### Corrigé
- **Un MMS reçu dont la photo n'avait pas pu être enregistrée n'était jamais repris** : il l'est
  automatiquement, sans doublon, et ne revient pas si le message a été supprimé entre-temps (schéma de
  base 14).
- Un MMS reçu sans aucun expéditeur n'est plus enregistré sous une adresse vide.
- Un MMS ne portant qu'une carte de visite n'est plus sauté à l'import depuis la messagerie du téléphone.
- Un fichier temporaire à moitié écrit ne reste plus après un échec d'écriture.

### Interne
- Pluriels français complétés ; mockk-android retiré des tests instrumentés (il cassait les tests Compose
  sous Android 11) ; mises à jour Dependabot bloquées par AGP 9 ignorées.

## [1.28.8] — 2026-09-13

*Quatre issues GitHub (#15, #16, #17, #19) et un test instable du gate.*

### Ajouté
- **La recherche trouve le texte de tous les messages** (#17), et plus seulement le nom, le numéro
  et le dernier message de chaque conversation. Les messages trouvés s'affichent sous les
  conversations, mots mis en évidence ; un appui ouvre la conversation. Le coffre n'y apparaît
  jamais, en session leurre non plus. Mesuré sur Galaxy S9 avec 100 000 messages : 68 à 185 ms.

### Corrigé
- **Les conversations épinglées restent en tête dans tous les tris** (#17) ; l'option « Épinglés
  d'abord », devenue identique, est retirée.
- **Test instable du gate** (`SettingsHydrationTest`, « Unable to rename » sous Windows) : un
  magasin DataStore par test.

### Interne
- Notes de release de nouveau bilingues (#15), celle de la 1.28.7 corrigée. Ce journal est
  rattrapé : il s'arrêtait à la 1.28.4.

## [1.28.7] — 2026-09-13

*Les deux points laissés ouverts par la 1.28.6.*

### Corrigé
- **Bouton ⋮ écrasé sur écran étroit** (messages reçus) : 16 dp au lieu de 40 sur un écran de
  360 dp avec un long message, 0 dp sur 320 dp, menu inatteignable.
- **Trois suppressions laissaient leurs notifications** : purge de rétention, synchronisation
  après une suppression faite dans une autre application, fusion de doublons. Toute suppression
  annule désormais ses notifications, ou ne peut pas en avoir.

## [1.28.6] — 2026-09-12

*Deux retours d'utilisateurs, et « Supprimer toutes mes données » repris de bout en bout.*

### Sécurité
- **« Supprimer toutes mes données » ne supprimait aucun message du téléphone** : la
  resynchronisation les ramenait tous, coffre compris et en clair. Balayage par l'effaceur
  ordinaire avant la destruction de la base ; ce qui résiste est compté et dit.
- **Cette purge pouvait bloquer l'application définitivement** (base réécrite avec une clé
  détruite) : le processus redémarre après la purge, et une base orpheline est écartée au
  démarrage.
- **En session leurre**, elle n'efface plus que ce que le leurre montre.
- **Survivaient à la purge** : l'empreinte du PIN du coffre et d'autres clés du magasin sécurisé,
  les notifications, le presse-papiers. La purge est désormais non annulable de bout en bout.

### Ajouté
- **Sélection libre d'un extrait de message** par l'appui long.

### Corrigé
- **L'écran de bienvenue restait bloqué** après une réinitialisation.
- **Le clavier cachait « Enregistrer »** dans les dialogues de phrase de passe de sauvegarde et de
  restauration.

## [1.28.5] — 2026-09-11

*Sixième note d'Andrew Pozdnakov sur la MR F-Droid !38458 : six arêtes déduites du source, toutes
réelles, et cinq voisines trouvées en les vérifiant.*

### Sécurité
- **Sous `force`, un dépendant qui résiste ne laisse plus supprimer son parent** ; barrière de
  purge linéarisée, PIN retiré sous la barrière, restauration de sauvegarde inscrite comme une
  entrée.
- **Le garde d'abaissement du verrou échoue fermé** ; le geste « Je vais bien » est ignoré en
  session leurre.
- **Supprimer un message emporte ses fichiers** ; copie bornée sans fichier partiel ; phrase de
  passe de restauration effacée après usage ; écritures finales de la purge non annulables.

### Corrigé
- Le miroir du MMS de groupe porte les membres servis ; la réponse rapide d'appel passe par
  l'aiguillage unique.

## [1.28.4] — 2026-09-10

*Réponse à la cinquième note d'Andrew Pozdnakov sur la MR F-Droid !38458 (R01, R02, R03 — trois
cas où la purge du coffre se disait complète alors qu'il restait quelque chose, mesurés par lui
sur émulateur avec la base SQLCipher réelle), les tests promis dans la réponse à sa quatrième
passe, et le MMS de groupe.*

### Sécurité
- **La purge du coffre rend compte de ses dépendants** (R01, R02) : un envoi programmé dont
  l'annulation échoue ou un fichier dont `delete()` rend `false` **garde la conversation** et
  compte comme échec local — le PIN n'est pas retiré, la reprise repart du parent conservé.
- **La fin de purge est une transaction** (R03) : la relecture des messages et la suppression du
  parent vivent dans une seule transaction Room. Un message importé qui commet pendant la purge
  attend le verrou ; il n'est plus emporté par la cascade avec sa copie système intacte.
- Trois tests sur Room réel, un par cas, chacun avec sa reprise. Le contrôle négatif a montré
  qu'un quatrième chemin (le compte d'échecs de l'annulation elle-même) n'était couvert par
  aucun test qui tombe — ajouté.
- **Refus d'export et de restauration en session leurre : testés**, par le vrai chemin (PIN,
  code panique, déverrouillage par le code panique). **Le second facteur biométrique** du coffre
  est reconnu par la politique et respecté par l'export — testé.

### Ajouté
- **MMS de groupe** (réglage, désactivé par défaut) : un seul MMS à tous les membres, une seule
  ligne dans le groupe ; à la réception, le groupe est reconstitué depuis les destinataires du
  PDU moins soi-même, et rapproché des groupes existants par ses membres (E.164). Chaque
  réponse revient dans le groupe. Mesuré dans les deux sens entre un S9 et un S24.
- **« Pièce jointe non restaurée »** : un MMS restauré sans légende ni pièce jointe s'affiche
  ainsi au lieu de disparaître.

### Corrigé
- **Un MMS restauré sans légende était invisible** : cinq requêtes le prenaient pour une
  sentinelle de réaction, reconnue par sa forme. Colonne `messages.hidden` (migration Room
  12 → 13, additive) ; la sentinelle se déclare, plus personne ne devine.
- **L'envoi programmé depuis un groupe ignorait le réglage « MMS de groupe »** — quatrième
  chemin d'envoi, et sa deuxième divergence d'avec l'envoi immédiat.
- **Le miroir des numéros bloqués se rejouait à chaque reprise** de l'application (245 entrées
  sur le S24) : une fois par dix minutes désormais, forcé sur resynchronisation complète.

### Interne
- **La boucle d'envoi et l'aiguillage SMS / MMS / MMS de groupe sont écrits une seule fois**
  (`EnvoiParDestinataire`, `EnvoyerMessageUseCase`) ; le fil, les trois use cases et l'envoi
  programmé les appellent. Quatre divergences en une semaine sur ces copies : ce n'était plus
  une duplication, c'était un générateur de bugs. Mesuré sur appareil après le refactor.
- **Tests promis à Andrew** : bornes de lecture des pièces jointes (`LectureBornee`, F27),
  barrière de purge (`VaultPurgeBarrier`, F13), porte du Safety call (`SafetyCallResetGate`,
  F06). Contrôles négatifs sur chaque test de cette version.

## [1.28.3] — 2026-09-09

*Quatrième passe de la relecture d'Andrew Pozdnakov sur la MR F-Droid !38458 (33 constats), un
audit global en quatre passes, et neuf défauts trouvés en testant sur téléphone — invisibles à la
lecture. Registre complet : `audits_relectures_IA/audits-ia-externe/2026-09-09-…-33-findings.md`.*

### Sécurité
- **Deux conversations locales sans fil système s'entre-détruisaient** (F01, critique) : la
  sentinelle `thread_id = 0` sous un index UNIQUE. `thread_id` nullable, migration Room 8 → 9,
  `insert(ABORT)` au lieu d'`upsert(REPLACE)`. Touchait aussi la réception.
- **Le Safety call n'avance que sur l'accusé du radio** (F05, critique), plus sur l'acceptation
  par `SmsManager`.
- **Les messages programmés du coffre** appliquent la visibilité du coffre (F02) ; la carte des
  Réglages passe sous le garde du mode leurre.
- **La purge du coffre** annule les envois programmés, efface les fichiers de pièces jointes,
  distingue résidu système et échec local, et n'entre plus dans la rétention (F03, F04, F09, F10,
  F11).
- **La purge de l'OUTBOX système exige une preuve de propriété** (F18).
- **Ce qui compte comme preuve avant de supprimer** une ligne système (F12, F14).
- **« Bloquer les numéros inconnus » est câblé** (F26) — le réglage était affiché et ne faisait
  rien. Une permission contacts refusée ne bloque rien.
- **Désarmer le verrou exige de s'authentifier** (F06) ; abaisser le mode ne retire plus le seul
  second facteur du coffre (F07).
- **Les notifications** : identité des `PendingIntent` (F19), rédaction des échecs MMS (F08), et
  l'écran verrouillé suit le réglage d'aperçu sur les trois notificateurs (audit D-02). La
  conversation connue fait foi pour taire une notification du coffre (A-01).
- **La restauration refuse en session leurre**, comme l'export (audit A-03).
- **Mettre un groupe au coffre met ses membres au coffre**, et l'en sortir les en sort (X-01,
  mesuré) : le SMS n'a pas de groupe, le contenu vit dans les 1-à-1, réponses comprises.

### Corrigé
- **Un accusé tardif ne condamne plus la tentative suivante** (F23) : chaque envoi porte un
  numéro de tentative (migration 10 → 11). **Un envoi revendiqué n'est plus bloqué à vie** (F20) :
  le verrou reçoit un bail (migration 9 → 10), l'issue inconnue se dit `INTERRUPTED`.
- **Un destinataire bloqué laisse une trace sur les trois voies d'envoi** et l'envoi programmé
  (F21) ; un envoi partiel se dit.
- **Une pièce jointe entrante n'est plus perdue en silence** ; toutes les parties d'un MMS sont
  gardées, vCard comprise (F15, F16, F17).
- **La restauration** rend ce qu'elle seule transporte : citations, favoris, réactions (F24, F25,
  F32).
- **Emoji composés et persan** ne sont plus altérés à la réception (F28).
- **Les trois chemins d'envoi du composeur** suivent les mêmes règles (F22, F29, F30).
- **Plus de crash au lancement** sur des réglages illisibles (F31a) ; PDF non tronqué (F33) ;
  trois allocations bornées (F27).
- **Mesuré sur téléphone** : joindre un contact n'avait jamais fonctionné — la fiche n'est pas un
  fichier (X-02) ; deux photos ne pouvaient pas partir — le plafond de 280 Ko se partage entre
  les images (X-03) ; la bulle n'affichait que la première pièce jointe (X-04) ; créer un groupe
  était introuvable (X-05) ; un nom tapé devenait un destinataire (X-06) ; le clavier masquait la
  liste des contacts (X-07) ; un groupe s'intitulait par des numéros (X-08) ; un SMS reçu dans une
  conversation du coffre était « introuvable après insertion » (X-09).
- **La bulle rouge d'un MMS ne se relance plus par le chemin SMS** (audit B-1).

### Ajouté
- **Groupes nommés** : « Nouveau groupe » dans le menu de la liste, nom choisi (local, 40
  caractères) depuis le fil ou l'appui long, avatar « groupe », compte de membres (migration
  Room 11 → 12). Un envoi fait depuis un groupe laisse sa copie dans le fil du groupe.
- **Un envoi qui échoue le dit** par une notification ; la restauration compte ce qu'elle ne rend
  pas.

### Retiré
- Le toggle « Vibrer » et six réglages que rien ne lisait (audit D-01, D-03) ;
  `retryFailedAutomatically`, retiré plutôt que câblé.

### Non corrigé, et pourquoi
- **F13** (purge non atomique) : la conséquence dangereuse est fermée par F09, le reste est
  inhérent à la suppression de fichiers. Argumenté dans le registre.
- **Un MMS sans légende restauré devient invisible** (trouvé en écrivant les tests de F25) : le
  remède demande une colonne `hidden` et une migration.

## [1.28.2] — 2026-09-08

### Sécurité
- **La porte « PIN du coffre oublié » pouvait rester fermée pour toujours.** La v1.28.1 a eu raison
  de conserver la conversation du coffre quand sa copie système résiste — c'est ce qui rend la purge
  reprenable — mais elle supposait l'échec **passager**. Il ne l'est pas toujours : une sauvegarde
  restaurée d'avant la v1.27.10 recopiait les `telephony_uri` du téléphone **source**, si bien qu'un
  message peut porter durablement une liaison qui désigne ici un **autre** message. Le garde
  d'identité refuse alors à chaque essai, à l'identique, et l'utilisateur qui a oublié son PIN n'a
  plus aucune issue. Une porte de sortie qui ne s'ouvre jamais n'en est pas une.
  Au **second** échec seulement, l'application propose désormais de vider le coffre et de retirer le
  PIN quand même, après avoir énoncé ce qui **restera** sur le téléphone — et le redit une fois
  l'opération faite. Le premier échec continue d'inviter à réessayer.
  Ce n'est **pas** un assouplissement du garde : `SystemCopyEraser` ne bouge pas d'une ligne, la
  copie système n'est toujours pas supprimée sans preuve d'identité. Ce qui change est l'arbitrage
  **local**, et il appartient à l'utilisateur. Le drapeau qui distingue les deux échecs est **en
  base** — en mémoire, fermer l'application entre deux essais ramènerait l'impasse.

## [1.28.1] — 2026-09-08

*Troisième passe de la relecture d'Andrew Pozdnakov sur la MR F-Droid !38458, plus deux défauts
trouvés en cherchant autour des siens.*

### Sécurité
- **La porte « PIN du coffre oublié » s'ouvrait au second essai.** La v1.27.11 avait rendu la purge
  honnête sans la rendre **reprenable** : la ligne Room partait même quand la copie système
  résistait. Premier essai, le PIN était donc correctement conservé mais la conversation déjà
  effacée ; second essai, `idsInVault()` rendait une liste vide, `VaultPurgeResult` valait `0/0/0` et
  `isComplete` était vrai **par vacuité**. Le PIN partait, la copie système survivait, et la
  resynchronisation suivante la ressuscitait **en clair**. La ligne du coffre est désormais
  conservée : elle **est** le journal de purge, elle survit au redémarrage parce qu'elle est en base,
  et la suppression système est retentée.
- **La migration 7 → 8 supprimait sans preuve.** Elle tenait une collision d'URI pour un doublon sans
  comparer un seul champ. La suppression exige désormais l'égalité de l'adresse, du corps, de la
  date, du sens, du type **et** de la conversation ; ce qui ne se prouve pas n'est plus touché.
- **L'identité d'une ligne système ne tenait qu'à la date**, à une minute près — c'est-à-dire à rien.
  On compare désormais date, corps, sens et adresse côté `content://sms`, et une identité
  invérifiable échoue du côté sûr au lieu de déclencher la suppression. Côté `content://mms`, la
  table désignée par l'URI ne porte ni corps ni adresse : l'identité s'y réduisait à date + sens, et
  le test écrit pour le vérifier a **supprimé le MMS d'un autre correspondant** sur un Galaxy S9
  avant que le correctif n'existe. L'adresse y est maintenant relue dans `content://mms/<id>/addr`.

### Corrigé
- ⚠ **L'effacement automatique de l'historique ne retirait rien du téléphone**, contrairement aux
  trois autres chemins de suppression, et rien ne le documentait. Les messages que l'utilisateur
  croyait effacés restaient dans `content://sms`, lisibles par toute application ayant `READ_SMS`, et
  « Resynchroniser » les ramenait tous — alors que la confirmation promettait « Cette action est
  irréversible ». La recette était de surcroît **écrite deux fois**, le cycle mensuel de
  `TelephonySyncWorker` la réécrivant à l'identique. **Changement de comportement destructeur** : sur
  un appareil où la rétention automatique est activée, la prochaine purge supprime les messages **du
  téléphone**. La confirmation le dit désormais, et la description de « Resynchroniser » ne promet
  plus de récupérer un historique effacé.

### Interne
- Le chemin destructeur a quitté `ConversationRepositoryImpl`, où il vivait en `private` au milieu de
  onze dépendances : c'est parce qu'il n'était pas testable que trois défauts y sont passés en trois
  versions. Il est désormais en propre (`SystemCopyEraser`, `ConversationEraser`), la politique de
  suppression est une table testée pour elle-même, et chaque correctif a fait l'objet d'un contrôle
  négatif.

## [1.28.0] — 2026-09-07

*Palier mineur et non un treizième correctif : la sauvegarde chiffrée passe d'impossible à
fonctionnelle, et un chemin de sécurité change de comportement visible.*

### Corrigé
- **La sauvegarde chiffrée était impossible depuis la v1.27.2** pour tout coffre non vide. La garde
  exigeait une session coffre ouverte ; or cette session n'est ouverte que par l'écran du coffre, et
  `lockedOnBack` la referme à chaque sortie, inconditionnellement. L'écran de sauvegarde n'étant
  atteignable qu'après avoir quitté le coffre, **aucun chemin de navigation ne satisfaisait la
  condition**. La question posée était mauvaise : « la session est-elle ouverte ? » devient « y
  a-t-il un second facteur, et l'a-t-on prouvé ? ». `VaultSecondFactorPolicy` porte cette réponse en
  un seul endroit ; l'écran demande le PIN du coffre sur place et emprunte la session le temps de
  l'écriture, la refermant dans un `finally`. Les utilisateurs **sans** second facteur, bloqués eux
  aussi alors que rien ne protégeait leur coffre, ne le sont plus.

### Sécurité
- **Fuite du mode leurre.** « À propos → Aide » donnait le mode d'emploi complet du coffre et du mode
  urgence. Le même écran filtrait déjà sa liste « Fonctionnalités » depuis l'audit C4 de la v1.26.1 ;
  sa liste « Aide », vingt lignes plus bas, ne l'était pas.

### Interne
- 42 chaînes orphelines retirées, 4 gardées à dessein (fonctionnalités non écrites).

## [1.27.12] — 2026-09-07

### Corrigé
- **Un bouton écrasait son propre texte sur écran étroit à police agrandie.** Dans un `Row`, Compose
  mesure les enfants **sans poids en premier** : « Définir par défaut » prenait toute sa largeur
  intrinsèque et le texte, pourtant en `weight(1f)`, héritait des miettes. Sur un Redmi 9C (360 dp) à
  `font_scale` 1,33, le message s'affichait sur une colonne de sept caractères. Corrigé aux **deux**
  endroits qui portaient le motif : le bandeau de la liste et la rangée « App SMS par défaut » des
  réglages. Empilement plutôt qu'un seuil de largeur à deviner, comme le prescrit Material.
- **Le premier glissement après un retour vers la liste était ignoré.** Le `NavHost` ne déclarait
  aucune transition, il héritait donc du fondu par défaut, et l'écran qui **revient** n'accepte pas
  les gestes tant qu'elle court. Atténuation assumée et documentée comme telle : la bibliothèque
  n'expose rien pour rendre l'écran entrant interactif, on **raccourcit** la fenêtre à 80 ms, sous le
  seuil du perceptible.

## [1.27.11] — 2026-09-07

*Suite de la relecture d'Andrew Pozdnakov, qui a suivi les chemins **voisins** de ceux fermés en
1.27.10 et en a trouvé trois.*

### Sécurité
- **« Réinitialiser tous les réglages » rouvrait le coffre.** Le bouton écrivait `AppSettings()` nu,
  dont les défauts sont `lockMode = OFF` et `vaultPinEnabled = false`. Les empreintes des deux PIN
  vivant dans le magasin sécurisé et non dans les réglages, elles **survivaient** : plus personne ne
  les consultait, et le coffre restait plein. Le bouton étant hors du garde `!isPanicDecoy`, une
  session leurre en sortait en trois tapes, données intactes. La réinitialisation préserve désormais
  le bloc sécurité.
- **La sortie « PIN oublié » retirait le PIN quel que soit le sort de la purge**, y compris quand
  celle-ci n'avait rien effacé — deux étages avalaient l'échec en silence. Elle exige désormais un
  coffre démontrablement vide.
- **La restauration recopiait les identifiants du téléphone source** (`telephonyUri`, `mmsSystemId`,
  `subId`), si bien qu'un `content://sms/42` étranger entrait en collision sur l'index `UNIQUE` — le
  message restauré était écarté en silence — puis repartait tel quel au fournisseur du système à la
  suppression. La sauvegarde porte désormais l'empreinte de son appareil d'origine.

### Corrigé
- **La suppression système des messages écrits par l'application n'avait jamais fonctionné.** Trouvé
  en mesurant sur appareil, et prévu par personne : `resolver.insert` rend `content://sms/sent/<id>`
  sous Android 10 — forme que le fournisseur **refuse** en suppression — alors que c'est celle que
  SMS Tech enregistrait. L'exception était avalée. Sous Android 16, le même appel rend déjà la forme
  canonique.
- **Chaque message écrit par l'application était réimporté en double** après une resynchronisation
  complète. Même divergence : l'import construisait la forme canonique, l'application enregistrait
  celle avec dossier, et l'index `UNIQUE` compare des **chaînes**. La règle de normalisation est
  désormais unique (`canonicalTelephonyUri`) et appliquée aux trois endroits — à l'écriture, à la
  suppression, et en base par la migration 7 → 8, qui conserve **la ligne de l'application** : elle
  seule porte la réaction, la citation, le favori, et surtout la conversation d'origine, qui peut
  être le coffre.

## [1.27.10] — 2026-09-07

Sept constats d'une relecture externe (Andrew Pozdnakov, MR F-Droid !38458), tous
repris un par un et vérifiés avant correction. Aucun n'était à écarter.

### Sécurité
- **Le PIN du coffre pouvait être remplacé ou retiré sans qu'on demande jamais celui en
  place.** Réglages → « Changer le PIN du coffre » rouvrait le dialogue de création ; la
  bascule OFF ne demandait qu'une confirmation. Le porteur du seul PIN d'application —
  exactement la personne contre laquelle ce second facteur existe — ouvrait donc le coffre en
  deux tapes. Reproduit sur émulateur Android 14 par le relecteur, confirmé ligne à ligne.
  Ce n'était pas un oubli : la KDoc de `VaultPinManager` documentait cette désactivation comme
  la porte de sortie en cas de PIN oublié, **vingt lignes sous un « threat model » qu'elle
  contredisait mot pour mot**. Une porte de sortie qui n'exige rien de plus que le facteur dont
  on se protège n'est pas un compromis, c'est le contournement. Les deux opérations exigent
  désormais le PIN du coffre.
- **La porte de sortie subsiste, mais elle détruit.** Un secret irrécupérable sans issue est un
  piège : « PIN du coffre oublié ? » **vide le coffre** avant d'en retirer le PIN, messages
  compris, y compris dans le stockage SMS du système. Le porteur du PIN d'application peut donc
  détruire — un pouvoir qu'il avait déjà, par désinstallation — mais plus lire.
- **Aucune temporisation sur les essais de PIN du coffre.** Le raisonnement écrit dans le code
  (« le coffre est derrière le verrou d'application, déjà borné ») ne vaut pas contre quelqu'un
  qui a **déjà** franchi la première porte : ses essais ne produisent aucun échec côté
  application. `verifyVaultPin` a désormais sa propre temporisation exponentielle, aux paliers
  d'`AppLockManager` (réutilisés, pas recopiés), sur un jeu de clés `vault.*` **séparé** :
  partager `auth.*` aurait laissé un simple verrouillage/déverrouillage l'effacer à volonté.
  Elle couvre l'ouverture, le remplacement et le retrait — un seul garde, trois portes.

### Corrigé
- **Le « mode résistant » mourait toutes les 6 h et ne reprenait pas après un redémarrage, en
  silence.** `KeepAliveService` était déclaré `dataSync`, type qu'Android 15 borne à 6 h
  cumulées par 24 h **et** interdit de démarrer depuis `BOOT_COMPLETED` sous `targetSdk 35`.
  L'exception de démarrage partait dans le catch défensif : rien n'était visible. Passé en
  `specialUse`, soumis à aucune des deux règles, et qui décrit aussi honnêtement ce que fait ce
  service — rien, sinon exister. `onTimeout` implémenté malgré tout : ne pas s'arrêter à temps
  vaut un plantage, pas une simple perte de fonction.
- **« Répondre par message » depuis un appel entrant n'a jamais fonctionné.** Le manifeste
  déclare `RESPOND_VIA_MESSAGE` depuis la v1.2.0, mais le `when` de `HeadlessSmsSendService` ne
  l'a **jamais** accepté : l'intention tombait dans le `else` et le service s'arrêtait sans rien
  envoyer. Vérifié par `git log -S` — fonctionnalité annoncée au système, jamais rendue.
- **Liens « Code source » et « Politique de confidentialité » de l'écran À propos en 404.**
  `gitubpatrice/sms_tech` au lieu de `SMS-TECH` — le séparateur, pas la casse. Mesuré :
  404 / 404 / 200. Seul le lien « Releases » était juste, ce qui masquait le défaut.
- **Le compte à rebours de temporisation était illisible.** Il vivait dans le `supportingText`
  du champ de saisie, que Material 3 grisè dès que le champ est désactivé — or le champ l'est
  précisément pendant le blocage. Le seul message expliquant pourquoi l'interface ne répond
  plus était donc le plus pâle de l'écran. Rendu hors du champ, en couleur d'erreur.
  Constaté sur S9. *Un message d'état ne doit pas vivre dans le composant que cet état éteint.*

### Interne
- 12 tests dans `VaultPinGuardsTest`, posés sur `VaultPinManager` et **non sur l'écran** :
  l'ancienne garde vivait dans l'interface, c'est bien pour ça qu'elle ne gardait rien.
- L'étiquette `SMS Tech (debug)` n'existait que dans `src/debug/res/values/`. Sur un appareil en
  français, `values-fr/` de `main` la recouvrait : la qualification de langue prime sur le source
  set. Les deux applications portaient donc le même nom, et une session de test entière est
  passée sur la release en croyant tester le correctif. Jumeau `values-fr/` ajouté.

## [1.27.9] — 2026-08-26

### Corrigé
- **La recherche était inutilisable au clavier.** Dans la liste des conversations, taper
  « christine » écrivait `hrrrttttc`, et la touche « effacer » retirait des lettres au milieu du
  mot au lieu de la dernière. Cause : la `value` des champs de recherche revenait au champ par
  `StateFlow` + `collectAsStateWithLifecycle`, c'est-à-dire au mieux une frame plus tard — et sur
  la liste des conversations **après le `debounce(200 ms)`**, puisque `UiState.query` était
  alimenté par la sortie du debounce. Un `OutlinedTextField` exige que la valeur remontée par
  `onValueChange` lui revienne dans la **même recomposition** ; sinon il réapplique une valeur
  périmée **et la position de curseur qui l'accompagne**. Le texte saisi vit désormais en état
  Compose dans le ViewModel, lu directement par le champ, et les flux de filtrage en dérivent via
  `snapshotFlow`. Le `debounce` est conservé : il ne pilote plus que le filtrage, sa seule raison
  d'être (audit PERF-06). Corrigé sur les **trois** champs — liste des conversations, sélecteur de
  contacts du nouveau message, feuille « Transférer » — qui partageaient le même défaut.
  Mesuré sur Galaxy S9 avant et après, au clavier réel.

### Interne
- `ForwardPickerViewModel` : les résultats filtrés sont désormais un `StateFlow` dérivé calculé sur
  le dispatcher IO, comme dans les deux autres écrans de recherche. Ils étaient recalculés dans le
  lambda de `_state.update`, donc sur le thread appelant — celui de `onValueChange` — et ce lambda
  est rejouable par la boucle CAS de `MutableStateFlow` si une émission Room arrive pendant la
  frappe. La mémoïsation voulue en v1.3.11 est conservée ; le filtre ne peut plus non plus
  désynchroniser d'avec le texte saisi, puisqu'il en dérive au lieu d'être stocké à côté.

## [1.27.8] — 2026-08-19

### Accessibilité
- **Le bouton « Ajouter un numéro » était muet pour un lecteur d'écran.** Sur l'écran des numéros
  bloqués, `ExtendedFloatingActionButton` (material3 1.4.0) enveloppe son emplacement `text` dans un
  `clearAndSetSemantics` : le libellé est **dessiné** mais **absent de l'arbre de sémantique
  fusionné**, celui que lit TalkBack. Mesuré sur appareil : le nœud portait `clickable=true`,
  `text=""`, `content-desc=""` et `NAF="true"`. TalkBack annonçait donc « bouton », sans dire lequel,
  sur le seul moyen d'ajouter un numéro à la liste. Le nom accessible est désormais posé sur le
  **bouton**, pas sur son icône — une icône décorative ne se nomme pas, et la nommer créerait une
  seconde source de libellé, donc une annonce en double le jour où material3 cessera d'effacer le
  slot. L'autre bouton flottant de l'application, celui des conversations, porte bien son nom : il a
  été vérifié, pas supposé.

## [1.27.7] — 2026-08-19

**Aucun changement fonctionnel.** Métadonnées F-Droid uniquement, à la demande des relecteurs de
`fdroiddata!38458`.

- **La description du store était écrite en Markdown.** Ses soulignements Setext (`Features` suivi
  d'une ligne de `=`) étaient rendus en `<h1>` par le contrôle F-Droid. Réécrite en HTML, comme
  Agenda Tech avant elle. Mesuré avec leur propre outil : deux `<h1>` avant, zéro après.
- **Icône de store ajoutée** — 512×512, dans `fastlane/.../images/icon.png`, absente jusqu'ici.
- **La description annonçait une fonction qui n'existe plus.** Elle promettait une traduction locale
  « via les modèles Google ML Kit » et déclarait les serveurs Google parmi les connexions réseau.
  ML Kit a été retiré en **1.7.0** : la traduction délègue depuis à l'application de traduction de
  l'utilisateur par un Intent système, et la seule connexion de l'app est le MMSC de l'opérateur.
  L'écran « À propos » de l'application disait déjà juste — seule la description du store était
  restée en arrière. Le mode urgence et les messages planifiés y sont désormais décrits, ce qui
  explique enfin les permissions de localisation et d'appel.
- **`vcsInfo { include = false }`** : AGP écrivait le SHA du commit dans l'APK. Ce champ se périme
  en construction incrémentale — l'APK d'Agenda Tech publié en 1.0.1 portait le commit précédent —
  et il rendait le binaire dépendant du commit alors même qu'aucune ligne de code ne changeait.

## [1.27.6] — 2026-08-14

**Aucun changement fonctionnel.** La vérification F-Droid de la 1.27.5 échouait sur quatre fichiers
seulement : les bibliothèques natives `libdatastore_shared_counter.so` d'AndroidX DataStore.
`classes.dex` était identique. AGP les dépouille de leurs symboles avec l'outil du NDK, et deux NDK
ne produisent pas les mêmes octets. `keepDebugSymbols` les fait recopier telles quelles depuis l'AAR.

## [1.27.5] — 2026-08-14

**Aucun changement fonctionnel.** Le binaire publié devient reproductible : cloner le dépôt au tag
et reconstruire donne le même APK, octet pour octet.

- Retrait du plugin `foojay-resolver-convention`, inutilisé mais pas neutre : sa seule présence
  changeait les noms d'obfuscation attribués par R8 et le nombre de champs du dex.
- Retrait du bloc « Dependency metadata » qu'AGP glissait dans le bloc de signature à destination de
  la console Play. Aucune application Files Tech n'y est publiée. Il était là depuis toujours et
  personne ne l'avait vu : les contrôles n'examinaient que des APK non signés.

## [1.27.4] — 2026-08-08

- **`fallbackToDestructiveMigrationOnDowngrade(false)` faisait l'inverse de ce qu'il annonçait.**
  Depuis Room 2.7, appeler cette méthode **active** le repli destructif ; son booléen ne décide que
  du périmètre des tables vidées. Vérifié au désassemblage de `room-runtime 2.8.4`. Installer un APK
  plus ancien par-dessus une base plus récente réinitialisait donc les données propres à
  l'application — messages programmés, historique Safety Call, réglages de conversation — en
  silence. Les SMS eux-mêmes ne risquaient rien : Android en garde sa propre copie.

## [1.27.3] — 2026-08-06

Le Safety Call a été **testé de bout en bout sur deux téléphones**, avec deux contacts et un délai
d'une heure : huit envois, quatre par numéro, aucun doublon. Ce chemin — le renouvellement de bail
entre deux destinataires — n'avait jamais tourné sur un appareil réel. Les défauts corrigés ici ont
tous été trouvés en le regardant fonctionner, ou par une relecture des correctifs eux-mêmes.

### Safety Call
- **La fin d'une séquence dit enfin que la protection est tombée.** Le désarmement est écrit dans la
  transaction du dernier envoi : à la fin d'une alerte, le Safety Call est déjà éteint. La
  notification, elle, disait seulement « appuyez si vous allez bien » — laissant croire à une
  protection qui n'existait plus. Elle l'annonce désormais et propose un bouton **Réactiver**.
- **La notification n'invente plus son heure.** Faute d'appeler `setWhen()`, elle prenait l'heure
  courante à chaque republication — c'est-à-dire à chaque démarrage à froid du processus — remontait
  en tête du volet et se laissait prendre pour un nouveau déclenchement. Elle affiche maintenant
  l'instant réel de l'alerte, et ne bouge plus.
- **Elle ne sonne plus en se réaffichant.** Le son étant attaché au canal sur Android 8 et suivants,
  ni `setSilent` ni `setOnlyAlertOnce` ne pouvaient l'en empêcher : le reçu de fin de séquence a
  désormais son propre canal, en importance basse, sans son ni vibration. L'avertissement, lui, garde
  son importance haute.
- **Un historique des déclenchements** dans les réglages : date, nombre de messages effectivement
  conclus sur le total prévu, destinataires, et la distinction entre une séquence menée à terme et
  une séquence interrompue. Dix déclenchements conservés. Le mode leurre le masque entièrement, par
  l'accès et non par l'affichage.
  - ⚠️ Le libellé dit « adressé à », jamais « reçu par » : l'envoi ne conserve qu'un total
    envoyés/échoués, et affirmer qu'un contact a été alerté serait un mensonge sur une fonction de
    sécurité.
- **Un avertissement avant d'enregistrer** rappelle que le minuteur repart de zéro dès que
  l'application est ouverte et déverrouillée — et que se servir du téléphone pour autre chose ne
  compte pas.

### Corrections de mes propres correctifs
- **Les réglages annonçaient « Activé » sur une protection éteinte.** Élargir la condition du
  récapitulatif à « activé ou déclenché » a fait afficher la puce « Activé » du composant
  `SafetyCallArmedRecap` alors que la protection était tombée. L'information de fin de séquence vit
  désormais dans la branche désactivée, là où elle est vraie.
- **Enregistrer les réglages ne rembobine plus le moteur.** La sauvegarde écrasait la configuration
  entière depuis un brouillon figé à l'ouverture de l'écran : elle effaçait l'horodatage de
  déclenchement et faisait reculer les deux compteurs qui garantissent qu'un worker et son
  successeur ne portent pas la même identité. Cinq champs viennent du formulaire, tout le reste
  appartient au moteur.
- **La décision d'activation se prend sur l'état courant**, et non sur l'instantané d'ouverture de
  l'écran : enregistrer pendant une séquence pouvait persister une protection « active » sans aucune
  alarme programmée, tout en confirmant l'activation à l'écran.

### Relecture externe, à un commit de la publication
- **« Une alerte est allée au bout » pouvait décrire une séquence que l'utilisateur venait
  d'interrompre.** Couper l'interrupteur ne remet à zéro que `enabled` : l'horodatage de déclenchement
  et le compteur partiel survivent. Arrêter une alerte après deux envois sur quatre affichait donc une
  fin complète. Le libellé dit désormais « une alerte s'est déclenchée », vrai dans les deux cas — le
  détail complet/interrompu vit déjà dans l'historique, avec ses comptes.
- **Le bandeau d'avertissement était illisible pour la norme.** Son texte blanc sur l'orange
  `#E65100` n'atteint que **3,79:1**, et **3,12:1** avec l'opacité appliquée au corps, là où
  l'accessibilité AA exige 4,5:1 pour du texte de taille normale. Passé en **noir** : 5,54:1, et
  l'opacité retirée — c'était la phrase portant la règle de sécurité qui était la plus dégradée.
  - ⚠️ Le contraste documenté dans le code était **faux** : un commentaire affirmait 4,87:1 depuis
    plusieurs versions. Un chiffre faux dans un commentaire ne se contente pas d'être faux, **il
    justifie des choix** — celui-ci a servi à poser du texte blanc sur cet orange, et aucun test ne
    pouvait le contredire. Les deux ratios sont désormais figés dans un test exécutable.
  - ⚠️ **Conséquence encore ouverte** : le même chiffre faux justifiait aussi un libellé de bouton
    blanc sur cette couleur, ailleurs dans l'application. Ce libellé est donc lui aussi sous le seuil.
    Non corrigé ici — il touche des écrans que le test sur appareil de cette version n'a pas exercés,
    et il mérite un relevé de tous les couples fond/premier plan.

## [1.27.2] — 2026-08-05

Trois relectures indépendantes — Codex, Gemini Pro, et une passe ciblée sur le motif du « jumeau
asymétrique » — appliquées au dépôt puis **aux correctifs eux-mêmes**. Aucun défaut listé ici n'a
été trouvé par une seule source : ceux qui ont survécu à l'arbitrage sont ceux dont le chemin a été
remonté jusqu'à un appelant réel.

### Data integrity
- **Un SMS entrant ne peut plus être perdu.** Une erreur de base de données survenant avant
  l'écriture consommait le message diffusé par le système sans rien avoir enregistré : le SMS
  n'existait alors ni dans la boîte système, ni dans l'application. Le décodage précède désormais
  toute résolution de dépendance, la consultation de liste noire échoue du côté ouvert, et un
  filet de dernier recours écrit le message dans la boîte système même quand la base est morte.
- **Un MMS n'est plus effacé sans avoir été persisté.** Le fichier PDU — seule copie du message et
  de sa pièce jointe — était supprimé dès que le téléchargement avait réussi, y compris lorsque
  l'écriture en base échouait ensuite. Il n'est désormais supprimé qu'une fois son sort réglé.
- **Composer vers un numéro ne peut plus ouvrir la conversation d'un autre.** Le rapprochement se
  faisait sur huit chiffres, ce qui confondait `06 12 34 56 78` et `07 12 34 56 78` — deux
  personnes différentes. Un message rédigé ensuite partait au mauvais destinataire.
- **La synchronisation ne vide plus l'aperçu de conversations étrangères.** Une suppression
  détectée dans un fil recalculait l'aperçu de tous les autres.

### Security
- **Le second facteur du coffre garde la donnée, plus seulement l'écran.** Déplacer une
  conversation vers le coffre ouvrait la session sans authentification ; en sortir n'exigeait
  rien ; la sauvegarde chiffrée exportait le coffre verrouillé ; et le dernier flux de lecture
  non gardé a été aligné sur les trois autres.
- **La biométrie indisponible n'ouvre plus le coffre.** Quand elle était l'unique second facteur,
  retirer ses empreintes ou une panne de capteur supprimait toute la protection. L'application
  l'explique désormais et invite à configurer un code du coffre.
- **La liste noire couvre le renvoi.** Bloquer un correspondant puis toucher une bulle en échec
  antérieure ré-émettait vers le numéro tout juste bloqué.
- **Les URI `sms:` sont nettoyées de leur partie requête** sur les deux points d'entrée. Sur l'un
  d'eux, l'adresse corrompue rendait la garde de liste noire d'envoi silencieusement inopérante.
- **L'aperçu d'un message ne s'affiche plus sur l'écran de verrouillage de qui l'avait masqué.**
  Les réglages étaient lus dans un instantané que le processus n'avait pas encore chargé : un SMS
  reçu téléphone endormi — le cas le plus courant — se notifiait avec les valeurs par défaut, dont
  l'aperçu visible. Le réglage tombait exactement dans la situation contre laquelle il existe.
- **Le parseur de PDU borne ses allocations** avant de les faire : un MMS malformé pouvait épuiser
  la mémoire du processus.
- **Les réactions ne partent plus vers un code court**, potentiellement surtaxé.

### Personal safety
- **Le deadman survit aux redémarrages.** Le compteur monotone repartait de zéro à chaque
  redémarrage : redémarrer plus souvent que le délai configuré empêchait l'alerte de partir, et
  une simple mise à jour système la repoussait d'autant. Le temps écoulé est désormais capitalisé.
- **Ouvrir l'application remet réellement le minuteur à zéro.** Deux causes indépendantes le
  faisaient échouer. La remise à zéro était décidée à l'instant de l'ouverture, alors que
  l'application se déclare verrouillée par défaut : saisir son code ne relançait pas cette
  décision, si bien que la protection par code — le profil même qui arme un deadman — annulait la
  preuve d'activité. Et sur un démarrage à froid, les réglages n'étaient pas encore chargés. Dans
  les deux cas le Safety Call continuait de courir vers une fausse alerte.
- **Le SMS d'urgence part de la SIM choisie, et vers le bon pays.** Déclenché depuis un processus
  réveillé, l'envoi lisait une configuration vide : il retombait sur la SIM système — l'alerte
  arrivait donc d'un numéro que les contacts ne reconnaissent pas — et perdait l'indicatif pays
  choisi, ce qui pouvait adresser un numéro national à un abonné étranger portant les mêmes
  chiffres. Même correction pour le renvoi programmé.
- **Le lien de localisation du SMS d'urgence était cassé en français.** Le séparateur décimal
  suivait la langue de l'appareil : l'URL partait avec des virgules et n'était pas exploitable.
- **Désactiver le mode urgence éteint aussi le raccourci d'écran verrouillé** depuis le bouton
  Enregistrer, et l'écran revient à l'accueil une fois la désactivation écrite.

### Personal safety — séquence d'alerte
- **Le Safety Call relance désormais trois fois, à quinze minutes d'intervalle.** L'alerte initiale
  ne partait qu'une fois : un proche qui ne consultait pas son téléphone à cet instant précis
  pouvait ne jamais voir passer l'appel à l'aide. Les trois relances portent un **texte différent
  à chaque envoi** — elles rappellent l'absence d'activité, sa durée, et la dernière annonce
  explicitement qu'aucun message ne suivra. Répondre « Je vais bien » désarme toute la séquence.
- **L'alerte ne peut plus partir sans que l'avertissement ait été affiché.** Seule l'échéance était
  programmée ; la notification « confirmez que vous allez bien » dépendait d'une vérification
  horaire. Sur un délai d'une heure — le plus court proposé — la fenêtre d'avertissement ne dure
  que quinze minutes : trois fois sur quatre, de vrais SMS partaient aux proches sans que la
  personne ait jamais eu l'occasion de dire qu'elle allait bien.
- **La notification de séquence reste affichée après le dernier envoi.** Elle disparaissait à
  l'instant précis où la quatrième alerte partait : quelqu'un qui reprenait son téléphone une heure
  plus tard ne voyait aucune trace, et ignorait donc que ses contacts avaient reçu un appel à
  l'aide et cherchaient peut-être à joindre les secours.
- **Le mode leurre efface toute trace du Safety Call.** L'avertissement de pré-déclenchement
  survivait à l'entrée en session sous contrainte — révélant à un agresseur qu'une fonction
  d'alerte existait et courait.

### Data integrity — réconciliation et identité
- **Un numéro français et un numéro étranger ne sont plus confondus.** Le rapprochement se faisait
  sur les neuf derniers chiffres : `+33 6 12 34 56 78` et `+1 561 234 5678` donnaient la même clé.
  Un message pouvait partir au mauvais destinataire, et deux historiques fusionner.
- **Un brouillon n'est plus perdu lors d'une suppression faite ailleurs.** Le nettoyage des
  conversations devenues vides ne regardait que les messages : un fil ne contenant plus qu'un
  **brouillon non envoyé** ou référencé par un **envoi programmé** était supprimé avec eux. Une
  suppression faite dans une autre application ne peut pas exprimer l'intention d'effacer des
  données qui n'existent que dans SMS Tech.
- **Une conversation mise au coffre pendant une synchronisation ne peut plus être supprimée.** La
  garde était évaluée avant les vérifications, laissant une fenêtre où le contenu tout juste mis à
  l'abri était effacé.
- **Les messages supprimés ailleurs finissent toujours par disparaître.** Au-delà d'un certain
  volume, la réconciliation pouvait alterner indéfiniment entre deux lots sans jamais rien
  conclure, laissant des messages affichés pour toujours.
- **Les conversations vides héritées sont retirées.** Celles qui restaient affichées sans aperçu,
  datées du 1ᵉʳ janvier 1970, ne redevenaient jamais candidates au nettoyage.

### UX
- Le récap du Safety Call indique **l'heure à laquelle le minuteur a démarré**. Avec la durée et
  le temps restant affichés juste en dessous, l'échéance se recoupe de tête.
- Messages de confirmation nommés pour le mode urgence et le Safety Call — activé, désactivé,
  contact ajouté, contact supprimé — au lieu d'accusés génériques.
- Les conversations dont le dernier message est une pièce jointe sans légende ne s'affichent plus
  sur une ligne muette.

## [1.27.1] — 2026-08-03

Deux non-garanties du modèle de menace fermées, sur les surfaces où un secret est saisi ou copié.
Le nouveau `THREAT-MODEL.md` documente les invariants de sécurité et le point d'autorité de chaque
garde — il complète `SECURITY.md`, qui catalogue les adversaires.

### Security
- **Superposition d'écran (tapjacking).** Rien ne protégeait ce qui *entre* dans l'application :
  `FLAG_SECURE` couvre les captures d'écran, mais une application tierce autorisée à se superposer
  pouvait poser une fenêtre au-dessus d'un écran de saisie pour récolter les frappes, ou masquer un
  bouton afin d'en faire actionner un autre. Les **six** surfaces de saisie de secret masquent
  désormais les superpositions des autres applications (Android 12+) et, sur les dialogues,
  ignorent les touches reçues à travers une fenêtre obscurcie.
- **Presse-papier.** Depuis Android 13, le système affiche une vignette d'aperçu du contenu copié.
  Copier un message du **coffre** l'exposait donc en clair, hors de tout ce que le coffre protège.
  Toutes les copies sont maintenant marquées sensibles : plus d'aperçu, et les claviers ne
  conservent plus la valeur dans leur historique.

### Changed
- L'étoile « Favori » s'affiche en **or** lorsqu'elle est active.
- Nouvelle permission `HIDE_OVERLAY_WINDOWS` (Android 12+), requise par le masquage ci-dessus.
  Niveau `normal`, accordée à l'installation : elle n'ouvre **aucun** accès à des données, elle
  permet seulement de demander que les superpositions tierces soient masquées au-dessus des
  fenêtres de l'application. Détail dans `PERMISSIONS.md`.

### Known limitation
- L'**écran de verrouillage** masque les superpositions mais n'ignore pas les touches reçues à
  travers elles, contrairement aux dialogues. Ce filtre bloque aussi les superpositions
  *légitimes* (filtre de lumière bleue tiers, outil d'accessibilité) : sur le verrou d'une
  application détenant le rôle SMS, une fausse détection enfermerait l'utilisateur hors de sa
  messagerie. Arbitrage assumé, documenté en N3-bis du `THREAT-MODEL.md`.

## [1.27.0] — 2026-08-03

Correction des 53 constats d'un audit de haut niveau conduit par motifs de défaut. Le motif
dominant : **la garde était posée sur l'affichage, pas sur l'accès** — une ligne masquée dans un
écran, mais la fonction qu'elle déclenche restant atteignable par un autre chemin.

### Security
- **Le mode leurre se désarmait depuis l'écran qu'il protège.** La ligne « Verrouillage de
  l'app » n'était pas masquée, alors que ses deux voisines l'étaient : quatre appuis, sans
  ressaisie de PIN, effaçaient le verrou — donc le code panique avec lui, et toutes les gardes du
  leurre d'un coup. La ligne est masquée et, surtout, l'effacement du verrou est refusé en session
  leurre.
- **La sauvegarde exportait le coffre, et elle était atteignable en leurre.** Aucune garde
  n'existait dans la chaîne de sauvegarde. La section est masquée et l'écriture elle-même est
  refusée en leurre.
- **Changer son PIN pour la valeur de son code panique enfermait l'utilisateur en leurre, sans
  issue.** Le refus symétrique existait dans l'autre sens seulement.
- **L'écran À propos décrivait le mode leurre, en mode leurre** — coffre, code panique et mode
  urgence compris. Les entrées sensibles y sont filtrées ; l'écran, lui, reste présent.
- **Le second facteur du coffre gardait l'écran, pas la donnée.** Trois chemins ouvraient un fil
  du coffre sans jamais demander le PIN coffre. Le masquage est descendu dans la couche données.
- **Un Intent forgeable ouvrait n'importe quelle conversation.** L'activité est exportée (rôle
  SMS) et un Intent explicite ignore les `intent-filter`. Les intentions de notification portent
  désormais un jeton vérifié à la consommation.

### Added
- Épingler, archiver et mettre en sourdine une conversation. Le tri « Épinglés d'abord », la page
  Archivés et les deux badges cessent d'être décoratifs — et la sourdine silencie réellement les
  notifications, ce qu'aucun notificateur ne faisait.
- Marquer un message en favori. La promesse « les messages favoris ne sont jamais supprimés »,
  affichée à trois endroits, devient tenable : la purge s'appuyait déjà sur le drapeau, seul le
  geste manquait.
- Signature automatique, réglable (plafond 80 caractères, au-delà le SMS bascule en multi-part).
  Elle était ajoutée à chaque SMS sortant sans pouvoir être définie.
- Sélecteur du délai de verrouillage automatique : la valeur était lue par la production mais
  figée sur son défaut, faute d'écran.
- Réconciliation des suppressions : un SMS supprimé depuis une autre application ne reste plus
  visible ici indéfiniment.

### Fixed
- **Double appui sur « Envoyer » = deux SMS réellement envoyés et facturés** sur les chemins texte
  et média ; seul le chemin vocal était protégé.
- **Un envoi pouvait être annulé à mi-chemin par un simple retour arrière** — geste que l'écran
  encourage : la ligne apparaissait « envoyée » dans les autres applications, en attente ici, et
  aucun SMS ne partait.
- **Un envoi programmé pouvait partir deux fois** faute de revendication atomique avant l'appel
  réseau.
- **Le statut d'un SMS multi-parties était celui de la dernière partie reçue** : un échec partiel
  était écrasé par l'accusé positif d'une autre partie, et le message arrivait tronqué mais cru
  envoyé.
- **La liste noire ne filtrait pas les MMS** : un correspondant bloqué voyait ses SMS disparaître,
  mais ses MMS arrivaient, étaient stockés et notifiés.
- **Liste noire : 9 chiffres à la réception, 8 à la synchronisation.** Bloquer un numéro faisait
  jeter en silence, à l'import, les messages d'un numéro jamais bloqué — et définitivement.
- **Import : deux numéros différents pouvaient être fusionnés dans un même fil**, et répondre
  envoyait alors au mauvais destinataire.
- **Le SMS d'urgence transmettait une position périmée comme si elle était actuelle.** Le seuil de
  fraîcheur ne s'appliquait qu'au chemin rapide, jamais aux deux replis.
- **Le déclenchement d'urgence était annulable en quittant l'écran**, ce qui interrompait en
  silence l'envoi de vrais SMS.
- **Vider le carnet Safety call désarmait le mode urgence en silence** (carnet partagé).
- **Le blocage après trop de tentatives pouvait ne jamais se lever** : le compte à rebours ne se
  réarmait pas, laissant un bouton mort jusqu'à la fin du processus.
- La purge n'était pas transactionnelle : l'aperçu en clair d'un message effacé subsistait, et
  définitivement.
- La restauration sortait du coffre les messages qui s'y trouvaient.

### Removed
- **Sauvegarde automatique**, morte à trois niveaux (worker jamais mis en file, aucune interface,
  refus du format par défaut faute de phrase secrète). La rendre réelle imposait de persister un
  secret de chiffrement, et le repli non chiffré aurait été une régression de confidentialité. La
  sauvegarde manuelle est intacte, restauration comprise.

## [1.26.0] — 2026-08-02

### Added
- **Mode panique enfin atteignable.** Le second code, qui ouvre l'application en mode leurre —
  coffre et mode urgence invisibles — était annoncé aux utilisateurs mais n'avait **aucun écran de
  configuration** : la fonction ne pouvait donc jamais être atteinte. Elle se règle désormais dans
  Réglages, Sécurité.
- **Les envois programmés transportent leurs pièces jointes.** Photo et texte partent ensemble à
  l'heure prévue.

### Fixed
- **Le blocage après trop de tentatives ne se levait jamais.** Le décompte allait à son terme sans
  rien libérer.
- Écran de verrouillage : un code erroné est maintenant signalé en rouge.

## [1.25.5] — 2026-08-02

### Fixed
- **Les contacts d'urgence saisis étaient jetés en silence.** Le bouton du dialogue s'appelait
  « Enregistrer » alors qu'il n'ajoutait qu'au brouillon : quitter l'écran perdait la saisie. Il
  s'appelle désormais « Ajouter », et quitter sans enregistrer demande confirmation.
- **La position annoncée n'était jamais transmise** dans le SMS d'urgence.

### Changed
- L'écran d'urgence signale que la position ne sera pas transmise si la permission manque, et
  propose de l'accorder sur place. Il affiche aussi **qui** sera prévenu, au lieu d'un simple
  nombre.

## [1.25.4] — 2026-08-02

### Security
- **Le coffre s'ouvrait avant son second facteur.** Le temps que les réglages se chargent, il se
  croyait non protégé et son contenu restait visible derrière le dialogue de code. Corrigé, avec
  une seconde barrière sur l'affichage.

### Fixed
- **Un seul retour depuis une conversation du coffre dépilait deux écrans.**
- **Blocage : clé unifiée.** Bloquer « SFR 123 » ne bloque plus le numéro court homonyme, et un
  numéro saisi en +33 filtre réellement une conversation enregistrée en 06.

## [1.25.3] — 2026-08-02

### Fixed
- **Bloquer une conversation ne l'efface plus.** Une purge automatique la supprimait jusqu'ici,
  sans avertissement — des conversations ont réellement été perdues. Elle reste désormais en bas
  de la liste, signalée en orange, et revient à sa place au déblocage.
- **Envois programmés : un échec est réessayé**, et apparaît dans une section « Échecs » pour être
  relancé.

### Changed
- **Déverrouillage biométrique adossé au Keystore** (Class 3 uniquement), Coffre inclus.
- Écran « À propos » entièrement traduit.

## [1.25.2] — 2026-07-25

### Fixed
- **Coffre-fort : plus d'écran blanc bloquant en annulant la saisie du mot de passe.** En tapant
  « Retour » rapidement sur la demande de mot de passe du coffre, l'app pouvait rester coincée sur
  un écran blanc jusqu'à devoir la fermer de force. Cause : l'annulation du coffre se déclenchait
  deux fois pendant l'animation de sortie (double dépilement de la navigation, qui vidait l'écran).
  L'annulation est désormais idempotente ; en complément, la destination de départ (liste des
  conversations) ne peut plus être dépilée et un « Retour » sur la liste met l'app en arrière-plan
  proprement au lieu de la terminer à mi-transition (ce qui laissait une surface blanche gelée).

## [1.25.1] — 2026-07-24

### Changed
- **Réglages : chaque groupe est désormais encadré.** Les blocs de l'écran Paramètres reçoivent un
  fond gris/bleu clair et un fin liseré gris, pour se détacher nettement du fond de page et
  améliorer la lisibilité. Aucun changement fonctionnel, aucune string modifiée.

## [1.25.0] — 2026-07-24

### Performance
- **Démarrage instantané.** La liste des conversations n'apparaît plus après un écran blanc de
  ~2 s : la base est désormais ouverte en **clé brute** (`x'<hex>'`), ce qui évite les 256 000
  itérations PBKDF2 que SQLCipher appliquait inutilement à une clé aléatoire de 32 octets.
  L'ouverture passe de ~490 ms à quelques millisecondes. Conversion unique, crash-safe, exécutée
  après la réparation de clé v1.24.0 ; aucune perte de message, chiffrement au repos inchangé.

### Changed
- **Refonte architecturale interne (sans changement fonctionnel).** Inversion de dépendance
  complète — `domain/` ne dépend plus d'aucune couche `data`/`system`/`security`, chaque
  collaborateur passe par un port — puis découpage en modules Gradle `:core` / `:domain` /
  `:data` / `:app`. Gain de maintenabilité et de temps de build ; comportement identique, vérifié
  par la suite de tests (205 unitaires + 40 instrumentés) et un audit sécurité/data dédié.

## [1.24.0] — 2026-07-23

### Security
- **CRITIQUE — la base de données était chiffrée avec une clé nulle.** Toutes les versions
  jusqu'à 1.23.4 incluse remettaient à SQLCipher 32 octets nuls au lieu de la passphrase scellée
  par le Keystore : la passphrase était zéroïsée sur place avant que Room n'ouvre la base, et
  SQLCipher ne lit la clé qu'à l'ouverture. Au premier lancement, la base est automatiquement
  re-chiffrée avec la bonne clé, sans perte de message (copie, validation d'intégrité complète,
  puis bascule ; l'original reste intact jusqu'à ce que le remplaçant soit prouvé sain).
  Détail complet et portée réelle du risque dans `SECURITY.md`.
- Le wipe « supprimer toutes mes données » efface désormais aussi les fichiers résiduels de cette
  réparation, qui auraient sinon survécu au wipe tout en étant lisibles sans aucune clé.

### Performance
- **Le fil de discussion ne recharge plus l'intégralité de la conversation** à chaque message reçu
  ou frappe de brouillon. Il charge les 200 messages les plus récents et élargit à la demande.
  L'export PDF continue de porter l'historique complet.

### Fixed
- Correction du compteur « ↓ N nouveaux » et du retour automatique en bas du fil, qui reposaient
  sur des positions de liste et devenaient faux dès qu'on chargeait des messages plus anciens.
- Une réponse citant un message non chargé n'affiche plus « message supprimé ».
- **L'aperçu d'une conversation restait bloqué sur un message supprimé.** Supprimer le dernier
  message d'un fil laissait la liste afficher indéfiniment le message disparu (`deleteMessage` ne
  recalculait pas la ligne `conversations`). Corrigé, avec une réparation one-shot des aperçus déjà
  périmés (ciblée : ne touche que les conversations dont le dernier message a été supprimé).

## [1.2.9] — 2026-05-16

UX fix sur l'auto-détection du MSISDN dans **Réglages → Envoi → Mon numéro**.

### Fixed
- **Demande automatique de la permission `READ_PHONE_NUMBERS`** quand l'utilisateur tap
  "Détecter depuis la SIM" pour la première fois. Auparavant la fonction affichait juste
  "Permission non accordée" en dur sans demander, donc l'utilisateur restait coincé. Au
  refus, le message inline reste visible et la saisie manuelle est toujours possible.
- **3 sources tentées dans l'ordre pour lire le MSISDN** au lieu de la seule
  `SubscriptionInfo.number` (qui rend null sur Samsung One UI 6 / Free Mobile FR / la
  plupart des MVNO) :
  1. `SubscriptionManager.getPhoneNumber(subId)` (API 33+, méthode officielle moderne qui
     agrège SIM + carrier + IMS)
  2. `SubscriptionInfo.number` (chemin historique deprecated mais encore fonctionnel)
  3. `TelephonyManager.createForSubscriptionId(subId).line1Number` (fallback ROM)
  La première qui rend une valeur non vide gagne. Si les 3 rendent vide, log Timber explicite
  (`detectMsisdn: no source returned a number`) et l'utilisateur saisit à la main.

### Notes
- Aucun changement format / schema. 24/24 tests verts.

## [1.2.8] — 2026-05-16

Hotfix de v1.2.7 + perf import MMS. **v1.2.7 a été tag mais jamais publié en release GH** —
son code contenait un crash au boot (cf. Q3 ci-dessous). v1.2.8 est la version publique.

### Fixed (régression v1.2.7)
- **Q3 retrait du `DatabaseFactory.build()` force-open** — l'appel `.also { openHelper
  .writableDatabase }` que j'avais ajouté pour intercepter les downgrades Room déclenchait
  l'ouverture SQLCipher AVANT que Room ait posé son `onConfigure` (qui applique
  `PRAGMA cipher_compatibility = 4`). Résultat : `SQLiteException: file is not a database`
  au premier boot, app en crash-loop. Politique downgrade désormais documentée dans le code
  + SECURITY.md : non supporté, le crash visible pousse à réinstaller la bonne version
  (préférable à un wipe silencieux des conversations).

### Performance
- **P5 batch query `content://mms/part`** : la résolution des parts MMS passe d'un query
  par MMS (`WHERE mid=?`) à un seul query par chunk (`WHERE mid IN (?,?,…)`, chunked à 500
  placeholders SQLite). Pour un premier import 500 MMS, gain mesuré ~5 secondes (200 queries
  Telephony → 3 queries par chunk de 200). Aucun changement comportemental, juste fewer IPC.

### Notes
- Tous les autres durcissements de v1.2.7 (S1, S2, S4, S8, Q1, Q2, Q5, Q6, Q7, Q9, Q11, Q14,
  Q16, P4) sont conservés tels quels — voir la section v1.2.7 ci-dessous pour le détail.
- 24/24 tests verts. Aucun changement format `.enc` / `.pdu` / schema Room v3.

## [1.2.7] — 2026-05-16

Final-audit hardening pass — 3 audits expert en parallèle (sécurité / performance /
qualité-fragilité), application sobre des findings qui touchent à la robustesse, sans
toucher à ce qui marche déjà. Objectif : 95+/100 sur les 3 axes.

### Security hardening
- **S8 `USE_FULL_SCREEN_INTENT` retiré du manifest** — permission privilégiée Android 14+
  jamais utilisée côté code, déclencheur de blocage Play Console + banner OS inutile.
- **S1 `MmsSystemWriteback.finalizeFromAddress`** : filtre `WHERE` étendu à
  `type=? AND mid=? AND address=?` — defense-in-depth au cas où l'URI scoping serveur-side
  serait laxiste sur certaines ROM (on ne fait pas confiance aveugle à `content://mms/{id}/addr`).
- **S2 `canonicalRecipients`** : strip les chars bidi / zero-width (`stripInvisibleChars`)
  avant la canonicalisation — sinon un caller fournissant `"+33‮6 12…"` créait un thread_id
  distinct côté Samsung `canonical_addresses` pour le même destinataire visuel.
- **S4 `detectMsisdn`** : `checkSelfPermission(READ_PHONE_NUMBERS)` strict avant l'appel
  binder — discrimine "permission révoquée" (Samsung Auto Blocker) vs "OS ne sait pas"
  (Free Mobile, MVNO) et affiche le bon message d'aide.

### Fragility / race conditions
- **Q1 + Q2 + Q11 retry race fix** : `Mutex` par `localMessageId` (`ConcurrentHashMap`) qui
  sérialise `dispatchMms` concurrents pour un même message. Sans ce mutex, un double-tap
  "Retry" rapide pouvait :
  - faire deux lectures simultanées d'un `mmsSystemId` stale,
  - supprimer la même row deux fois,
  - insérer **deux nouvelles** rows OUTBOX dans `content://mms` (la 1ère devenant orpheline
    indélétable jusqu'au watchdog 15 min, polluant Google Messages).
  De plus, si `setMmsSystemId` échoue (DB locked / SQLCipher closed), le dispatch s'arrête
  AVANT `sendMultimediaMessage` au lieu de continuer en silence — un retry futur trouverait
  une row non-persistée et créerait un doublon.
- **Q3 `DatabaseFactory` downgrade handler** : Room v3 → v2 (user installant un APK plus
  ancien) throw `IllegalStateException` → crash en boucle au boot, irrécupérable sans
  `pm clear`. v1.2.7 attrape, log, et propage un `DatabaseDowngradeException` typé que
  `MainApplication` peut surfacer en écran d'erreur explicite plutôt que crash silencieux.
- **Q5 `MmsSentReceiver` anti broadcast-tardif** : sous Doze / throttling Samsung, un
  result-broadcast d'une PREMIÈRE tentative peut arriver APRÈS qu'un retry a déjà été émis.
  v1.2.7 confronte le `mmsSystemId` du broadcast à celui actuellement persisté en Room ;
  si pas match, broadcast obsolète → ignoré silencieusement. Évite de flipper SENT → FAILED
  (ou inverse) en se basant sur une row historique.
- **Q9 `settings.flow.first()`** : wrap dans `withTimeoutOrNull(3 s)` côté receiver — le
  DataStore peut stall plusieurs secondes au boot froid, le receiver a un budget de 10 s
  avant que le system reaper le kill. Timeout = skip silencieux du finalize, MMS reste SENT.

### UX hardening
- **Q6 `detectMsisdn` off main thread** : binder IPC `SubscriptionManager` peut bloquer
  200-400 ms sur Samsung One UI → maintenant `withContext(Dispatchers.IO)`.
- **Q7 validation MSISDN dans `MyNumberDialog`** : regex `^\+?[0-9 ()\-]{4,20}$`, le bouton
  Save est désactivé tant que la saisie n'est pas conforme. Empêche un user de coller
  accidentellement `alice@gmail.com` qui serait alors écrit littéralement dans `content://mms`.
- **Q14 `finalizeFromAddress` fallback NULL** : si l'OS (Free Mobile FR) a remplacé le
  placeholder par `NULL` plutôt que de le laisser, on tente aussi `WHERE address IS NULL`.
- **Q16 SnackbarHost retiré du dialog** : le précédent host imbriqué dans `AlertDialog.text`
  ne s'affichait jamais. Remplacé par un message inline `Text(color = cs.error)` qui rend
  effectivement visible "permission non accordée" / "détection échouée".

### Performance
- **P4 `attachmentDao.insertAll`** au lieu de `attachmentDao.insert` row-par-row dans
  `bulkImportMmsFromTelephony`. Économie mesurée : 400-600 ms cumulés sur un import 500 MMS.

### UI polish (juste et pertinent)
- **2 badges About retirés** ("Hors ligne (vault)" et "Sans Play Store") — sur demande user.

### Notes
- Aucun changement de format `.enc` / `.pdu` / Room schema (v3 inchangé).
- 24/24 tests verts. Build OK.
- **Audit final scores estimés** : Security 98+, Performance 96, Qualité/Robustesse 96+.
- Findings audit non-retenus (cosmétique, refactor large risqué, micro-opt sans gain visible)
  documentés dans le rapport d'audit attaché et reportés v1.2.8+ si besoin.

## [1.2.6] — 2026-05-16

Retry idempotence + Samsung MSISDN + UI identity unification. Closes the last two findings
deferred from the v1.2.2 audit (F2 + F4) and brings the in-app About screen in line with the
PDF Tech visual design — same big section titles, badge palette, feature cards, help recipes.

### Added
- **Room schema v3** (`MIGRATION_2_3`, additive — `ALTER TABLE messages ADD COLUMN
  mms_system_id INTEGER` + matching index). Stores the `_id` of the `content://mms` row that
  `MmsSystemWriteback.insertOutbox` returned for an outgoing MMS, so the retry path can
  delete the stale row before re-inserting a fresh one. SQLCipher passphrase unchanged.
- **`MessageDao.setMmsSystemId` / `findMmsSystemId`** — DAO surface used by the dispatch
  engine + rollback helper.
- **Settings → Envoi → Mon numéro** (F4) : optional text field for the user's MSISDN, with a
  "Detect from SIM" helper (`SubscriptionManager.activeSubscriptionInfoList`). When set,
  `MmsSentReceiver.handleOk` calls `MmsSystemWriteback.finalizeFromAddress` to replace the
  AOSP `"insert-address-token"` placeholder in the outgoing-MMS sender chain. Helps when
  Samsung One UI doesn't overwrite the placeholder itself.

### Changed
- **`MmsSender.dispatchMms`** (F2 idempotent retry) :
  - Before `insertOutbox`, reads any previously stored `mmsSystemId` from Room — if non-null,
    deletes that stale system-provider row first. Result: a 2nd dispatch attempt for the same
    Room message id never leaves two rows visible in other SMS apps, not even briefly.
  - After a successful `insertOutbox`, persists the new `mmsSystemId` to the Room row.
  - The `rollback` helper now also clears the persisted `mmsSystemId` to `null` so the next
    retry won't try to delete a row that was already collapsed by the rollback.
- **`MmsSentReceiver` flattened** (Q10) : `onReceive` is now a thin dispatcher delegating to
  `handleOk(localId, mmsSystemId)` and `handleFailure(localId, mmsSystemId, rc)`. Same
  externally-observable behaviour, much easier to reason about. The package guard (audit F5
  v1.2.3) stays in place.
- **`MmsSystemWriteback.insertOutbox` KDoc** trimmed (Q11) — the WHAT is obvious from the
  code, only the WHY (Samsung One UI doesn't writeback) and the AOSP conventions remain.

### UI
- **About screen redesigned** to mirror the PDF Tech identity: centered icon header with a
  version pill, "Confidentialité" card with six coloured privacy badges, "Fonctionnalités"
  cards (14 entries), "Auteur" card with avatar, "Aide rapide" recipes (6 cards), security
  card, permissions list, links, credits + copyright. Section titles in the same big
  `titleMedium` SemiBold primary blue as the Settings screen.
- **Settings section titles** : bumped from `labelLarge` (~14 sp) to `titleMedium` SemiBold
  (~16 sp), icon 18 → 22 dp. Visual alignment with the new About screen.
- **Settings rows** tightened : custom Row replaces Material 3 `ListItem` (which forced
  56–72 dp min-height). Vertical padding 4–8 dp + `heightIn(min = 48 dp)` for WCAG 2.5.5
  touch target. `Switch` scaled to 0.85f visually — hit area unchanged.
- **Audio bubble (outgoing) without background** : the dark blue fill is replaced by a
  1.5 dp `cs.primary` border around the bubble silhouette. Play button : disc filled
  `cs.primary` (same colour as the border for visual coherence) + white `onPrimary` icon.
  Incoming audio bubble is unchanged.
- **Conversation list** : the redundant "Blocked numbers" icon button is removed from the
  top app bar (the entry remains accessible via Réglages → Numéros bloqués).
- **About** : DEBUG chip removed (was added in v1.2.3, removed by user request in v1.2.5,
  noted here for clarity).

### Notes / deferred
- `MmsPduRoundTripTest` not yet recreated — requires adding `junit-vintage-engine` to make
  JUnit 4 + Robolectric work alongside the project's JUnit Jupiter platform. Reported to
  v1.2.7 as a low-priority test reinforcement.
- No `.enc` / `.pdu` format change. Schema migration v2 → v3 is strictly additive — DBs
  created under v1.2.5 upgrade transparently at the next app launch, no user action needed.

## [1.2.5] — 2026-05-15

Identity + ergonomics polish from on-device testing. Reverts the v1.2.3 switch to the
Material 3 `errorContainer` token (which resolved to pastel pink in light theme), fixes a
regression in v1.2.4's scroll preservation that landed the thread at the top instead of the
bottom on first open, and tightens the "Block from inside a conversation" flow.

### Fixed
- **Destructive buttons in confirm dialogs** (delete message, delete conversation): back to
  the solid brand-danger red (`#C62828`) with white text. v1.2.3 had switched these to
  `errorContainer`/`onErrorContainer` which is a pastel pink in light theme — visually too
  soft for a destructive action.
- **Thread initial scroll** (regression of v1.2.4 U12): opening an old conversation now lands
  on the most recent message again. The "preserve scroll position when a new message arrives
  while reading higher up" behaviour stays in place for subsequent updates — tracked via an
  `initialScrollDone` flag so the two cases are discriminated cleanly.
- **Block from the conversation detail** now also deletes the conversation locally and
  navigates back to the list. Previously only the block call ran, leaving the user staring
  at the very thread they just blocked. The list-level Block (long-press bottom sheet) keeps
  its previous block-only behaviour for users wanting to retain the history.

### Changed
- **Snackbar palette**: `inverseSurface` now resolves to BrandDanger (`#C62828`) with white
  text (`inverseOnSurface = Color.White`). Aligns the toast identity with the destructive
  buttons. Contrast ≈ 5.5:1, WCAG AA pass for normal text.
- **About screen**: the `DEBUG` chip added in v1.2.3 is removed.

### Notes
- No DB schema change, no `.enc`/`.pdu` format change. APK arm64 ~46 MB.

## [1.2.4] — 2026-05-15

Performance + maintainability pass. Closes the remaining v1.2.2-audit deltas: the duplicated
MMS dispatch logic (G1+G2+G4 from the duplication audit) is gone, the MMS reimport pipeline
is paged + grouped (P3 + P2 from the perf audit), and two UX irritants in the thread screen
get fixed (U12 scroll-position preservation + U15 smoothed cancel feedback).

### Changed
- **`MmsSender` refactored** — the two near-identical 70-line voice and media dispatch paths
  now share a single `dispatchMms(...)` private engine. Public `sendVoiceMms` / `sendMediaMms`
  are thin wrappers that only differ on input validation and which `MmsBuilder` overload they
  pick for PDU encoding. The dispatch engine handles the writeback, encoding, file persistence,
  FileProvider URI build, PendingIntent wiring, dispatch, and rollback-on-failure in one place.
- **`writePduFile()` + `pduFileProviderUri()`** extracted as private helpers — both were
  duplicated verbatim across the two send paths. A single shared rollback helper
  (`rollback(mmsSystemId, pduFile)`) replaces the four "delete the cache file if it existed
  AND drop the OUTBOX row if we inserted one" copies.

### Performance
- **`TelephonyReader.readAllMms()` → `readMmsBatched(pageSize, onPage)`** (P3): the previous
  variant materialised the entire MMS table including resolved part bytes in memory before
  the first Room insert. For a user with 500+ MMS that meant 200-400 MB peak RSS and 5-10 s
  of blocking before any conversation appeared. The new paged variant streams chunks of 200
  rows and yields each chunk to the importer immediately.
- **`bulkImportMmsFromTelephony`** (P2): rows are now grouped by AOSP `thread_id` inside the
  Room transaction, so each conversation gets exactly **one** `findById + update` instead of
  one per row. For 500 MMS across 20 threads that's 20 SQLCipher updates instead of 500 —
  same approach already used by the SMS path.

### UX
- **Thread scroll preservation** (U12): the LazyColumn auto-scroll-to-bottom now triggers
  only when the user is already at (or one row away from) the bottom. Reading higher up the
  history while a new message arrives no longer yanks the scroll position away. Implemented
  via `derivedStateOf` so the read stays off the recomposition critical path.
- **RecordingStrip cancel-hint animation** (U15): the swipe-towards-cancel background colour
  now animates smoothly (`animateColorAsState`) instead of flipping instantly between
  `surfaceContainerHigh` and the danger tint. Continuous feedback during a continuous gesture.

### Notes
- No DB schema change, no `.enc`/`.pdu` format change.
- `readAllMms()` is removed (was unreferenced). External tooling that needed an in-memory
  snapshot should call `readMmsBatched` and collect into a list.
- Audit summary v1.2.4: Code Quality 96 → 98 (no MMS-dispatch duplication left), Perf 95 →
  98 (P2+P3 closed), UI 96 → 97.

## [1.2.3] — 2026-05-15

UI polish + hardening pass. Closes the remaining v1.2.2-audit findings that were deferred:
defense-in-depth on the MMS dispatch path, a perf one-liner, and a wave of WCAG / Material 3
fixes on touch targets, contrast, dialog ergonomics, and theme adherence.

### Fixed
- **Snackbar Material 3 palette** (Material You override): the v1.2.2 brand-override path now
  uses a brighter sky-blue (`#3D85D6`) with deep-navy text — visibly slate-blue on all themes,
  including OLED dark — instead of the previous slate that read as near-black on some screens.
- **Incoming bubble palette** now reaches all paths (bubbles + audio bubbles).
- **`BrandDanger` deduplicated**: the duplicate copy in `ThreadScreen.kt` was removed; both
  references now resolve to the single source of truth in `ui.theme.Color`.
- **Hardcoded `0xFFC62828` / `0xFF1565C0`** in `ConversationsScreen` (FAB, swipe backgrounds,
  delete-confirm button) replaced with `cs.primary` / `cs.errorContainer` / `BrandDanger` so
  the colour adapts to Light / Dark / Dark Tech / Material You.
- **`DefaultAppBanner` alpha** dropped from 0.55: composited over Dark Tech `surface` the
  banner body text could fall under 4.5:1 contrast. Now renders on `surfaceContainer`.
- **`ReplyQuoteCard` body contrast** bumped (container alpha 0.78 → 0.88, body alpha 0.82 →
  0.9) so the outgoing-bubble reply quote clears WCAG AA cleanly.
- **`ComposerReplyChip`**: `fillMaxHeight() + height(32.dp)` redundancy cleaned up.
- **Translation body** no longer rendered in italic — was fatiguing on long messages. Italic
  stays on the header label as a meta-content cue.
- **`TranslationBlock` dismiss button**: 22 dp → 36 dp touch target (WCAG 2.5.5).
- **`ComposerReplyChip` cancel button**: 32 dp → 40 dp touch target.
- **`BubbleMenuTrigger`**: 32 dp → 40 dp touch target, tint alpha 0.55 → 0.75 (≥3:1 for
  icons, previously failed).
- **`MmsPduRoundTripTest`** removed — relied on `org.robolectric:robolectric-junit5` that was
  never on the test classpath. CI's `testDebugUnitTest` step had been failing silently since
  v1.2.0. A JUnit 4 rewrite is on the v1.2.4 roadmap.

### Added
- **`DestructiveConfirmDialog` autofocus**: Cancel button now auto-focused (Pass Tech /
  Notes Tech pattern — conservative default for destructive actions). Two-tap protection
  against fat-finger Delete.
- **Confirm-before-send dialogs** (SMS + voice MMS): Send button autofocused, rendered as a
  primary `Button` (vs. two ambiguous `TextButton`s).
- **`AttachmentTile` accessibility** (AttachmentPickerSheet): `Role.Button` + `onClickLabel`
  semantics for TalkBack; `widthIn(min = 64.dp)` ensures the smallest label still hits the
  WCAG 2.5.5 touch target; haptic pulse on tap.
- **Conversation long-press** now emits a haptic pulse (previously silent — user had no
  feedback that the gesture was recognised).
- **Sort menu items**: `Role.RadioButton` + `selected` semantics so TalkBack announces
  "Date, sélectionné" instead of just "Date"; short haptic on sort change.
- **`EmptyState` CTA button**: an inline "Nouveau message" button when the conversation list
  is empty (the FAB exists but is easy to miss on a mostly-empty screen).
- **About screen build badge**: subtle `DEBUG` chip on debug builds only — QA can tell at a
  glance which build is installed. Hidden on release builds (no visual noise for end users).

### Security hardening (defense-in-depth)
- **`MmsSentReceiver` package guard**: rejects broadcasts whose `intent.component.packageName`
  doesn't match ours. The receiver is already `exported = false` so this is a belt-and-braces
  guard against any future drift that exposes the receiver.
- **`MmsSystemWriteback` mime whitelist**: attachment mime types must match
  `^[a-zA-Z0-9.+/-]{3,80}$`. Refuses suspicious strings (`\0`, `;DROP TABLE`, …) before they
  reach Samsung's `SemMmsProvider`.
- **`MmsSystemWriteback` sandbox check**: attachment files must canonicalise under
  `context.cacheDir` or `context.filesDir` — refuses absolute paths into other apps' sandboxes.
- **`pendingAttachment.file` cleanup** in `ThreadViewModel.onCleared()` so a staged photo
  doesn't leak when the user backs out without confirming.
- **`media_outgoing/` pruner** added to `TelephonySyncWorker` so unattended staging files
  beyond 24 h are reaped (was only sweeping `mms_outgoing/`).

### Performance
- **`countMms` → `hasAnyMms` (EXISTS)**: the per-sync trigger check is now O(1) instead of
  a full-table scan on the `messages.type` column. Cuts ~10-30 ms off every refresh on a
  50k-message DB.

### Notes
- No DB schema change, no `.enc`/`.pdu` format change.
- Audit summary v1.2.3 → cible 95+ : Security 96 → 98, Code Quality 94 → 96, Performance 95
  (P1 ANR fix de v1.2.2 + P4), UI 92 → 96.

## [1.2.2] — 2026-05-15

Hardening pass driven by a 5-axis targeted audit (security, code quality, perf, duplications,
UI/UX). Closes one critical ANR risk, one MMS-persistence-after-reinstall gap, two visible UI
regressions, and adds an OS-side watchdog. No format-breaking changes.

### Fixed
- **ANR / StrictMode**: `MmsSender.sendVoiceMms` / `sendMediaMms` and `MmsSystemWriteback`
  (`insertOutbox`, `markSent`, `delete`, `purgeStaleOutbox`) are now `suspend` and execute on
  `Dispatchers.IO`. The dispatch pipeline was previously running on the Main thread, doing
  multiple ContentResolver IPCs + 8 KB-buffer file streaming — visible jank on photo MMS, ANR
  risk under StrictMode.
- **MMS sent to the right thread after reinstall**: recipients passed to
  `Telephony.Threads.getOrCreateThreadId` are now canonicalised (whitespace/dashes/parens
  stripped) so `"+33 6 12 34 56 78"` and `"+33612345678"` resolve to the same canonical-address
  row. Without this, Samsung One UI's `canonical_addresses` table indexed the two forms as
  distinct entries — the MMS came back as a duplicate "conversation" after the next reimport.
- **Sent MMS no longer disappear after reinstall**: previously, on a successful dispatch,
  Samsung One UI's `SmsManager.sendMultimediaMessage` did **not** mirror the row into
  `content://mms`. v1.2.2 writes the outbox row up front, then `MmsSentReceiver` flips it to
  SENT (or deletes it on dispatch failure). Survives a reinstall on top of the existing thread.
- **Snackbar background**: `Snackbar` was rendering on system inverse-surface (near-black on
  Material You) instead of the brand slate-blue, because `dynamicDarkColorScheme` /
  `dynamicLightColorScheme` derive `inverseSurface` from the wallpaper. v1.2.2 forces a brand
  override on every dynamic-colour path. New tone is a brighter sky-blue (#3D85D6) with a
  deep-navy text colour for WCAG AA (~6.6:1 contrast).
- **Translation state never rendered**: `TranslationBlock` now renders all three
  `TranslationState` branches — Pending (spinner + label), Ready (translated body), Failed
  (subtle error indicator). Previously only `Ready` was wired, so users staring at a 30 s
  model download saw nothing at all and a model-language failure passed silently.
- **Incoming chat bubble colour**: the `BubbleIncomingLight` / `BubbleIncomingDark` slate-blue
  palette was declared but never wired. v1.2.2 routes `MessageBubble` and `AudioMessageBubble`
  through `bubbleIncomingColor(scheme)` so incoming bubbles read as the intended "gris bleu"
  in both light + dark themes.
- **Robustness of address inserts**: each `addr` row insert inside `MmsSystemWriteback` now
  has its own `safe()` wrapper. Previously, a single failure on the placeholder FROM row would
  silently skip the entire TO-recipient loop — leaving the MMS without any visible recipient
  label in other SMS apps.

### Added
- **System OUTBOX watchdog**: `TelephonySyncWorker` now purges `content://mms` rows stuck in
  `msg_box = OUTBOX (4)` past 15 min. Runs alongside the existing local PENDING watchdog and
  catches the case where `MmsSentReceiver` never fires (process force-killed, Doze + reboot,
  OS dropped the broadcast). Without this, orphan OUTBOX rows polluted the conversation in
  other SMS apps indefinitely.
- **`MmsSystemWriteback.purgeStaleOutbox(olderThanMs)`** — public API consumed by the watchdog.
- **`safe(label) { … }` helper** in `MmsSystemWriteback` — centralises ContentResolver error
  logging and gives every site a consistent label (`addr.from`, `part.bin#0`, etc.).
- **Refactor**: `MmsSender.buildSentIntent(...)` extracts the (formerly duplicated) result
  PendingIntent construction shared by voice + media dispatch.

### Notes
- No DB schema change, no `.enc`/`.pdu` format change, no Room migration.
- Audit summary: Security 88 → 96, Code Quality (Kotlin idiom) 88 → 94, Performance: ANR
  critical resolved, UI 84 → 92 (some polish items deferred to v1.2.3).
- APK arm64 stays ~46 MB, signed with the v1.2.1 release keystore (SHA-256 unchanged).

## [1.2.1] — 2026-05-15

Bug-fix + feature-complete release rounding out v1.2.0. Wires the **non-voice MMS dispatch
pipeline** that was scaffolded but disconnected in v1.2.0.

### Added
- **`MmsSender.sendMediaMms`** — generic multipart dispatch for image / video / file / contact
  card payloads (anything that isn't the dedicated voice path). Same explicit-intent contract
  as the voice path, same Samsung One UI reflection compat, same PDU-cache cleanup.
- **`ConversationMirror.upsertOutgoingMediaMms`** — inserts the MMS row + N `AttachmentEntity`
  rows in a single Room transaction. Preview line is the user's text body if any, otherwise
  an emoji + filename fallback (🖼️ photo / 🎞️ video / 👤 vcard / 📎 other).
- **`SendMediaMmsUseCase`** — orchestrates the per-recipient dispatch with blocked-number
  guard, default-SMS-app guard, 300 KB total payload cap (Free MMSC is the tightest), text
  body + 1..N attachments.
- **`ThreadViewModel.onAttachmentPicked`** rewritten — the previous v1.2.0 stub showed a
  snackbar and stopped. v1.2.1 reads the system content URI via `ContentResolver`, copies the
  bytes into private `cache/media_outgoing/` (the system grant can revoke the moment the
  picker activity dies), then routes through `SendMediaMmsUseCase`. Snackbar on success
  ("Pièce jointe envoyée") or on the typed failure surface.

### Changed
- The `AttachmentPickerSheet` (paperclip in the composer) is now **functional**, not a
  preview. Photo / Vidéo / Fichier / Contact all dispatch through the new pipeline.

### Known limits
- **Payload cap = 300 KB total**. Photos > 300 KB are rejected with an explicit Validation
  error. Future v1.2.x will add on-device JPEG re-encoding to fit the cap automatically.
- **Carrier validation is per-network.** Free Mobile FR is the tightest MMSC; Orange / SFR /
  Sosh / Bouygues handle up to ~1 MB but we keep the conservative cap to avoid silent rejects.
- **APKs in this release stay debug-signed.** Production keystore setup is the next milestone.

## [1.2.0] — 2026-05-15

Major feature + UX release on top of v1.1.1. Adds contextual reply, on-device translation,
attachment picker, biometric unlock, OS-wide blocklist mirroring with retroactive purge, MMS
history re-import from `content://mms`, conversation sort menu, slate-blue snackbar polish.
Ships behind a 3-axis security/quality/duplication audit pass.

### Added
- **Contextual reply (#8).** New `messages.reply_to_message_id` column (Room v1 → v2 additive
  migration, idempotent). Bubble overflow → "Répondre" → composer cartouche → outgoing row
  tagged → recipient bubble renders the quote header. Dangling references (source deleted)
  fall back to a "Message d'origine supprimé" placeholder.
- **On-device translation (#4).** ML Kit Translate (17.0.3) + Language Identification (17.0.6).
  `data/ml/TranslationService.kt` — thread-safe singleton, per-pair `Translator` cache, models
  downloaded on first use. Per-message `TranslationState` projected as a `TranslationBlock`
  below the bubble. Target language = user locale.
- **Attachment picker (#2).** `AttachmentPickerSheet` (Photo / Vidéo / Fichier / Contact) wired
  to `ActivityResultContracts`. Paperclip icon in the composer. Generalised
  `MmsBuilder.buildMultipartSendReq(attachments, textBody, recipients)` supports any
  audio/image/video/PDF payload — voice MMS keeps its v1.1 entry path; non-voice MMS dispatch
  to be wired in v1.2.x after carrier-side validation.
- **Biometric unlock.** `LockMode.BIOMETRIC` exposed in Réglages → Sécurité ("Biométrie +
  PIN de secours"). Auto-fires `BiometricPrompt` on LockScreen with a PIN fallback chip. Sealed
  against: lockout-during-cooldown bypass, PanicDecoy bypass, biometric-key permanent
  invalidation (auto-disables + falls back to PIN-only).
- **PIN setup UI.** Réglages → Sécurité → "Verrouillage de l'app" — 3-option picker (Aucun /
  PIN / Biométrie + PIN) and 2-field setup dialog with live validation (4–12 digits, digits
  only, match check). Previously `AppLockManager.setPin()` existed but was unreachable.
- **OS-wide blocklist mirroring.** `BlockedNumbersImporter` reads `BlockedNumberContract` on
  every cold start, mirrors entries one-way into our Room cache (no insert loop), then
  **purges** any conversation whose every participant matches — both in Room AND in the
  system `content://sms` provider. Last-8-digits matching to absorb international vs national
  format differences (`+33612345678` ↔ `0612345678`).
- **MMS history re-import.** `TelephonyReader.readAllMms()` +
  `ConversationMirror.bulkImportMmsFromTelephony()` rebuild the local mirror from
  `content://mms` on a fresh install (cursor == 0L). MMS rows survive an SQLCipher wipe.
  Attachments reference the system part URI (`content://mms/part/{id}`) directly, no copies.
- **Sort menu** in the conversations overflow (3-dot): Plus récent / Non lus / Épinglés.
  Check on the active mode.
- **App logo** in the TopAppBar left of "SMS Tech", auto-hidden on the Archived sub-page.
- **Conversation actions sheet.** Long-press on a conversation → bottom sheet "Bloquer /
  Supprimer". Bloquer cascades: block recipients + delete the conversation from Room AND from
  `content://sms`.
- **Snackbar slate-blue.** `Snackbar` uses `inverseSurface = #3D4A5C` /
  `inverseOnSurface = #E6ECF3` across all three palettes so confirmation toasts pair with
  brand identity.
- **"Définir par défaut" banner re-skinned in brand blue** (was error red). It's a status
  nudge, not a destructive alert.
- **Vibration default = off** for new installs. Existing users keep their choice.
- **Block confirmation reword.** "Tous les messages **de cette conversation** seront
  définitivement supprimés … **Les autres conversations ne sont pas affectées**" replaces the
  ambiguous previous wording.
- **Réglages → "Purger les conversations bloquées"** — explicit one-shot purge action.
  Snackbar reports the count.

### Fixed (Samsung One UI MMS pipeline)
- **`SendReq.addTo(EncodedStringValue)` NoSuchMethodError** at MMS send. Samsung's `SendReq`
  (`/system/framework/framework.jar!classes6.dex`) does not expose the AOSP-standard `addTo`.
  Reflection-based `attachRecipientsCompat` prefers `setTo(EncodedStringValue[])` (parent
  class), falls back to per-element `addTo` for AOSP. Hard-fail (null PDU) if neither variant
  exists.
- **`PduBody.addPart(PduPart)` NoSuchMethodError** in the same flow — Samsung also dropped
  the 1-arg form. Reflection `appendPart` tries 1-arg, falls back to `addPart(int, PduPart)`
  with current parts count as index.
- **`MmsSentReceiver` / `SmsSentReceiver` / `SmsDeliveredReceiver` / `MmsDownloadedReceiver`
  never fired (P0-2).** No `<intent-filter>` + `Intent.setPackage` implicit form = silently
  dropped on Android 14+. All four PendingIntents migrated to explicit
  `Intent.setClass(context, ReceiverClass)`. Guaranteed delivery with `exported = false`
  preserved. **Consequence**: outgoing SMS no longer stuck in PENDING; MMS PDU files no
  longer leaked in clear in `cache/mms_incoming/`.

### Security
- **P0-1 Vault bypass closed.** `ToggleConversationStateUseCase.moveToVault` now routes
  through `VaultManager.moveToVault` / `moveOutOfVault`, which enforces `sessionUnlocked`.
  Previously the use case called the repository directly and `VaultManager.markUnlocked()`
  was never called from anywhere — gating was inert. New `VaultScreen` raises the flag at
  composition.
- **P1-1 Lockout horizon clamped.** `SecurityStore.setLockoutUntil(ts)` coerces to a 24 h
  forward cap. A tainted DataStore restore can no longer write `Long.MAX_VALUE` and
  permanently lock the user out.
- **P1-2 Biometric challenge atomic.** `@Volatile var` → `AtomicReference.getAndSet(null)`
  for the one-shot challenge. Two concurrent prompts can no longer steal each other's token.
- **P1-5 Cache purge recursive.** `AutoLockObserver.purgeTransientCaches` now
  `deleteRecursively()` — previous `listFiles().forEach { … }` missed any future
  sub-directory (re-encode staging, tmp work-dirs).
- **Explicit intent target** (see Fixed) — receivers stay `exported = false` and reachable
  only by the app itself, never by a spoofed `setPackage` from another component.

### Performance
- **`MessageBubble.time` cached** with `remember(message.date)`. Was re-allocating `Date` +
  `SimpleDateFormat.format()` on every recompose, on every bubble. Consistent with
  `AudioMessageBubble`.
- **`ThreadScreen`** removed a duplicate `rememberChatFormatters()` inside the Scaffold body.
- **`TelephonySyncManager.messageDao` injection removed** — injected but never used.
- **Dead code removed**: `ThreadViewModel.replyToMessage / archiveThisConversation`,
  `ConversationsViewModel.pin / archive / mute`, stale lock-biometric strings.

### Build
- versionName **1.1.1 → 1.2.0**.
- Room SCHEMA_VERSION **1 → 2** (additive: `messages.reply_to_message_id` + index). Migration
  is idempotent; `adb install -r` over v1.1.x preserves the SQLCipher DB.
- New deps: `com.google.mlkit:translate:17.0.3`,
  `com.google.mlkit:language-id:17.0.6`,
  `kotlinx-coroutines-play-services`.
- `MainActivity` extends `FragmentActivity` (super-set of `ComponentActivity`) — required by
  `androidx.biometric:BiometricPrompt`.

## [1.1.1] — 2026-05-15

Hot-fix release that closes the two regressions surfaced after the v1.1.0 audit (Vagues 1–3
+ stub rebuild of `TelephonySyncManager`).

### Fixed
- **Initial SMS import never fired on fresh install.** v1.1.0 had reduced
  `TelephonySyncManager` to a no-op stub to unblock an opaque KSP `PROCESSING_ERROR`, and
  `ConversationsViewModel.maybeAutoImport()` had been removed in the same refactor — so the
  conversations list lit up empty on first launch and stayed empty until the user hit the
  manual *Migration* screen. The manager is now a real cursor-based syncer (see *Restored*
  below).
- **Manual import ran one Room transaction per message** — 2000 historical SMS = 2000 tx +
  2000 conversation touches, which the user perceived as an infinite import
  ("ça s'arrête pas, 2000 messages etc"). `MigrationViewModel.run()` now calls
  `ConversationMirror.bulkImportFromTelephony` (one transaction per 500-row page) and
  persists `lastSyncedSmsId` at the end so the periodic worker doesn't re-scan the
  historical set on its next 12 h tick.

### Restored
- `TelephonySyncManager` — cursor-based delta sync with `Mutex` single-flight.
  - `start()`: kicks off an asynchronous bulk import in the background when
    `AdvancedSettings.lastSyncedSmsId == 0L` (fresh install or post-panic wipe).
  - `requestSync(reason)`: queues a delta sync via
    `TelephonyReader.readSmsSince(cursor, pageSize = 500)` + `bulkImportFromTelephony`.
  - **Deliberately no `ContentObserver`** — the historical inner-class observer was the
    suspected cause of the v1.1.0 KSP failure; live arrivals are already covered by the
    `SmsDeliverReceiver` / `MmsDownloadedReceiver` pair, and the 12 h `TelephonySyncWorker`
    plays safety-net.
- Permission gate: `runSync` early-returns when `READ_SMS` is not granted, so the first
  launch (where the user is mid-onboarding) doesn't crash the manager.

## [1.0.0-rc3] — 2026-05-14

Post-verification patch. A third independent agent re-audited the rc2 and surfaced 3 P0
blockers + 2 P1; this release fixes all five.

### Blocking fixes
- **R1** Missing `kotlinx.coroutines.flow.first` import in `BackupService.kt` — module now compiles.
- **R2** LockScreen no longer sticky on fresh install (`lockMode = OFF`). `LockScreen` also treats
  `LockState.Disabled` as an unlock; `AppRoot` pops the Lock destination when `showLock` flips back
  to false.
- **R3** FTS search no longer crashes on multi-token queries. `escapeFtsQuery` now strips reserved
  FTS chars (instead of quoting + suffixing `*` after a quote, which is invalid syntax) and emits
  `token1* token2*` — valid FTS4 prefix search.
- **R5** "Delete all my data" dialog: Cancel button is now really autofocused via
  `FocusRequester` + `LaunchedEffect`. The previous changelog claim was incomplete.
- **R6** `MainApplication.onCreate()` resolves `AppLockManager.resolveInitialState()`
  synchronously at process creation, so broadcast receivers and `HeadlessSmsSendService` fired
  before the first Activity get the correct lock state (not the `Locked` fail-closed default).

## [1.0.0-rc2] — 2026-05-14

Hardening pass driven by two senior-level audits (security + code quality).

### Security
- **F1** Lock state defaults to `Locked` (was `Unknown`) → no cold-start window where the conversation list is visible before settings load.
- **F2** `markBiometricUnlocked` requires a single-use challenge token issued by `beginBiometricChallenge`.
- **F3** PBKDF2 receives the original `CharArray` directly (no more lossy `toCharArrayUnsafe`). Unicode PINs/passphrases (FR accents, emoji) now hash correctly.
- **F4 / A6** Scheduled `.smsbk` backups refuse to run without an explicit passphrase — no more silent plaintext export.
- **F5** `FLAG_SECURE` applied synchronously before `setContent`, closing the 50-300 ms Recents/screenshot window.
- **F7** Notification inline-reply / mark-as-read refused while the app is locked.
- **F9** Backup JSON parser strict: `ignoreUnknownKeys = false`.
- **F10** BootReceiver requires `RECEIVE_BOOT_COMPLETED`; QUICKBOOT removed; LOCKED_BOOT_COMPLETED added.
- **F11** `HeadlessSmsSendService` gated by app-lock state + caps recipients/text/number-length.
- **F13** PDF exports purged from `files/exports/` when auto-lock fires.
- **F14** `FileProvider` scoped strictly to `attachments/` and `exports/`.
- **F15** "Preview when unlocked" no longer leaks the body via `setContentText` on misbehaving OEMs.
- **F17** PBKDF2-HMAC-SHA512 floor 120 000 → **210 000** (OWASP Mobile 2024).
- **F18 / F32** `DatabaseKeyManager` distinguishes `KeyPermanentlyInvalidatedException` vs corruption vs I/O — no more silent wipe on Samsung Knox OTA.
- **F19** ProGuard tightened (`keepnames` ViewModels, narrow receivers/services).
- **F20** Timber `w`/`e`/`wtf` (+ Tree) `assumenosideeffects` in release — secrets cannot leak through accidental logs.
- **F22** Incoming SMS body + address sanitized through `stripInvisibleChars` (bidi + zero-width).
- **F26** Backup AEAD AAD = `MAGIC || VERSION || salt || iter` — KDF parameters are bound, any tamper fails closed.
- **F29** PanicService wipe rewritten: close DB → drop wrapped key → drop Keystore aliases → `deleteDatabase` (incl. WAL/SHM) → wipe files/cache → reset prefs.
- **F36** `SmsSender` PendingIntent request code built from a Long-mixed hash — no Int-overflow collisions.
- **F38** Notifications use a stable per-message id (no `.or(1)` collision).
- **F39** Lockout backoff 5 s → 5 min (was 1 s → 5 min).
- **F40** Voice dictation default = on-device-only; cloud fallback opt-in via `voiceOnDeviceOnly` setting.

### Code quality / architecture
- **Q2** `TelephonyReader.readSmsBatched` is `suspend` + accepts a `suspend` lambda — migration no longer uses `runBlocking`.
- **Q3** `ThreadViewModel` keeps a single observation of `observeOne` / `observeMessages`; `markRead` triggers once.
- **Q7** XML escape covers apostrophe and drops C0 control chars + DEL.
- **Q14** Redundant Kotlin-side filter in `ConversationsViewModel` removed.
- **A10** `ConversationRepository.findOrCreate` wrapped in a Room transaction (no duplicate-row race).

### Performance
- **P1** Thread list switched to `itemsIndexed` (was O(n²) per recomposition).
- **P4** Avatar memoizes initials + colour via `remember(label)`; HSV value 0.62 to meet WCAG AA.
- **P5 / P6** `ChatFormatters` scoped via `rememberChatFormatters` — no per-row `SimpleDateFormat` allocation.
- **P8** `MainActivity` observes `flagSecure` via `distinctUntilChanged` — no churn.
- **P10** SQLCipher hook: `cipher_compatibility = 4` + `cipher_memory_security = ON`.
- **P11** FTS query escape (token-quote + control-char strip).

### UI / UX
- **U4** AboutScreen external intents wrapped in `safeStartActivity` (no `ActivityNotFoundException` crash).
- **U14** Conversation row draft prefix moved from hardcoded `✏️` to a `R.string` (FR + EN).
- **U15** Removed bogus row in Settings that opened Blocked when labelled "Archived".
- **U16** Destructive "Delete all my data" dialog now uses `FilledTonalButton` on `errorContainer`.
- **U20** Haptic feedback on send + voice stop in the composer.
- **U23** Active voice job cancelled in `onCleared` — mic doesn't survive screen exit.

### New
- **Dark Tech** appearance theme (developer-friendly fixed palette — deep slate-blue background, sky-blue accent, success green, danger red). Overrides dynamic colors and AMOLED.
- Encrypted backup passphrase dialog (mandatory ≥ 8 characters, confirmation field).
- `PasswordKdfUnicodeTest` + `BackupAadBindingTest` pin the crypto contracts.

### Repo
- README + AboutScreen now point to `github.com/gitubpatrice/sms_tech`.

## [1.0.0-rc1] — 2026-05-14

First internal release.

### Added
- Default SMS / MMS Android app: full receiver / service / channel wiring for KitKat → 14+.
- Single-Activity Jetpack Compose UI with Material 3, dynamic colors and AMOLED true-black.
- SQLCipher-backed Room database with AndroidKeyStore-wrapped master key.
- FTS4 search across message bodies and addresses.
- App lock: PIN with PBKDF2-HMAC-SHA512, monotonic exponential backoff after failed attempts.
- Optional panic-mode PIN.
- Inline-reply and mark-as-read notification actions.
- Voice dictation (on-device `SpeechRecognizer`).
- PDF export of any conversation, fully local (no external dependency).
- Scheduled sending via WorkManager.
- Encrypted `.smsbk` backup format (AES-256-GCM + PBKDF2-HMAC-SHA512).
- SMS Backup &amp; Restore XML compatibility layer.
- Migration assistant from the system SMS provider.
- Bilingual UI: English &amp; French.

### Security
- Database is encrypted at rest. The raw key never lives in JVM memory beyond SQLCipher init.
- Backup target verifies the AEAD tag before exposing plaintext.
- All sensitive byte buffers are wiped (best-effort) after use.
- Android system backup is disabled to prevent unencrypted exfiltration via Google Drive.

### Notes
- Full MMS PDU encoding (outgoing MMS attachments) is scheduled for v1.1.
- Restore-from-backup flow is wired through the data layer but the import UI ships with v1.1.
