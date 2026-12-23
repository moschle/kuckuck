# kuckuck – design rules

kuckuck follows the look of the Punkt MP02's own software: calm, typographic, nothing on screen that you do not need
right now. Every screen is checked side by side against the original running at 320 × 240. These are the rules that
came out of that comparison. They apply to the rebuilt stock apps and to kuckuck's own apps alike.

1. **Measure first, then build, then compare.** No screen is designed freely. Where the original has no counterpart
   (weather, maps, tickets …), the closest pattern of the original is used.
2. **Two type sizes.** 40 for the selected line, 24 for everything else. Exceptions only where the original has them:
   the clock (77), AM/PM and dates in a message thread (16), the number in a circle.
3. **Two left edges.** 5 for the selected line and for title/state lines, 30 for everything else. Screens without a
   selection (player, weather, day, breathing) have a single edge at 20, and the same distance on the right.
4. **Nothing at the bottom.** No key hints, no footer, no status line. A message stands alone, centred, for a moment.
5. **No small print under the selection.** A second line is an ordinary line. Extra facts (time, count) sit at the
   right end of the line, or in a white line above the selected one.
6. **Signs instead of words** where the original uses signs: an arrow for incoming / outgoing / missed, a number in a
   circle for unread, a hairline between commands and content.
   A selectable row ends in a circle, a ring when off and filled when on (14 across, stroke 2, as in the original; its
   files are called “checkbox” but show circles). A choice list opens on the value that is set, under a white title.
   Playback: a filled triangle while playing, two bars when paused, as tall as the digits of the line, never the word.
   The number of unread messages stands in an outlined circle at the right end of the row; on the idle screen the
   number is part of the sentence.
7. **Numbers are set large:** time, timer, volume, brightness as big digits, not as a list.
8. **Confirmations** stand on a grey ground: the question small and white, “No” large, “Yes” below.
9. **Status lives in two places only:** the idle screen and the status menu (key up). Apps show no clock and no battery.
10. **Typeface:** Noto Sans Display, the MP02's system font (bundled in every app, with the emojis; SIL Open Font License).
11. **Lists run off the lower edge** – a cut line shows that there is more.

**kuckuck's own design (opt-in).** The rules above are the default. Level 3 of the installer and Settings › Display ›
Design offer kuckuck's own language of dots instead, as one choice and with any signal colour, white included:
a row of dots instead of a number for a level (brightness, warmth); volume is only the large number. The idle screen has no dot or circle
in either design: only notifications stand there, so a mark adds nothing.

Colours: ground `#000e00`, selected white, the rest white at 50 %.

Nothing from Punkt is redistributed: no images, sounds, fonts or code. Arrows, maps and the start screen are drawn
for kuckuck. “Punkt” and “MP02” are trademarks of Punkt Tronics AG; kuckuck is an independent project.
