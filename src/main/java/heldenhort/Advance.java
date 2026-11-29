package heldenhort;

import io.javalin.Javalin;
import io.javalin.http.NotFoundResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * AP und Spezielle Erfahrungen (SE) vergeben, und Steigern durch die Spieler.
 *
 *  - Der Meister merkt AP/SE je Held vor (für alle Helden einer Session oder einzeln) und sendet sie gesammelt aus.
 *    Erst dann werden AP in die Helden-XML geschrieben und SE dem Helden gutgeschrieben.
 *  - Spieler steigern Talente und Eigenschaften selbst. Kosten nach der Steigerungskostentabelle (SKT) von DSA 4.1;
 *    die Spalte eines Talents kommt aus der helden.jar. Eine SE macht die Steigerung eine Spalte billiger und wird verbraucht.
 *  - Wird eine Fertigkeit seit dem letzten Aussenden öfter als X-mal gesteigert (Konfiguration), braucht es eine
 *    Meisterfreigabe; nach der Freigabe führt der Server die Steigerung aus.
 *
 * Die Helden-XML wird direkt geändert (Wert, freie AP, Ereignis wie in der Helden-Software) und danach zur Sicherheit
 * mit der helden.jar probegeladen.
 */
public final class Advance {
    /** SKT DSA 4.1, Spalten A–H; Index 0 = Aktivierung, Index n = Kosten für Wert n. Aus der helden.jar übernommen. */
    static final int[][] SKT = {
        {1, 1, 2, 3, 4, 6, 7, 8, 10, 11, 13, 14, 16, 17, 19, 21, 22, 24, 26, 27, 29, 31, 33, 34, 36, 38, 40, 42, 44, 45, 47, 50},
        {2, 2, 4, 6, 8, 11, 14, 17, 19, 22, 25, 28, 32, 35, 38, 41, 45, 48, 51, 55, 58, 62, 65, 69, 73, 76, 80, 84, 87, 91, 95, 100},
        {3, 2, 6, 9, 13, 17, 21, 25, 29, 34, 38, 43, 47, 51, 55, 60, 65, 70, 75, 80, 85, 95, 100, 105, 110, 115, 120, 125, 130, 135, 140, 150},
        {4, 3, 7, 12, 17, 22, 27, 33, 39, 45, 50, 55, 65, 70, 75, 85, 90, 95, 105, 110, 115, 125, 130, 140, 145, 150, 160, 165, 170, 180, 190, 200},
        {5, 4, 9, 15, 21, 28, 34, 41, 48, 55, 65, 70, 80, 85, 95, 105, 110, 120, 130, 135, 145, 155, 165, 170, 180, 190, 200, 210, 220, 230, 240, 250},
        {8, 6, 14, 22, 32, 41, 50, 60, 75, 85, 95, 105, 120, 130, 140, 155, 165, 180, 195, 210, 220, 230, 250, 260, 270, 290, 300, 310, 330, 340, 350, 375},
        {10, 8, 18, 30, 42, 55, 70, 85, 95, 110, 125, 140, 160, 175, 190, 210, 220, 240, 260, 270, 290, 310, 330, 340, 360, 380, 400, 420, 440, 460, 480, 500},
        {20, 16, 35, 60, 85, 110, 140, 165, 195, 220, 250, 280, 320, 350, 380, 410, 450, 480, 510, 550, 580, 620, 650, 690, 720, 760, 800, 830, 870, 910, 950, 1000}};
    static final String COLS = "ABCDEFGH";
    static final List<String> EIG = List.of("Mut", "Klugheit", "Intuition", "Charisma", "Fingerfertigkeit", "Gewandtheit", "Konstitution", "Körperkraft");
    static final Map<String, String> SHORT = Map.of("MU", "Mut", "KL", "Klugheit", "IN", "Intuition", "CH", "Charisma", "FF", "Fingerfertigkeit", "GE", "Gewandtheit", "KO", "Konstitution", "KK", "Körperkraft");

    Begleiter begleiter; // Vertraute bekommen beim Aussenden ein Viertel der AP (WdZ S. 124)
    private final Db db;
    private final Heroes heroes;
    private final HeldenJar jar;
    private final Accounts accounts;
    private final Mail mail;

    public Advance(Db db, Heroes heroes, HeldenJar jar, Accounts accounts, Mail mail) {
        this.db = db; this.heroes = heroes; this.jar = jar; this.accounts = accounts; this.mail = mail;
        db.exec("CREATE TABLE IF NOT EXISTS award(id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT, ap INTEGER, se TEXT, note TEXT, created TEXT, sent TEXT)");
        try { db.exec("ALTER TABLE award ADD COLUMN geld TEXT"); } catch (RuntimeException alreadyThere) { } // {"Dukat":1,"Silbertaler":5,…}
        db.exec("CREATE TABLE IF NOT EXISTS se(id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT, target TEXT, granted TEXT, used TEXT)");
        db.exec("CREATE TABLE IF NOT EXISTS steig(id INTEGER PRIMARY KEY AUTOINCREMENT, file TEXT, kind TEXT, target TEXT, von INTEGER, nach INTEGER, cost INTEGER, se INTEGER, at TEXT)");
        try { db.exec("ALTER TABLE steig ADD COLUMN seite TEXT"); } catch (Exception ignored) { } // AT/PA bei Nahkampftalenten
        try { db.exec("ALTER TABLE approval_item ADD COLUMN payload TEXT"); } catch (RuntimeException alreadyThere) { }
    }

    // ------------------------------------------------------------------ Kosten

    /** Spalte (A–H) eines Talents laut helden.jar. */
    synchronized String column(String file, String talent) throws Exception {
        String c = columns(file, List.of(talent)).get(talent);
        if (c == null) throw new IllegalArgumentException("Steigerungsspalte für " + talent + " unbekannt");
        return c;
    }

    /** Spalten mehrerer Talente in einem Ladevorgang. Unbekannte fehlen in der Antwort. */
    synchronized Map<String, String> columns(String file, Collection<String> talente) throws Exception {
        Map<String, String> out = new HashMap<>();
        ClassLoader l = jar.loader();
        ClassLoader old = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(l);
        try {
            Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
            Object h = ((List<?>) Creation.call(xp, "ladeHelden", heroes.file(file).toFile())).get(0);
            Object hw = l.loadClass("helden.plugin.datenplugin.impl.DatenPluginHeldenWerkzeugImpl").getConstructor(l.loadClass("helden.framework.held.H")).newInstance(h);
            for (String talent : talente) {
                try { out.put(talent, String.valueOf(Creation.call(Creation.call(Creation.call(hw, "getTalent", talent), "getTalent"), "getSteigernKategorie"))); }
                catch (Exception notActive) { }
            }
            return out;
        } finally { Thread.currentThread().setContextClassLoader(old); }
    }

    static int cost(String col, int to, boolean se) {
        int c = COLS.indexOf(col);
        if (c < 0) throw new IllegalArgumentException("Unbekannte Spalte " + col);
        if (se) c = Math.max(0, c - 1);
        // DSA 4.1: Steigerungen im negativen Bereich (bis 0) kosten jeweils so viel wie von 0 auf 1
        if (to < 1) return SKT[c][1];
        if (to >= SKT[c].length) throw new IllegalArgumentException("Höher als " + (SKT[c].length - 1) + " geht nach der Steigerungstabelle nicht");
        return SKT[c][to];
    }

    // ------------------------------------------------------------------ Zustand eines Helden

    Map<String, Object> state(String file) throws Exception {
        Document d = read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0);
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("file", file);
        s.put("name", held.getAttribute("name"));
        s.put("ap", Heroes.num(Heroes.attr(Heroes.first(held, "abenteuerpunkte"), "value")));
        s.put("freieAp", Heroes.num(Heroes.attr(Heroes.first(held, "freieabenteuerpunkte"), "value")));
        Map<String, Integer> eigVal = new HashMap<>();
        List<Map<String, Object>> eig = new ArrayList<>();
        for (Element e : Heroes.all(held, "eigenschaft")) {
            String n = e.getAttribute("name");
            if (!EIG.contains(n)) continue;
            int base = Heroes.num(e.getAttribute("value")), mod = Heroes.num(e.getAttribute("mod")), start = Heroes.num(e.getAttribute("startwert"));
            int max = (int) Math.ceil(start * 1.5) ; // DSA 4.1: höchstens das Anderthalbfache des Startwerts
            eigVal.put(n, base + mod);
            eig.add(new LinkedHashMap<>(Map.of("name", n, "value", base + mod, "base", base, "max", max + mod, "cost", base + 1 <= max ? cost("H", Math.min(base + 1, 31), false) : -1)));
        }
        s.put("eigenschaften", eig);
        List<Map<String, Object>> tal = new ArrayList<>();
        for (Element t : Heroes.all(held, "talent")) {
            if (!t.hasAttribute("value")) continue;
            String n = t.getAttribute("name"), probe = t.getAttribute("probe");
            int v = Heroes.num(t.getAttribute("value"));
            int max = 0;
            for (String k : probe.replaceAll("[()\\s]", "").split("/")) max = Math.max(max, eigVal.getOrDefault(SHORT.getOrDefault(k, ""), 0));
            Map<String, Object> m = new LinkedHashMap<>(Map.of("name", n, "value", v, "probe", probe.trim()));
            if (max > 0) m.put("max", max + 3); // DSA 4.1: höchster Probenwert + 3
            Element kw = kampfwert(held, n);
            if (kw != null) { int[] b = basis(eigVal); int at = Heroes.num(Heroes.attr(Heroes.first(kw, "attacke"), "value")), pa = Heroes.num(Heroes.attr(Heroes.first(kw, "parade"), "value"));
                m.put("kampf", Map.of("at", at, "pa", pa, "atV", at - b[0], "paV", pa - b[1])); }
            tal.add(m);
        }
        Map<String, String> cols = columns(file, tal.stream().map(t -> (String) t.get("name")).toList());
        Set<String> seTargets = new HashSet<>();
        for (var r : db.query("SELECT DISTINCT target FROM se WHERE file=? AND used IS NULL", file)) seTargets.add(String.valueOf(r.get("target")));
        for (Map<String, Object> t : tal) {
            String c = cols.get(t.get("name"));
            int v = (Integer) t.get("value");
            if (c == null) continue;
            if (v + 1 >= SKT[0].length) { t.put("spalte", c); t.put("ende", true); continue; } // Ende der Steigerungstabelle
            t.put("spalte", c);
            t.put("cost", cost(c, v + 1, false));
            if (seTargets.contains(t.get("name"))) t.put("costSe", cost(c, v + 1, true));
        }
        s.put("talente", tal);
        List<Map<String, Object>> se = new ArrayList<>();
        for (var r : db.query("SELECT target, COUNT(*) n FROM se WHERE file=? AND used IS NULL GROUP BY target ORDER BY target", file)) se.add(r);
        s.put("se", se);
        // für die Vormerk-Liste im Browser: Steigerungstabelle und Spalten, damit jeder weitere Schritt sofort einen Preis hat
        s.put("skt", SKT); s.put("cols", COLS);
        s.put("limit", Integer.parseInt(db.get("steigerLimit", "0")));
        s.put("seitAussenden", counts(file));
        s.put("rueck", zuruecknehmbar(file));
        // überholte Anfragen schließen (Wert schon erreicht, z. B. doppelt angefragt)
        for (var it : db.query("SELECT id, payload FROM approval_item WHERE kind='STEIG' AND status='offen' AND payload LIKE ?", "%\"file\":\"" + file.replace("\"", "") + "\"%")) {
            try {
                Map<?, ?> p = App.JSON.readValue(App.str(it.get("payload")), Map.class);
                if (!(p.get("nach") instanceof Number n)) continue;
                String tg = App.str(p.get("target"));
                Integer cur = null;
                if ("eigenschaft".equals(p.get("kind"))) { for (Map<String, Object> e : eig) if (tg.equals(e.get("name"))) cur = (Integer) e.get("base"); }
                else for (Map<String, Object> tt : tal) if (tg.equals(tt.get("name"))) cur = (Integer) tt.get("value");
                if (cur != null && cur >= n.intValue()) db.exec("UPDATE approval_item SET status='überholt', comment=? WHERE id=?", "erledigt: " + tg + " steht schon auf " + cur, it.get("id"));
            } catch (Exception ignored) { }
        }
        s.put("offen", db.query("SELECT i.id, i.text, i.status FROM approval_item i JOIN approval a ON a.id=i.approval WHERE i.kind='STEIG' AND i.payload LIKE ? AND i.status='offen'", "%\"file\":\"" + file.replace("\"", "") + "\"%"));
        return s;
    }

    /** Wie oft jede Fertigkeit seit dem letzten Aussenden gesteigert wurde. */
    Map<String, Integer> counts(String file) {
        var last = db.query("SELECT MAX(sent) s FROM award WHERE file=? AND sent IS NOT NULL", file);
        String since = last.isEmpty() || last.get(0).get("s") == null ? "" : String.valueOf(last.get(0).get("s"));
        Map<String, Integer> m = new HashMap<>();
        for (var r : db.query("SELECT target, COUNT(*) n FROM steig WHERE file=? AND at>=? GROUP BY target", file, since))
            m.put(String.valueOf(r.get("target")), ((Number) r.get("n")).intValue());
        return m;
    }

    // ------------------------------------------------------------------ Steigern

    /** Eine Stufe steigern. force = Meister hat freigegeben (Grenze ignorieren). */
    synchronized Map<String, Object> steigern(String file, String kind, String target, boolean useSe, boolean force, Object account, String seite) throws Exception {
        return steigern(file, kind, target, useSe, force, account, null, seite);
    }

    /** Kampfwerte-Element eines Nahkampftalents (AT/PA), sonst null (Fernkampf und andere Talente). */
    static Element kampfwert(Element held, String talent) {
        for (Element k : Heroes.all(held, "kampfwerte")) if (k.getAttribute("name").equals(talent)) return k;
        return null;
    }

    /** AT-/PA-Basis nach WdS: (MU+GE+KK)/5 bzw. (IN+GE+KK)/5, kaufmännisch gerundet (Werte inkl. Modifikatoren). */
    static int[] basis(Map<String, Integer> e) {
        int mu = e.getOrDefault("Mut", 0), in = e.getOrDefault("Intuition", 0), ge = e.getOrDefault("Gewandtheit", 0), kk = e.getOrDefault("Körperkraft", 0);
        return new int[]{(int) Math.round((mu + ge + kk) / 5.0), (int) Math.round((in + ge + kk) / 5.0)};
    }

    static Map<String, Integer> eigWerte(Element held) {
        Map<String, Integer> m = new HashMap<>();
        for (Element e : Heroes.all(held, "eigenschaft")) m.put(e.getAttribute("name"), Heroes.num(e.getAttribute("value")) + Heroes.num(e.getAttribute("mod")));
        return m;
    }

    /** erwartet = Zielwert laut Anfrage; passt er nicht mehr (Wert schon erreicht), ist die Anfrage überholt. */
    synchronized Map<String, Object> steigern(String file, String kind, String target, boolean useSe, boolean force, Object account, Integer erwartet, String seite) throws Exception {
        Document d = read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0);
        Element el = null;
        String tag = kind.equals("eigenschaft") ? "eigenschaft" : "talent";
        for (Element e : Heroes.all(held, tag)) if (e.getAttribute("name").equals(target) && (!tag.equals("talent") || e.hasAttribute("value"))) el = e;
        if (el == null) throw new IllegalArgumentException(target + " gibt es bei diesem Helden nicht");
        @SuppressWarnings("unchecked") Map<String, Object> st = state(file);
        int von, nach, max;
        String col;
        if (tag.equals("eigenschaft")) {
            if (!EIG.contains(target)) throw new IllegalArgumentException("Nur MU, KL, IN, CH, FF, GE, KO, KK");
            von = Heroes.num(el.getAttribute("value")); nach = von + 1;
            max = (int) Math.ceil(Heroes.num(el.getAttribute("startwert")) * 1.5);
            col = "H";
            if (useSe) throw new IllegalArgumentException("Spezielle Erfahrungen gelten nur für Talente, nicht für Eigenschaften.");
        } else {
            von = Heroes.num(el.getAttribute("value")); nach = von + 1;
            max = ((List<Map<String, Object>>) st.get("talente")).stream().filter(t -> t.get("name").equals(target)).map(t -> (Integer) t.getOrDefault("max", 99)).findFirst().orElse(99);
            col = column(file, target);
        }
        if (erwartet != null && nach != erwartet) throw new IllegalStateException("überholt, " + target + " steht schon auf " + von);
        // Nahkampftalent: der neue Punkt geht auf AT oder PA, Verteilung höchstens 5 auseinander (WdS)
        Element kw = tag.equals("talent") ? kampfwert(held, target) : null;
        if (kw != null) {
            seite = seite == null ? "" : seite.toUpperCase();
            if (!seite.equals("AT") && !seite.equals("PA")) throw new IllegalArgumentException(target + " ist ein Nahkampftalent: Bitte wählen, ob der Punkt auf AT oder PA geht.");
            int[] b = basis(eigWerte(held));
            int atV = Heroes.num(Heroes.attr(Heroes.first(kw, "attacke"), "value")) - b[0], paV = Heroes.num(Heroes.attr(Heroes.first(kw, "parade"), "value")) - b[1];
            int na = atV + (seite.equals("AT") ? 1 : 0), np = paV + (seite.equals("PA") ? 1 : 0);
            if (Math.abs(na - np) > 5)
                throw new IllegalArgumentException(target + ": Auf AT liegen " + atV + ", auf PA " + paV + " Punkte. Mit +1 auf " + seite + " lägen sie " + Math.abs(na - np)
                        + " auseinander, erlaubt sind höchstens 5 (WdS). Den Punkt auf " + (seite.equals("AT") ? "PA" : "AT") + " legen.");
        } else seite = null;
        if (nach > max) throw new IllegalArgumentException(target + " ist schon am Maximum (" + max + ")");
        Long seId = null;
        if (useSe) {
            var r = db.query("SELECT id FROM se WHERE file=? AND target=? AND used IS NULL LIMIT 1", file, target);
            if (r.isEmpty()) throw new IllegalArgumentException("Keine Spezielle Erfahrung für " + target + " vorhanden");
            seId = ((Number) r.get(0).get("id")).longValue();
        }
        int cost = cost(col, nach, useSe);
        int frei = (Integer) st.get("freieAp");
        if (cost > frei) throw new IllegalArgumentException("Zu wenig AP: " + target + " auf " + nach + " kostet " + cost + " AP, frei sind " + frei);

        // dieselbe Fertigkeit schon beim Meister angefragt? Dann keine zweite Anfrage
        if (!force && !db.query("SELECT 1 FROM approval_item WHERE kind='STEIG' AND status='offen' AND payload LIKE ? AND payload LIKE ?",
                "%\"file\":\"" + file + "\"%", "%\"target\":\"" + target + "\"%").isEmpty())
            throw new IllegalStateException(target + " ist schon beim Meister angefragt. Warte auf seine Entscheidung oder zieh die Anfrage zurück.");
        int limit = (Integer) st.get("limit");
        int schon = ((Map<String, Integer>) st.get("seitAussenden")).getOrDefault(target, 0);
        if (!force && limit > 0 && schon >= limit) {
            // Freigabe anfragen statt steigern
            var acc = accounts.get(((Number) account).longValue());
            long aid = db.exec("INSERT INTO approval(hero,player,created,account,file) VALUES(?,?,?,?,?)", st.get("name"), acc.get("name"), App.now(), account, file);
            String text = target + " von " + von + " auf " + nach + (seite != null ? ", +1 " + seite : "") + " (" + (schon + 1) + ". Steigerung seit dem letzten Aussenden, " + cost + " AP" + (useSe ? ", mit SE" : "") + ")";
            Map<String, Object> pl = new HashMap<>(Map.of("file", file, "kind", kind, "target", target, "se", useSe, "account", account, "nach", nach));
            if (seite != null) pl.put("seite", seite);
            String payload = App.JSON.writeValueAsString(pl);
            db.exec("INSERT INTO approval_item(approval,kind,text,status,comment,payload) VALUES(?,?,?,?,?,?)", aid, "STEIG", text, "offen", "", payload);
            mail.notifyMeister("Steigerung braucht Freigabe: " + st.get("name"), acc.get("name") + " möchte steigern: " + text + "\n\nGrenze laut Konfiguration: " + limit + "x.\nFreigeben unter „Freigaben“.");
            return Map.of("pending", true, "text", text);
        }

        el.setAttribute("value", String.valueOf(nach));
        if (kw != null) { Element x = Heroes.first(kw, seite.equals("AT") ? "attacke" : "parade"); x.setAttribute("value", String.valueOf(Heroes.num(x.getAttribute("value")) + 1)); }
        if (tag.equals("eigenschaft") && el.hasAttribute("startwert") && Heroes.num(el.getAttribute("startwert")) > nach) el.setAttribute("startwert", String.valueOf(nach));
        setFreieAp(d, held, frei - cost);
        ereignis(d, held, tag.equals("eigenschaft") ? "EIGENSCHAFTEN" : "TALENT", target + ": " + (tag.equals("eigenschaft") ? nach + Heroes.num(el.getAttribute("mod")) : nach),
                von, nach, cost + " AP" + (useSe ? " (Spezielle Erfahrung)" : "") + (seite != null ? ", +1 " + seite : ""));
        write(file, d);
        if (seId != null) db.exec("UPDATE se SET used=? WHERE id=?", App.now(), seId);
        db.exec("INSERT INTO steig(file,kind,target,von,nach,cost,se,at,seite) VALUES(?,?,?,?,?,?,?,?,?)", file, kind, target, von, nach, cost, useSe ? 1 : 0, App.now(), seite);
        return Map.of("ok", true, "cost", cost);
    }

    /** Letzte Steigerung einer Fertigkeit seit dem letzten Aussenden zurücknehmen (AP und ggf. SE gibt es zurück). */
    synchronized Map<String, Object> rueckgaengig(String file, String target) throws Exception {
        var last = db.query("SELECT MAX(sent) s FROM award WHERE file=? AND sent IS NOT NULL", file);
        String since = last.isEmpty() || last.get(0).get("s") == null ? "" : String.valueOf(last.get(0).get("s"));
        var r = db.query("SELECT * FROM steig WHERE file=? AND target=? AND at>=? ORDER BY id DESC LIMIT 1", file, target, since);
        if (r.isEmpty()) throw new IllegalStateException(target + " wurde seit dem letzten Aussenden nicht gesteigert, da gibt es nichts zurückzunehmen.");
        var s = r.get(0);
        int von = ((Number) s.get("von")).intValue(), nach = ((Number) s.get("nach")).intValue(), cost = ((Number) s.get("cost")).intValue();
        Document d = read(file);
        Element held = (Element) d.getElementsByTagName("held").item(0), el = null;
        String tag = "eigenschaft".equals(s.get("kind")) ? "eigenschaft" : "talent";
        for (Element e : Heroes.all(held, tag)) if (e.getAttribute("name").equals(target) && (!tag.equals("talent") || e.hasAttribute("value"))) el = e;
        if (el == null || Heroes.num(el.getAttribute("value")) != nach)
            throw new IllegalStateException(target + " hat sich inzwischen geändert (z. B. vom Meister), Zurücknehmen geht hier nicht mehr.");
        el.setAttribute("value", String.valueOf(von));
        Element kwz = s.get("seite") != null ? kampfwert(held, target) : null;
        if (kwz != null) { Element x = Heroes.first(kwz, "AT".equals(s.get("seite")) ? "attacke" : "parade"); x.setAttribute("value", String.valueOf(Heroes.num(x.getAttribute("value")) - 1)); }
        int frei = Heroes.num(Heroes.attr(Heroes.first(held, "freieabenteuerpunkte"), "value"));
        setFreieAp(d, held, frei + cost);
        ereignis(d, held, tag.equals("eigenschaft") ? "EIGENSCHAFTEN" : "TALENT", target + ": zurückgenommen", nach, von, "-" + cost + " AP (Rücknahme)");
        write(file, d);
        if (((Number) s.get("se")).intValue() == 1)
            db.exec("UPDATE se SET used=NULL WHERE id=(SELECT id FROM se WHERE file=? AND target=? AND used IS NOT NULL ORDER BY used DESC LIMIT 1)", file, target);
        db.exec("DELETE FROM steig WHERE id=?", s.get("id"));
        return Map.of("ok", true, "cost", cost);
    }

    /** Was sich seit dem letzten Aussenden zurücknehmen lässt: Fertigkeit -> AP, die es zurückgibt. */
    Map<String, Integer> zuruecknehmbar(String file) {
        var last = db.query("SELECT MAX(sent) s FROM award WHERE file=? AND sent IS NOT NULL", file);
        String since = last.isEmpty() || last.get(0).get("s") == null ? "" : String.valueOf(last.get(0).get("s"));
        Map<String, Integer> m = new HashMap<>();
        for (var r : db.query("SELECT target, cost FROM steig WHERE file=? AND at>=? ORDER BY id", file, since))
            m.put(String.valueOf(r.get("target")), ((Number) r.get("cost")).intValue());
        return m;
    }

    // ------------------------------------------------------------------ Aussenden

    synchronized List<String> aussenden() throws Exception { return aussenden(null); }

    /** only = nur diese Vormerkung (Sonder-AP für einen einzelnen Helden), sonst alle offenen. */
    synchronized List<String> aussenden(Long only) throws Exception {
        List<String> done = new ArrayList<>();
        String now = App.now();
        for (var a : only == null ? db.query("SELECT * FROM award WHERE sent IS NULL ORDER BY id") : db.query("SELECT * FROM award WHERE sent IS NULL AND id=?", only)) {
            String file = String.valueOf(a.get("file"));
            int ap = ((Number) a.get("ap")).intValue();
            List<?> se = App.JSON.readValue(String.valueOf(a.get("se")), List.class);
            Document d = read(file);
            Element held = (Element) d.getElementsByTagName("held").item(0);
            if (ap != 0) {
                Element apE = Heroes.first(held, "abenteuerpunkte");
                if (apE == null) { apE = d.createElement("abenteuerpunkte"); held.appendChild(apE); }
                int alt = Heroes.num(apE.getAttribute("value"));
                apE.setAttribute("value", String.valueOf(alt + ap));
                setFreieAp(d, held, Heroes.num(Heroes.attr(Heroes.first(held, "freieabenteuerpunkte"), "value")) + ap);
                ereignis(d, held, "AP", App.str(a.get("note")).isEmpty() ? "Abenteuerpunkte" : App.str(a.get("note")), alt, alt + ap, ap + " AP");
                write(file, d);
            }
            Map<String, Integer> geld = geld(a.get("geld"));
            if (!geld.isEmpty()) { geldGutschreiben(d, held, geld); write(file, d); }
            String vertraute = begleiter == null || ap <= 0 ? "" : begleiter.vertrautenAp(file, ap, App.str(a.get("note")));
            for (Object t : se) db.exec("INSERT INTO se(file,target,granted) VALUES(?,?,?)", file, App.str(t), now);
            db.exec("UPDATE award SET sent=? WHERE id=?", now, a.get("id"));
            String who = accounts.email(db.query("SELECT account FROM hero WHERE file=?", file).stream().findFirst().map(r -> r.get("account")).orElse(null));
            List<String> teile = new ArrayList<>();
            if (ap != 0) teile.add(ap + " AP");
            if (!se.isEmpty()) teile.add("Spezielle Erfahrungen in " + String.join(", ", se.stream().map(String::valueOf).toList()));
            if (!geld.isEmpty()) teile.add(geldText(geld));
            String was = teile.size() <= 1 ? String.join("", teile) : String.join(", ", teile.subList(0, teile.size() - 1)) + " und " + teile.get(teile.size() - 1);
            mail.notify(who, (ap != 0 ? "Neue Abenteuerpunkte für " : "Belohnung für ") + held.getAttribute("name"),
                    "Der Meister hat " + held.getAttribute("name") + " " + was + " gegeben."
                            + (vertraute.isEmpty() ? "" : "\n" + vertraute + ".")
                            + (ap != 0 || !se.isEmpty() ? "\n\nSteigern kannst du unter „Meine Helden“." : "") + (geld.isEmpty() ? "" : "\nDas Geld steht schon in der Geldbörse des Helden."));
            done.add(held.getAttribute("name") + ": " + String.join(", ", teile) + (vertraute.isEmpty() ? "" : " (" + vertraute + ")"));
        }
        return done;
    }

    // ------------------------------------------------------------------ Geld (Mittelreich: 1 Dukat = 10 Silbertaler = 100 Heller = 1000 Kreuzer)

    static final List<String> MUENZEN = List.of("Dukat", "Silbertaler", "Heller", "Kreuzer");
    private static final Map<String, String[]> MEHRZAHL = Map.of("Dukat", new String[]{"Dukat", "Dukaten"}, "Silbertaler", new String[]{"Silbertaler", "Silbertaler"},
            "Heller", new String[]{"Heller", "Heller"}, "Kreuzer", new String[]{"Kreuzer", "Kreuzer"});

    /** Geld aus der Vormerkung (JSON) bzw. aus der Anfrage; nur positive ganze Zahlen der vier Münzen. */
    static Map<String, Integer> geld(Object o) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Map<?, ?> m;
        try { m = o instanceof Map<?, ?> x ? x : o == null || App.str(o).isEmpty() ? Map.of() : App.JSON.readValue(App.str(o), Map.class); }
        catch (Exception e) { return out; }
        for (String k : MUENZEN) {
            int n = m.get(k) instanceof Number z ? z.intValue() : 0;
            if (n < 0 || n > 1_000_000) throw new IllegalArgumentException(k + ": bitte eine ganze Zahl zwischen 0 und 1000000.");
            if (n > 0) out.put(k, n);
        }
        return out;
    }

    static String geldText(Map<String, Integer> g) {
        List<String> t = new ArrayList<>();
        g.forEach((k, n) -> t.add(n + " " + MEHRZAHL.get(k)[n == 1 ? 0 : 1]));
        return String.join(", ", t);
    }

    /** Münzen in die Geldbörse (<geldboerse><muenze anzahl name waehrung="Mittelreich"/>), wie die Helden-Software sie speichert. */
    private static void geldGutschreiben(Document d, Element held, Map<String, Integer> g) {
        Element boerse = Heroes.first(held, "geldboerse");
        if (boerse == null) { boerse = d.createElement("geldboerse"); held.appendChild(boerse); }
        for (var en : g.entrySet()) {
            Element mz = null;
            var nl = boerse.getElementsByTagName("muenze");
            for (int i = 0; i < nl.getLength(); i++) {
                Element e = (Element) nl.item(i);
                if (en.getKey().equals(e.getAttribute("name")) && "Mittelreich".equals(e.getAttribute("waehrung"))) mz = e;
            }
            if (mz == null) { mz = d.createElement("muenze"); mz.setAttribute("name", en.getKey()); mz.setAttribute("waehrung", "Mittelreich"); mz.setAttribute("anzahl", "0"); boerse.appendChild(mz); }
            mz.setAttribute("anzahl", String.valueOf(Heroes.num(mz.getAttribute("anzahl")) + en.getValue()));
        }
    }

    // ------------------------------------------------------------------ XML

    Document read(String file) throws Exception {
        var f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f.newDocumentBuilder().parse(heroes.file(file).toFile());
    }

    /** Schreibt atomar und lässt die helden.jar die Datei probehalber laden; scheitert das, bleibt die alte Datei. */
    void write(String file, Document d) throws Exception {
        Path p = heroes.file(file), tmp = p.resolveSibling(p.getFileName() + ".neu");
        var t = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        try (var out = Files.newOutputStream(tmp)) { t.transform(new javax.xml.transform.dom.DOMSource(d), new javax.xml.transform.stream.StreamResult(out)); }
        try { probe(tmp); }
        catch (Exception e) { Files.deleteIfExists(tmp); throw new IllegalStateException("Änderung verworfen: " + e.getMessage()); }
        Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Lässt die helden.jar die Datei laden. Wirft mit der Meldung der Jar (z. B. „Alte Version! Kein Import möglich!“). */
    void probe(Path p) throws Exception {
        synchronized (jar) {
            ClassLoader old = Thread.currentThread().getContextClassLoader();
            try {
                ClassLoader l = jar.loader();
                Thread.currentThread().setContextClassLoader(l);
                Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
                if (((List<?>) Creation.call(xp, "ladeHelden", p.toFile())).isEmpty()) throw new IllegalStateException("helden.jar findet keinen Helden in der Datei");
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new IllegalStateException(e.getCause() == null ? e.toString() : String.valueOf(e.getCause().getMessage()));
            } finally { Thread.currentThread().setContextClassLoader(old); }
        }
    }

    static void setFreieAp(Document d, Element held, int v) {
        Element f = Heroes.first(held, "freieabenteuerpunkte");
        if (f == null) { f = d.createElement("freieabenteuerpunkte"); held.appendChild(f); }
        f.setAttribute("value", String.valueOf(v));
    }

    /** Ereignis wie die Helden-Software es schreibt (Protokoll im Helden). */
    static void ereignis(Document d, Element held, String text, String obj, int alt, int neu, String kommentar) {
        Element list = Heroes.first(held, "ereignisse");
        if (list == null) { list = d.createElement("ereignisse"); held.appendChild(list); }
        Element e = d.createElement("ereignis");
        e.setAttribute("Alt", String.valueOf(alt));
        e.setAttribute("Neu", String.valueOf(neu));
        e.setAttribute("kommentar", kommentar);
        e.setAttribute("obj", obj);
        e.setAttribute("text", text);
        e.setAttribute("time", String.valueOf(System.currentTimeMillis()));
        e.setAttribute("version", "Heldenhort");
        list.appendChild(e);
    }

    // ------------------------------------------------------------------ Routen

    public void routes(Javalin m, Javalin s) {
        // Meister: vormerken, ansehen, löschen, aussenden
        m.get("/api/awards", ctx -> ctx.json(db.query("SELECT a.*, h.player FROM award a LEFT JOIN hero h ON h.file=a.file WHERE a.sent IS NULL ORDER BY a.id")));
        m.post("/api/awards", ctx -> {
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            List<?> list = (List<?>) b.get("awards");
            if (list == null || list.isEmpty()) throw new IllegalArgumentException("Es ist nichts eingetragen: AP, Geld oder eine Spezielle Erfahrung angeben.");
            int eingetragen = 0;
            for (Object o : list) {
                Map<?, ?> a = (Map<?, ?>) o;
                String file = App.str(a.get("file"));
                heroes.file(file);
                int ap = a.get("ap") instanceof Number n ? n.intValue() : 0;
                if (ap < 0 || ap > 100000) throw new IllegalArgumentException("AP bitte als ganze Zahl zwischen 0 und 100000 eintragen.");
                List<?> se = a.get("se") instanceof List<?> l ? l : List.of();
                Map<String, Integer> geld = geld(a.get("geld"));
                if (ap == 0 && se.isEmpty() && geld.isEmpty()) continue;
                db.exec("INSERT INTO award(file,ap,se,note,created,geld) VALUES(?,?,?,?,?,?)", file, ap, App.JSON.writeValueAsString(se), App.str(b.get("note")), App.now(),
                        geld.isEmpty() ? null : App.JSON.writeValueAsString(geld));
                eingetragen++;
            }
            if (eingetragen == 0) throw new IllegalArgumentException("Bei keinem Helden ist etwas eingetragen: AP, Geld oder eine Spezielle Erfahrung angeben.");
            ctx.json(Map.of("ok", true));
        });
        m.delete("/api/awards/{id}", ctx -> { db.exec("DELETE FROM award WHERE id=? AND sent IS NULL", ctx.pathParam("id")); ctx.json(Map.of("ok", true)); });
        m.post("/api/awards/send", ctx -> ctx.json(Map.of("done", aussenden())));
        // Sonder-AP: ein Held, sofort, ohne Session (z. B. handschriftlichen Helden nachgebaut)
        m.post("/api/heroes/{file}/ap", ctx -> {
            String file = ctx.pathParam("file");
            heroes.file(file);
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            int ap = b.get("ap") instanceof Number n ? n.intValue() : 0;
            if (ap <= 0 || ap > 100000) throw new IllegalArgumentException("AP bitte als positive Zahl");
            String note = App.str(b.get("note"));
            long id = db.exec("INSERT INTO award(file,ap,se,note,created) VALUES(?,?,?,?,?)", file, ap, "[]", note.isEmpty() ? "Sonder-AP vom Meister" : note, App.now());
            ctx.json(Map.of("done", aussenden(id)));
        });
        m.get("/api/advance/{file}", ctx -> ctx.json(state(ctx.pathParam("file"))));

        // Spieler: eigener Held
        s.get("/api/myheroes/{file}/advance", ctx -> ctx.json(state(own(ctx.pathParam("file"), ctx))));
        s.post("/api/myheroes/{file}/rueckgaengig", ctx -> {
            String file = own(ctx.pathParam("file"), ctx);
            ctx.json(rueckgaengig(file, App.str(ctx.bodyAsClass(Map.class).get("target"))));
        });
        // Vorgemerkte Steigerungen gesammelt ausführen (erst nach Bestätigung durch den Spieler)
        s.post("/api/myheroes/{file}/steigern-paket", ctx -> {
            String file = own(ctx.pathParam("file"), ctx);
            if (!"übernommen".equals(db.query("SELECT status FROM hero WHERE file=?", file).get(0).get("status")))
                throw new IllegalStateException("Steigern geht erst, wenn der Meister den Helden übernommen hat.");
            List<?> schritte = ctx.bodyAsClass(Map.class).get("schritte") instanceof List<?> l ? l : List.of();
            List<String> ok = new ArrayList<>(), anfragen = new ArrayList<>(), fehler = new ArrayList<>();
            int ap = 0;
            for (Object o : schritte) {
                Map<?, ?> sp = (Map<?, ?>) o;
                String kind = App.str(sp.get("kind")), target = App.str(sp.get("target"));
                int n = sp.get("n") instanceof Number x ? Math.min(x.intValue(), 30) : 0;
                if (!List.of("talent", "eigenschaft").contains(kind)) continue;
                int atRest = sp.get("at") instanceof Number x ? Math.max(0, Math.min(n, x.intValue())) : -1, paRest = atRest < 0 ? -1 : n - atRest;
                for (int i = 0; i < n; i++) {
                    boolean se = kind.equals("talent") && !db.query("SELECT 1 FROM se WHERE file=? AND target=? AND used IS NULL", file, target).isEmpty();
                    String seite = null;
                    if (atRest >= 0) {
                        Element h = (Element) read(file).getElementsByTagName("held").item(0), kw = kampfwert(h, target);
                        if (kw != null) {
                            int[] b = basis(eigWerte(h));
                            int atV = Heroes.num(Heroes.attr(Heroes.first(kw, "attacke"), "value")) - b[0], paV = Heroes.num(Heroes.attr(Heroes.first(kw, "parade"), "value")) - b[1];
                            seite = atRest == 0 ? "PA" : paRest == 0 ? "AT" : atV <= paV ? "AT" : "PA";
                            if (seite.equals("AT")) atRest--; else paRest--;
                        }
                    }
                    try {
                        Map<String, Object> res = steigern(file, kind, target, se, false, accounts.current(ctx).get("id"), seite);
                        if (Boolean.TRUE.equals(res.get("pending"))) { anfragen.add(App.str(res.get("text"))); break; }
                        ap += ((Number) res.get("cost")).intValue();
                        ok.add(target + (se ? " (mit SE)" : ""));
                    } catch (Exception e) { fehler.add(target + ": " + e.getMessage()); break; }
                }
            }
            ctx.json(Map.of("ok", ok, "anfragen", anfragen, "fehler", fehler, "ap", ap));
        });
        s.post("/api/myheroes/{file}/steigern", ctx -> {
            String file = own(ctx.pathParam("file"), ctx);
            if (!"übernommen".equals(db.query("SELECT status FROM hero WHERE file=?", file).get(0).get("status")))
                throw new IllegalStateException("Steigern geht erst, wenn der Meister den Helden übernommen hat");
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            String kind = App.str(b.get("kind"));
            if (!List.of("talent", "eigenschaft").contains(kind)) throw new IllegalArgumentException("Unbekannte Art der Steigerung. Bitte Seite neu laden.");
            ctx.json(steigern(file, kind, App.str(b.get("target")), Boolean.TRUE.equals(b.get("se")), false, accounts.current(ctx).get("id"), b.get("seite") == null ? null : App.str(b.get("seite"))));
        });
    }

    /** Wird bei Freigabe einer Steigerung aufgerufen. */
    String approved(String payload, String text) {
        try {
            Map<?, ?> p = App.JSON.readValue(payload, Map.class);
            Integer nach = p.get("nach") instanceof Number n ? n.intValue() : null;
            if (nach == null) { var m = java.util.regex.Pattern.compile(" auf (-?\\d+)").matcher(text == null ? "" : text); if (m.find()) nach = Integer.parseInt(m.group(1)); } // ältere Anfragen
            var r = steigern(App.str(p.get("file")), App.str(p.get("kind")), App.str(p.get("target")), Boolean.TRUE.equals(p.get("se")), true, p.get("account"), nach, p.get("seite") == null ? null : App.str(p.get("seite")));
            return "ausgeführt (" + r.get("cost") + " AP)";
        } catch (Exception e) { return "nicht ausgeführt: " + e.getMessage(); }
    }

    String own(String file, io.javalin.http.Context ctx) {
        Object me = accounts.current(ctx).get("id");
        var r = db.query("SELECT file FROM hero WHERE file=? AND account=?", file, me);
        if (r.isEmpty()) throw new NotFoundResponse("Dieser Held wurde gelöscht oder gehört nicht mehr zu deinem Konto.");
        heroes.file(file);
        return file;
    }

    static String utf8(byte[] b) { return new String(b, StandardCharsets.UTF_8); }
}
