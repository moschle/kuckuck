#!/bin/bash
# Doppelklick im Finder entsperrt ein MP02 der 1. Generation (entsperren.sh). Der Fenster-Assistent oeffnet diese Datei,
# wenn das Telefon noch keine eigenen Apps zulaesst. Vor jedem Loeschen fragt das Skript.
cd "$(dirname "$0")" && bash entsperren.sh
echo; read -r -p "Enter = Fenster schliessen / close window " _
