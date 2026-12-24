# Malkiste

Eine einfache Mal-App für Android-Tablets mit Stift, gemacht für Kinder. Das Hauptmenü zeigt nur die eigenen Bilder und ein großes Plus. Keine Werbung und keine Anmeldung. Ins Internet geht die App nur, um beim Start auf GitHub nach einer neuen Version zu sehen; Bilder und Fotos bleiben auf dem Tablet.

![Ein Ausmalbild mit gefüllten Flächen](bilder/malen.png)

## Installieren

1. Auf dem Tablet die Seite [Releases](../../releases/latest) öffnen und `Malkiste.apk` herunterladen.
2. Die Datei antippen und, falls Android fragt, „Aus dieser Quelle zulassen“ einschalten.
3. „Installieren“ antippen.

Die App läuft ab Android 10 und ist für Tablets im Querformat gedacht.

Ab Version 2.2 sieht die App beim Start selbst nach Updates und fragt, ob sie installiert werden sollen. Beim ersten Mal will Android wissen, ob Malkiste das darf. Die Bilder bleiben erhalten.

## Was die App kann

Hinter dem Plus:

- **Leeres Blatt** mit 33 Papieren: Farben, Linien, Vorlagen und Landschaften.
- **Zeichnen lernen**: 82 Figuren Schritt für Schritt, mit blassen Hilfslinien.
- **Malen nach Zahlen**: 30 Motive in drei Stufen, dazu eigene Fotos.
- **Ausmalbilder**, deren Linien beim Malen stehen bleiben.
- **Punkte verbinden**: 27 Rätsel von leicht bis schwer.
- **Daumenkino**: Blatt für Blatt zeichnen und abspielen.
- **Eigenes Foto**: zum Ausmalbild machen, nach Zahlen malen oder abpausen.

Beim Malen:

- **Zehn Stifte und Pinsel**. In der Leiste liegen echte Stifte in der gewählten Farbe. Einen Stift gedrückt halten, um ihn gegen einen anderen zu tauschen.
- **Farbeimer** mit 40 Füllarten, von einfarbig bis Weltall. Zum Aussuchen gedrückt halten.
- **Glatte Formen**: am Ende des Strichs still halten, dann wird daraus eine saubere Form. Solange der Stift liegt, lässt sie sich noch ziehen und drehen.
- **86 Sticker und Text**, die sich auch später noch schieben, drehen und vergrößern lassen.
- **Auswählen, Lineal, Spiegeln, Mandala, Pipette, drei Ebenen** und ein Film, der zeigt, wie das Bild entstanden ist.
- **Farbrad**, Lieblingsfarben, zuletzt benutzte Farben und fertige Farbkästen.
- **Stift**: Gemalt wird nur mit dem Stift. Druck wird erkannt, die Stifttaste radiert, die aufgelegte Hand stört nicht. Finger bedienen die Menüs, zwei Finger zoomen.

Ordnung:

- **Alben**, ein **Papierkorb**, der Bilder 30 Tage aufhebt, und eine **Sicherung** aller Bilder in eine Datei.
- **Dark Mode**: automatisch, immer hell oder immer dunkel.

Bilder werden von selbst gespeichert. Ein Bild im Menü lange gedrückt halten, um es umzubenennen, zu kopieren, in ein Album zu legen oder zu löschen.

![Zeichnen lernen, Schritt für Schritt](bilder/lernen.png)

![Punkte verbinden](bilder/punkte.png)

![Einige der Motive für Malen nach Zahlen](bilder/motive.png)

![Malen nach Zahlen im Dark Mode](bilder/zahlen.png)

## Selbst bauen

Gebraucht werden JDK 17 und das Android SDK (Plattform 35).

```
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

Die APK liegt danach in `app/build/outputs/apk/release`. Sie wird mit dem Debug-Schlüssel des eigenen Rechners signiert und lässt sich deshalb nicht über die Version aus den Releases installieren, ohne diese vorher zu entfernen. Dabei gehen die Bilder in der App verloren.

Die Motive, Sticker und Figuren zeichnet `tools/motifs.js` zusammen mit `tools/figures.js` und `tools/scenes.js`. Nach Änderungen einmal `node tools/motifs.js` ausführen.

## Lizenz

Der Quellcode und die Motive stehen unter der [MIT-Lizenz](LICENSE). Die Schrift Figtree steht unter der [SIL Open Font License](licenses/Figtree-OFL.txt).
