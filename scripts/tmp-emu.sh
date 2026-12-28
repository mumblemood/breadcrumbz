set -x
P=de.breadcrumbz.app
mkdir -p shots
A="timeout 60 adb"
$A root; sleep 3; $A wait-for-device; $A shell settings put global hide_error_dialogs 1
(adb logcat > shots/logcat.txt) &
U=$(curl -s https://api.github.com/repos/mumblemood/breadcrumbz/releases/tags/latest | grep -o "https://[^\"]*[.]apk" | head -1); echo "ALT $U" | tee shots/alt.txt; curl -sL -o alt.apk "$U"; $A install alt.apk; $A shell am start -n $P/.MainActivity; sleep 15; $A shell ls -la /data/data/$P/databases | tee shots/db.txt; $A shell am force-stop $P
$A install -r app/build/outputs/apk/debug/app-debug.apk
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
(set +x; for i in $(seq 50); do sleep 3; timeout 20 adb pull /sdcard/Android/data/$P/files/. shots/ >/dev/null 2>&1; done) &
timeout 170 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/instrument.txt
timeout 30 adb pull /sdcard/Android/data/$P/files/. shots/
exit 0
