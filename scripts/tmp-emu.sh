set -x
P=de.breadcrumbz.app
mkdir -p shots
A="timeout 60 adb"
$A root; sleep 3; $A wait-for-device
(adb logcat > shots/logcat.txt) &
$A install -r app/build/outputs/apk/debug/app-debug.apk
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
(set +x; for i in $(seq 50); do sleep 3; timeout 20 adb pull /sdcard/Android/data/$P/files/. shots/ >/dev/null 2>&1; done) &
timeout 170 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/instrument.txt
timeout 30 adb pull /sdcard/Android/data/$P/files/. shots/
$A shell "sqlite3 $DB 'PRAGMA user_version;'" | tee shots/dbversion.txt
exit 0
