package heldenhort;

import java.awt.*;
import java.beans.PropertyChangeSupport;
import java.io.File;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;

/**
 * Eigenes Programm (nicht Teil des Servers): öffnet nur den Erschaffungsdialog der helden.jar, ohne deren Hauptfenster.
 * Läuft je Spieler als eigener Benutzer in einem X-Server (siehe erschaffer.sh), das Bild geht per VNC an den Browser.
 * Aufruf: Erschaffer <helden.jar> <Ordner>. Zwischenstand: <Ordner>/entwurf.xml, fertiger Held: <Ordner>/fertig.xml.
 */
public final class Erschaffer {
    static final String E = "helden.gui.erschaffung.";

    public static void main(String[] a) throws Exception {
        Path ordner = Path.of(a[1]), entwurf = ordner.resolve("entwurf.xml");
        URLClassLoader l = new URLClassLoader(new URL[]{Path.of(a[0]).toUri().toURL()}, Erschaffer.class.getClassLoader());
        Thread.currentThread().setContextClassLoader(l);
        // Werkzeuge der Jar nur anlegen, wenn die Grundeinstellungen stehen (wie helden.Helden.main)
        l.loadClass("helden.framework.settings.Setting").getMethod("initAll").invoke(null);
        // Talent- und Zauberfabrik füllen (Spezialisierungen usw.), das passiert sonst beim ersten geladenen Helden
        for (Class<?> c : List.of(JarKlassen.finde(l, "TalentFabrik"), l.loadClass("helden.framework.zauber.ZauberFabrik"))) {
            for (Method m : c.getDeclaredMethods()) if (Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && m.getReturnType() == c) {
                m.setAccessible(true);
                Object o = m.invoke(null);
                if (c.getSimpleName().equals("ZauberFabrik")) Creation.call(o, "getAlleZauber");
            }
        }
        EventQueue.invokeAndWait(() -> {
            Thread.currentThread().setContextClassLoader(l);
            try {
                UIManager.getDefaults().put("ClassLoader", l);
                UIManager.setLookAndFeel((LookAndFeel) l.loadClass("helden.gui.laf.DSAMetalLookAndFeel").getDeclaredConstructor().newInstance());
            } catch (Exception e) { System.err.println("Look and Feel: " + e); }
        });
        JDialog[] dlg = {null};
        // „Fertigstellen“ ruft nach dem Abschließen das (hier fehlende) Hauptfenster auf: genau dann ist der Held fertig
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            StackTraceElement[] st = e.getStackTrace();
            if (e instanceof NullPointerException && st.length > 0 && st[0].getClassName().equals(E + "HauptDialog") && st[0].getMethodName().equals("actionPerformed")) {
                try { fertig(l, dlg[0], ordner); System.exit(0); }
                catch (Exception x) { x.printStackTrace(); JOptionPane.showMessageDialog(dlg[0], "Der Held konnte nicht gespeichert werden: " + x); }
            } else e.printStackTrace();
        });
        EventQueue.invokeLater(() -> {
            try {
                Constructor<?> k = null;
                for (Constructor<?> c : l.loadClass(E + "HauptDialog").getConstructors()) if (c.getParameterCount() == 2) k = c;
                JDialog d = dlg[0] = (JDialog) k.newInstance(null, false);
                d.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
                d.dispose(); // Rahmen weglassen geht nur, solange das Fenster nicht angelegt ist
                d.setUndecorated(true);
                if (Files.exists(entwurf)) try { Creation.call(d, "laden", entwurf.toString()); } catch (Exception e) { e.printStackTrace(); }
                d.setBounds(schirm());
                d.setVisible(true);
                EventQueue.invokeLater(() -> teilen(d));
                new Timer(400, e -> { if (d.isVisible() && !d.getBounds().equals(schirm())) { d.setBounds(schirm()); d.validate(); teilen(d); } }).start(); // Fenster folgt der Größe im Browser
                new Timer(10_000, e -> sichern(l, d, entwurf)).start();
            } catch (Exception e) { e.printStackTrace(); System.exit(1); }
        });
    }

    /** Trennlinie zwischen Auswahl und Infotext wandert mit der Fensterbreite mit. */
    private static void teilen(Container c) {
        for (Component x : c.getComponents()) {
            if (x instanceof JSplitPane p && p.getOrientation() == JSplitPane.HORIZONTAL_SPLIT && p.getWidth() > c.getWidth() / 2) { p.setResizeWeight(0.7); p.setDividerLocation(0.7); return; }
            if (x instanceof Container k) teilen(k);
        }
    }

    private static Rectangle schirm() { return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getBounds(); }

    private static void sichern(ClassLoader l, JDialog d, Path ziel) {
        try {
            Object hew = Creation.call(d, "getWerkezug");
            if (!"Haupt".equals(String.valueOf(Creation.call(hew, "getPhase")))) return; // vorher gibt es noch nichts, was die Jar laden könnte
            Path tmp = ziel.resolveSibling("entwurf.tmp");
            Object sp = l.loadClass(E + "werkzeug.Speichern").getConstructors()[0].newInstance(hew);
            Creation.call(sp, "save", tmp.toString());
            if (Files.exists(tmp) && Files.size(tmp) > 0) Files.move(tmp, ziel, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { System.err.println("Zwischenstand: " + e); }
    }

    private static void fertig(ClassLoader l, JDialog d, Path ordner) throws Exception {
        Object held = Creation.call(Creation.call(d, "getWerkezug"), "getHeld");
        Object xp = l.loadClass("helden.framework.held.persistenz.XMLPersistierer").getConstructor().newInstance();
        File tmp = ordner.resolve("fertig.tmp").toFile();
        for (Method m : xp.getClass().getMethods()) if (m.getName().equals("speichereHelden")) m.invoke(xp, tmp, held);
        if (!tmp.exists() || tmp.length() == 0) throw new IllegalStateException("leere Datei");
        var b = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        var doc = b.parse(tmp);
        var h = (org.w3c.dom.Element) doc.getElementsByTagName("held").item(0);
        if (h.getAttribute("name").isBlank() || h.getAttribute("name").equals("Kein Name")) { // nach dem Laden eines Zwischenstands fehlt der Name
            String n = JOptionPane.showInputDialog(d, "Wie heißt dein Held?", "Name", JOptionPane.QUESTION_MESSAGE);
            if (n != null && !n.isBlank()) {
                h.setAttribute("name", n.trim());
                javax.xml.transform.TransformerFactory.newInstance().newTransformer().transform(new javax.xml.transform.dom.DOMSource(doc), new javax.xml.transform.stream.StreamResult(tmp));
            }
        }
        Files.move(tmp.toPath(), ordner.resolve("fertig.xml"), StandardCopyOption.REPLACE_EXISTING);
        Files.deleteIfExists(ordner.resolve("entwurf.xml"));
    }
}
