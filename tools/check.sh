# Runs on an emulator: Android checks every class of the app, then CheckActivity tries out the game
P=org.openkeeper.android
shot() { # Prints the screen into the log, as a small picture
    if ! timeout 60 adb exec-out screencap -p > "$1.png" || [ ! -s "$1.png" ]; then
        echo "=== the emulator is gone, at $1"; tail -30 /tmp/android-runner/*.log 2>/dev/null; exit 1
    fi
    python3 -c "import PIL" 2>/dev/null || pip install -q pillow --break-system-packages
    python3 -c "from PIL import Image; Image.open('$1.png').convert('RGB').resize((1000, 1000 * Image.open('$1.png').height // Image.open('$1.png').width)).save('$1.jpg', quality=70)"
    echo "SHOT $1 $(base64 -w0 "$1.jpg")"
}
adb root; sleep 5; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
sleep 30
adb logcat -G 16M; adb logcat -c
adb install -r app/build/outputs/apk/check/app-check.apk || exit 1
adb shell cmd package compile -m verify -f $P
adb logcat -d | grep -E 'dex2oat64: (Verification error|Rejecting|.*failed to verify)' > rejected.txt
echo "=== rejected classes: $(wc -l < rejected.txt)"; cat rejected.txt
adb shell am start -W -n $P/okandroid.app.SetupActivity > /dev/null
sleep 5; adb shell pidof $P && echo "start screen runs"
for i in 1 2 3; do # The updates need the network, which may take a while here
    adb shell cat /data/data/$P/files/setup.log | grep -i update || break
    adb shell curl -s -o /dev/null -w "curl:%{http_code}" https://api.github.com/rate_limit; echo
    adb shell am force-stop $P; sleep 10
    adb shell am start -W -n $P/okandroid.app.SetupActivity > /dev/null; sleep 8
done
shot start
look() { # The same in other states
    adb shell am force-stop $P; adb shell am start -n $P/okandroid.app.LookActivity --es show "$1" $2 > /dev/null; sleep 8
}
look map; shot look-map
look possession; shot look-possession
look map "--ez portrait true"; shot look-map-upright
look possession "--ez portrait true"; shot look-possession-upright
adb shell mkdir -p "/data/data/$P/files/dk2"; adb shell chmod 777 "/data/data/$P/files/dk2"
look working; shot look-working
look update; shot look-update
look update; for i in 1 2 3; do # With real swipes, too
    timeout 30 adb shell input swipe 160 500 160 420 400; timeout 30 adb shell input swipe 160 500 160 150 300
    timeout 30 adb shell input swipe 160 200 160 500 300; timeout 30 adb shell input swipe 160 200 160 500 200
done; sleep 2; shot swiped
look update "--ei scroll 75"; shot look-scrolled
look update "--ei scroll 165"; shot look-middle
look update "--ei scroll 900"; shot look-end
adb shell rm -r "/data/data/$P/files/dk2"
adb shell am force-stop $P
if [ -n "$ONLY_LOOK" ]; then
    adb shell wm size; adb shell wm density
    adb shell settings put global animator_duration_scale 1
    look working; shot moving1; sleep 1; shot moving2
    adb logcat -d -b crash | head -40
fi
[ -n "$ONLY_LOOK" ] && { adb logcat -d -b crash | head -60; exit 0; }
adb shell wm size 720x1600; adb shell wm density 320; sleep 3 # The game's menus need the space of a real phone
adb shell am start -n $P/okandroid.app.CheckActivity > /dev/null
for i in $(seq 110); do
    sleep 4
    adb shell cat /data/data/$P/files/game.log > game.log 2>/dev/null
    grep -q FINISHED game.log && break
    TOP=$(adb shell dumpsys activity activities | grep -m1 -i 'ResumedActivity')
    case "$TOP" in *CheckActivity*) ;; *) echo "covered by: $TOP"; adb shell am start -f 0x20020000 -n $P/okandroid.app.CheckActivity > /dev/null ;; esac
    case $i in 5|9|14) shot "game$i" ;; esac
    for page in $(grep -o 'ok: look at .*' game.log | sed 's/.* //'); do # They hold still for a while
        [ -e "$page.png" ] || shot "$page"
    done
done
sleep 2; shot end
echo "=== game log"; cat game.log
adb shell am force-stop $P; adb shell rm /data/data/$P/files/game.log # Once more, held upright
adb shell am start -n $P/okandroid.app.CheckActivity --ez portrait true > /dev/null
for i in $(seq 60); do
    sleep 4
    adb shell cat /data/data/$P/files/game.log > upright.log 2>/dev/null
    grep -q FINISHED upright.log && break
    for page in $(grep -o 'ok: look at .*' upright.log | sed 's/.* //'); do
        [ -e "$page.png" ] || shot "$page"
    done
done
echo "=== upright game log"; cat upright.log
adb shell am force-stop $P; adb shell rm /data/data/$P/files/game.log # The real one, which gives up without a game
adb shell am start -n $P/okandroid.app.UprightActivity --ez portrait true > /dev/null; sleep 12
echo "=== sizes of a game that starts upright"; adb shell cat /data/data/$P/files/game.log | grep "Screen "
echo "=== crashes"; adb logcat -d -b crash | head -80; grep -A6 "queued task failed" game.log | head -40
adb shell am force-stop $P; adb shell wm size reset; adb shell wm density reset
adb shell am start -n $P/okandroid.app.TestsActivity > /dev/null
for i in $(seq 240); do
    sleep 5
    adb shell cat /data/data/$P/files/test-results.txt > tests.log 2>/dev/null
    grep -q 'FINISHED tests' tests.log && break
    adb shell pidof $P:tests > /dev/null || break
done
echo "=== tests"; cut -c1-400 tests.log | grep -v "^DEBUG"; echo "last: $(grep "^DEBUG" tests.log | tail -1), $(grep -c "^DEBUG" tests.log) classes"
echo "=== test crashes"; adb logcat -d -b crash | tail -60
echo "=== end"
[ ! -s rejected.txt ] && grep -q 'FINISHED with 0 failures' game.log && grep -q 'FINISHED with 0 failures' upright.log && grep -q 'FINISHED tests, .* passed, 0 failed' tests.log
