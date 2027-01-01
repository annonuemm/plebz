# Was ist neu in Plebz

<!--
The notes Plebz shows after an update and under Settings → Über → "Was ist neu". One section per version, newest
first:

  ## 2.0.0 (Build 983)
  - Item
  ### Subheading
  **bold** works too.

Only the build number in the heading makes a section visible; a draft without one stays hidden in the app. Written
together with the user before every release (German, short, what the viewer notices, never how it works).
-->

## 2.3.0 (Build 1031)

### Live-TV
- Sender lassen sich direkt im Programmführer verschieben: OK auf dem Sender gedrückt halten und „Verschieben“ oder „Ganz nach oben“ wählen. Auf Handy und Tablet geht es über langes Drücken.
- Senderlogos sind nach einem Neustart sofort wieder da. Nach diesem Update laden sie einmalig neu.
- Wechselst du die Gruppe, beginnt die Liste wieder beim ersten Sender.

### Player
- Am Fernseher ist das Bild oben und unten nicht mehr so stark abgedunkelt, wenn die Bedienleiste eingeblendet ist.

### Detailseiten
- Am Fernseher kehrt die Markierung in einer Reihe auf die Karte zurück, auf der du sie verlassen hast.

## 2.2.3 (Build 1026)

### Startseite
- In „Weiterschauen“ erscheint „Alles anzeigen“ nur noch, wenn es wirklich mehr Titel gibt.

### Upscaler
- Ist dein Gerät für den gewählten Upscaler zu langsam, schaltet Plebz ihn ab und sagt es dir.
- Füllt ein Film den Bildschirm schon aus, bleibt der eingestellte Upscaler aus.

### Behoben
- Untertitel von Blu-rays sitzen bei Breitbildfilmen wieder unten und sind so groß wie vorgesehen.
- Auf Fernsehern mit MediaTek-Chip sollen Filme mit Untertiteln nicht mehr ruckeln.
- TrueHD-Ton kommt bei manchen Filmen zuverlässiger beim Receiver an.
- Manche Videos im Format VP9 zeigen keine Klötzchen mehr.
- Detailseiten bei Plex öffnen schneller.
- Plex-Server mit einem Emoji am Anfang des Namens lassen sich wieder benutzen.
- Links und Kacheln vom Startbildschirm warten, bis der Server bereit ist.

## 2.2.2 (Build 1022)

### Behoben
- Am Fernseher ist der QR-Code beim Verbinden mit Simkl jetzt ganz zu sehen.

## 2.2.1 (Build 1021)

### Live-TV über IPTV
- Vergangene Sendungen aus dem Archiv deines Anbieters starten jetzt richtig. Bisher lief stattdessen manchmal das Livebild.
- Im Programmführer bleiben die vergangenen Tage stehen, soweit dein Anbieter sie im Archiv hat.
- Ist eine Sendung aus dem Archiv zu Ende, geht es mit der nächsten weiter. Liefert das Archiv nichts, sagt Plebz es dir und zeigt das Livebild.

### Programmführer
- Nach langem Schauen steht er wieder bei der aktuellen Uhrzeit. Auch die Senderleiste im Player zeigt, was gerade läuft.
- Mit Zurück springst du von einer Sendung zuerst auf den Sender in derselben Reihe.

### Behoben
- Am Fernseher kommst du mit Zurück und mit Links wieder aus der Suche ins Menü.

## 2.2.0 (Build 1018)

### Intro und Abspann überspringen
- Hat dein Server zu einer Folge oder einem Film keine Sprungstellen, kann Plebz sie jetzt aus dem Internet holen. Bei internationalen Serien klappt das meistens, bei deutschen seltener.
- Du schaltest es selbst ein: Einstellungen → Bedienung im Player → „Sprungstellen aus dem Internet“.
- Beim Abspann erscheint damit nur der Knopf, Plebz springt nicht von selbst weiter.

### Live-TV über IPTV
- Fällt ein Sender aus, der in mehreren Fassungen vorliegt, probiert Plebz alle durch und fängt danach wieder vorne an. Viele Sender kommen so nach kurzer Störung von selbst zurück.
- Bleibt ein Sender weg, sagt Plebz es dir, und du kannst es mit einem Druck neu versuchen.

### Server
- Ist ein Server aus oder antwortet nicht, hält er den Start nicht mehr lange auf. Sobald er wieder da ist, findet Plebz ihn von selbst.
- Detailseiten bei Plex warten nicht mehr auf schlafende Festplatten.

### Behoben
- Reißt die Verbindung beim Schauen kurz ab, läuft der Film danach weiter.
- Bild-Untertitel von Jellyfin werden zuverlässiger erkannt.
- Die Sicherheit bei Untertiteln ist verbessert.

## 2.1.2 (Build 1014)

### Live-TV über IPTV
- Senderliste und Programm werden nur noch so oft neu geladen, wie du es unter „Automatisch neu laden“ eingestellt hast.
- Das Programm reicht jetzt so weit voraus wie dieser Zeitraum, bei „Alle 7 Tage“ also eine ganze Woche. Voraussetzung ist, dass dein Anbieter so viel liefert. Bei sehr großen Listen kann es weniger sein.
- Deine gespeicherten Senderlisten sind auf dem Gerät besser geschützt.
- Nach dem Update lädt Plebz deine Sender einmal neu. Das kann bei großen Listen etwa eine Minute dauern.

### Untertitel am Fernseher
- Die eingestellte Größe ist jetzt in jedem Film gleich. Bisher waren Untertitel bei sehr breiten Filmen kleiner.

## 2.1.1 (Build 1010)

### Simkl: bitte einmal neu verbinden
- Plebz hat jetzt einen eigenen Zugang bei Simkl. Wenn du Simkl nutzt, verbinde es einmal neu: Einstellungen → Dienste → Simkl. Plebz erinnert dich beim Start daran.
- Bei Simkl geht nichts verloren. Was du bis dahin schaust, wird danach nachgetragen. Nur die Simkl-Merkliste lässt sich so lange nicht ändern.

### Live-TV
- Senderliste und Vollbild merken sich Sender und Gruppe voneinander: Nach dem Vollbild steht die Liste da, wo du zuletzt warst.
- Die Programmübersicht lädt jetzt auch bei Anbietern, die auf eine andere Adresse weiterleiten.

### Ton am Fernseher
- Verlässt du Plebz, gibt die App den Ton schneller für andere Apps frei.
- Mehrkanalton wird so ausgegeben, dass mehr Geräte damit zurechtkommen.

### Weiterschauen
- Derselbe Film steht nicht mehr doppelt da, wenn er auf dem Server verschieden geschrieben ist.
- Hat eine Folge keine Beschreibung, zeigt Plebz die der Serie.

### Behoben
- Beendet der Server eine Wiedergabe, hält Plebz an und zeigt den Grund.
- Ist Dolby Vision ausgeschaltet, steht das Zeichen „DV“ nicht mehr an Titeln, die in HDR laufen.

## 2.1.0 (Build 1006)

**Frohe Weihnachten und einen guten Rutsch ins neue Jahr!**

### Erkunden am Fernseher
- Genres, Auszeichnungen und Jahrzehnte zeigen jetzt Szenen aus großen Klassikern. Beim nächsten Besuch sind es meist andere.

### Bilder
- Cover, Szenenbilder, Schauspielerfotos und Logos sehen sauberer aus und nicht mehr so pixelig.
- Bilder, die nur halb geladen wurden, holt Plebz jetzt von selbst neu.

## 2.0.2 (Build 1003)

### Cover am Fernseher
- Die Cover sind wieder größer, und du kannst ihre Größe selbst einstellen.
- Titel und Jahr unter den Covern lassen sich wieder einschalten. Beides findest du unter Einstellungen → Poster und Detailseiten.

### Live-TV
- Der Wechsel zwischen Vorschau und Vollbild läuft deutlich flüssiger.

### Behoben
- Schalter und Regler in den Einstellungen reagieren am Fernseher wieder zuverlässig.
- Eine Sicherung lässt sich am Fernseher auch speichern, wenn das Gerät den Dateizugriff nicht erlaubt.
- Der Hinweis „Zum Beenden erneut Zurück drücken“ bleibt nicht mehr stehen.
- Welche Untertitel an sind, richtet sich wieder nur nach deinem Konto und nicht mehr nach den Bedienungshilfen des Geräts.

### Updates
- Vor dem Installieren steht jetzt dabei, dass es einen Moment dauern kann.

## 2.0.1 (Build 996)

### Live-TV
- Die Sendergruppen öffnen und schließen sich flüssiger, und das Vorschaubild läuft dabei weiter.
- Du kommst schneller durch Gruppen und Programmführer, das Ruckeln ist deutlich weniger geworden.

### Startseite
- Ist kein Server erreichbar, sagt dir die Startseite das jetzt auch am Fernseher und bietet „Wiederholen“ an. Bisher blieb sie leer.
- Nutzt du nur IPTV, zeigt sie deine Lieblingssender mit dem, was gerade läuft.

### Updates
- Nach künftigen Updates läuft Plebz sofort mit vollem Tempo.

## 2.0.0 (Build 993)

### Das neue Plebz
- Plebz ist von Grund auf neu gebaut. Du findest alles an seinem gewohnten Platz, aber jede Seite ist überarbeitet.
- Deine Einrichtung kommt mit: Server, Profile, Einstellungen, IPTV-Quellen und deine sortierten Sender. Du musst dich nicht neu anmelden.
