set -x
P=de.breadcrumbz.app
mkdir -p shots
A="timeout 60 adb"
$A root; sleep 3; $A wait-for-device
(adb logcat > shots/logcat.txt) &
# Alte Fassung zuerst: Update muss die vorhandene Datenbank umstellen.
$A install -r alt.apk
$A shell am start -n $P/.MainActivity; sleep 12
$A shell "sqlite3 /data/data/$P/databases/*.db 'pragma user_version'" | tee shots/db.txt
$A install -r app/build/outputs/apk/debug/app-debug.apk
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 230 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/instrument.txt
$A shell "sqlite3 /data/data/$P/databases/*.db 'pragma user_version'" | tee -a shots/db.txt
timeout 30 adb pull /sdcard/Android/data/$P/files/. shots/
exit 0
