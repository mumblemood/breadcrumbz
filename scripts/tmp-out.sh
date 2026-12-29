sudo apt-get install -yqq poppler-utils imagemagick >/dev/null 2>&1
cd shots; ls -la; cat instrument.txt; pdfinfo tagebuch.pdf; pdfimages -list tagebuch.pdf | head -5
grep -nE "FATAL|AndroidRuntime|lowmemory|has died|OutOfMem" logcat.txt | tail -30 | cut -c1-220
pdftoppm -r 100 -f 1 -l 3 -jpeg tagebuch.pdf gross
montage gross*2.jpg gross*3.jpg -tile 2x1 -geometry +0+0 karte.jpg; convert gross*1.jpg titel.jpg; rm -f gross*
pdftoppm -r 55 -jpeg tagebuch.pdf seite
convert -size 320x454 xc:white leer.png; montage leer.png seite*.jpg -tile 4x -geometry +0+8 pdf-alle.jpg; rm -f seite*.jpg leer.png
for f in *.png; do convert "$f" -resize 400x -quality 72 "${f%.png}.jpg" 2>/dev/null; done
for f in *.jpg; do echo "BILD-START $f"; base64 -w 3000 "$f"; echo "BILD-ENDE"; done
