package heldenhort;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Findet verschleierte Klassen der helden.jar über ihren ursprünglichen Quelldateinamen (Attribut SourceFile, z. B. „HeldImpl.java“).
 * Die verschleierten Namen (held.H, gui.E …) ändern sich mit jeder Version der Jar, die Quelldateinamen nicht.
 */
final class JarKlassen {
    /** Alles, was Heldenhort so braucht; der Selbsttest vor einem Update prüft die ganze Liste. */
    static final List<String> NAMEN = List.of("Held", "HeldImpl", "HeldenListe", "BedingungsTester", "Eigenschaft", "TalentFabrik",
            "PluginNahkampfWaffeImpl", "PluginFernkampfWaffeImpl", "PluginSchildImpl", "PluginParadeWaffeImpl", "PluginRuestungsTeilImpl");

    private static final Map<ClassLoader, Map<String, String>> INDEX = new WeakHashMap<>();

    static Class<?> finde(ClassLoader l, String quelle) throws Exception {
        Map<String, String> m;
        synchronized (INDEX) {
            m = INDEX.get(l);
            if (m == null) INDEX.put(l, m = lesen(l));
        }
        String k = m.get(quelle);
        if (k == null) throw new ClassNotFoundException("Diese helden.jar enthält keine Klasse aus " + quelle + ".java");
        return l.loadClass(k);
    }

    private static Map<String, String> lesen(ClassLoader l) throws Exception {
        Map<String, String> m = new HashMap<>();
        for (URL u : ((URLClassLoader) l).getURLs())
            try (ZipFile z = new ZipFile(Path.of(u.toURI()).toFile())) {
                for (var it = z.entries(); it.hasMoreElements(); ) {
                    ZipEntry e = it.nextElement();
                    String n = e.getName();
                    if (!n.startsWith("helden/") || !n.endsWith(".class") || n.contains("$")) continue; // innere Klassen haben dieselbe Quelldatei
                    String q;
                    try (var in = new DataInputStream(new BufferedInputStream(z.getInputStream(e)))) { q = quelldatei(in); }
                    if (q == null || !q.endsWith(".java") || !NAMEN.contains(q = q.substring(0, q.length() - 5))) continue;
                    String neu = n.substring(0, n.length() - 6).replace('/', '.'), alt = m.put(q, neu);
                    if (alt != null) throw new IllegalStateException("Quelldatei " + q + ".java ist in der helden.jar nicht eindeutig: " + alt + ", " + neu);
                }
            }
        return m;
    }

    /** SourceFile aus einer Klassendatei (Aufbau nach JVM-Spezifikation, Kapitel 4). */
    private static String quelldatei(DataInputStream in) throws IOException {
        in.skipNBytes(8); // Magic, Version
        int n = in.readUnsignedShort();
        String[] text = new String[n];
        for (int i = 1; i < n; i++) {
            int t = in.readUnsignedByte();
            switch (t) {
                case 1 -> text[i] = in.readUTF();
                case 7, 8, 16, 19, 20 -> in.skipNBytes(2);
                case 15 -> in.skipNBytes(3);
                case 5, 6 -> { in.skipNBytes(8); i++; } // long/double belegen zwei Plätze
                default -> in.skipNBytes(4);
            }
        }
        in.skipNBytes(6); // Zugriff, Klasse, Oberklasse
        in.skipNBytes(2L * in.readUnsignedShort()); // Schnittstellen
        for (int art = 0; art < 2; art++) // Felder, Methoden
            for (int k = in.readUnsignedShort(); k > 0; k--) {
                in.skipNBytes(6);
                for (int a = in.readUnsignedShort(); a > 0; a--) { in.skipNBytes(2); in.skipNBytes(Integer.toUnsignedLong(in.readInt())); }
            }
        for (int a = in.readUnsignedShort(); a > 0; a--) {
            String name = text[in.readUnsignedShort()];
            long len = Integer.toUnsignedLong(in.readInt());
            if ("SourceFile".equals(name)) return text[in.readUnsignedShort()];
            in.skipNBytes(len);
        }
        return null;
    }
}
