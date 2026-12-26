set -x
P=de.breadcrumbz.app
adb root; sleep 3; adb wait-for-device
adb install old.apk
adb shell am start -n $P/.MainActivity; sleep 12; adb shell am force-stop $P; sleep 1
DB=/data/data/$P/databases/breadcrumbz.db
adb shell "sqlite3 $DB \"INSERT INTO trips(id,title,description,overlayMode,defaultTransportMode,routeMode,titleIsAuto,createdAt,updatedAt,isReceived) VALUES('alt','Alte Reise','','STANDARD','CAR','AUTO',0,1,1,0); INSERT INTO entries(id,tripId,title,body,sortIndex,createdAt,updatedAt,timeFromPhoto,placeFromPhoto) VALUES('altE','alt','Alt-Eintrag','Text',0,1,1,0,0); PRAGMA user_version;\""
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant $P android.permission.READ_MEDIA_IMAGES || true
timeout 240 adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee instrument.txt
adb logcat -d -t 1500 "*:E" > logcat.txt
mkdir -p shots; adb pull /sdcard/Android/data/$P/files/. shots/ || true
mv instrument.txt logcat.txt shots/
exit 0
