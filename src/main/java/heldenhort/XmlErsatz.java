package heldenhort;

import io.javalin.Javalin;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/**
 * Spieler ersetzt einen vorhandenen Helden durch eine neue XML. Die neue Datei wartet in .ersatz/, der Meister sieht die
 * Unterschiede als Liste und gibt frei (dann wird ersetzt, die alte Fassung kommt in den Papierkorb) oder lehnt ab.
 */
public final class XmlErsatz {
    private final Db db;
    private final Heroes heroes;
    private final Accounts accounts;
    private final Advance advance;
    private final Mail mail;

    public XmlErsatz(Db db, Heroes heroes, Accounts accounts, Advance advance, Mail mail) {
        this.db = db; this.heroes = heroes; this.accounts = accounts; this.advance = advance; this.mail = mail;
    }

    Path wartend(String file) { return heroes.dir().resolve(".ersatz").resolve(file); }

    /** Meister hat entschieden. Liefert den Zusatz für den Kommentar. */
    String entschieden(String file, boolean frei) throws Exception {
        Path neu = wartend(file);
        if (!frei) { Files.deleteIfExists(neu); return "nicht ersetzt"; }
        if (!Files.exists(neu)) throw new IllegalStateException("Die hochgeladene XML zu " + file + " ist nicht mehr da. Bitte ablehnen und den Spieler neu hochladen lassen.");
        Path p = heroes.file(file), bin = heroes.dir().resolve(".papierkorb");
        Files.createDirectories(bin);
        Files.copy(p, bin.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + "_vor-Ersatz_" + file));
        Files.move(neu, p, StandardCopyOption.REPLACE_EXISTING);
        return "ersetzt (alte Fassung im Papierkorb)";
    }

    void zurueckgezogen(String file) throws Exception { Files.deleteIfExists(wartend(file)); }

    public void routes(Javalin s) {
        s.post("/api/myheroes/{file}/ersetzen", ctx -> {
            String file = advance.own(ctx.pathParam("file"), ctx);
            var a = accounts.current(ctx);
            var f = ctx.uploadedFile("file");
            if (f == null) throw new IllegalArgumentException("Es wurde keine Datei mitgeschickt. Bitte eine XML-Datei auswählen.");
            if (f.size() > 5_000_000) throw new IllegalArgumentException("Die Datei ist größer als 5 MB. Eine Helden-XML ist normalerweise viel kleiner, ist es die richtige Datei?");
            byte[] xml;
            try (var in = f.content()) { xml = in.readAllBytes(); }
            try { Heroes.parse(xml); } catch (Exception e) { throw new IllegalArgumentException("„" + f.filename() + "“ ist keine lesbare Helden-XML: " + e.getMessage()); }
            byte[] alt = Files.readAllBytes(heroes.file(file));
            List<String> behalten = new ArrayList<>();
            xml = namenBehalten(alt, xml, behalten);
            Path tmp = Files.createTempFile("ersatz", ".xml");
            try { Files.write(tmp, xml); advance.probe(tmp); }
            catch (Exception e) { throw new IllegalArgumentException("Die helden.jar kann diese XML nicht laden: " + e.getMessage()); }
            finally { Files.deleteIfExists(tmp); }
            List<String> d = delta(alt, xml);
            if (d.isEmpty()) throw new IllegalArgumentException("Die hochgeladene XML hat dieselben Werte wie der Held in Heldenhort. Es gibt nichts zu ersetzen.");
            if (!behalten.isEmpty()) d.add("• Eigene Namen beibehalten: " + String.join("; ", behalten));
            String name = App.str(Heroes.parse(alt).get("name"));
            // ältere offene Ersatz-Anfrage zu diesem Helden gilt nicht mehr
            db.exec("UPDATE approval_item SET status='überholt', comment='neuere XML hochgeladen' WHERE kind='XML' AND payload=? AND status='offen'", file);
            Path w = wartend(file);
            Files.createDirectories(w.getParent());
            Files.write(w, xml);
            long id = db.exec("INSERT INTO approval(hero,player,created,account,file) VALUES(?,?,?,?,?)", name, a.get("name"), App.now(), a.get("id"), file);
            String text = "Held durch hochgeladene XML ersetzen. Änderungen:\n" + String.join("\n", d);
            db.exec("INSERT INTO approval_item(approval,kind,text,status,comment,payload) VALUES(?,?,?,?,?,?)", id, "XML", text, "offen", "", file);
            mail.notifyMeister("XML-Ersatz angefragt: " + name, a.get("name") + " möchte „" + name + "“ durch eine neue XML ersetzen.\n\n" + String.join("\n", d) + "\n\nFreigeben oder ablehnen unter „Freigaben“.");
            ctx.json(Map.of("ok", true, "aenderungen", d));
        });
    }

    /**
     * Eigene Gegenstandsnamen (modallgemein/name) aus Heldenhort gehen beim Ersetzen nie verloren: Gibt es das Stück (Vorlage + Slot)
     * in der neuen XML noch, bekommt es wieder den Namen aus Heldenhort. Weggefallene Stücke bleiben weg.
     */
    static byte[] namenBehalten(byte[] alt, byte[] neu, List<String> behalten) throws Exception {
        Map<String, String> namen = new HashMap<>();
        for (Element g : alle(held(alt), "gegenstand")) {
            String n = Ausruestung.itemName(g);
            if (!n.equals(g.getAttribute("name"))) namen.put(schluessel(g), n);
        }
        if (namen.isEmpty()) return neu;
        var f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document d = f.newDocumentBuilder().parse(new ByteArrayInputStream(neu));
        Element h = (Element) d.getElementsByTagName("held").item(0);
        for (Element g : alle(h, "gegenstand")) {
            String soll = namen.get(schluessel(g));
            if (soll == null || soll.equals(Ausruestung.itemName(g))) continue;
            Element mod = null;
            for (Node c = g.getFirstChild(); c != null; c = c.getNextSibling()) if (c instanceof Element e && e.getTagName().equals("modallgemein")) mod = e;
            if (mod == null) { mod = d.createElement("modallgemein"); g.insertBefore(mod, g.getFirstChild()); }
            Element n = null;
            for (Node c = mod.getFirstChild(); c != null; c = c.getNextSibling()) if (c instanceof Element e && e.getTagName().equals("name")) n = e;
            if (n == null) { n = d.createElement("name"); mod.appendChild(n); }
            behalten.add(Ausruestung.itemName(g) + " → " + soll);
            n.setAttribute("value", soll);
        }
        if (behalten.isEmpty()) return neu;
        var t = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        var out = new java.io.ByteArrayOutputStream();
        t.transform(new javax.xml.transform.dom.DOMSource(d), new javax.xml.transform.stream.StreamResult(out));
        return out.toByteArray();
    }

    private static String schluessel(Element g) {
        String s = g.getAttribute("slot");
        return g.getAttribute("name") + "|" + (s.isBlank() ? "0" : s);
    }

    // ---------- Unterschiede ----------

    private static Element held(byte[] xml) throws Exception {
        var f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document d = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        NodeList n = d.getElementsByTagName("held");
        if (n.getLength() == 0) throw new IllegalArgumentException("In der XML steht kein Held.");
        return (Element) n.item(0);
    }

    private static List<Element> alle(Element e, String tag) {
        List<Element> out = new ArrayList<>();
        NodeList n = e.getElementsByTagName(tag);
        for (int i = 0; i < n.getLength(); i++) { // Begleiter (Wesen in gegenstand) haben eigene Eigenschaften/Talente: nicht mitzählen
            boolean fremd = false;
            for (Node p = n.item(i).getParentNode(); p != null && p != e; p = p.getParentNode())
                if (p.getNodeName().equals("gegenstand") || p.getNodeName().equals("Wesen")) fremd = true;
            if (!fremd) out.add((Element) n.item(i));
        }
        return out;
    }

    private static String attr(Element e, String tag, String a) {
        var l = alle(e, tag);
        return l.isEmpty() ? "" : l.get(0).getAttribute(a);
    }

    /** name → Wert; doppelte Namen werden summiert (Zahlen) bzw. gezählt. */
    private static Map<String, String> werte(Element h, String tag, java.util.function.Function<Element, String> key, java.util.function.Function<Element, String> wert) {
        Map<String, String> m = new TreeMap<>();
        for (Element e : alle(h, tag)) {
            String k = key.apply(e);
            if (k.isBlank()) continue;
            String v = wert.apply(e), vorher = m.get(k);
            if (vorher != null) try { v = String.valueOf(Integer.parseInt(vorher) + Integer.parseInt(v)); } catch (NumberFormatException x) { v = vorher + ", " + v; }
            m.put(k, v);
        }
        return m;
    }

    private static void vergleich(List<String> out, String rubrik, Map<String, String> a, Map<String, String> b, boolean mitWert) {
        List<String> z = new ArrayList<>();
        for (var e : b.entrySet()) {
            String v = a.get(e.getKey());
            if (v == null) z.add("neu " + e.getKey() + (mitWert && !e.getValue().isBlank() ? " " + e.getValue() : ""));
            else if (!v.equals(e.getValue())) z.add(e.getKey() + " " + (v.isBlank() ? "–" : v) + " → " + (e.getValue().isBlank() ? "–" : e.getValue()));
        }
        for (var k : a.keySet()) if (!b.containsKey(k)) z.add("weg " + k);
        if (!z.isEmpty()) out.add("• " + rubrik + ": " + String.join("; ", z));
    }

    private static void einzeln(List<String> out, String was, String a, String b) {
        if (!a.equals(b)) out.add("• " + was + ": " + (a.isBlank() ? "–" : a) + " → " + (b.isBlank() ? "–" : b));
    }

    static List<String> delta(byte[] alt, byte[] neu) throws Exception {
        Element a = held(alt), b = held(neu);
        List<String> out = new ArrayList<>();
        einzeln(out, "Name", a.getAttribute("name"), b.getAttribute("name"));
        einzeln(out, "Rasse", attr(a, "rasse", "string"), attr(b, "rasse", "string"));
        einzeln(out, "Kultur", attr(a, "kultur", "string"), attr(b, "kultur", "string"));
        einzeln(out, "Profession", attr(a, "ausbildung", "string"), attr(b, "ausbildung", "string"));
        einzeln(out, "Abenteuerpunkte", attr(a, "abenteuerpunkte", "value"), attr(b, "abenteuerpunkte", "value"));
        einzeln(out, "Freie AP", attr(a, "freieabenteuerpunkte", "value"), attr(b, "freieabenteuerpunkte", "value"));
        var name = (java.util.function.Function<Element, String>) e -> e.getAttribute("name");
        vergleich(out, "Eigenschaften", werte(a, "eigenschaft", name, XmlErsatz::eigWert), werte(b, "eigenschaft", name, XmlErsatz::eigWert), true);
        vergleich(out, "Vor-/Nachteile", werte(a, "vorteil", XmlErsatz::vtName, e -> e.getAttribute("value")), werte(b, "vorteil", XmlErsatz::vtName, e -> e.getAttribute("value")), true);
        vergleich(out, "Sonderfertigkeiten", werte(a, "sonderfertigkeit", name, e -> ""), werte(b, "sonderfertigkeit", name, e -> ""), false);
        vergleich(out, "Talente", werte(a, "talent", name, e -> e.getAttribute("value")), werte(b, "talent", name, e -> e.getAttribute("value")), true);
        vergleich(out, "Zauber", werte(a, "zauber", XmlErsatz::zName, e -> e.getAttribute("value")), werte(b, "zauber", XmlErsatz::zName, e -> e.getAttribute("value")), true);
        vergleich(out, "Gegenstände", werte(a, "gegenstand", name, XmlErsatz::anzahl), werte(b, "gegenstand", name, XmlErsatz::anzahl), true);
        vergleich(out, "Geld", geld(a), geld(b), true);
        int ea = alle(a, "ereignis").size(), eb = alle(b, "ereignis").size();
        if (out.isEmpty() && ea != eb) out.add("• Nur Protokoll der Helden-Software: " + (eb - ea) + " Einträge mehr");
        if (out.isEmpty() && !Arrays.equals(alt, neu)) out.add("• Sonstiges (Notizen, Einstellungen o. Ä.): keine Werte geändert");
        return out;
    }

    private static String eigWert(Element e) {
        String m = e.getAttribute("mod");
        return e.getAttribute("value") + (m.isBlank() || m.equals("0") ? "" : " (Mod " + m + ")");
    }

    private static String vtName(Element e) {
        StringBuilder s = new StringBuilder(e.getAttribute("name"));
        for (Element w : alle(e, "auswahl")) { String v = w.getAttribute("value"); if (!v.isBlank()) s.append(" (").append(v).append(")"); }
        return s.toString();
    }

    private static String zName(Element e) {
        String v = e.getAttribute("variante"), r = e.getAttribute("repraesentation");
        return e.getAttribute("name") + (v.isBlank() ? "" : " [" + v + "]") + (r.isBlank() ? "" : " (" + r + ")");
    }

    private static String anzahl(Element e) { String n = e.getAttribute("anzahl"); return n.isBlank() ? "1" : n; }

    private static Map<String, String> geld(Element h) {
        Map<String, String> m = new TreeMap<>();
        for (Element g : alle(h, "geldboerse")) for (Element x : alle(g, "muenze")) {
            String k = x.getAttribute("name"), n = x.getAttribute("anzahl");
            if (!k.isBlank()) m.merge(k, n.isBlank() ? "0" : n, (p, q) -> String.valueOf(Integer.parseInt(p) + Integer.parseInt(q)));
        }
        return m;
    }
}
