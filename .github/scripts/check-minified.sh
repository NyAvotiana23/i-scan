#!/bin/sh
# Vérifie sur l'émulateur la version passée par R8 : voir app/src/minified.
set -eu
adb install -r app/build/outputs/apk/minified/app-minified.apk
adb logcat -c

# « am instrument » réussit même quand la vérification échoue.
check() {
  if ! grep -q "$1" self-check.txt; then
    adb logcat -d -b crash,main | grep -E "AndroidRuntime|SelfCheck|OcrWorker|OcrProcessor|Backup|LibraryDatabase|WM-" | tail -n 80
    exit 1
  fi
}

# La première exécution finit par une restauration, qui ferme l'application. La seconde vérifie la bibliothèque.
adb shell am instrument -w com.iscan.app.minified/com.iscan.app.SelfCheck | tee self-check.txt
check "RESTORE_REQUESTED"
# L'application se rouvre seule : l'arrêter pendant ce temps ferait revenir l'ancienne bibliothèque.
sleep 15
adb shell am instrument -w -e restored true com.iscan.app.minified/com.iscan.app.SelfCheck | tee self-check.txt
check "SELF_CHECK_OK"
