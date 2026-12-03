package heldenhort;

import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;

/** Backgroundstory und Zusatzinfos als hochgeladenes PDF (zusätzlich zum Text im Editor). Liegt neben den Helden in .texte/. */
public final class Anlagen {
    static final List<String> ARTEN = List.of("bg", "extra");
    private static final long MAX = 20_000_000;
    private final Heroes heroes;
    private final Db db;
    private final Accounts accounts;
    private final Advance advance;
    private final Mail mail;

    public Anlagen(Heroes heroes, Db db, Accounts accounts, Advance advance, Mail mail) {
        this.heroes = heroes; this.db = db; this.accounts = accounts; this.advance = advance; this.mail = mail;
    }

    /** key = Heldendatei (ohne .xml) oder „draft-<id>“. */
    static Path pfad(Heroes heroes, String key, String art) {
        if (!ARTEN.contains(art)) throw new NotFoundResponse("Diese Anlage gibt es nicht.");
        return heroes.dir().resolve(".texte").resolve(key.replaceAll("\\.xml$", "") + "_" + art + ".pdf");
    }

    static List<Path> vorhanden(Heroes heroes, String file) {
        List<Path> out = new ArrayList<>();
        for (String a : ARTEN) { Path p = pfad(heroes, file, a); if (Files.exists(p)) out.add(p); }
        return out;
    }

    /** Entwurf wurde zum Helden: Anlagen umbenennen. */
    static void uebernehmen(Heroes heroes, Object draft, String file) throws Exception {
        for (String a : ARTEN) {
            Path p = pfad(heroes, "draft-" + draft, a);
            if (Files.exists(p)) Files.move(p, pfad(heroes, file, a), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void loeschen(Heroes heroes, String key) throws Exception { for (String a : ARTEN) Files.deleteIfExists(pfad(heroes, key, a)); }

    /** Hängt die hochgeladenen PDFs hinten an (pdf darf null sein, dann nur die Anlagen). */
    static byte[] anhaengen(byte[] pdf, List<Path> anlagen) throws Exception {
        if (anlagen.isEmpty()) return pdf;
        try (PDDocument doc = pdf == null ? new PDDocument() : PDDocument.load(pdf)) {
            PDFMergerUtility mu = new PDFMergerUtility();
            for (Path p : anlagen) try (PDDocument x = PDDocument.load(p.toFile())) { mu.appendDocument(doc, x); }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private void zeigen(Context ctx, String key) throws Exception {
        String art = ctx.pathParam("art");
        Path p = pfad(heroes, key, art);
        if ("1".equals(ctx.queryParam("info"))) {
            if (!Files.exists(p)) { ctx.json(Map.of("da", false)); return; }
            int seiten;
            try (PDDocument d = PDDocument.load(p.toFile())) { seiten = d.getNumberOfPages(); }
            ctx.json(Map.of("da", true, "seiten", seiten, "kb", Math.max(1, Files.size(p) / 1024)));
            return;
        }
        if (!Files.exists(p)) throw new NotFoundResponse("Hier ist noch kein PDF hochgeladen.");
        ctx.header("Cache-Control", "no-cache");
        ctx.header("X-Content-Type-Options", "nosniff");
        ctx.header("Content-Disposition", "inline; filename=\"" + p.getFileName() + "\"");
        ctx.contentType("application/pdf").result(Files.readAllBytes(p));
    }

    /** true = war vorher noch keins da. */
    private boolean hoch(Context ctx, String key) throws Exception {
        Path p = pfad(heroes, key, ctx.pathParam("art"));
        var f = ctx.uploadedFile("pdf");
        if (f == null) throw new IllegalArgumentException("Es wurde keine Datei mitgeschickt. Bitte ein PDF auswählen.");
        if (f.size() > MAX) throw new IllegalArgumentException("Das PDF ist größer als 20 MB. Bitte ein kleineres nehmen.");
        byte[] b;
        try (var in = f.content()) { b = in.readAllBytes(); }
        try (PDDocument d = PDDocument.load(b)) {
            if (d.isEncrypted()) throw new IllegalArgumentException("Das PDF ist geschützt (Passwort oder Bearbeitungssperre). Bitte ohne Schutz speichern und noch einmal hochladen.");
            if (d.getNumberOfPages() > 100) throw new IllegalArgumentException("Das PDF hat " + d.getNumberOfPages() + " Seiten, erlaubt sind 100.");
        } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
            throw new IllegalArgumentException("Das PDF ist mit einem Passwort geschützt. Bitte ohne Passwort speichern und noch einmal hochladen.");
        } catch (java.io.IOException e) { throw new IllegalArgumentException("„" + f.filename() + "“ ist kein lesbares PDF."); }
        boolean neu = !Files.exists(p);
        Files.createDirectories(p.getParent());
        Path tmp = Files.createTempFile(p.getParent(), "up", ".tmp");
        Files.write(tmp, b);
        Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        ctx.json(Map.of("ok", true));
        return neu;
    }

    private String entwurf(Context ctx) { return "draft-" + App.draft(db, accounts, ctx).get("id"); }

    public void routes(Javalin m, Javalin s) {
        m.get("/api/heroes/{file}/textpdf/{art}", ctx -> zeigen(ctx, heroes.file(ctx.pathParam("file")).getFileName().toString()));
        m.post("/api/heroes/{file}/textpdf/{art}", ctx -> hoch(ctx, heroes.file(ctx.pathParam("file")).getFileName().toString()));
        m.delete("/api/heroes/{file}/textpdf/{art}", ctx -> { Files.deleteIfExists(pfad(heroes, heroes.file(ctx.pathParam("file")).getFileName().toString(), ctx.pathParam("art"))); ctx.json(Map.of("ok", true)); });
        s.get("/api/myheroes/{file}/textpdf/{art}", ctx -> zeigen(ctx, advance.own(ctx.pathParam("file"), ctx)));
        s.post("/api/myheroes/{file}/textpdf/{art}", ctx -> {
            String file = advance.own(ctx.pathParam("file"), ctx);
            if (hoch(ctx, file)) {
                String was = "bg".equals(ctx.pathParam("art")) ? "Backgroundstory" : "Zusatzinfos";
                mail.notifyMeister(was + " als PDF hochgeladen: " + file, accounts.current(ctx).get("name") + " hat zu " + file + " ein PDF (" + was + ") hochgeladen. Du findest es im Heldenbogen.");
            }
        });
        s.delete("/api/myheroes/{file}/textpdf/{art}", ctx -> { Files.deleteIfExists(pfad(heroes, advance.own(ctx.pathParam("file"), ctx), ctx.pathParam("art"))); ctx.json(Map.of("ok", true)); });
        s.get("/api/drafts/{id}/textpdf/{art}", ctx -> zeigen(ctx, entwurf(ctx)));
        s.post("/api/drafts/{id}/textpdf/{art}", ctx -> hoch(ctx, entwurf(ctx)));
        s.delete("/api/drafts/{id}/textpdf/{art}", ctx -> { Files.deleteIfExists(pfad(heroes, entwurf(ctx), ctx.pathParam("art"))); ctx.json(Map.of("ok", true)); });
    }
}
