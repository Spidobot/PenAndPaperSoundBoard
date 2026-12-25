# Heldenhort – Notizen für Claude

Docker-Container (Unraid) mit zwei Weboberflächen: Meister (Port 8080) und Spieler (Port 8081).
Java 21, Javalin, SQLite, helden.jar per Reflection. Build: `mvn -q package -DskipTests` → `target/heldenhort.jar`.
Push auf `main` baut per GitHub Actions das Image auf ghcr.io.

## Arbeitsweise
- Antworten auf Deutsch, knapp, trocken.
- „Sammelmodus“ = nur nummerierte Punkte aufnehmen, nichts umsetzen. „umsetzen“ = umsetzen, testen, auf Branch und `main` pushen.
- Keine urheberrechtlich geschützten Inhalte (Regelwerke, Sounds) ins Repo, es ist öffentlich.
- JS/CSS-Links in den HTML-Seiten tragen `?v=@build.version@`, Maven setzt beim Build einen Zeitstempel ein (Cloudflare cacht /common/* stundenlang). Nicht von Hand pflegen.
- Fehler an den Browser als 4xx mit verständlichem deutschem Text (Cloudflare ersetzt 5xx).

## Regeltexte (ⓘ-Knöpfe, Regelzusammenfassung)
- Texte liegen nur in `/data/regeln/regeln-*.json` (aufgeteilt nach Rubrik, per FTP), nie im Repo. Regeln liest eine Datei erst, wenn ihre Rubrik gebraucht wird (Regeln.TEIL_ART); ⓘ schickt ?art=, Seiten laden je Schritt/Bogen per /api/regelinfo/vorladen im Hintergrund vor. `Regeln.java` lädt sie bei Änderung neu und ordnet Namen der helden.jar unscharf zu.
- Quellen: WdH, WdS (SF, Talente, Kampftechniken), WdZ (Rituale, Wesen/Dämonen), WdG, Liber Cantiones (Zauber), Zoo-Botanica (Tier-Fähigkeiten, Bestiarium), Tractatus Contra Daemones (Dämonen samt Spielwerten). Gleiche Texte aus mehreren Büchern werden zusammengelegt. Erzeugt aus den PDFs mit `_DSA/Heldenhort-Regeln/regeltexte_erzeugen.py` (bewusst außerhalb des Repos). Buchkosten werden entfernt, Kosten kommen aus der helden.jar.
- Meister-Text hat Vorrang vor dem Regeltext. Helden-PDF: Haken „Regelzusammenfassung anhängen“ (standardmäßig an, inkl. Zauber). Session: Knopf „Regelzusammenfassung“ (jede Regel einmal, mit Helden). Begleiter (gegenstand/Wesen im XML) als eigene Rubrik ab neuer Seite; Heroes.all() überspringt Wesen, damit Begleiterwerte nie beim Helden landen.

## Zugriff auf die helden.jar
- Die Jar verschleiert Klassennamen bei jeder Version neu (held.H, gui.E …). Solche Klassen nie per loadClass mit festem Namen, sondern über `JarKlassen.finde(loader, "Held")` = Name der Quelldatei; neue in JarKlassen.NAMEN eintragen (Selbsttest prüft alle). Konstruktoren mit Parametertypen holen, nicht `getConstructors()[0]`.

## Voraussetzungen (Heldenerstellung)
- Jar zuerst: `Creation.bedingungsTester` (Klasse BedingungsTester); Gesamturteil MOEGLICH/UNKLAR, Einzelpunkte über den Bedingungsbaum. Nicht erfüllt → `fehlt`, gesperrt in der Auswahlliste (rot).
- Kennt die Jar keine Bedingung (`ungeprueft`): `Regeln.voraussetzungen` liest „Voraussetzungen:“ aus dem Regeltext und prüft Eigenschaften und kursive SF/Vorteile.
- Waffen: `App.waffenPruefen` – Kampftechnik nicht erlernt → roter Hinweis mit ersatzweisen Fertigkeiten aus WdS.

- Vor-/Nachteile: Wert änderbar (op vorteilwert, auch <wertvorteile> in erschaffungsdaten). Feste aus Rasse/Kultur/Profession (Creation.pflicht: Entwurf ohne eigene Vorteile einlesen, was die Jar wieder einsetzt) nicht entfernbar, Wert nur nach oben.
- Steigern Nahkampftalente: Punkt auf AT oder PA (kampfwerte attacke/parade = Endwert), Verteilung höchstens 5 auseinander, Basis (MU+GE+KK)/5 bzw. (IN+GE+KK)/5; steig.seite für die Rücknahme.

## Begleiter (Begleiter.java)
- Nur Vertraute (Held hat SF Vertrautenbindung, Begleiter wesensart Tier) haben eigene AP (WdZ S. 124): beim Aussenden automatisch ein Viertel der Helden-AP, Hexe kann AP übertragen (je 50 → Loyalität +1, max. 25). Steigern nach SKT-Spalte F, LE/AE/MR als Zukauf, max. 1,5 × Startwert (außer AE, Ritualkenntnis).
- Werte stehen im Helden-XML (<Wesen>), Startwerte/AP/LO/RK in der DB. Vertrautenzauber und Meister-Tricks NUR in der DB (begleiter_kann): die helden.jar kennt sie nicht und verwirft sonst beim Einlesen den ganzen Begleiter.
- Normale Tiere: keine AP, Meister setzt Werte im Heldenbogen (Abrichten, ZBA). Meister kann Begleiter entfernen (gestorben); DB-Einträge (idx) rücken nach.
- Tier-Manöver/Tricks/Ausbildungen: Auswahl aus dem Setting „Tiere“ der helden.jar (settingstiere.xml), ins XML als <sonderfertigkeit name><auswahl name="Wert"/> (so speichert es die jar). Unbekannte Namen verwerfen beim Einlesen den ganzen Begleiter, darum nur Namen aus der Liste.
- PDFs (Helden-PDF, Session-Regelzusammenfassung): App.BEGLEITER.anreichern hängt Werte, Vertrauten-Daten und DB-Vertrautenzauber an.

## Ausrüstung, Laden, NSC-Namen (Ausruestung.java)
- Katalog (~970 Gegenstände, Preis in Kreuzern, Gewicht in Unzen, Art, Quelle wie „AA: 39“) aus der helden.jar (DatenPluginHeldenWerkzeugImpl.getAlleGegenstaende). Keine fremden Preislisten ins Repo.
- Gegenstände/Ausrüstungsplätze schreiben wir selbst ins XML (gegenstand, heldenausruestung nkwaffe1/2, fkwaffe1, schild1, ruestung1–6; BF aus der Arsenal-Tabelle der Regeldaten), danach liest die Jar den Helden ein und speichert ihn neu. Hinzufügen/Anlegen über die Plugin-API geht ohne GUI nicht.
- Rüstungssets: höchstens 3 (set 0–2, ab 3 wirft die Jar beim Laden). Set 0 = getragen, „anziehen“ tauscht die Nummern im XML; Name, feste id und Kleidung (Gegenstände ohne RS, z. B. Wappenrock) in db „sets-<Heldenschlüssel>“. RS/BE je Set aus kampfset nr 1–3 (genDaten). INI-Liste zieht RS beim Sync und bei „Nächster“ nach.
- Laden: Meister öffnet ihn (Session-Ansicht, Preisfaktor %). Tragkraft = KK Stein (WdS S. 144), getragene Rüstung zählt nicht als Last; Sperre und Toleranz in der Konfiguration. Begleiter (gegenstand mit Wesen) sind kein Gepäck.
- NSC-Generator: Namen aus Namengeneratoren.xml/Namenlisten.xml der Jar, Alter/Beruf/Aussehen/Charakter/Besonderheit/Motiv aus eigenen Listen (meister/index.html, NSC); Link auf rpgenerator.net/dsa (von hier nicht erreichbar, TLS-Fehler).
- Laden: Meister-Menü „Laden“ und Spieler-Kachel „Laden“ mit demselben Browser (common.js ladenBrowser: Kategorien per Namens-Heuristik, Suche, Sortierung). Öffnen/Faktor/Tragkraft in der Konfiguration, eigene Preise (db „ladenPreise“, Kreuzer) im Laden-Browser und in der Konfiguration.
- Warenkorb (Tabellen warenkorb/warenkorb_pos): Spieler kaufen nie direkt. Laden zu → Menge und Knopf ausgeblendet. Spieler legt in den Korb, schickt ihn ab, danach gesperrt. Meister (Laden-Menü, Badge in der Navigation) ändert Preis je Position (meisterpreis, nur für diesen Korb), entfernt Artikel, gibt frei oder lehnt mit Begründung ab. Freigabe prüft Geld und Tragkraft, bucht alles in einem XML-Schreibvorgang. Bewusst keine Mails (läuft meist in der Session).
- Tiere im Laden (Kategorie „Tiere & Begleiter“, art Wesen): Preis aus der Jar in Dukaten (×1000), meist 0 → Meister setzt ihn im Warenkorb. Kauf erzeugt das Begleiter-XML über HeldXML.getGegenstandselement der Jar. Die Jar sortiert Begleiter beim Speichern um: Begleiter.nachKauf ordnet die DB-Einträge per Name neu zu, gekaufte Tiere sind „gekauft“ und nie Vertraute. Spieler kaufen nur im Laden, im Heldenbogen nur Anlegen.
- Eigene Gegenstände (eigenartikel): Vorlage der Jar + modallgemein (name/preis/gewicht), bei Nahkampfwaffen optional <Nahkampfwaffe><trefferpunkte>. Werte (wm, bf, inimod, tpkk, distanzklassen, laenge; laden/entfernung/tpmod; rs/gesbe/Zonen) je Block als XML der Jar (WERT, modSchreiben), Bedingungen und Beschreibung in eigenartikel. Distanzklassen nur Handgemenge/Nah/Stangenwaffe/Pike, anderes bringt die Jar zum Absturz. Vorhandenes bearbeiten: PUT …/gegenstand (Meister) bzw. Anfrage mit „aendert“ (Spieler); Stücke im Slot 0 wandern auf einen freien Slot. slot 1–19 je Vorlage (ab 20 verwirft die Jar das Stück still!), einfache Dinge auf Grundlage „Abakus“. Anzeige und Suche über Ausruestung.itemName, angelegt wird mit Name der Vorlage + slot. Meister legt an (Laden), Spieler beantragt, Meister passt an und gibt frei.
- Backgroundstory/Zusatzinfos als PDF (Anlagen.java): helden/.texte/<held>_bg.pdf bzw. _extra.pdf, Entwürfe draft-<id>_…; hängt hinten am Helden-PDF, liegt im ZIP, wandert mit in den Papierkorb.
- Erschwernisse (common/erschwernis.js): Karte in der Session-Ansicht, Datenmodell ERS + ersRechne (Nahkampf, Fernkampf, Magie, Liturgien/Mirakel). Nur Zahlen und eigene Worte.
- Encounter (Encounter.java, Menü „Encounter“): Gegner samt INI-Wurf vorbereiten, in der Session „Encounter laden“.
- Session: „Verdeckt würfeln“ für die gesuchte Probe; Haken „Wurf hörbar“ schickt das eingebaute Würfelgeräusch (@wuerfel → /common/wuerfel.wav, selbst erzeugt) in den Soundstream.
- Patzer: Karte in der Session-Ansicht, Nahkampf (WdS S. 84 f.) und Fernkampf (S. 99), 2W6 würfeln oder Ergebnis vorgeben, Tabelle eingeklappt. Folgen nur in eigenen kurzen Worten (meister/index.html PATZER). Gewählter Kämpfer: INI-Verlust in „Mod.“, Patzer als eigene Zeile (k.patzer).
- Prototyp „In der Helden-Software erstellen“: nur der Erschaffungsdialog der Jar (Erschaffer.java, eigener Prozess, HauptDialog ohne Hauptfenster; „Fertigstellen“ = NPE im HauptDialog.actionPerformed, wird abgefangen). erschaffer.sh (root) startet je Konto Xvnc + openbox + Java als Benutzer 60000+Konto, VNC nur per Unix-Socket, Fernbild.java reicht ihn per WebSocket an noVNC (resizeSession = Größe folgt dem Fenster). Helfer nimmt „anderen“ die Leserechte auf db/helden/home/jar/regeln. Fertiger Held kommt als „neu“ zum Meister. Auswahl bei „Neuer Held“; nur im Docker-Image mit root-Start verfügbar, sonst Knopf gesperrt mit Grund (Fernbild.grund).
- XML ersetzen (XmlErsatz.java): Spieler lädt zu eigenem Helden neue XML hoch → helden/.ersatz/<datei>, approval_item kind XML mit Änderungsliste (delta: Name, RKP, AP, Eigenschaften, Vor-/Nachteile, SF, Talente, Zauber, Gegenstände, Geld). Freigabe ersetzt (alte Fassung in den Papierkorb), Ablehnen/Zurückziehen löscht die wartende Datei, neuer Upload macht die alte Anfrage „überholt“. Eigene Gegenstandsnamen (modallgemein/name, Schlüssel Vorlage+Slot) aus Heldenhort werden in die neue XML übernommen (namenBehalten), nie zurückbenannt.
- Battlemap: Konzept in docs/battlemap-konzept.md, noch nicht umgesetzt.
- Initiative: Karte in der Session-Ansicht, Zustand je Session als JSON (db „initiative-<id>“). INI-Basis der Helden aus XML (eigenschaft „ini“) + Kampfreflexe 4 + Kampfgespür 2. Helden der Session stehen immer drin (iniHeldenSync bei Laden, Zuordnung ändern, Kampf beenden). „Gegner würfeln“ nur für Gegner, Spieler würfeln selbst. Hausregel-Checkbox (global, „iniHausregel“): höchste INI handelt zuletzt. Treffer: TP minus Gesamt- oder Zonen-RS (Zone W20 nach WdS S. 108), LeP/RS/Wundschwelle der Helden aus XMLDatenGenerator.genDaten der Jar (/api/heroes/{file}/kampfwerte).

## Mails und Freigaben
- Freigaben: eine Mail je Held, erst wenn alle Punkte entschieden sind (30 s Pause für Korrekturen), mit Begründungen.
- Alle Mails: Text + HTML mit eingebettetem W20-Logo (resources/mail/logo.png) und wechselndem hochnäsigem Meister-Gruß.
- Wahre Namen (SF „Wahrer Name: Dämon“ mit Auswahl Qualität/…/Name) erscheinen als beschwörbare Wesen in der Begleiter-Rubrik.

## Stand
Sammelmodus aktiv. Offene Punkte: keine.
