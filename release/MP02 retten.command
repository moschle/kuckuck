#!/bin/bash
# Doppelklick im Finder startet die Rettung fuer ein haengendes MP02 (retten.sh).
cd "$(dirname "$0")" && bash retten.sh
echo; read -r -p "Enter = Fenster schliessen / close window " _
