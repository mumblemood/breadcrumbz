set -x
P=de.breadcrumbz.app
mkdir -p shots
A="timeout 60 adb"
$A root; sleep 3; $A wait-for-device
(adb logcat > shots/logcat.txt) &
curl -sL -o alt.apk https://github.com/mumblemood/breadcrumbz/releases/download/latest/Breadcrumbz_v0.80.apk; $A install alt.apk; $A shell am start -n $P/.MainActivity; sleep 15; $A shell run-as $P ls databases | tee shots/db.txt; $A shell am force-stop $P
$A install -r app/build/outputs/apk/debug/app-debug.apk
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
(set +x; for i in $(seq 50); do sleep 3; timeout 20 adb pull /sdcard/Android/data/$P/files/. shots/ >/dev/null 2>&1; done) &
timeout 170 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/instrument.txt
timeout 30 adb pull /sdcard/Android/data/$P/files/. shots/
exit 0
