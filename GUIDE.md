# MP02 – Key shortcuts

*Deutsch: [ANLEITUNG.md](ANLEITUNG.md)*

Also on the phone: **Helper › Key shortcuts**. Applies to kuckuck's own apps (home screen, Phone, Contacts, Messages, Alarms and Notes replace Punkt's apps).

**The same everywhere:** OK = open/confirm or menu · Back = one level up · # = new or search · * = reload/sync · Delete: 0, on the map 0 twice; in Messages and Notes 0 or the menu entry "Delete"; in Contacts, Alarms and Calendar the menu only. You are asked first; whether Yes or No comes first differs from question to question, as on Punkt's phone. Only a single alarm, a single call log entry and a note that was never saved go without asking.

## First-time setup
Starts once by itself after installing (afterwards: menu › **First-time setup**). Ten steps, each opens the existing place: time zone and time · Wi-Fi · home (Maps: type the address, OK searches, 0 saves) · weather places · calendar (Apple ID and app password) · contact and calendar sync (DAVx5, if installed) · speed dial · alarms and bedtime · Anki (AnkiWeb sign-in, if installed) · colours.
OK = open · Back or "Later" = skip · after returning, the next step follows. At the end `/sdcard/MP02/eingerichtet.txt` is written.

## Writing text (TT9)
The keys are those of Punkt's own keyboard.
- **Star:** table of symbols. Each key writes the symbol in its place, star turns the page, up/down and OK select, Back closes. Long: emojis. The newer ones (🙂 🤣 🤔 🥰 …) follow Punkt's own; on the first page, up goes straight to the end.
- **Hash:** upper and lower case while writing, for this word only (in abc for this letter). With nothing started: predictive text, abc, 123. Long: change the language.
- **0:** space; twice quickly after a word: full stop and space. **1:** punctuation marks, press repeatedly.
- **Digit held:** the digit itself. **Up/down:** select a suggestion, **OK** accepts it. **Back:** delete one character, held everything.
- **Persian:** switch it on in the settings of TT9 (downloads the dictionary, about 3 MB), then change to it with long hash. 1 within a word shows it with a full stop; keep typing and it becomes the half-space (می + 1 + خواهم). 1 again: comma, question mark and so on.
- In number and phone fields star and hash write themselves; in phone fields 0 held is a +.

## Home screen
Our own home screen, laid out like Punkt's.

| Key | Action |
|---|---|
| OK | menu |
| up | status menu (network, battery, silent, flight mode, Bluetooth, Wi-Fi, Helper, Home screen); there OK = toggle, long OK = its settings |
| down | notifications (missed calls, new messages, notifications from apps, next alarm); OK opens the entry |
| digit, * or # | start dialling |
| long 0 | + for international numbers |
| long 1 | call voicemail |
| long 2 to 9 | speed dial (Contacts › number › "Set speed dial") |
| long # | silent on/off |
| call key | call log; during a call: back to the call |
| Back | during a call: back to the call; while music plays: to the player |
| long Back | what you last listened to, paused where you left it; OK continues |
| long * | ticket inspection: the right code at once (see Tickets) |
| long 5 while music plays | pause and continue |
| long 4 / 6 while music plays | previous / next track |

Music here also means audiobooks, podcasts and radio, and anything up to ten minutes after a pause. The title then stands below the clock. A speed dial on 4, 5 or 6 rests for that time. The music keys do not work during a call.

While the phone is locked and the screen is on, Back, long Back and long * work the same way (on the MP02, through Helper). The player and the codes can then be seen without the PIN, nothing else can; Back returns to the lock screen.

**Settings of the home screen** (up › Home screen):
- **Menu:** choose for each app: *On top*, *In Applications* or *Hidden*. *Move* changes the order of the apps on top: up/down moves, OK finishes. Newly installed apps appear in *Applications*.
- **Notifications:** switch each app on or off. Apps you installed yourself start on, preinstalled ones off. The installer grants the access; on the MP02 it takes effect after the next restart.

## Wi-Fi with a sign-in page (train, library, hotel)
Connect to the Wi-Fi as usual. If it wants a sign-in, the idle screen says "Wi-Fi needs sign-in": down, then OK on **Sign in** (also in the status menu or menu › Applications › **Wi-Fi sign-in**).
- Buttons, check boxes and fields of the page are shown as a list, below them **Read the text** and the links. OK presses the button, ticks the box or opens the field; in a field OK saves.
- If a button accepts terms of use, the phone asks first. Nothing is accepted or filled in by itself, and nothing is stored.
- "Internet works": done, the app closes.
- If that does not work: **Show page**. Up/down jumps from button to button, 2 4 6 8 move the pointer, OK taps.
- "Not secure. Open anyway?": the page's certificate is wrong. Do not enter a password then.
- If the sign-in expires later, the phone notices when the screen is switched on (every 3 min at most).
- The idle screen can only say so if Android looks for sign-in pages. On the MP02 this is off by default; open the app by hand then, it checks for itself. To turn it on from a computer: `adb shell settings put global captive_portal_mode 1` (back: `0`), then Wi-Fi off and on. The phone then briefly asks Google on every network connection. For another address set `captive_portal_http_url` (it has to answer with 204) and `captive_portal_use_https 0`.

## Phone (call log and dial pad)
OK opens the entry, OK again shows the time of each call; down: Call, Send message, Save number (new or existing contact) or Show contact, Delete · call key calls right away · a digit opens the dial pad · above the list: Delete all, Missed calls
**Dial pad:** down = options (Call, Send message, Save, Country code; with matching digits also set an alarm or timer) · up/down inside the number move the cursor first · Back deletes the last digit, long = all · long 0 + · long * pause (,) · long # wait (;) · long 2–9 on an empty field = speed dial · call key on an empty field fetches the last dialled number

## During a call
| Key | Action |
|---|---|
| call key short | answer; during a call: hold, resume or swap between two |
| call key long | answer on speaker; during a call: speaker on/off |
| hang-up key | reject or hang up |
| Back | while ringing: silences the ringer · during a call: one level back, the call goes on |
| up / down | the name is at the top, below it you choose an action: Hold, Volume, Speaker, Mute, Bluetooth (only with a connected device), Add call (while ringing: Silence, Send message, Remind me later, Block number) · up on the name: volume |
| OK | run the chosen action · after “Volume”, up/down set the volume · “Hold” and “Block number” ask first |
| long * | mute on/off |
| digit, *, # | key tones (e.g. "press 1") |
| at the ear (H) | screen off, keys locked; take it away = on again |
| lift (H) | answer – only if switched on |

(H) = done by the Helper (Settings › Calls).

**Send message** (while ringing) shows "New message" and your templates; a template rejects the call and is sent as an SMS right away. **Remind me later** sets an alarm in 10 min, 30 min or 1 h. **After the call** the reason stays for a moment (ended, busy, no answer); down and OK calls again.

## Contacts
OK opens a contact · "Search" or a digit key opens the search: letters by multi-tap (2 = a, b, c), hold a key = digit, # = digits only, Back deletes a letter, hold it = all · call key calls (with several numbers it opens the contact first) · # writes a message · OK on a number: Call, Send message, Set speed dial · above the list: iCloud, Speed dial, My number, Add contact, Search · at the top of a contact: Delete (asks first), Favourite, Edit
**iCloud** (top of the menu): syncs the contacts twice a day, at midnight and noon, using the sign-in from the calendar. By default changes only come from iCloud to the phone; "Send to iCloud" turns on the other direction and backs up both sides first. Until then, changes made on the phone wait. After that, a change goes out within seconds, and contacts merged on the phone become one card in iCloud, too. Entries without a number or a name stay in iCloud. If more than three contacts disappear at once, or both sides change the same name, the page asks which one counts. "Turn off" takes the iCloud contacts off the phone; whatever iCloud does not know yet stays as a contact on the phone only. Backups: `/sdcard/Android/data/de.schlenstedt.mp02.kontakte/files/sicherung`

## Messages
OK opens a conversation · OK on a message: read it in full, OK again or down at the end: menu (Forward, Use content – number, link or mail address from the text –, Save as note, Call, Delete) · # new message or reply · 0 in the list deletes the conversation (asks first) · call key calls
**Writing:** the call key sends right away (on an empty field it calls) · OK or down at the end: menu with "Send to" first, then Save as draft, Edit recipients, Template, Delete conversation · up at the start: into the conversation · Back: to the list, the text stays as a draft · templates: 0 deletes a template (asks first)
**New message:** type a number, search or choose a contact, one press is enough · more recipients via "Edit recipients"; each gets a separate SMS
**SMS to your own server** (Settings › Language and input, only with Chat set up, off by default): keeps a copy of all SMS on your gateway so they survive a wiped phone. Recognised one-time codes are not uploaded.
**Report being home** (Settings › Language and input, only with Chat set up, off by default): tells your server whether you are home, for Home Assistant. Switch it on while connected to your home Wi-Fi; that network then counts as home. "Away" applies after 3 min without it. With Wi-Fi switched off the last report stays. Only yes or no is sent.

## Chat (only with your own server)
**List:** OK opens · * reload · call key calls · "Archive" at the very bottom
**Conversation:** up older messages · down at the end or # write · long 1 records a voice message (OK sends, Back discards) · OK menu (Play or View photo, Reply, Call, Record voice message, Refresh) · **Writing:** OK sends, Back keeps the draft

## Notes
OK reads or opens the menu (Edit, Send as SMS, Add reminder, Delete) · # new note or edit · 0 deletes the note (asks first) · up/down scroll · **Writing:** OK or down at the end = menu (Save, Delete), the call key or Back saves · files: `/sdcard/Notizen/*.txt`

## Listen
While something plays, "Audio" opens the player right away, and the current title is the top line of every list. Below the title, in grey, is who it is by. Up/down in the player = volume. Back leaves the player to where you came from: the list or the home screen. Long 5 and long 4/6 work in the lists too. "Next" and "previous track" on headphones change the track for music and jump 30 s for audiobooks, podcasts and radio.
OK or 5 play/pause · 4/6 previous/next track or chapter · 1/3 30 s back/forward · 7/9 speed · 8 sleep timer (repeat: 15/30/45/60 min) · podcasts: * reload, # download episode · started with the extra `schlaf` (minutes) it plays the last item with a sleep timer (bedtime in Alarms)
**Music:** Artists (their albums by year), Albums (by title) or Recently added. If an artist has only one album, it stands below the name and OK plays it right away. Put files into the “Musik” folder, subfolders as you like. What the files say counts (album, album artist, disc, track number, year); where something is missing, the names of folder and file are used (`Artist/Album/01 Title`). A leading “The” does not count when sorting. Several discs become one album, compilations are under “Various artists”.
**In the car (trial):** If the car radio shows apps from the phone through Android Auto, Audio appears there with artists, albums, new, audiobooks, podcasts and radio. Albums, and artists with only one album, play as soon as you tap them. Right after connecting, Play carries on where you stopped. So far only checked on a simulated radio with the app AARE.

## Maps
Map, walking routes, public transport and departure boards in one app.
**Map:** arrows move · 1/3 zoom out/in · 5 or * to me · # search a place or stop · 2 stops (saved and "Nearby") · 0 home (on foot or by public transport, as last chosen) · 7 switches between on foot and public transport · 0 clears the route
**Result:** OK = menu: On foot, By public transport, Departures here (for stops), Save as home · 0 = save as home right away
**Public transport:** connections from here to the destination (departure, arrival, duration, changes) · OK shows the connection on the map: walking dotted, rides solid with the line, stops as dots; at the bottom the next instruction ("In 240 m: stop …", while riding "3 more stops, then get off") · on the map 4/6 earlier/later connection, 5 return trip, OK sections · in the list 4/6 earlier/later, 5 return trip, * refresh
**Walking route:** OK = route as a list · **Board:** * or OK reloads (only runs while visible: every 60 s) · stops: 0 removes
**Hiking trails:** Search for a name ("West Highland Way", "GR 20"), then choose "Hiking trails" in the results: finds waymarked trails worldwide. OK shows the trail on the map, with its length or how far away you are. On the trail it shows how much is left in the direction you are walking; if you stray, the phone vibrates. OK on the map: To the trail or To the start, then on foot or by public transport · 0 takes it off the map. Trails among the recent destinations are stored on the phone and work offline. They come from [Waymarked Trails](https://hiking.waymarkedtrails.org); only that row asks the service, which then sees the search text and IP address. When you open a trail not yet stored on the phone, it sees which one.
**Offline map:** Put map files (`.map`) into `/sdcard/MP02/karten` and Maps draws from them without a network, with contour lines and waymarked hiking trails. Outside the files the map comes from the network as before. Made for the maps from [OpenAndroMaps](https://www.openandromaps.org/en/downloads) (countries and regions worldwide, free for private use): press #, choose "Offline map" at the very bottom of the list, then a region. Those that fit your location are at the top. Loading uses Wi-Fi only and continues with the screen off; if it breaks off, it resumes where it stopped. Press 0 to cancel or to remove a map from the phone. The server (GWDG in Göttingen) sees your IP address and the region. USB works too: unzip on a computer and copy the `.map` file into the folder. Search, new routes and departures still need a network.
GPS only while the app is open. Maps and Weather share the last position (`/sdcard/MP02/ort.txt`), all apps share home (`/sdcard/MP02/zuhause.txt`).

## Calendar
up/down day · 2/8 week · 1/3 month · 0 today · OK opens the day · OK on “+ New event” (below the events of the day): create · OK in an open event: edit or delete · * sync · # in an event with a place: connection there (Maps) · 5 in an event with a place: find the place on the map · subscribed calendars (e.g. school holidays) are not handed out by iCloud and are missing here

In the form: up/down changes the field, OK moves on or steps through reminder and calendar, the call key saves. Date as 2412 or 24.12., time as 1430; an empty start means all day, with a time it suggests a reminder 15 min before. A note on an event is shown and kept when you edit it, but cannot be written here. Saving needs a connection; without one the form stays with everything you typed. Recurring events, events with guests and read-only calendars can only be viewed: change them on your iPhone.

## Lists
OK opens or ticks · # new entry · 0 removes done items · * reload

## Anki
The list shows only the top decks, with the number of cards due today. OK learns a deck. If it has subdecks, OK opens its page: "All together" learns everything in it, below are the single subdecks; Back goes up one level. Decks named "Archiv" or "Archive" are not shown, nothing in them changes.
OK learn or show the answer · 1–4 again/hard/good/easy · * sync with AnkiWeb

## Focus
OK start/pause/continue · 4/6 time · 0 ends · Back: list, the timer keeps running
**Breathe**: runs for 1 to 30 minutes (4/6 in the list), then vibrates once and ends · 4/6 while breathing: pace · the screen stays on · OK, Back or leaving the app in any way ends it at once
**Soundscapes** (H): OK play/stop · 4/6 sleep timer off/15/30/45/60 min · 0 fade out and stop · Back: list, the sound keeps playing. Put your own sounds (ogg/mp3/m4a, e.g. field recordings) into `/sdcard/Klangraeume`.

## Alarms
\# new alarm · filled circle = on, ring = off · OK on an alarm: on/off, Delete (at once), Edit · ringing: OK snoozes, down for Snooze/Stop, 0 or Back off at once
- **Edit**: time, repeat, alarm tone from `/system/media/audio` and the page "Ringing" (per alarm, otherwise "as default"): fade in (off/15 s/30 s/60 s/2 min), pre-alarm (soft gong 5/10/15 min before, a second one halfway), snooze (5/9/10/15 min, at most 1/2/3/5× or unlimited), vibration
- **Settings**: default for all alarms and for the bedtime alarm; "Good morning" on/off.
- **Bedtime**: going to bed and waking up for Mon–Fri and Sat–Sun (the wake-up day counts: Fri→Sat is weekend, Sun→Mon a weekday). At bedtime Do not disturb (favourites and repeat callers get through, alarms always), optionally Wi-Fi and Bluetooth off (mobile data stays on; with Wi-Fi calling turned on, Wi-Fi stays on too so you can still be reached) and the screen dim and warm via the Helper, a reminder 30 min before (these three under "At night", OK switches the circle), "Fall asleep with" soundscape or audiobook with a timer. At wake-up time the alarm rings and Do not disturb ends.
- **Good morning** after the alarm (or at the first look at the phone after wake-up time): clock, greeting and one line of weather · down shows the weather and today's events as a list, Back returns to the greeting, OK or 0 closes. Data from `/sdcard/MP02/wetter.txt` (written by Weather) and `/sdcard/MP02/heute.txt` (written by Calendar).
- **Battery log** (Helper › Display, off by default): one line per percent and whenever the cable goes in or out, with level, current, screen time and the apps used, in `Android/data/de.schlenstedt.mp02.helfer/files/akku.csv`. It never wakes the phone, and the file stays on the phone.
- **Signal log** (Helper › Display, off by default): for tracking down poor reception. One line whenever the network registration changes, whenever the level jumps by 6 dB or more (at most once a minute), and at the start and end of every call: network, network type, level, VoLTE, Wi-Fi calling, flight mode, call length and how long there was no network. No phone numbers, no cell, no location. File `Android/data/de.schlenstedt.mp02.helfer/files/funk.csv`; it stays on the phone and is renamed once at 1 MB. It never wakes the phone.

## Weather
1/3 change place · 0 weather here · * reload

## Tickets and Codes
OK: ticket big and bright · 0 removes · put new tickets (.pkpass, PDF, screenshot) or codes (codes.txt) into the Download folder

Train tickets from mail (own server only): the server looks for Deutsche Bahn tickets in the mailbox whenever the app asks, that is when opened, on “Fetch new tickets” and four times a day. It only reads; mails stay unread. For other tickets, the BahnCard or the Deutschlandticket, mail the PDF or a screenshot to yourself with just “MP02” as the subject. The phone has no mail access.

Ticket inspection: long * on the home screen or while the phone is locked shows a code at once, bright and without the screen going off (up to ten minutes after the last key press). On a booked trip, from one hour before departure to two hours after arrival: the ticket, then with OK the BahnCard and the Deutschlandticket. Otherwise the Deutschlandticket comes first. Up goes back, Back closes. Large codes have no name below them, so that the code stays large.

On the train: OK shows the ticket, OK again the BahnCard, up goes back to the ticket. Down shows the trip with trains, platforms and reserved seats (as booked). Name and validity of BahnCard and Deutschlandticket are read from the code; the app reminds you 14 or 3 days before they expire, and once after.

“Call Deutsche Bahn” at the end of the list shows the booking number and opens it in the phone app. To use your own number, such as the BahnBonus status line, put it into `bahn_nummer.txt` in the server’s data folder.

BahnCard 25/50: put the substitute PDF from your bahn.de account there (BahnCard → Details → “Ersatzdokument anzeigen”). Trips older than 14 days move to “Older tickets”; nothing is deleted.

## Claude
OK sends · up/down scroll · # new question

## Dictation
OK records or plays · OK stops · 5 pause/continue · 4/6 10 s back/forward · 0 deletes · files in "Sprachnotizen" (via USB on the Mac)
