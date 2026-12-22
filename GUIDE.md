# MP02 – Key shortcuts

*Deutsch: [ANLEITUNG.md](ANLEITUNG.md)*

Also on the phone: **Helper › Key shortcuts**. Applies to kuckuck's own apps (home screen, Phone, Contacts, Messages, Alarms and Notes replace Punkt's apps).

**The same everywhere:** OK = open/confirm or menu · Back = one level up · # = new or search · * = reload/sync · Delete: 0 twice; in Messages/Notes/Contacts/Alarms 0 or the menu entry "Delete", which asks first ("No" comes first).

## First-time setup
Starts once by itself after installing (afterwards: menu › **First-time setup**). Ten steps, each opens the existing place: time zone and time · Wi-Fi · home (Maps: type the address, OK searches, 0 saves) · weather places · calendar (Apple ID and app password) · contact and calendar sync (DAVx5, if installed) · speed dial · alarms and bedtime · Anki (AnkiWeb sign-in, if installed) · colours.
OK = open · Back or "Later" = skip · after returning, the next step follows. At the end `/sdcard/MP02/eingerichtet.txt` is written.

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
| Back | during a call: back to the call |

**Settings of the home screen** (up › Home screen):
- **Menu:** choose for each app: *On top*, *In Applications* or *Hidden*. *Move* changes the order of the apps on top: up/down moves, OK finishes. Newly installed apps appear in *Applications*.
- **Notifications:** switch each app on or off. Apps you installed yourself start on, preinstalled ones off. The installer grants the access; on the MP02 it takes effect after the next restart.

## Phone (call log and dial pad)
OK opens the options for the call (Call, Send message, Save number or Show contact, Delete) · call key calls right away · a digit opens the dial pad
**Dial pad:** down = options (Call, Send message, Save number) · Back deletes the last digit, long = all · long 0 + · long * pause (,) · long # wait (;) · long 2–9 on an empty field = speed dial · call key on an empty field fetches the last dialled number

## During a call
| Key | Action |
|---|---|
| call key short | answer |
| call key long | answer on speaker; during a call: speaker on/off |
| Back | reject or hang up |
| up / down | volume (while ringing: choose Answer/Reject/Silence) |
| OK | options (Speaker, Mute, Hold, Add call, Hang up), then up/down and OK |
| long * | mute on/off |
| digit, *, # | key tones (e.g. "press 1") |
| at the ear (H) | screen off, keys locked; take it away = on again |
| lift (H) | answer – only if switched on in Helper |

(H) = done by the Helper. With Punkt's old phone app instead of ours: up twice shows the volume, a short call key press during a call holds.

## Contacts
OK opens a contact · digits search via the letters on the keys (2 = abc …), Back shortens the search · call key calls · # writes a message · OK on a number: Call, Send message, Set speed dial · at the top of the menu: New contact, My number, Speed dial · at the top of a contact: Delete (asks first), Favourite, Edit

## Messages
OK opens a conversation or the menu for a message (Reply, Forward, Save as note, Call, Delete) · # new message or reply · 0 deletes the conversation (asks first) · call key calls
**Writing:** OK sends · down at the end: menu (Send to, Save as draft, Edit recipients, Template) · up at the start or Back: back to the messages, the text stays as a draft · templates: 0 deletes a template (asks first)

## Notes
OK reads or opens the menu (Edit, Send as SMS, Delete) · # new note or edit · 0 deletes the note (asks first) · up/down scroll · **Writing:** OK or down at the end = menu (Save, Delete), Back saves · files: `/sdcard/Notizen/*.txt`

## Listen
OK or 5 play/pause · 4/6 30 s back/forward · 1/3 chapter · 7/9 speed · 8 sleep timer (repeat: 15/30/45/60 min) · podcasts: * reload, # download episode · started with the extra `schlaf` (minutes) it plays the last item with a sleep timer (bedtime in Alarms)

## Maps
Map, walking routes, public transport and departure boards in one app.
**Map:** arrows move · 1/3 zoom out/in · 5 or * to me · # search a place or stop · 2 stops (saved and "Nearby") · 0 home (on foot or by public transport, as last chosen) · 7 switches between on foot and public transport · 0 twice clears the route
**Result:** OK = menu: On foot, By public transport, Departures here (for stops), Save as home · 0 = save as home right away
**Public transport:** connections from here to the destination (departure, arrival, duration, changes) · OK shows the connection on the map: walking dotted, rides solid with the line, stops as dots; at the bottom the next instruction ("In 240 m: stop …", while riding "3 more stops, then get off") · on the map 4/6 earlier/later connection, 5 return trip, OK sections · in the list 4/6 earlier/later, 5 return trip, * refresh
**Walking route:** OK = route as a list · **Board:** * or OK reloads (only runs while visible: every 60 s) · stops: 0 twice removes
GPS only while the app is open. Maps and Weather share the last position (`/sdcard/MP02/ort.txt`), all apps share home (`/sdcard/MP02/zuhause.txt`).

## Calendar
up/down day · 2/8 week · 1/3 month · 0 today · OK opens the day · * sync · # in an event with a place: connection there (Maps) · 5 in an event with a place: find the place on the map

## Lists
OK opens or ticks · # new entry · 0 twice removes done items · * reload

## Anki
The list shows only the top decks, with the number of cards due today. OK learns a deck. If it has subdecks, OK opens its page: "All together" learns everything in it, below are the single subdecks; Back goes up one level. Decks named "Archiv" or "Archive" are not shown, nothing in them changes.
OK learn or show the answer · 1–4 again/hard/good/easy · * sync with AnkiWeb

## Focus
OK start/pause/continue · 4/6 breathing pace or time · 0 twice ends · Back: list, the timer keeps running
**Soundscapes** (H): OK play/stop · 4/6 sleep timer off/15/30/45/60 min · 0 fade out and stop · Back: list, the sound keeps playing. Put your own sounds (ogg/mp3/m4a, e.g. field recordings) into `/sdcard/Klangraeume`.

## Alarms
\# new alarm · OK on an alarm: on/off, Edit, Delete · ringing: up/down Snooze/Stop, OK chooses, 0 or Back off at once
- **Edit** (per alarm, otherwise "as default"): fade in (off/15 s/30 s/60 s/2 min), pre-alarm (soft gong 5/10/15 min before, a second one halfway), snooze (5/9/10/15 min, at most 1/2/3/5× or unlimited), vibration, alarm tone from `/system/media/audio`
- **Settings**: default for all alarms and for the bedtime alarm; "Good morning" on/off.
- **Bedtime**: going to bed and waking up for Mon–Fri and Sat–Sun (the wake-up day counts: Fri→Sat is weekend, Sun→Mon a weekday). At bedtime Do not disturb (favourites and repeat callers get through, alarms always), optionally Wi-Fi/data off and the screen dim and warm via the Helper, a reminder 30 min before, "Fall asleep with …" soundscape or audiobook with a timer. At wake-up time the alarm rings and Do not disturb ends.
- **Good morning** after the alarm (or at the first look at the phone after wake-up time): greeting, date, weather, first events, battery · OK closes. Data from `/sdcard/MP02/wetter.txt` (written by Weather) and `/sdcard/MP02/heute.txt` (written by Calendar).

## Weather
1/3 change place · 0 weather here · * reload

## Tickets and Codes
OK: ticket big and bright · 0 twice removes · put new tickets (.pkpass, PDF, screenshot) or codes (codes.txt) into the Download folder

Train tickets from mail (own server only): the server looks for Deutsche Bahn tickets in the mailbox whenever the app asks, that is when opened, on “Fetch new tickets” and four times a day. It only reads; mails stay unread. For other tickets, the BahnCard or the Deutschlandticket, mail the PDF or a screenshot to yourself with just “MP02” as the subject. The phone has no mail access.

On the train: OK shows the ticket, OK again the BahnCard, up goes back to the ticket. Down shows the trip with trains, platforms and reserved seats (as booked). Name and validity of BahnCard and Deutschlandticket are read from the code; the app reminds you 14 or 3 days before they expire, and once after.

“Call Deutsche Bahn” at the end of the list shows the booking number and opens it in the phone app. To use your own number, such as the BahnBonus status line, put it into `bahn_nummer.txt` in the server’s data folder.

BahnCard 25/50: put the substitute PDF from your bahn.de account there (BahnCard → Details → “Ersatzdokument anzeigen”). Trips older than 14 days move to “Older tickets”; nothing is deleted.

## Claude
OK sends · up/down scroll · # new question

## Dictation
OK records or plays · OK stops · 5 pause/continue · 4/6 10 s back/forward · 0 twice deletes · files in "Sprachnotizen" (via USB on the Mac)
