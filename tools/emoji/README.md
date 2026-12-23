# Emojis

The MP02's emoji font is Google's monochrome **Noto Emoji 1.05** (2013). It lacks everything newer, such as 🤣 🤔 🥰 🙂 🤷 🧡.
`zeichnen.py` draws 81 newer emojis from the bodies, hands and hearts of that font and shapes of its own. As in the
original, a pattern in a heart stands for its colour. `schrift.py` puts them, together with the original faces, people,
hands and hearts, into `common/assets/noto_sans_display.ttf`, the typeface of all kuckuck apps. Letters, widths and line height stay as
they are. Skin tones have no glyph of their own and take no space.

    python3 schrift.py NotoEmoji.ttf [keyboard.ttf SymbolGrid.java] [sheet.png]

- `NotoEmoji.ttf`: Noto Emoji 1.05, on the MP02 `/system/fonts/NotoColorEmoji.ttf` (not in this repository).
- `keyboard.ttf SymbolGrid.java`: also writes the font for the emoji table of the keyboard (TT9), with all emojis listed there.
- `sheet.png`: also draws a sheet of the new emojis.

Needs fontTools, numpy, Pillow, contourpy, shapely and `rsvg-convert`. Fonts and drawings: SIL Open Font License 1.1, see `OFL.txt`.
