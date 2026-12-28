sudo apt-get install -yqq imagemagick >/dev/null 2>&1
cd shots; ls -la; cat alt.txt db.txt instrument.txt
grep -nE "FATAL|AndroidRuntime|has died" logcat.txt | tail -40 | cut -c1-220
for f in *.png; do convert "$f" -resize 400x -quality 72 "${f%.png}.jpg" 2>/dev/null; done
for f in *.jpg; do echo "BILD-START $f"; base64 -w 3000 "$f"; echo "BILD-ENDE"; done
