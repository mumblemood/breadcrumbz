set -x
P=de.breadcrumbz.app
mkdir -p shots
A="timeout 60 adb"
$A root; sleep 3; $A wait-for-device
$A shell settings put global hide_error_dialogs 1
(adb logcat > shots/logcat.txt) &
$A install -r app/build/outputs/apk/debug/app-debug.apk
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
(set +x; for i in $(seq 90); do sleep 3; timeout 20 adb pull /sdcard/Android/data/$P/files/. shots/ >/dev/null 2>&1; done) & LOOP=$!
timeout 280 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/instrument.txt
timeout 30 adb pull /sdcard/Android/data/$P/files/. shots/
kill $LOOP; pkill -f "adb logcat"; exit 0
