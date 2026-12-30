#!/bin/bash
# Instala la app en el emulador, corre el recorrido y trae las capturas.
mkdir -p pantallas
P=pe.pisanucas.tikdoxer
adb root; adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee pantallas/resultado.txt
adb pull /sdcard/Android/data/$P/files/. pantallas/
# La app de verdad también tiene que abrir, no solo la de prueba.
adb logcat -c; adb shell pm clear $P >/dev/null
adb shell am start -W -n $P/.MainActivity; sleep 5; adb exec-out screencap -p > pantallas/0-abre.png
adb shell pidof $P || { echo "La app se cerró al abrir"; adb logcat -d AndroidRuntime:E '*:S'; exit 1; }
adb logcat -d > pantallas/registro.txt
grep -q "^OK (" pantallas/resultado.txt
