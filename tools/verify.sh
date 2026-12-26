# Runs on an emulator: has Android check every class of the app, and starts it once
P=org.openkeeper.android
adb root; sleep 5; adb wait-for-device
adb logcat -G 16M; adb logcat -c
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m verify -f $P
adb shell am start -W -n $P/okandroid.app.SetupActivity
sleep 8
adb logcat -d > logcat.txt
echo "=== rejected classes"
grep -iE 'verif|rejected|dex2oat.*[EW] ' logcat.txt | grep -vi 'verifier_missing\|PackageVerif\|IncrementalVerif' | head -60
echo "=== app"
adb shell cat /data/data/$P/files/setup.log
adb shell pidof $P
adb shell dumpsys package dexopt | grep -A6 $P | head
