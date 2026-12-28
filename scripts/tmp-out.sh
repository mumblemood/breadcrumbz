sudo apt-get install -yqq poppler-utils imagemagick >/dev/null 2>&1
cd shots; ls -la; cat instrument.txt info.txt dbversion.txt; pdfinfo tagebuch.pdf
grep -nE "FATAL|AndroidRuntime|lowmemory|has died" logcat.txt | tail -40 | cut -c1-220
pdftoppm -r 70 -jpeg tagebuch.pdf seite
montage seite*.jpg -tile 5x -geometry +6+6 pdf-alle.jpg; rm -f seite*.jpg
for f in *.png; do convert "$f" -resize 400x -quality 72 "${f%.png}.jpg" 2>/dev/null; done
for f in *.jpg; do echo "BILD-START $f"; base64 -w 3000 "$f"; echo "BILD-ENDE"; done
