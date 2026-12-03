package heldenhort;

import io.javalin.Javalin;
import io.javalin.http.NotFoundResponse;
import java.util.*;

/** Vorbereitete Encounter: Gegnerliste samt Initiative, wird in der Session in die Reihenfolge geladen. */
public final class Encounter {
    private final Db db;

    public Encounter(Db db) {
        this.db = db;
        db.exec("CREATE TABLE IF NOT EXISTS encounter(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, notiz TEXT, gegner TEXT, updated TEXT)");
    }

    private Map<String, Object> eins(String id) throws Exception {
        var r = db.query("SELECT * FROM encounter WHERE id=?", Long.parseLong(id));
        if (r.isEmpty()) throw new NotFoundResponse("Diesen Encounter gibt es nicht mehr.");
        return lesen(r.get(0));
    }

    private static Map<String, Object> lesen(Map<String, Object> r) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>(r);
        m.put("gegner", App.JSON.readValue(App.str(r.get("gegner")).isEmpty() ? "[]" : App.str(r.get("gegner")), List.class));
        return m;
    }

    private static String name(Object o) {
        String n = App.str(o);
        if (n.isEmpty()) throw new IllegalArgumentException("Der Encounter braucht einen Namen.");
        return n.length() > 120 ? n.substring(0, 120) : n;
    }

    public void routes(Javalin m) {
        m.get("/api/encounter", ctx -> {
            List<Map<String, Object>> out = new ArrayList<>();
            for (var r : db.query("SELECT * FROM encounter ORDER BY name COLLATE NOCASE")) out.add(lesen(r));
            ctx.json(out);
        });
        m.post("/api/encounter", ctx -> {
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            List<?> g = b.get("gegner") instanceof List<?> l ? l : List.of();
            ctx.json(eins(String.valueOf(db.exec("INSERT INTO encounter(name,notiz,gegner,updated) VALUES(?,?,?,?)", name(b.get("name")), App.str(b.get("notiz")), App.JSON.writeValueAsString(g), App.now()))));
        });
        m.put("/api/encounter/{id}", ctx -> {
            eins(ctx.pathParam("id"));
            Map<?, ?> b = ctx.bodyAsClass(Map.class);
            if (!(b.get("gegner") instanceof List<?> g) || g.size() > 150) throw new IllegalArgumentException("Gegnerliste fehlt oder ist zu lang (höchstens 150).");
            db.exec("UPDATE encounter SET name=?, notiz=?, gegner=?, updated=? WHERE id=?", name(b.get("name")), App.str(b.get("notiz")), App.JSON.writeValueAsString(g), App.now(), Long.parseLong(ctx.pathParam("id")));
            ctx.json(Map.of("ok", true));
        });
        m.delete("/api/encounter/{id}", ctx -> { db.exec("DELETE FROM encounter WHERE id=?", Long.parseLong(ctx.pathParam("id"))); ctx.json(Map.of("ok", true)); });
    }
}
