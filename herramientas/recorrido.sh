#!/bin/bash
# Corre el recorrido en el emulador contra el TikTok simulado y trae las capturas.
mkdir -p pantallas
P=pe.pisanucas.tikdoxer
python3 herramientas/live_simulado.py > pantallas/simulador.txt 2>&1 &
adb root; adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee pantallas/resultado.txt
adb logcat -d > pantallas/registro.txt
adb pull /sdcard/Android/data/$P/files/. pantallas/
grep -q "^OK (" pantallas/resultado.txt || { grep -E "AndroidRuntime|TestRunner" pantallas/registro.txt | tail -60; exit 1; }
# La versión final, la que se instala en el celular, también tiene que abrir.
adb uninstall $P.test; adb uninstall $P
keytool -genkeypair -keystore /tmp/p.jks -storepass pruebas -keypass pruebas -alias p -keyalg RSA -keysize 2048 -validity 9 -dname CN=P
$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1) sign --ks /tmp/p.jks --ks-pass pass:pruebas --out /tmp/final.apk app/build/outputs/apk/release/app-release-unsigned.apk
adb install /tmp/final.apk || exit 1
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 5; adb exec-out screencap -p > pantallas/00-abre.png
adb shell pidof $P || { echo "La app se cerró al abrir"; adb logcat -d AndroidRuntime:E '*:S'; exit 1; }
