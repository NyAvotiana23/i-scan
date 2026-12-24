#!/bin/sh
# Vérifie sur l'émulateur la version passée par R8 : voir app/src/minified.
set -eu
adb install -r app/build/outputs/apk/minified/app-minified.apk
adb logcat -c
adb shell am instrument -w com.iscan.app.minified/com.iscan.app.SelfCheck | tee self-check.txt
# « am instrument » réussit même quand la vérification échoue.
if ! grep -q "SELF_CHECK_OK" self-check.txt; then
  adb logcat -d -b crash,main | grep -E "AndroidRuntime|SelfCheck|MlKitDocumentScanner|OcrWorker|OcrProcessor|WM-" | tail -n 80
  exit 1
fi
