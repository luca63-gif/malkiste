# Malkiste

Eine einfache Mal-App für Android-Tablets mit Stift, gemacht für Kinder. Das Hauptmenü zeigt nur die eigenen Bilder und ein großes Plus. Keine Werbung, keine Anmeldung, kein Internetzugriff.

![Malen mit echten Stiften in der Seitenleiste](bilder/malen.png)

## Installieren

1. Auf dem Tablet die Seite [Releases](../../releases/latest) öffnen und `Malkiste.apk` herunterladen.
2. Die Datei antippen und, falls Android fragt, „Aus dieser Quelle zulassen“ einschalten.
3. „Installieren“ antippen.

Die App läuft ab Android 10 und ist für Tablets im Querformat gedacht.

## Was die App kann

- **Zehn Stifte und Pinsel**, von Bleistift über Wachsmaler bis Sprühdose. In der Leiste liegen echte Stifte in der gewählten Farbe.
- **Farbeimer**, der geschlossene Flächen füllt, auch wenn die Linie eine kleine Lücke hat. Auf Wunsch mit Punkten, Streifen, Herzen und anderen Mustern.
- **Farbrad** für jede Farbe, 16 Plätze für Lieblingsfarben und fertige Farbkästen.
- **Malen nach Zahlen** mit 12 eigenen Motiven in drei Schwierigkeitsstufen.
- **Stiftdruck und „Nur Stift“**: Sobald ein Stift benutzt wird, malen Finger und Handballen nicht mehr mit.
- **Mehr**: Spiegeln und Mandala, glatte Formen, Sticker, Foto abpausen, drei Ebenen, Pipette, Papiersorten, Text und ein Film, der zeigt, wie das Bild entstanden ist.
- **Dark Mode**: automatisch, immer hell oder immer dunkel.

Bilder werden von selbst gespeichert. Ein Bild im Menü lange gedrückt halten, um es umzubenennen, zu kopieren oder zu löschen.

![Malen nach Zahlen im Dark Mode](bilder/zahlen.png)

![Einige der zwölf Motive](bilder/motive.png)

## Selbst bauen

Gebraucht werden JDK 17 und das Android SDK (Plattform 35).

```
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

Die APK liegt danach in `app/build/outputs/apk/release`. Sie wird mit dem Debug-Schlüssel des eigenen Rechners signiert und lässt sich deshalb nicht über die Version aus den Releases installieren, ohne diese vorher zu entfernen. Dabei gehen die Bilder in der App verloren.

Die Motive und Sticker zeichnet `tools/motifs.js`. Nach Änderungen einmal `node tools/motifs.js` ausführen.

## Lizenz

Der Quellcode und die Motive stehen unter der [MIT-Lizenz](LICENSE). Die Schrift Figtree steht unter der [SIL Open Font License](licenses/Figtree-OFL.txt).
