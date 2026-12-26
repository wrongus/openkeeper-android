# Runs on an emulator: Android checks every class of the app, then CheckActivity tries out the game
P=org.openkeeper.android
adb root; sleep 5; adb wait-for-device
adb logcat -G 16M; adb logcat -c
adb install -r app/build/outputs/apk/check/app-check.apk || exit 1
adb shell cmd package compile -m verify -f $P
adb logcat -d | grep -E 'dex2oat64: (Verification error|Rejecting|.*failed to verify)' > rejected.txt
echo "=== rejected classes: $(wc -l < rejected.txt)"; cat rejected.txt
adb shell am start -W -n $P/okandroid.app.SetupActivity
sleep 5; adb shell pidof $P && echo "start screen runs"
adb shell am start -W -n $P/okandroid.app.CheckActivity
for i in $(seq 60); do adb shell cat /data/data/$P/files/game.log > game.log 2>/dev/null; grep -q FINISHED game.log && break; sleep 5; done
adb exec-out screencap -p > screen.png
echo "=== game log"; cat game.log
echo "=== crashes"; adb logcat -d -b crash | head -80
[ ! -s rejected.txt ] && grep -q 'FINISHED with 0 failures' game.log
