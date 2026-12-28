#!/bin/sh
# Mesure la version passée par R8 sur l'émulateur : démarrage, OCR, recherche et défilement.
# Les valeurs sont celles d'un émulateur sans carte graphique : elles servent à comparer, pas à juger un téléphone.
set -eu
APP=com.iscan.app.minified
OUT=mesures.txt

cold_starts() {
  adb shell am force-stop $APP
  adb logcat -c
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    # -S arrête d'abord l'application. L'attente laisse Android écrire « Fully drawn ».
    adb shell am start -S -W -n $APP/com.iscan.app.MainActivity | grep -E "LaunchState|TotalTime" | tr -d '\r' | paste -sd' '
    sleep 3
  done
  echo "Avec les documents affichés :"
  adb logcat -d -s ActivityTaskManager | grep "Fully drawn $APP" | sed 's/.*: +/+/' | paste -sd' '
}

step() {
  adb logcat -c
  adb shell am instrument -w -e step "$1" $APP/com.iscan.app.PerformanceCheck > step.txt
  grep -E "_MS|rror|xception|crash" step.txt
  # Sans le journal, la cause d'un arrêt serait perdue.
  if ! grep -q "_MS" step.txt; then adb logcat -d -b crash,main | grep -E "AndroidRuntime|DEBUG|Ocr|SQLite" | tail -n 60; fi
}

scrolling() {
  # Sans durée d'animation, un geste s'arrêterait net.
  adb shell settings put global animator_duration_scale 1
  adb shell am start -S -W -n $APP/com.iscan.app.MainActivity > /dev/null
  sleep 5
  adb shell dumpsys gfxinfo $APP reset > /dev/null
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input swipe 540 1700 540 500 150
    sleep 1
  done
  adb shell dumpsys gfxinfo $APP framestats > frames.txt
  grep -E "Total frames|Janky frames|percentile|Number (Missed|Slow|High)" frames.txt | grep -v "gpu"
  # Temps du fil principal, le seul qui ne dépend pas de la carte graphique.
  awk -F, '/^Flags,/ { for (i = 1; i <= NF; i++) at[$i] = i; next }
    at["SyncQueued"] && NF > 10 && $1 == 0 { print ($at["SyncQueued"] - $at["HandleInputStart"]) / 1000000 }' frames.txt |
    sort -n | awk '{ t[NR] = $1 } END { if (NR) printf "Fil principal, %d images : médiane %.1f ms, 90 %% %.1f ms, maximum %.1f ms\n",
      NR, t[int((NR + 1) / 2)], t[int(NR * 0.9 + 0.5)], t[NR] }'
  adb shell settings put global animator_duration_scale 0
}

{
  adb shell pm clear $APP > /dev/null
  echo "== Démarrage à froid, aucun document"
  cold_starts
  echo "== Carte de visite, de l'image du scanner au texte enregistré, en mode avion"
  adb shell cmd connectivity airplane-mode enable
  adb shell cmd connectivity airplane-mode
  step read
  adb shell cmd connectivity airplane-mode disable
  echo "== Recherche parmi 1 000 documents"
  step search
  echo "== Démarrage à froid, 1 000 documents"
  cold_starts
  echo "== Défilement de la liste, 1 000 documents"
  scrolling
} | tee $OUT
# Un tube cache les échecs. La lecture du texte et des codes doit marcher sans réseau.
grep -q "^enabled" $OUT
grep -q "OCR_CARD_MS" $OUT
grep -q "SEARCH_1000_MS" $OUT
# La dernière mesure prouve que toutes ont été faites.
grep -q "Fil principal" $OUT
