package heldenhort;

import io.javalin.Javalin;
import io.javalin.http.UnauthorizedResponse;
import io.javalin.websocket.WsContext;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Prototyp: Erschaffungsdialog der helden.jar als Fernbild. Der Root-Helfer (erschaffer.sh) startet je Konto X-Server und Dialog
 * unter einem eigenen Benutzer; hier werden nur Befehle geschickt, der VNC-Socket an den Browser gereicht und fertige Helden abgeholt.
 */
public final class Fernbild {
    private static final Path LAUF = Path.of(System.getenv().getOrDefault("ERSCHAFFER_DIR", "/run/heldenhort"));
    private static final int MAX = 5, LEERLAUF_MIN = 30;

    /** Fertige Helden-XML eines Kontos übernehmen, liefert den Namen. */
    public interface Annahme { String nimm(Map<String, Object> konto, byte[] xml) throws Exception; }

    private final Accounts accounts;
    private final Annahme annahme;
    private final Map<Long, SocketChannel> offen = new ConcurrentHashMap<>();
    private final Map<Long, Long> zuletzt = new ConcurrentHashMap<>();
    private final Map<WsContext, SocketChannel> kanal = new ConcurrentHashMap<>();

    public Fernbild(Accounts accounts, Annahme annahme) { this.accounts = accounts; this.annahme = annahme; }

    /** Wann diese heldenhort.jar gebaut wurde (zeigt, ob ein Update angekommen ist). */
    static String stand() {
        try {
            Path p = Path.of(Fernbild.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(Files.getLastModifiedTime(p).toInstant().atZone(java.time.ZoneId.systemDefault()));
        } catch (Exception e) { return "unbekannt"; }
    }

    /** null = geht, sonst was genau fehlt. */
    static String grund() {
        if (!Files.isDirectory(Path.of("/usr/share/novnc/core"))) return "Dieses Programm läuft nicht im aktuellen Docker-Image (noVNC fehlt).";
        if ("1".equals(System.getenv("OHNE_ROOT"))) return "Der Container startet nicht als root: In den Unraid-Einstellungen bei „Extra Parameters“ das --user entfernen (PUID/PGID erledigen das).";
        if (!Files.exists(LAUF.resolve("cmd"))) return "Der Hilfsdienst erschaffer.sh läuft nicht. Der Grund steht im Docker-Log.";
        if (!Files.exists(Path.of(System.getenv().getOrDefault("DATA_DIR", "/data"), "jar", "helden.jar"))) return "Es liegt keine helden.jar im Ordner jar.";
        return null;
    }

    private static Path ordner(long id) { return Path.of(System.getenv().getOrDefault("DATA_DIR", "/data"), "erschaffer", String.valueOf(id)); }
    private static Path socket(long id) { return LAUF.resolve(String.valueOf(id)).resolve("vnc"); }

    private static synchronized void befehl(String s) throws Exception { Files.writeString(LAUF.resolve("cmd"), s + "\n", StandardOpenOption.WRITE); }

    private long id(io.javalin.http.Context ctx) {
        var a = accounts.current(ctx);
        if (a == null) throw new UnauthorizedResponse("Du bist nicht (mehr) angemeldet. Bitte neu anmelden.");
        return ((Number) a.get("id")).longValue();
    }

    private boolean laeuft(long id) { return Files.exists(socket(id)); }

    public void routes(Javalin s) {
        Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "erschaffer"); t.setDaemon(true); return t; }).scheduleAtFixedRate(() -> {
            for (var e : zuletzt.entrySet()) if (!offen.containsKey(e.getKey()) && System.currentTimeMillis() - e.getValue() > LEERLAUF_MIN * 60_000L)
                try { befehl("stop " + e.getKey()); zuletzt.remove(e.getKey()); } catch (Exception x) { System.err.println("Erschaffer beenden: " + x); }
        }, 1, 1, TimeUnit.MINUTES);

        s.get("/api/erschaffer", ctx -> {
            long id = id(ctx);
            String grund = grund();
            if (grund != null) { ctx.json(Map.of("da", false, "grund", grund)); return; }
            Map<String, Object> o = new LinkedHashMap<>(Map.of("da", true, "laeuft", laeuft(id), "entwurf", Files.exists(ordner(id).resolve("entwurf.xml"))));
            synchronized (this) {
                Path f = ordner(id).resolve("fertig.xml");
                if (Files.exists(f)) {
                    if (Files.size(f) > 5_000_000) throw new IllegalStateException("Der fertige Held ist unerwartet groß (über 5 MB). Bitte dem Meister sagen.");
                    o.put("fertig", annahme.nimm(accounts.current(ctx), Files.readAllBytes(f)));
                    Files.move(f, f.resolveSibling("abgeholt.xml"), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            ctx.json(o);
        });
        s.post("/api/erschaffer/start", ctx -> {
            long id = id(ctx);
            if (grund() != null) throw new IllegalStateException(grund());
            if (!laeuft(id)) {
                int n = 0;
                try (var d = Files.newDirectoryStream(LAUF)) { for (Path p : d) if (Files.exists(p.resolve("vnc"))) n++; }
                if (n >= MAX) throw new IllegalStateException("Gerade sind schon " + MAX + " Heldenerstellungen offen. Bitte später noch einmal versuchen.");
                befehl("start " + id);
                for (int i = 0; i < 100 && !laeuft(id); i++) Thread.sleep(100);
                if (!laeuft(id)) throw new IllegalStateException("Die Helden-Software startet nicht. Details stehen im Docker-Log.");
            }
            zuletzt.put(id, System.currentTimeMillis());
            ctx.json(Map.of("ok", true));
        });
        s.post("/api/erschaffer/stop", ctx -> { befehl("stop " + id(ctx)); ctx.json(Map.of("ok", true)); });
        s.post("/api/erschaffer/neu", ctx -> { // Zwischenstand verwerfen
            long id = id(ctx);
            befehl("stop " + id);
            for (int i = 0; i < 100 && laeuft(id); i++) Thread.sleep(100);
            Path e = ordner(id).resolve("entwurf.xml");
            if (Files.exists(e)) Files.move(e, e.resolveSibling("entwurf-alt.xml"), StandardCopyOption.REPLACE_EXISTING);
            ctx.json(Map.of("ok", true));
        });
        s.wsBeforeUpgrade("/api/erschaffer/ws", ctx -> {
            id(ctx);
            String o = ctx.header("Origin");
            String h = ctx.header("X-Forwarded-Host") != null ? ctx.header("X-Forwarded-Host") : ctx.header("Host");
            if (o != null && !URI.create(o).getAuthority().equals(h)) throw new UnauthorizedResponse("Fremde Herkunft");
        });
        s.ws("/api/erschaffer/ws", ws -> {
            ws.onConnect(ctx -> {
                long id = id(ctx.getUpgradeCtx$javalin());
                ctx.enableAutomaticPings(15, TimeUnit.SECONDS);
                SocketChannel c = SocketChannel.open(UnixDomainSocketAddress.of(socket(id)));
                SocketChannel alt = offen.put(id, c); // nur ein Fenster je Konto
                if (alt != null) alt.close();
                kanal.put(ctx, c);
                Thread t = new Thread(() -> {
                    ByteBuffer b = ByteBuffer.allocate(32768);
                    try { while (c.read(b) >= 0) { b.flip(); byte[] x = new byte[b.remaining()]; b.get(x); b.clear(); ctx.send(ByteBuffer.wrap(x)); } }
                    catch (Exception ignored) { }
                    try { ctx.closeSession(); } catch (Exception ignored) { }
                    offen.remove(id, c);
                    zuletzt.put(id, System.currentTimeMillis());
                }, "erschaffer-" + id);
                t.setDaemon(true);
                t.start();
            });
            ws.onBinaryMessage(ctx -> {
                SocketChannel c = kanal.get(ctx);
                if (c == null) return;
                ByteBuffer b = ByteBuffer.wrap(ctx.data(), ctx.offset(), ctx.length());
                synchronized (c) { while (b.hasRemaining()) c.write(b); }
            });
            ws.onClose(ctx -> { SocketChannel c = kanal.remove(ctx); if (c != null) c.close(); });
            ws.onError(ctx -> { SocketChannel c = kanal.remove(ctx); if (c != null) try { c.close(); } catch (Exception ignored) { } });
        });
    }
}
