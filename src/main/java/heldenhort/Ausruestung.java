package heldenhort;

import io.javalin.Javalin;
import java.nio.file.*;
import java.util.*;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Ausrüstung, Laden und NSC-Namen – alles aus der helden.jar:
 *  - Katalog (Name, Preis in Kreuzern, Gewicht in Unzen, Art, Quelle) über das Daten-Plugin der Jar.
 *  - Gegenstände und Ausrüstungsplätze werden ins Helden-XML geschrieben (Format wie die Helden-Software), danach liest die Jar
 *    den Helden einmal ein und speichert ihn neu (ergänzt z. B. Fernkampfwaffe/Talent, verwirft Unbekanntes).
 *  - Laden: Der Meister öffnet ihn (mit Preisfaktor), Spieler kaufen mit dem Geld aus der Geldbörse (Mittelreich: D/S/H/K).
 *  - NSC-Namen: Namengeneratoren.xml/Namenlisten.xml der Jar.
 */
public class Ausruestung {
    static final Map<String, Integer> MUENZWERT = new LinkedHashMap<>(); // in Kreuzern
    static { MUENZWERT.put("Dukat", 1000); MUENZWERT.put("Silbertaler", 100); MUENZWERT.put("Heller", 10); MUENZWERT.put("Kreuzer", 1); }
    static final List<String> SLOTS = List.of("nkwaffe1", "nkwaffe2", "fkwaffe1", "schild1", "ruestung1", "ruestung2", "ruestung3", "ruestung4", "ruestung5", "ruestung6");

    private final Db db;
    private final Heroes heroes;
    private final HeldenJar jar;
    private final Advance adv;
    private final Regeln regeln;
    private final Accounts accounts;

    public Ausruestung(Db db, Heroes heroes, HeldenJar jar, Advance adv, Regeln regeln, Accounts accounts) {
        this.db = db; this.heroes = heroes; this.jar = jar; this.adv = adv; this.regeln = regeln; this.accounts = accounts;
        // Warenkorb: Spieler sammeln, Meister prüft (Preise je Position änderbar), erst die Freigabe bucht Ware und Geld
        db.exec("CREATE TABLE IF NOT EXISTS warenkorb(id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT, account INTEGER, status TEXT, created TEXT, gesendet TEXT, entschieden TEXT, kommentar TEXT)");
        // Eigene Gegenstände: beruhen auf einem Gegenstand der Jar (basis), Name/Preis/Gewicht/TP stehen als Modifikation im XML (slot 1–19 je Vorlage)
        db.exec("CREATE TABLE IF NOT EXISTS eigenartikel(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, basis TEXT, preis INTEGER, gewicht REAL, tp TEXT, text TEXT, "
                + "imladen INTEGER DEFAULT 1, status TEXT, file TEXT, account INTEGER, anzahl INTEGER, kommentar TEXT, created TEXT)");
        db.exec("CREATE TABLE IF NOT EXISTS warenkorb_pos(id INTEGER PRIMARY KEY AUTOINCREMENT, korb INTEGER, name TEXT, anzahl INTEGER, preis INTEGER, meisterpreis INTEGER)");
    }

    // ------------------------------------------------------------------ Katalog

    private volatile List<Map<String, Object>> katalog;
    private volatile Map<String, Map<String, Object>> katalogNachName;
    /** Jar-Objekte der Katalogeinträge (für Tiere: daraus erzeugt die Jar das vollständige Begleiter-XML). */
    private volatile Map<String, Object> objektNachName;

    /** Alle Gegenstände der helden.jar. Braucht einen geladenen Helden (die Jar liefert den Katalog über einen Helden). */
    List<Map<String, Object>> katalog() throws Exception {
        if (katalog != null) return katalog;
        Path irgendein = null;
        try (var s = Files.list(heroes.dir())) { irgendein = s.filter(p -> p.toString().endsWith(".xml")).findFirst().orElse(null); }
        if (irgendein == null) throw new IllegalStateException("Für den Ausrüstungskatalog braucht die helden.jar einen Helden. Bitte erst einen Helden anlegen oder hochladen.");
        synchronized (jar) {
            ClassLoader l = jar.loader(), old = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(l);
            try {
                l.loadClass("helden.framework.settings.Setting").getMethod("initAll").invoke(null);
                Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
                Object h = ((List<?>) Creation.call(xp, "ladeHelden", irgendein.toFile())).get(0);
                Object hw = l.loadClass("helden.plugin.datenplugin.impl.DatenPluginHeldenWerkzeugImpl").getConstructor(l.loadClass("helden.framework.held.H")).newInstance(h);
                List<Map<String, Object>> out = new ArrayList<>();
                Map<String, Object> objekte = new HashMap<>();
                Set<String> seen = new HashSet<>();
                for (Object x : (List<?>) Creation.call(hw, "getAlleGegenstaende", false)) {
                    String name = String.valueOf(Creation.call(x, "getName"));
                    if (!seen.add(name)) continue;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", name);
                    m.put("preis", Creation.call(x, "getPreis"));      // Kreuzer
                    m.put("gewicht", Creation.call(x, "getGewicht"));  // Unzen
                    Object o = Creation.call(x, "getObject");
                    m.put("art", art(o));
                    objekte.put(name, o);
                    // Tiere: die Jar führt den Preis in Dukaten (ZBA), alles andere in Kreuzern; Tiere sind kein Gepäck
                    if ("Wesen".equals(m.get("art"))) { m.put("preis", ((Number) m.get("preis")).intValue() * 1000); m.put("gewicht", 0.0); }
                    m.put("quelle", quelle(o));
                    out.add(m);
                }
                out.sort(Comparator.comparing(m -> String.valueOf(m.get("name")), String.CASE_INSENSITIVE_ORDER));
                Map<String, Map<String, Object>> byName = new HashMap<>();
                for (var m : out) byName.put(String.valueOf(m.get("name")), m);
                katalogNachName = byName;
                objektNachName = objekte;
                return katalog = out;
            } finally { Thread.currentThread().setContextClassLoader(old); }
        }
    }

    /** Art(en) des Gegenstands laut Jar (z. B. „Nahkampfwaffe“, „Fernkampfwaffe“, „Rüstung“, „Schild“, „Gegenstand“). */
    private static String art(Object o) {
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (var m : c.getDeclaredMethods())
                if (m.getParameterCount() == 0 && Vector.class.isAssignableFrom(m.getReturnType())) {
                    try { m.setAccessible(true); Object v = m.invoke(o); if (v instanceof Vector<?> vec && !vec.isEmpty()) return String.join(", ", vec.stream().map(String::valueOf).toList()); }
                    catch (Exception ignored) { }
                }
        return "Gegenstand";
    }

    /** Quelle laut Jar, z. B. „AA: 39“ (Aventurisches Arsenal S. 39). */
    private static String quelle(Object o) {
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (var m : c.getDeclaredMethods())
                if (m.getParameterCount() == 0 && !m.getReturnType().isPrimitive() && m.getReturnType() != String.class && m.getReturnType() != Object.class) {
                    try { m.setAccessible(true); Object v = m.invoke(o); if (v != null && String.valueOf(v).matches("[A-ZÄÖÜa-z0-9 ]{1,12}: ?\\d+.*")) return String.valueOf(v); }
                    catch (Exception ignored) { }
                }
        return "";
    }

    Map<String, Object> artikel(String name) throws Exception {
        katalog();
        Map<String, Object> m = kat(name);
        if (m.isEmpty()) throw new IllegalArgumentException("„" + name + "“ kennt die helden.jar nicht als Gegenstand. Bitte aus der Liste wählen.");
        return m;
    }

    // ------------------------------------------------------------------ Eigene Gegenstände

    static final String BASIS = "Abakus"; // Grundlage für einfache Gegenstände ohne Kampfwerte (im XML überdeckt vom eigenen Namen)

    /** Katalogeintrag: aus der Jar oder eigener, freigegebener Gegenstand; unbekannt = leer. */
    private Map<String, Object> kat(String name) {
        Map<String, Object> m = katalogNachName == null ? null : katalogNachName.get(name);
        if (m != null) return m;
        var r = db.query("SELECT * FROM eigenartikel WHERE name=? AND status='aktiv'", name);
        return r.isEmpty() ? Map.of() : eigenArtikel(r.get(0));
    }

    private Map<String, Object> eigenArtikel(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", r.get("name"));
        m.put("preis", ((Number) r.get("preis")).intValue());
        m.put("gewicht", ((Number) r.get("gewicht")).doubleValue());
        m.put("art", katalogNachName == null ? "Gegenstand" : katalogNachName.getOrDefault(String.valueOf(r.get("basis")), Map.of()).getOrDefault("art", "Gegenstand"));
        m.put("quelle", "eigener Gegenstand");
        m.put("eigenId", r.get("id"));
        m.put("basis", r.get("basis"));
        m.put("tp", r.get("tp"));
        m.put("text", r.get("text"));
        m.put("imladen", ((Number) r.get("imladen")).intValue() == 1);
        return m;
    }

    /** Anzeigename: eigener Name aus modallgemein, sonst der Name der Jar. */
    static String itemName(Element g) {
        for (Element m : kinder(g, "modallgemein")) for (Element n : kinder(m, "name")) if (!n.getAttribute("value").isBlank()) return n.getAttribute("value");
        return g.getAttribute("name");
    }

    private static Double modWert(Element g, String tag) {
        for (Element m : kinder(g, "modallgemein")) for (Element n : kinder(m, tag)) try { return Double.parseDouble(n.getAttribute("value")); } catch (NumberFormatException ignored) { }
        return null;
    }

    private static String slot(Element e) { return e.getAttribute("slot").isEmpty() ? "0" : e.getAttribute("slot"); }

    private Element imGepaeck(Element gl, String name) {
        for (Element e : kinder(gl, "gegenstand")) if (kinder(e, "Wesen").isEmpty() && itemName(e).equals(name)) return e;
        return null;
    }

    private static final java.util.regex.Pattern TP = java.util.regex.Pattern.compile("(\\d{0,2})[wW](6|20)?\\s*([+-]\\s*\\d{1,2})?");

    private Map<String, Object> eigenPruefen(Map<?, ?> b, Object id) throws Exception {
        katalog();
        Map<String, Object> m = new LinkedHashMap<>();
        String name = App.str(b.get("name")), basis = App.str(b.get("basis")), tp = App.str(b.get("tp"));
        if (name.isEmpty() || name.length() > 80) throw new IllegalArgumentException("Der Gegenstand braucht einen Namen (höchstens 80 Zeichen).");
        if (katalogNachName.containsKey(name)) throw new IllegalArgumentException("„" + name + "“ gibt es schon im Laden. Bitte von dort nehmen oder anders nennen.");
        if (!db.query("SELECT 1 FROM eigenartikel WHERE name=? AND status IN ('aktiv','angefragt') AND id<>?", name, id).isEmpty()) throw new IllegalArgumentException("Einen eigenen Gegenstand „" + name + "“ gibt es schon.");
        if (basis.isEmpty()) basis = BASIS;
        Map<String, Object> k = katalogNachName.get(basis);
        if (k == null || String.valueOf(k.get("art")).matches(".*(Wesen|Modifikatoren).*")) throw new IllegalArgumentException("Vorlage „" + basis + "“ kennt die helden.jar nicht. Bitte eine aus der Liste wählen.");
        if (!(b.get("preis") instanceof Number p) || p.intValue() < 0 || p.intValue() > 100_000_000) throw new IllegalArgumentException("Preis bitte zwischen 0 und 100000 Dukaten.");
        if (!(b.get("gewicht") instanceof Number g) || g.doubleValue() < 0 || g.doubleValue() > 100_000) throw new IllegalArgumentException("Gewicht in Unzen fehlt (40 Unzen = 1 Stein).");
        if (!tp.isEmpty()) {
            if (!String.valueOf(k.get("art")).contains("Nahkampfwaffe")) throw new IllegalArgumentException("Eigene TP gehen nur bei Nahkampfwaffen. Fernkampfwaffen, Schilde und Rüstungen übernehmen die Werte der Vorlage.");
            if (!TP.matcher(tp).matches()) throw new IllegalArgumentException("TP nicht lesbar. Beispiel: 1W+4 oder 2W6+2.");
        }
        m.put("name", name); m.put("basis", basis); m.put("preis", p.intValue()); m.put("gewicht", g.doubleValue()); m.put("tp", tp);
        m.put("text", App.str(b.get("text")));
        m.put("imladen", Boolean.FALSE.equals(b.get("imladen")) ? 0 : 1);
        return m;
    }

    private void eigenSchreiben(long id, Map<String, Object> m) {
        db.exec("UPDATE eigenartikel SET name=?, basis=?, preis=?, gewicht=?, tp=?, text=?, imladen=? WHERE id=?", m.get("name"), m.get("basis"), m.get("preis"), m.get("gewicht"), m.get("tp"), m.get("text"), m.get("imladen"), id);
    }

    private Map<String, Object> eigenZeile(String id) {
        var r = db.query("SELECT * FROM eigenartikel WHERE id=?", Long.parseLong(id));
        if (r.isEmpty()) throw new io.javalin.http.NotFoundResponse("Diesen eigenen Gegenstand gibt es nicht mehr.");
        return r.get(0);
    }

    private List<Map<String, Object>> eigenListe(String wo, Object... args) throws Exception {
        katalog();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : db.query("SELECT * FROM eigenartikel WHERE " + wo + " ORDER BY name COLLATE NOCASE", args)) {
            Map<String, Object> m = new LinkedHashMap<>(r);
            m.put("art", katalogNachName.getOrDefault(String.valueOf(r.get("basis")), Map.of()).getOrDefault("art", "Gegenstand"));
            if (r.get("file") != null) try {
                Element held = (Element) adv.read(String.valueOf(r.get("file"))).getElementsByTagName("held").item(0);
                m.put("held", held.getAttribute("name")); m.put("geldText", geldText(geldInKreuzer(held)));
            } catch (Exception e) { m.put("held", r.get("file")); }
            out.add(m);
        }
        return out;
    }

    private synchronized String eigenFreigeben(String id, Map<?, ?> b) throws Exception {
        var r = eigenZeile(id);
        if (!"angefragt".equals(r.get("status"))) throw new IllegalStateException("Über diese Anfrage ist schon entschieden.");
        long nr = ((Number) r.get("id")).longValue();
        Map<String, Object> m = eigenPruefen(b, nr);
        int anz = b.get("anzahl") instanceof Number n ? n.intValue() : ((Number) r.get("anzahl")).intValue();
        if (anz < 1 || anz > 999) throw new IllegalArgumentException("Anzahl zwischen 1 und 999.");
        eigenSchreiben(nr, m);
        db.exec("UPDATE eigenartikel SET status='aktiv', anzahl=? WHERE id=?", anz, nr);
        try {
            return aendern(String.valueOf(r.get("file")), String.valueOf(m.get("name")), anz, Boolean.TRUE.equals(b.get("abziehen")), (Integer) m.get("preis"));
        } catch (Exception e) { db.exec("UPDATE eigenartikel SET status='angefragt' WHERE id=?", nr); throw e; }
    }

    private void eigenRouten(Javalin m, Javalin s) {
        m.get("/api/eigen", ctx -> ctx.json(eigenListe("status IN ('aktiv','angefragt')")));
        m.post("/api/eigen", ctx -> {
            Map<String, Object> x = eigenPruefen(ctx.bodyAsClass(Map.class), 0);
            long id = db.exec("INSERT INTO eigenartikel(name,status,created) VALUES(?,?,?)", x.get("name"), "aktiv", App.now());
            eigenSchreiben(id, x);
            ctx.json(Map.of("text", x.get("name") + " angelegt"));
        });
        m.put("/api/eigen/{id}", ctx -> {
            var r = eigenZeile(ctx.pathParam("id"));
            Map<String, Object> x = eigenPruefen(ctx.bodyAsClass(Map.class), r.get("id"));
            eigenSchreiben(((Number) r.get("id")).longValue(), x);
            ctx.json(Map.of("text", x.get("name") + " gespeichert. Schon verteilte Stücke behalten ihre bisherigen Werte."));
        });
        m.delete("/api/eigen/{id}", ctx -> { var r = eigenZeile(ctx.pathParam("id")); db.exec("UPDATE eigenartikel SET status='gelöscht' WHERE id=?", r.get("id")); ctx.json(Map.of("text", r.get("name") + " gibt es nicht mehr neu. Was Helden schon haben, behalten sie.")); });
        m.post("/api/eigen/{id}/freigeben", ctx -> ctx.json(Map.of("text", eigenFreigeben(ctx.pathParam("id"), ctx.bodyAsClass(Map.class)))));
        m.post("/api/eigen/{id}/ablehnen", ctx -> {
            var r = eigenZeile(ctx.pathParam("id"));
            if (!"angefragt".equals(r.get("status"))) throw new IllegalStateException("Über diese Anfrage ist schon entschieden.");
            db.exec("UPDATE eigenartikel SET status='abgelehnt', kommentar=? WHERE id=?", App.str(ctx.bodyAsClass(Map.class).get("grund")), r.get("id"));
            ctx.json(Map.of("text", r.get("name") + " abgelehnt"));
        });
        s.get("/api/myheroes/{file}/eigen", ctx -> ctx.json(eigenListe("file=? AND status IN ('angefragt','abgelehnt','aktiv')", adv.own(ctx.pathParam("file"), ctx))));
        s.post("/api/myheroes/{file}/eigen", ctx -> {
            String file = adv.own(ctx.pathParam("file"), ctx);
            if (!"übernommen".equals(db.query("SELECT status FROM hero WHERE file=?", file).get(0).get("status")))
                throw new IllegalStateException("Eigene Gegenstände gehen erst, wenn der Meister den Helden übernommen hat.");
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            Map<String, Object> x = eigenPruefen(b, 0);
            x.put("imladen", 0);
            int anz = b.get("anzahl") instanceof Number n ? n.intValue() : 1;
            if (anz < 1 || anz > 999) throw new IllegalArgumentException("Anzahl zwischen 1 und 999.");
            if (db.query("SELECT COUNT(*) n FROM eigenartikel WHERE file=? AND status='angefragt'", file).get(0).get("n") instanceof Number n && n.intValue() >= 20) throw new IllegalStateException("Es warten schon 20 Anfragen auf den Meister.");
            long id = db.exec("INSERT INTO eigenartikel(name,status,file,account,anzahl,created) VALUES(?,?,?,?,?,?)", x.get("name"), "angefragt", file, accounts.current(ctx).get("id"), anz, App.now());
            eigenSchreiben(id, x);
            ctx.json(Map.of("text", x.get("name") + " an den Meister geschickt"));
        });
        s.delete("/api/myheroes/{file}/eigen/{id}", ctx -> {
            String file = adv.own(ctx.pathParam("file"), ctx);
            db.exec("DELETE FROM eigenartikel WHERE id=? AND file=? AND status IN ('angefragt','abgelehnt')", Long.parseLong(ctx.pathParam("id")), file);
            ctx.json(Map.of("ok", true));
        });
    }

    // ------------------------------------------------------------------ Geld

    static int geldInKreuzer(Element held) {
        int sum = 0;
        Element b = Heroes.first(held, "geldboerse");
        if (b == null) return 0;
        for (Element m : Heroes.all(b, "muenze"))
            if ("Mittelreich".equals(m.getAttribute("waehrung")) && MUENZWERT.containsKey(m.getAttribute("name")))
                sum += Heroes.num(m.getAttribute("anzahl")) * MUENZWERT.get(m.getAttribute("name"));
        return sum;
    }

    /** Mittelreich-Münzen neu stückeln (andere Währungen bleiben, wie sie sind). */
    static void geldSetzen(Document d, Element held, int kreuzer) {
        Element b = Heroes.first(held, "geldboerse");
        if (b == null) { b = d.createElement("geldboerse"); held.appendChild(b); }
        for (Element m : Heroes.all(b, "muenze")) if ("Mittelreich".equals(m.getAttribute("waehrung")) && MUENZWERT.containsKey(m.getAttribute("name"))) b.removeChild(m);
        int rest = kreuzer;
        for (var en : MUENZWERT.entrySet()) {
            int n = rest / en.getValue();
            rest -= n * en.getValue();
            if (n <= 0) continue;
            Element m = d.createElement("muenze");
            m.setAttribute("anzahl", String.valueOf(n));
            m.setAttribute("name", en.getKey());
            m.setAttribute("waehrung", "Mittelreich");
            b.appendChild(m);
        }
    }

    /** „4 D 5 S“ statt 4500 Kreuzer. */
    static String geldText(int kreuzer) {
        if (kreuzer == 0) return "0 K";
        List<String> t = new ArrayList<>();
        int rest = kreuzer;
        for (var en : MUENZWERT.entrySet()) {
            int n = rest / en.getValue();
            rest -= n * en.getValue();
            if (n > 0) t.add(n + " " + en.getKey().charAt(0));
        }
        return String.join(" ", t);
    }

    // ------------------------------------------------------------------ Tragkraft (WdS S. 144)

    /** Tragkraft in Unzen: KK Stein × 40. */
    static int tragkraftUnzen(Element held) {
        for (Element e : Heroes.all(held, "eigenschaft"))
            if ("Körperkraft".equals(e.getAttribute("name"))) return (Heroes.num(e.getAttribute("value")) + Heroes.num(e.getAttribute("mod"))) * 40;
        return 0;
    }

    /**
     * Last in Unzen: alles im Gepäck (Gewichte laut Katalog der Jar), aber ohne die getragene Rüstung –
     * die behindert über ihre eigene BE, nicht als Traglast.
     */
    private double lastUnzen(Document d, Element held) {
        Map<String, Integer> getragen = new HashMap<>();
        for (Element a : kinder(liste(d, held, "ausrüstungen"), "heldenausruestung"))
            if (a.getAttribute("name").startsWith("ruestung") && setNr(a) == 0)
                getragen.merge(a.getAttribute("ruestungsname") + "|" + slot(a), 1, Integer::sum);
        double g = 0;
        for (Element e : kinder(liste(d, held, "gegenstände"), "gegenstand")) {
            if (!kinder(e, "Wesen").isEmpty()) continue;
            Map<String, Object> k = katalogNachName.getOrDefault(e.getAttribute("name"), Map.of());
            int n = Math.max(1, Heroes.num(e.getAttribute("anzahl"))) - getragen.getOrDefault(e.getAttribute("name") + "|" + slot(e), 0);
            Double eigen = modWert(e, "gewicht");
            if (eigen != null) g += eigen * Math.max(0, n);
            else if (k.get("gewicht") instanceof Number w && n > 0) g += w.doubleValue() * n;
        }
        return g;
    }

    /** Behinderung durch Last: je angefangene 50 % über der Tragkraft 1 BE. */
    static int lastBe(double last, int tk) { return tk <= 0 || last <= tk ? 0 : (int) Math.ceil((last - tk) / (tk * 0.5)); }

    // ------------------------------------------------------------------ Lesen

    private static Element liste(Document d, Element held, String tag) {
        Element l = null;
        for (Node n = held.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element e && e.getTagName().equals(tag)) l = e;
        if (l == null) { l = d.createElement(tag); held.appendChild(l); }
        return l;
    }

    private static List<Element> kinder(Element p, String tag) {
        List<Element> out = new ArrayList<>();
        for (Node n = p.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element e && e.getTagName().equals(tag)) out.add(e);
        return out;
    }

    // ------------------------------------------------------------------ Rüstungssets
    // Die helden.jar kennt genau drei Sets (set 0–2, mehr bricht das Laden ab). Set 0 ist immer das getragene: Umziehen tauscht die
    // Nummern, damit RS, BE, Last und Bogen stimmen. Name und Kleidung je Set liegen in der DB (je Heldenschlüssel), Reihenfolge = Setnummer.
    static final int SETS = 3;

    private static int setNr(Element a) { return Heroes.num(a.getAttribute("set")); }

    private static List<Element> imSet(Document d, Element held, int nr) {
        List<Element> out = new ArrayList<>();
        for (Element a : kinder(liste(d, held, "ausrüstungen"), "heldenausruestung")) if (setNr(a) == nr) out.add(a);
        return out;
    }

    /** Je Setnummer {id, name, kleidung}; null = Set gibt es nicht. Sets aus der Helden-Software bekommen automatisch einen Namen. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> setMeta(Document d, Element held) throws Exception {
        List<Map<String, Object>> l = new ArrayList<>();
        String js = db.get("sets-" + held.getAttribute("key"), "");
        if (!js.isEmpty()) l.addAll(App.JSON.readValue(js, List.class));
        while (l.size() < SETS) l.add(null);
        for (int i = 0; i < SETS; i++) {
            boolean belegt = i == 0;
            for (Element a : imSet(d, held, i)) belegt |= SLOTS.contains(a.getAttribute("name"));
            if (l.get(i) == null && belegt) l.set(i, neuesSet(l, null));
        }
        return l;
    }

    private static Map<String, Object> neuesSet(List<Map<String, Object>> l, String name) {
        int id = 1;
        while (true) { final int x = id; if (l.stream().noneMatch(m -> m != null && ((Number) m.get("id")).intValue() == x)) break; id++; }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name == null ? "Set " + id : name);
        m.put("kleidung", new ArrayList<>());
        return m;
    }

    private void metaSpeichern(Element held, List<Map<String, Object>> l) throws Exception { db.put("sets-" + held.getAttribute("key"), App.JSON.writeValueAsString(l)); }

    private List<Map<String, Object>> setListe(String file, Document d, Element held, List<Map<String, String>> plaetze, List<Map<String, Object>> inv) throws Exception {
        Map<String, Map<String, Integer>> rs = new HashMap<>();
        if (plaetze.stream().anyMatch(p -> p.keySet().stream().anyMatch(x -> x.startsWith("ruestung"))))
            try { rs = setWerte(file); } catch (Exception e) { System.err.println("RS der Sets nicht berechenbar: " + e); }
        Set<Object> da = new HashSet<>();
        for (var i : inv) da.add(i.get("name"));
        List<Map<String, Object>> out = new ArrayList<>(), l = setMeta(d, held);
        for (int i = 0; i < SETS; i++) {
            if (l.get(i) == null) continue;
            Map<String, Object> m = new LinkedHashMap<>(l.get(i));
            m.put("kleidung", ((List<?>) m.get("kleidung")).stream().filter(da::contains).toList());
            m.put("aktiv", i == 0);
            m.put("plaetze", plaetze.get(i));
            m.put("rs", rs.get(String.valueOf(i + 1)));
            out.add(m);
        }
        out.sort(Comparator.comparingInt(m -> ((Number) m.get("id")).intValue()));
        return out;
    }

    private int setPos(List<Map<String, Object>> l, Object id) {
        if (id == null) return 0;
        for (int i = 0; i < SETS; i++) if (l.get(i) != null && id instanceof Number n && ((Number) l.get(i).get("id")).intValue() == n.intValue()) return i;
        throw new IllegalArgumentException("Dieses Set gibt es nicht mehr. Bitte die Ausrüstung neu öffnen.");
    }

    /** op: neu (name, kopie), anziehen, name, weg, kleidung (item, an). */
    @SuppressWarnings("unchecked")
    synchronized String setAendern(String file, Map<?, ?> b) throws Exception {
        katalog();
        Document d = adv.read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0), al = liste(d, held, "ausrüstungen");
        List<Map<String, Object>> l = setMeta(d, held);
        String op = App.str(b.get("setOp"));
        int p = "neu".equals(op) ? -1 : setPos(l, b.get("set"));
        String name = null;
        if (op.equals("neu") || op.equals("name")) {
            name = b.get("name") == null ? "" : App.str(b.get("name")).trim();
            if (name.isEmpty() || name.length() > 40) throw new IllegalArgumentException("Bitte dem Set einen Namen geben (höchstens 40 Zeichen), z. B. „Fest“.");
            for (int i = 0; i < SETS; i++) if (i != p && l.get(i) != null && name.equalsIgnoreCase(String.valueOf(l.get(i).get("name")))) throw new IllegalArgumentException("Ein Set „" + name + "“ gibt es schon.");
        }
        String text;
        switch (op) {
            case "neu" -> {
                p = l.indexOf(null);
                if (p < 0) throw new IllegalArgumentException("Mehr als " + SETS + " Sets speichert die helden.jar nicht. Bitte eines löschen oder umbauen.");
                l.set(p, neuesSet(l, name));
                for (Element a : imSet(d, held, p)) al.removeChild(a);
                if (Boolean.TRUE.equals(b.get("kopie"))) {
                    for (Element a : imSet(d, held, 0)) { Element c = (Element) a.cloneNode(true); c.setAttribute("set", String.valueOf(p)); al.appendChild(c); }
                    l.get(p).put("kleidung", new ArrayList<>((List<Object>) l.get(0).get("kleidung")));
                }
                text = "Set „" + name + "“ angelegt";
            }
            case "anziehen" -> {
                List<Element> alt = imSet(d, held, 0), neu = imSet(d, held, p);
                for (Element a : alt) a.setAttribute("set", String.valueOf(p));
                for (Element a : neu) a.setAttribute("set", "0");
                Collections.swap(l, 0, p);
                text = held.getAttribute("name") + " trägt jetzt „" + l.get(0).get("name") + "“";
            }
            case "name" -> { l.get(p).put("name", name); text = "Set heißt jetzt „" + name + "“"; }
            case "weg" -> {
                if (p == 0) throw new IllegalArgumentException("„" + l.get(0).get("name") + "“ wird gerade getragen. Erst ein anderes Set anziehen.");
                for (Element a : imSet(d, held, p)) al.removeChild(a);
                text = "Set „" + l.get(p).get("name") + "“ gelöscht, die Sachen bleiben im Gepäck";
                l.set(p, null);
            }
            case "kleidung" -> {
                String item = App.str(b.get("item"));
                Element g = imGepaeck(liste(d, held, "gegenstände"), item);
                if (g == null) throw new IllegalArgumentException(held.getAttribute("name") + " hat " + item + " nicht dabei.");
                List<Object> kl = (List<Object>) l.get(p).get("kleidung");
                kl.remove(item);
                if (Boolean.TRUE.equals(b.get("an"))) kl.add(item);
                text = item + (Boolean.TRUE.equals(b.get("an")) ? " gehört jetzt zu" : " gehört nicht mehr zu") + " „" + l.get(p).get("name") + "“";
            }
            default -> throw new IllegalArgumentException("Unbekannte Änderung am Set: " + op);
        }
        if (List.of("neu", "anziehen", "weg").contains(op)) speichern(file, d);
        metaSpeichern(held, l);
        return text;
    }

    Map<String, Object> zustand(String file) throws Exception {
        Document d = adv.read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0);
        katalog();
        List<Map<String, Object>> inv = new ArrayList<>();
        double gewicht = 0;
        for (Element g : kinder(liste(d, held, "gegenstände"), "gegenstand")) {
            if (!kinder(g, "Wesen").isEmpty()) continue; // Begleiter (Tier, Vertrauter …) sind kein Gepäck
            String n = g.getAttribute("name");
            int anz = Math.max(1, Heroes.num(g.getAttribute("anzahl")));
            Map<String, Object> k = katalogNachName.getOrDefault(n, Map.of());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", itemName(g));
            m.put("anzahl", anz);
            m.put("art", k.getOrDefault("art", "Gegenstand"));
            m.put("gewicht", modWert(g, "gewicht") != null ? modWert(g, "gewicht") : k.get("gewicht"));
            m.put("preis", modWert(g, "preis") != null ? Integer.valueOf(modWert(g, "preis").intValue()) : k.get("preis"));
            if (!itemName(g).equals(n)) { m.put("eigen", true); m.put("basis", n); m.put("text", kat(itemName(g)).get("text")); }
            inv.add(m);
        }
        List<Map<String, String>> plaetze = new ArrayList<>();
        for (int i = 0; i < SETS; i++) plaetze.add(new LinkedHashMap<>());
        for (Element a : kinder(liste(d, held, "ausrüstungen"), "heldenausruestung")) {
            String slot = a.getAttribute("name");
            if (!SLOTS.contains(slot) || setNr(a) >= SETS) continue;
            String w = !a.getAttribute("waffenname").isBlank() ? a.getAttribute("waffenname") : !a.getAttribute("ruestungsname").isBlank() ? a.getAttribute("ruestungsname") : a.getAttribute("schildname");
            for (Element g : kinder(liste(d, held, "gegenstände"), "gegenstand"))
                if (g.getAttribute("name").equals(w) && slot(g).equals(slot(a)) && kinder(g, "Wesen").isEmpty()) { w = itemName(g); break; }
            plaetze.get(setNr(a)).put(slot, w + (a.getAttribute("talent").isBlank() ? "" : " (" + a.getAttribute("talent") + ")"));
        }
        List<String> kampftalente = new ArrayList<>();
        Element tl = Heroes.first(held, "talentliste");
        if (tl != null) for (Element t : kinder(tl, "talent")) if (t.hasAttribute("value") && kampftalent(t.getAttribute("name"))) kampftalente.add(t.getAttribute("name"));
        gewicht = lastUnzen(d, held);
        int geld = geldInKreuzer(held);
        int tk = tragkraftUnzen(held), tol = Integer.parseInt(db.get("ueberladung", "0"));
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("tragkraftStein", tk / 40.0);
        s.put("tragkraftMaxStein", Math.round(tk * (1 + tol / 100.0) / 40.0 * 10) / 10.0);
        s.put("ueberladung", tol);
        s.put("lastBe", lastBe(gewicht, tk));
        s.put("name", held.getAttribute("name"));
        s.put("inventar", inv);
        s.put("sets", setListe(file, d, held, plaetze, inv));
        s.put("kampftalente", kampftalente);
        s.put("gewichtUnzen", Math.round(gewicht));
        s.put("gewichtStein", Math.round(gewicht / 40.0 * 10) / 10.0); // 1 Stein = 40 Unzen
        s.put("geld", geld);
        s.put("geldText", geldText(geld));
        s.put("laden", ladenInfo());
        return s;
    }

    private static final Set<String> KAMPF = Set.of("Anderthalbhänder", "Dolche", "Fechtwaffen", "Hiebwaffen", "Infanteriewaffen", "Kettenstäbe", "Kettenwaffen",
            "Peitsche", "Raufen", "Ringen", "Säbel", "Schwerter", "Speere", "Stäbe", "Zweihandflegel", "Zweihandhiebwaffen", "Zweihandschwerter/-säbel",
            "Armbrust", "Belagerungswaffen", "Blasrohr", "Bogen", "Diskus", "Lanzenreiten", "Schleuder", "Wurfbeile", "Wurfmesser", "Wurfspeere");
    static boolean kampftalent(String n) { return KAMPF.contains(n); }

    /** Vom Meister gesetzte Preise (Kreuzer) je Gegenstand; ohne Eintrag gilt der Standardpreis × Ladenfaktor. */
    @SuppressWarnings("unchecked")
    Map<String, Integer> eigenePreise() {
        try { Map<String, Object> m = App.JSON.readValue(db.get("ladenPreise", "{}"), Map.class); Map<String, Integer> o = new TreeMap<>(); m.forEach((k, v) -> o.put(k, ((Number) v).intValue())); return o; }
        catch (Exception e) { return new TreeMap<>(); }
    }

    /** Preis im Laden für ein Stück (Kreuzer). */
    int ladenpreis(String name) throws Exception {
        Integer eigen = eigenePreise().get(name);
        if (eigen != null) return eigen;
        return (int) Math.round(((Number) artikel(name).get("preis")).intValue() * Integer.parseInt(db.get("ladenFaktor", "100")) / 100.0);
    }

    /** Katalog mit Ladenpreis (eigener Preis oder Standard × Faktor). */
    List<Map<String, Object>> katalogMitPreisen() throws Exception {
        Map<String, Integer> eigen = eigenePreise();
        int f = Integer.parseInt(db.get("ladenFaktor", "100"));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> k : katalog()) {
            Map<String, Object> m = new LinkedHashMap<>(k);
            Integer e = eigen.get(String.valueOf(k.get("name")));
            m.put("ladenpreis", e != null ? e : (int) Math.round(((Number) k.get("preis")).intValue() * f / 100.0));
            if (e != null) m.put("eigenerPreis", true);
            out.add(m);
        }
        for (var r : db.query("SELECT * FROM eigenartikel WHERE status='aktiv' AND imladen=1")) {
            Map<String, Object> m = eigenArtikel(r);
            Integer e = eigen.get(String.valueOf(m.get("name")));
            m.put("ladenpreis", e != null ? e : (int) Math.round(((Number) m.get("preis")).intValue() * f / 100.0));
            if (e != null) m.put("eigenerPreis", true);
            out.add(m);
        }
        return out;
    }

    Map<String, Object> ladenInfo() {
        return Map.of("offen", "1".equals(db.get("ladenOffen", "0")), "faktor", Integer.parseInt(db.get("ladenFaktor", "100")));
    }

    // ------------------------------------------------------------------ Ändern

    /** Schreibt das XML, lässt die Jar es einlesen und neu speichern (wie die Helden-Software es schreibt). */
    private void speichern(String file, Document d) throws Exception {
        adv.write(file, d); // atomar, mit Probe-Laden
        Path p = heroes.file(file), tmp = p.resolveSibling(p.getFileName() + ".jar.xml");
        synchronized (jar) {
            ClassLoader l = jar.loader(), old = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(l);
            try {
                Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
                Object h = ((List<?>) Creation.call(xp, "ladeHelden", p.toFile())).get(0);
                for (var m : xp.getClass().getMethods()) if (m.getName().equals("speichereHelden")) m.invoke(xp, tmp.toFile(), h);
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.deleteIfExists(tmp);
                System.err.println("Ausrüstung: Neu speichern durch die helden.jar fehlgeschlagen, XML bleibt wie geschrieben: " + e);
            } finally { Thread.currentThread().setContextClassLoader(old); }
        }
    }

    static boolean istTier(Map<String, Object> art) { return "Wesen".equals(art.get("art")); }

    /** Gegenstand ins Gepäck legen; ein Tier wird als Begleiter angelegt (XML erzeugt die helden.jar selbst, wie beim Hinzufügen in der Helden-Software). */
    private void einlegen(String file, Document d, Element held, String name, int anzahl) throws Exception {
        Element gl = liste(d, held, "gegenstände");
        if (istTier(artikel(name))) {
            for (int i = 0; i < anzahl; i++) { Element w = tierElement(file, d, name); w.setAttribute("slot", "0"); gl.appendChild(w); }
            return;
        }
        Element g = imGepaeck(gl, name);
        if (g == null) {
            Map<String, Object> k = artikel(name);
            g = d.createElement("gegenstand"); g.setAttribute("name", name); g.setAttribute("anzahl", "0"); g.setAttribute("slot", "0"); gl.appendChild(g);
            if (k.get("eigenId") != null) { // eigener Gegenstand: Vorlage der Jar mit eigenem Namen, Preis, Gewicht, ggf. TP
                g.setAttribute("name", String.valueOf(k.get("basis")));
                Set<String> belegt = new HashSet<>(); // die Jar kennt je Gegenstand die Plätze 0–19 für abgewandelte Stücke
                for (Element e : kinder(gl, "gegenstand")) if (e != g && e.getAttribute("name").equals(k.get("basis"))) belegt.add(slot(e));
                int frei = 1;
                while (belegt.contains(String.valueOf(frei))) frei++;
                if (frei > 19) throw new IllegalArgumentException(held.getAttribute("name") + " hat schon 19 eigene Gegenstände auf Grundlage von „" + k.get("basis") + "“, mehr kann die helden.jar nicht speichern.");
                g.setAttribute("slot", String.valueOf(frei));
                Element mod = d.createElement("modallgemein");
                for (var en : List.of(Map.entry("gewicht", String.valueOf(k.get("gewicht"))), Map.entry("preis", String.valueOf(k.get("preis"))), Map.entry("name", name))) {
                    Element x = d.createElement(en.getKey()); x.setAttribute("value", en.getValue()); mod.appendChild(x);
                }
                g.appendChild(mod);
                var tp = TP.matcher(App.str(k.get("tp")));
                if (tp.matches()) {
                    Element w = d.createElement("Nahkampfwaffe"), t = d.createElement("trefferpunkte");
                    w.setAttribute("variante", "0");
                    t.setAttribute("mul", tp.group(1).isEmpty() ? "1" : tp.group(1));
                    t.setAttribute("w", tp.group(2) == null ? "6" : tp.group(2));
                    t.setAttribute("sum", tp.group(3) == null ? "0" : tp.group(3).replaceAll("[+\\s]", ""));
                    w.appendChild(t);
                    g.appendChild(w);
                }
            }
        }
        g.setAttribute("anzahl", String.valueOf(Heroes.num(g.getAttribute("anzahl")) + anzahl));
    }

    private Element tierElement(String file, Document d, String name) throws Exception {
        Object o = objektNachName == null ? null : objektNachName.get(name);
        if (o == null) throw new IllegalArgumentException("„" + name + "“ kennt die helden.jar nicht als Tier.");
        synchronized (jar) {
            ClassLoader l = jar.loader(), old = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(l);
            try {
                Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
                Object h = ((List<?>) Creation.call(xp, "ladeHelden", heroes.file(file).toFile())).get(0);
                Class<?> hx = l.loadClass("helden.framework.held.persistenz.HeldXML");
                var k = hx.getDeclaredConstructor(l.loadClass("helden.framework.held.H"), Document.class);
                k.setAccessible(true);
                Object x = k.newInstance(h, d);
                for (var m : hx.getDeclaredMethods())
                    if (m.getName().equals("getGegenstandselement") && m.getParameterCount() == 2) { m.setAccessible(true); return (Element) m.invoke(x, o, 1); }
                throw new IllegalStateException("Diese helden.jar kann kein Begleiter-XML erzeugen (HeldXML.getGegenstandselement fehlt).");
            } finally { Thread.currentThread().setContextClassLoader(old); }
        }
    }

    /** anzahl > 0 hinzufügen, < 0 entfernen. kaufen: Preis (× Ladenfaktor) aus der Geldbörse. */
    synchronized String aendern(String file, String name, int anzahl, boolean kaufen) throws Exception { return aendern(file, name, anzahl, kaufen, null); }

    synchronized String aendern(String file, String name, int anzahl, boolean kaufen, Integer stueckpreis) throws Exception {
        if (anzahl == 0) throw new IllegalArgumentException("Anzahl fehlt.");
        katalog();
        Map<String, Object> art = anzahl > 0 ? artikel(name) : kat(name);
        if (istTier(art) && anzahl < 0) throw new IllegalArgumentException("Begleiter entfernt der Meister in der Begleiter-Ansicht des Helden.");
        List<String> tiereVorher = istTier(art) ? App.BEGLEITER.namen(file) : null;
        Document d = adv.read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0);
        Element gl = liste(d, held, "gegenstände");
        Element g = imGepaeck(gl, name);
        String text;
        if (anzahl > 0) {
            if (kaufen) {
                int preis = (stueckpreis != null ? stueckpreis : ladenpreis(name)) * anzahl;
                int tk = tragkraftUnzen(held), tol = Integer.parseInt(db.get("ueberladung", "0"));
                double neu = lastUnzen(d, held) + ((Number) art.get("gewicht")).doubleValue() * anzahl, max = tk * (1 + tol / 100.0);
                if (tk > 0 && neu > max && !"0".equals(db.get("tragkraftSperre", "1")))
                    throw new IllegalArgumentException("Zu schwer: Mit " + anzahl + "× " + name + " trüge " + held.getAttribute("name") + " " + Math.round(neu / 4.0) / 10.0
                            + " Stein, die Tragkraft ist " + tk / 40 + " Stein (KK, WdS S. 144)" + (tol > 0 ? " plus " + tol + " % Toleranz = " + Math.round(max / 4.0) / 10.0 + " Stein" : "")
                            + ". Erst etwas ablegen oder weniger kaufen.");
                int geld = geldInKreuzer(held);
                if (preis > geld) throw new IllegalArgumentException(anzahl + "× " + name + " kostet " + geldText(preis) + ", " + held.getAttribute("name") + " hat nur " + geldText(geld) + ". Es fehlen " + geldText(preis - geld) + ".");
                geldSetzen(d, held, geld - preis);
                text = anzahl + "× " + name + " gekauft für " + geldText(preis) + ", übrig: " + geldText(geld - preis);
                Advance.ereignis(d, held, "Einkauf", anzahl + "× " + name, geld, geld - preis, geldText(preis));
            } else text = anzahl + "× " + name + " eingetragen";
            einlegen(file, d, held, name, anzahl);
            if (istTier(art)) text += " (als Begleiter)";
        } else {
            if (g == null) throw new IllegalArgumentException(held.getAttribute("name") + " hat kein(e) " + name + ".");
            int neu = Heroes.num(g.getAttribute("anzahl")) + anzahl;
            if (neu <= 0) {
                gl.removeChild(g);
                String bn = g.getAttribute("name");
                for (Element a : kinder(liste(d, held, "ausrüstungen"), "heldenausruestung")) // angelegt? dann ablegen
                    if (slot(a).equals(slot(g)) && (bn.equals(a.getAttribute("waffenname")) || bn.equals(a.getAttribute("ruestungsname")) || bn.equals(a.getAttribute("schildname")))) a.getParentNode().removeChild(a);
                text = name + " entfernt";
            } else { g.setAttribute("anzahl", String.valueOf(neu)); text = (-anzahl) + "× " + name + " entfernt, noch " + neu; }
        }
        speichern(file, d);
        if (tiereVorher != null) App.BEGLEITER.nachKauf(file, tiereVorher);
        return text;
    }

    /** Waffe/Rüstung/Schild auf einen Platz des Sets legen (setId null = getragenes). name leer = Platz leeren. */
    synchronized String anlegen(String file, Object setId, String slot, String name, String talent) throws Exception {
        if (!SLOTS.contains(slot)) throw new IllegalArgumentException("Unbekannter Ausrüstungsplatz.");
        Document d = adv.read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0);
        Element al = liste(d, held, "ausrüstungen");
        List<Map<String, Object>> meta = setMeta(d, held);
        int set = setPos(meta, setId);
        metaSpeichern(held, meta); // Set bleibt bestehen, auch wenn der letzte Platz geleert wird
        for (Element a : imSet(d, held, set)) if (a.getAttribute("name").equals(slot)) al.removeChild(a);
        if (name == null || name.isBlank()) { speichern(file, d); return "Platz geleert"; }
        Element geg = imGepaeck(liste(d, held, "gegenstände"), name);
        if (geg == null) throw new IllegalArgumentException(held.getAttribute("name") + " hat " + name + " nicht dabei. Erst ins Inventar aufnehmen.");
        String basis = geg.getAttribute("name"), art = String.valueOf(artikel(basis).get("art"));
        Element a = d.createElement("heldenausruestung");
        a.setAttribute("name", slot);
        a.setAttribute("set", String.valueOf(set));
        a.setAttribute("slot", slot(geg));
        if (slot.startsWith("nkwaffe")) {
            if (!art.contains("Nahkampfwaffe")) throw new IllegalArgumentException(name + " ist keine Nahkampfwaffe (laut helden.jar: " + art + ").");
            if (talent == null || talent.isBlank()) throw new IllegalArgumentException("Bitte das Kampftalent wählen, mit dem " + name + " geführt wird.");
            int bf = bruchfaktor(basis);
            a.setAttribute("bezeichner", "");
            a.setAttribute("bfakt", String.valueOf(bf));
            a.setAttribute("bfmin", String.valueOf(bf));
            a.setAttribute("hand", "rechts");
            a.setAttribute("schild", "0");
            a.setAttribute("talent", talent);
            a.setAttribute("waffenname", basis);
        } else if (slot.equals("fkwaffe1")) {
            if (!art.contains("Fernkampfwaffe")) throw new IllegalArgumentException(name + " ist keine Fernkampfwaffe (laut helden.jar: " + art + ").");
            if (talent == null || talent.isBlank()) throw new IllegalArgumentException("Bitte das Fernkampftalent wählen, mit dem " + name + " geführt wird.");
            a.setAttribute("talent", talent);
            a.setAttribute("waffenname", basis);
        } else if (slot.equals("schild1")) {
            if (!art.contains("Schild") && !art.contains("Parierwaffe")) throw new IllegalArgumentException(name + " ist kein Schild und keine Parierwaffe (laut helden.jar: " + art + ").");
            a.setAttribute("schildname", basis);
            a.setAttribute("verwendungsArt", art.contains("Schild") ? "Schild" : "Parierwaffe");
        } else {
            if (!art.contains("Rüstung")) throw new IllegalArgumentException(name + " ist keine Rüstung (laut helden.jar: " + art + ").");
            a.setAttribute("ruestungsname", basis);
        }
        al.insertBefore(a, al.getFirstChild());
        speichern(file, d);
        return name + (set == 0 ? " angelegt" : " zum Set „" + meta.get(set).get("name") + "“ gelegt");
    }

    /** Bruchfaktor aus der Waffentabelle des Arsenals (Regeldaten): „… Länge BF INI … DK 1W+3 12/4 60 90 2 +1 …“. Ohne Daten 0. */
    private int bruchfaktor(String name) {
        try {
            for (Regeln.Eintrag e : regeln.suche(name, List.of("Waffe"))) {
                String t = e.text().replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ");
                var m = java.util.regex.Pattern.compile("TP TP/KK Gewicht Länge BF INI Preis WM Bem\\. DK \\S+ \\S+ \\S+ \\S+ (-?\\d+)").matcher(t);
                if (m.find()) return Integer.parseInt(m.group(1));
            }
        } catch (Exception ignored) { }
        return 0;
    }

    // ------------------------------------------------------------------ Warenkorb

    /** Offener (noch nicht gesendeter) oder angefragter Korb eines Helden; legt bei Bedarf einen offenen an. */
    private Map<String, Object> korbFuer(String file, Object account, boolean anlegen) {
        var r = db.query("SELECT * FROM warenkorb WHERE file=? AND status IN ('offen','angefragt') ORDER BY id DESC LIMIT 1", file);
        if (!r.isEmpty()) return r.get(0);
        if (!anlegen) return null;
        long id = db.exec("INSERT INTO warenkorb(file,account,status,created) VALUES(?,?,?,?)", file, account, "offen", App.now());
        return db.query("SELECT * FROM warenkorb WHERE id=?", id).get(0);
    }

    /** Korb mit Positionen, Summen und Name des Helden. */
    Map<String, Object> korbDaten(Map<String, Object> k) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>(k);
        List<Map<String, Object>> pos = db.query("SELECT * FROM warenkorb_pos WHERE korb=? ORDER BY id", k.get("id"));
        int summe = 0;
        for (var p : pos) {
            int st = p.get("meisterpreis") != null ? ((Number) p.get("meisterpreis")).intValue() : ((Number) p.get("preis")).intValue();
            p.put("stueck", st);
            p.put("summe", st * ((Number) p.get("anzahl")).intValue());
            summe += st * ((Number) p.get("anzahl")).intValue();
            p.put("gewicht", kat(String.valueOf(p.get("name"))).get("gewicht"));
        }
        m.put("pos", pos);
        m.put("summe", summe);
        m.put("summeText", geldText(summe));
        try {
            Document d = adv.read(String.valueOf(k.get("file")));
            Element held = (Element) d.getElementsByTagName("held").item(0);
            m.put("held", held.getAttribute("name"));
            m.put("geld", geldInKreuzer(held));
            m.put("geldText", geldText(geldInKreuzer(held)));
        } catch (Exception e) { m.put("held", k.get("file")); }
        return m;
    }

    synchronized Map<String, Object> korbZustand(String file) throws Exception {
        katalog();
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> k = korbFuer(file, null, false);
        out.put("korb", k == null ? null : korbDaten(k));
        var letzte = db.query("SELECT * FROM warenkorb WHERE file=? AND status IN ('freigegeben','abgelehnt') ORDER BY id DESC LIMIT 3", file);
        List<Map<String, Object>> l = new ArrayList<>();
        for (var x : letzte) l.add(korbDaten(x));
        out.put("letzte", l);
        out.put("laden", ladenInfo());
        return out;
    }

    synchronized void korbHinzu(String file, Object account, String name, int anzahl) throws Exception {
        if (!"1".equals(db.get("ladenOffen", "0"))) throw new IllegalStateException("Der Laden ist zu. Einkaufen geht, wenn der Meister ihn öffnet.");
        if (anzahl < 1 || anzahl > 999) throw new IllegalArgumentException("Anzahl zwischen 1 und 999.");
        if (Boolean.FALSE.equals(artikel(name).get("imladen"))) throw new IllegalArgumentException("„" + name + "“ gibt es nicht im Laden.");
        Map<String, Object> k = korbFuer(file, account, true);
        if (!"offen".equals(k.get("status"))) throw new IllegalStateException("Dein Warenkorb liegt gerade beim Meister. Neue Artikel gehen, sobald er entschieden hat.");
        var vorh = db.query("SELECT id, anzahl FROM warenkorb_pos WHERE korb=? AND name=? AND meisterpreis IS NULL", k.get("id"), name);
        if (!vorh.isEmpty()) db.exec("UPDATE warenkorb_pos SET anzahl=anzahl+? WHERE id=?", anzahl, vorh.get(0).get("id"));
        else db.exec("INSERT INTO warenkorb_pos(korb,name,anzahl,preis) VALUES(?,?,?,?)", k.get("id"), name, anzahl, ladenpreis(name));
    }

    /** Position entfernen; Spieler nur im offenen Korb, Meister auch im angefragten. */
    synchronized void korbWeg(long posId, String file, boolean meister) {
        var p = db.query("SELECT p.id, k.status, k.file FROM warenkorb_pos p JOIN warenkorb k ON k.id=p.korb WHERE p.id=?", posId);
        if (p.isEmpty()) throw new io.javalin.http.NotFoundResponse("Diesen Artikel gibt es im Warenkorb nicht mehr.");
        if (file != null && !file.equals(p.get(0).get("file"))) throw new io.javalin.http.NotFoundResponse("Dieser Warenkorb gehört nicht zu deinem Helden.");
        if (!meister && !"offen".equals(p.get(0).get("status"))) throw new IllegalStateException("Der Warenkorb liegt beim Meister, ändern kann ihn gerade nur er.");
        db.exec("DELETE FROM warenkorb_pos WHERE id=?", posId);
    }

    synchronized String korbSenden(String file, Object account) throws Exception {
        Map<String, Object> k = korbFuer(file, account, false);
        if (k == null || !"offen".equals(k.get("status"))) throw new IllegalStateException("Es gibt keinen offenen Warenkorb zum Senden.");
        Map<String, Object> d = korbDaten(k);
        if (((List<?>) d.get("pos")).isEmpty()) throw new IllegalArgumentException("Der Warenkorb ist leer.");
        db.exec("UPDATE warenkorb SET status='angefragt', gesendet=? WHERE id=?", App.now(), k.get("id"));
        return "Warenkorb an den Meister geschickt (" + d.get("summeText") + ").";
    }

    List<Map<String, Object>> koerbeOffen() throws Exception {
        katalog();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var k : db.query("SELECT * FROM warenkorb WHERE status='angefragt' ORDER BY gesendet")) out.add(korbDaten(k));
        return out;
    }

    /** Meister gibt frei: Geld und Tragkraft prüfen, dann alle Positionen ins Gepäck, Geld abziehen – in einem Schritt. */
    synchronized String korbFreigeben(long id) throws Exception {
        var r = db.query("SELECT * FROM warenkorb WHERE id=? AND status='angefragt'", id);
        if (r.isEmpty()) throw new IllegalStateException("Dieser Warenkorb wartet nicht (mehr) auf Freigabe.");
        Map<String, Object> d = korbDaten(r.get(0));
        String file = String.valueOf(r.get(0).get("file"));
        List<?> pos = (List<?>) d.get("pos");
        if (pos.isEmpty()) throw new IllegalArgumentException("Der Warenkorb ist leer. Ablehnen oder Artikel stehen lassen.");
        boolean tiere = false;
        for (Object o : pos) if (istTier(artikel(String.valueOf(((Map<?, ?>) o).get("name"))))) tiere = true;
        List<String> tiereVorher = tiere ? App.BEGLEITER.namen(file) : null;
        Document doc = adv.read(file);
        Element held = (Element) doc.getElementsByTagName("held").item(0);
        int summe = ((Number) d.get("summe")).intValue(), geld = geldInKreuzer(held);
        if (summe > geld) throw new IllegalArgumentException(held.getAttribute("name") + " hat nur " + geldText(geld) + ", der Warenkorb kostet " + geldText(summe) + ". Es fehlen " + geldText(summe - geld) + ". Preise senken, Artikel entfernen oder ablehnen.");
        double neu = lastUnzen(doc, held);
        for (Object o : pos) { Map<?, ?> p = (Map<?, ?>) o; if (p.get("gewicht") instanceof Number w) neu += w.doubleValue() * ((Number) p.get("anzahl")).intValue(); }
        int tk = tragkraftUnzen(held), tol = Integer.parseInt(db.get("ueberladung", "0"));
        if (tk > 0 && neu > tk * (1 + tol / 100.0) && !"0".equals(db.get("tragkraftSperre", "1")))
            throw new IllegalArgumentException("Zu schwer: " + held.getAttribute("name") + " trüge danach " + Math.round(neu / 4.0) / 10.0 + " Stein, Tragkraft " + tk / 40 + " Stein"
                    + (tol > 0 ? " plus " + tol + " %" : "") + " (WdS S. 144). Artikel entfernen oder in der Konfiguration die Sperre lockern.");
        for (Object o : pos) {
            Map<?, ?> p = (Map<?, ?>) o;
            einlegen(file, doc, held, String.valueOf(p.get("name")), ((Number) p.get("anzahl")).intValue());
        }
        geldSetzen(doc, held, geld - summe);
        Advance.ereignis(doc, held, "Einkauf", "Warenkorb " + id, geld, geld - summe, geldText(summe));
        speichern(file, doc);
        if (tiereVorher != null) App.BEGLEITER.nachKauf(file, tiereVorher);
        db.exec("UPDATE warenkorb SET status='freigegeben', entschieden=? WHERE id=?", App.now(), id);
        return held.getAttribute("name") + ": Einkauf für " + geldText(summe) + " gebucht, übrig " + geldText(geld - summe) + ".";
    }

    synchronized String korbAblehnen(long id, String grund) throws Exception {
        var r = db.query("SELECT * FROM warenkorb WHERE id=? AND status='angefragt'", id);
        if (r.isEmpty()) throw new IllegalStateException("Dieser Warenkorb wartet nicht (mehr) auf Freigabe.");
        Map<String, Object> d = korbDaten(r.get(0));
        db.exec("UPDATE warenkorb SET status='abgelehnt', entschieden=?, kommentar=? WHERE id=?", App.now(), grund, id);
        return d.get("held") + ": Warenkorb abgelehnt.";
    }

    // ------------------------------------------------------------------ Kampfwerte (für LeP-/Treffer-Verfolgung in der Initiative)

    /** LeP, Wundschwelle und RS je Zone, wie die helden.jar sie für den Bogen rechnet (XMLDatenGenerator). */
    Map<String, Object> kampfwerte(String file) throws Exception {
        Element root = daten(file);
        Map<String, Object> m = new LinkedHashMap<>();
        Element le = Heroes.first(root, "lebensenergie");
        m.put("le", le == null ? null : num(Heroes.first(le, "akt")));
        Element ws = Heroes.first(root, "wundschwelle");
        m.put("ws", ws == null ? null : num(ws));
        m.put("rs", setWerte(root).getOrDefault("1", Map.of())); // Set 1 der Jar = set 0 im XML = getragen
        return m;
    }

    private Map<String, Map<String, Integer>> setWerte(String file) throws Exception { return setWerte(daten(file)); }

    /** RS je Zone und BE je Kampfset („1“–„3“, Zonenmodell). */
    private static Map<String, Map<String, Integer>> setWerte(Element root) {
        Map<String, Map<String, Integer>> out = new LinkedHashMap<>();
        for (Element k : Heroes.all(root, "kampfset")) {
            Element rz = Heroes.first(k, "ruestungzonen");
            if (rz == null) continue;
            Map<String, Integer> rs = new LinkedHashMap<>();
            for (String z : List.of("kopf", "brust", "ruecken", "bauch", "linkerarm", "rechterarm", "linkesbein", "rechtesbein", "gesamtschutz", "behinderung"))
                if (Heroes.first(rz, z) != null) rs.put(z, num(Heroes.first(rz, z)));
            out.putIfAbsent(k.getAttribute("nr"), rs);
        }
        return out;
    }

    private Element daten(String file) throws Exception {
        Path p = heroes.file(file);
        synchronized (jar) {
            ClassLoader l = jar.loader(), old = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(l);
            try {
                l.loadClass("helden.framework.settings.Setting").getMethod("initAll").invoke(null);
                Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
                Object h = ((List<?>) Creation.call(xp, "ladeHelden", p.toFile())).get(0);
                org.w3c.dom.Document d = (org.w3c.dom.Document) Creation.call(l.loadClass("helden.plugin.datenxmlplugin.XMLDatenGenerator"), "genDaten", h, 3);
                return d.getDocumentElement();
            } finally { Thread.currentThread().setContextClassLoader(old); }
        }
    }

    private static Integer num(Element e) {
        if (e == null) return null;
        try { return Integer.parseInt(e.getTextContent().trim()); } catch (NumberFormatException x) { return null; }
    }

    // ------------------------------------------------------------------ NSC-Namen

    private volatile Map<String, List<String>> namenlisten;
    private volatile List<Map<String, Object>> generatoren;

    private org.w3c.dom.Document jarXml(String pfad) throws Exception {
        try (var in = jar.loader().getResourceAsStream(pfad)) {
            if (in == null) throw new IllegalStateException("In der helden.jar fehlt " + pfad);
            var f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return f.newDocumentBuilder().parse(in);
        }
    }

    private synchronized void namenLaden() throws Exception {
        if (generatoren != null) return;
        Map<String, List<String>> nl = new HashMap<>();
        var dl = jarXml("helden/framework/namen/io/Namenlisten.xml");
        var ls = dl.getElementsByTagName("Namenliste");
        for (int i = 0; i < ls.getLength(); i++) {
            Element l = (Element) ls.item(i);
            List<String> n = new ArrayList<>();
            var ns = l.getElementsByTagName("Name");
            for (int k = 0; k < ns.getLength(); k++) { String s = ns.item(k).getTextContent().trim(); if (!s.isEmpty()) n.add(s); }
            nl.put(l.getAttribute("Bezeichnung"), n);
        }
        List<Map<String, Object>> gen = new ArrayList<>();
        var dg = jarXml("helden/framework/namen/io/Namengeneratoren.xml");
        var gs = dg.getElementsByTagName("Namengenerator");
        for (int i = 0; i < gs.getLength(); i++) {
            Element g = (Element) gs.item(i);
            Map<String, List<String>> formate = new LinkedHashMap<>();
            for (String art : List.of("Maennlich", "MaennlichAdlig", "Weiblich", "WeiblichAdlig")) {
                List<String> f = new ArrayList<>();
                var fe = g.getElementsByTagName(art);
                for (int k = 0; k < fe.getLength(); k++) {
                    var fs = ((Element) fe.item(k)).getElementsByTagName("Format");
                    for (int j = 0; j < fs.getLength(); j++) f.add(fs.item(j).getTextContent().trim());
                }
                formate.put(art, f);
            }
            Map<String, String> platz = new HashMap<>();
            var ps = g.getElementsByTagName("Platzhalter");
            for (int k = 0; k < ps.getLength(); k++) {
                Element p = (Element) ps.item(k);
                if (!p.getAttribute("Platzhalter").isEmpty()) platz.put(p.getAttribute("Platzhalter"), p.getAttribute("Namenliste"));
            }
            gen.add(Map.of("name", g.getAttribute("Bezeichnung"), "formate", formate, "platz", platz));
        }
        namenlisten = nl;
        generatoren = gen;
    }

    @SuppressWarnings("unchecked")
    List<String> namen(String generator, boolean weiblich, boolean adlig, int anzahl) throws Exception {
        namenLaden();
        Map<String, Object> g = generatoren.stream().filter(x -> x.get("name").equals(generator)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Diesen Namensgenerator gibt es in der helden.jar nicht: " + generator));
        Map<String, List<String>> formate = (Map<String, List<String>>) g.get("formate");
        List<String> f = formate.getOrDefault((weiblich ? "Weiblich" : "Maennlich") + (adlig ? "Adlig" : ""), List.of());
        if (f.isEmpty()) f = formate.getOrDefault(weiblich ? "Weiblich" : "Maennlich", List.of());
        if (f.isEmpty()) throw new IllegalArgumentException(generator + " hat keine " + (weiblich ? "weiblichen" : "männlichen") + " Namen.");
        Map<String, String> platz = (Map<String, String>) g.get("platz");
        Random r = new Random();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.max(1, Math.min(anzahl, 50)); i++) {
            String s = f.get(r.nextInt(f.size()));
            for (var en : platz.entrySet()) {
                List<String> l = namenlisten.getOrDefault(en.getValue(), List.of());
                while (s.contains(en.getKey())) s = s.replaceFirst(java.util.regex.Pattern.quote(en.getKey()), java.util.regex.Matcher.quoteReplacement(l.isEmpty() ? "?" : l.get(r.nextInt(l.size()))));
            }
            out.add(s.replaceAll("\\s+", " ").trim());
        }
        return out;
    }

    List<String> generatoren() throws Exception {
        namenLaden();
        return generatoren.stream().map(x -> String.valueOf(x.get("name"))).sorted().toList();
    }

    // ------------------------------------------------------------------ Routen

    public void routes(Javalin m, Javalin s) {
        eigenRouten(m, s);
        // Katalog: für beide Seiten
        for (Javalin app : List.of(m, s)) app.get("/api/katalog", ctx -> ctx.json(katalogMitPreisen()));
        m.post("/api/laden/preis", ctx -> { // eigener Preis je nach Verfügbarkeit; preis = null/leer: wieder Standardpreis
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            String name = App.str(b.get("name"));
            artikel(name);
            Map<String, Integer> eigen = eigenePreise();
            if (b.get("preis") instanceof Number n) {
                if (n.intValue() < 0 || n.intValue() > 100_000_000) throw new IllegalArgumentException("Preis bitte zwischen 0 und 100000 Dukaten.");
                eigen.put(name, n.intValue());
            } else eigen.remove(name);
            db.put("ladenPreise", App.JSON.writeValueAsString(eigen));
            ctx.json(Map.of("text", b.get("preis") instanceof Number n ? name + " kostet im Laden jetzt " + geldText(n.intValue()) : name + ": wieder Standardpreis", "eigene", eigen.size()));
        });
        // Meister
        m.get("/api/heroes/{file}/ausruestung", ctx -> ctx.json(zustand(heroes.file(ctx.pathParam("file")).getFileName().toString())));
        m.post("/api/heroes/{file}/ausruestung", ctx -> {
            String file = heroes.file(ctx.pathParam("file")).getFileName().toString();
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            String text = b.get("setOp") != null ? setAendern(file, b) : b.get("slot") != null ? anlegen(file, b.get("set"), App.str(b.get("slot")), App.str(b.get("name")), App.str(b.get("talent")))
                    : aendern(file, App.str(b.get("name")), b.get("anzahl") instanceof Number n ? n.intValue() : 1, Boolean.TRUE.equals(b.get("kaufen")));
            ctx.json(Map.of("text", text, "zustand", zustand(file)));
        });
        m.post("/api/laden", ctx -> {
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            if (b.get("offen") != null) db.put("ladenOffen", Boolean.TRUE.equals(b.get("offen")) ? "1" : "0");
            if (b.get("faktor") instanceof Number n) {
                if (n.intValue() < 10 || n.intValue() > 1000) throw new IllegalArgumentException("Preisfaktor zwischen 10 und 1000 %.");
                db.put("ladenFaktor", String.valueOf(n.intValue()));
            }
            ctx.json(ladenInfo());
        });
        for (Javalin app : List.of(m, s)) app.get("/api/laden", ctx -> ctx.json(ladenInfo()));
        m.get("/api/heroes/{file}/kampfwerte", ctx -> ctx.json(kampfwerte(heroes.file(ctx.pathParam("file")).getFileName().toString())));
        m.get("/api/namen/generatoren", ctx -> ctx.json(generatoren()));
        m.get("/api/namen", ctx -> ctx.json(namen(App.str(ctx.queryParam("g")), "w".equals(ctx.queryParam("s")), "1".equals(ctx.queryParam("adlig")),
                ctx.queryParam("n") == null ? 10 : Integer.parseInt(ctx.queryParam("n")))));
        // Warenkörbe: Meister prüft, ändert Preise je Position, entfernt Artikel, gibt frei oder lehnt ab
        m.get("/api/warenkoerbe", ctx -> ctx.json(koerbeOffen()));
        m.put("/api/warenkoerbe/pos/{id}", ctx -> {
            Object p = ctx.bodyAsClass(Map.class).get("preis");
            if (p != null && !(p instanceof Number)) throw new IllegalArgumentException("Preis nicht lesbar.");
            if (p instanceof Number n && (n.intValue() < 0 || n.intValue() > 100_000_000)) throw new IllegalArgumentException("Preis zwischen 0 und 100000 Dukaten.");
            db.exec("UPDATE warenkorb_pos SET meisterpreis=? WHERE id=?", p == null ? null : ((Number) p).intValue(), Long.parseLong(ctx.pathParam("id")));
            ctx.json(Map.of("ok", true));
        });
        m.delete("/api/warenkoerbe/pos/{id}", ctx -> { korbWeg(Long.parseLong(ctx.pathParam("id")), null, true); ctx.json(Map.of("ok", true)); });
        m.post("/api/warenkoerbe/{id}/freigeben", ctx -> ctx.json(Map.of("text", korbFreigeben(Long.parseLong(ctx.pathParam("id"))))));
        m.post("/api/warenkoerbe/{id}/ablehnen", ctx -> ctx.json(Map.of("text", korbAblehnen(Long.parseLong(ctx.pathParam("id")), App.str(ctx.bodyAsClass(Map.class).get("grund"))))));
        // Spieler: Warenkorb
        s.get("/api/myheroes/{file}/warenkorb", ctx -> ctx.json(korbZustand(adv.own(ctx.pathParam("file"), ctx))));
        s.post("/api/myheroes/{file}/warenkorb", ctx -> {
            String file = adv.own(ctx.pathParam("file"), ctx);
            if (!"übernommen".equals(db.query("SELECT status FROM hero WHERE file=?", file).get(0).get("status")))
                throw new IllegalStateException("Einkaufen geht erst, wenn der Meister den Helden übernommen hat.");
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            korbHinzu(file, accounts.current(ctx).get("id"), App.str(b.get("name")), b.get("anzahl") instanceof Number n ? n.intValue() : 1);
            ctx.json(korbZustand(file));
        });
        s.delete("/api/myheroes/{file}/warenkorb/{pos}", ctx -> { String file = adv.own(ctx.pathParam("file"), ctx); korbWeg(Long.parseLong(ctx.pathParam("pos")), file, false); ctx.json(korbZustand(file)); });
        s.post("/api/myheroes/{file}/warenkorb/senden", ctx -> { String file = adv.own(ctx.pathParam("file"), ctx); String t = korbSenden(file, accounts.current(ctx).get("id")); var z = korbZustand(file); z.put("text", t); ctx.json(z); });

        // Spieler: eigener Held
        s.get("/api/myheroes/{file}/ausruestung", ctx -> ctx.json(zustand(adv.own(ctx.pathParam("file"), ctx))));
        s.post("/api/myheroes/{file}/ausruestung", ctx -> {
            String file = adv.own(ctx.pathParam("file"), ctx);
            if (!"übernommen".equals(db.query("SELECT status FROM hero WHERE file=?", file).get(0).get("status")))
                throw new IllegalStateException("Ausrüstung ändern geht erst, wenn der Meister den Helden übernommen hat.");
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            String text;
            if (b.get("setOp") != null) text = setAendern(file, b);
            else if (b.get("slot") != null) text = anlegen(file, b.get("set"), App.str(b.get("slot")), App.str(b.get("name")), App.str(b.get("talent")));
            else {
                int n = b.get("anzahl") instanceof Number x ? x.intValue() : 1;
                if (n > 0) throw new IllegalStateException("Einkaufen geht über den Warenkorb: erst hineinlegen, dann an den Meister schicken.");
                else text = aendern(file, App.str(b.get("name")), n, false); // ablegen/wegwerfen geht immer
            }
            ctx.json(Map.of("text", text, "zustand", zustand(file)));
        });
    }
}
