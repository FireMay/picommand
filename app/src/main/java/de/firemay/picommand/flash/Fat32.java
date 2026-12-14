package de.firemay.picommand.flash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Minimaler FAT32-Zugriff (nur Stammverzeichnis) – genug, um auf der Boot-Partition einer frisch
 * geschriebenen Raspberry-Pi-SD-Karte Dateien zu lesen, anzulegen und zu ersetzen (firstrun.sh, user-data, cmdline.txt …).
 * Unterstützt lange Dateinamen (VFAT/LFN).
 */
public final class Fat32 {

    /** Blockgerät mit 512-Byte-Sektoren */
    public interface BlockIO {
        void read(long lba, byte[] buf, int off, int count) throws IOException;
        void write(long lba, byte[] buf, int off, int count) throws IOException;
    }

    /** Eintrag im Stammverzeichnis */
    public static final class Entry {
        public final String name;       // langer Name (oder Kurzname)
        public final String shortName;  // 8.3, z. B. "CMDLINE.TXT"
        final int attr;
        int firstCluster;
        int size;
        final int dirIndex;              // Index des Kurznamen-Eintrags im Verzeichnis (32-Byte-Slots)
        final int lfnCount;
        Entry(String name, String shortName, int attr, int firstCluster, int size, int dirIndex, int lfnCount) {
            this.name = name; this.shortName = shortName; this.attr = attr; this.firstCluster = firstCluster;
            this.size = size; this.dirIndex = dirIndex; this.lfnCount = lfnCount;
        }
        public boolean isDirectory() { return (attr & 0x10) != 0; }
        public int size() { return size; }
    }

    private static final int SEC = 512;
    private static final int EOC = 0x0FFFFFFF;

    private final BlockIO io;
    private final long partStart;
    private final int secPerClus;
    private final int rsvd;
    private final int numFats;
    private final long fatSize;
    private final int rootCluster;
    private final long dataStart;
    private final long clusterCount;
    private final int fsInfoSector;
    private final int clusterBytes;
    private final Map<Long, byte[]> fatCache = new HashMap<>();
    private final Map<Long, Boolean> fatDirty = new HashMap<>();
    private int nextFreeHint = 2;

    private Fat32(BlockIO io, long partStart) throws IOException {
        this.io = io;
        this.partStart = partStart;
        byte[] bs = new byte[SEC];
        io.read(partStart, bs, 0, 1);
        if (u16(bs, 510) != 0xAA55) throw new IOException("Kein FAT-Bootsektor");
        if (u16(bs, 11) != SEC) throw new IOException("Sektorgröße " + u16(bs, 11) + " wird nicht unterstützt");
        secPerClus = bs[13] & 0xff;
        rsvd = u16(bs, 14);
        numFats = bs[16] & 0xff;
        int fat16 = u16(bs, 22);
        if (fat16 != 0) throw new IOException("Kein FAT32 (FAT12/16 wird nicht unterstützt)");
        fatSize = u32(bs, 36);
        rootCluster = (int) u32(bs, 44);
        fsInfoSector = u16(bs, 48);
        long total = u16(bs, 19) != 0 ? u16(bs, 19) : u32(bs, 32);
        dataStart = partStart + rsvd + (long) numFats * fatSize;
        clusterCount = (total - rsvd - (long) numFats * fatSize) / secPerClus;
        clusterBytes = secPerClus * SEC;
        if (secPerClus == 0 || numFats == 0 || fatSize == 0) throw new IOException("Ungültiges FAT32-Dateisystem");
    }

    /** Öffnet die erste FAT-Partition laut MBR (bei Raspberry Pi OS die Boot-Partition "bootfs"). */
    public static Fat32 openFirstFatPartition(BlockIO io) throws IOException {
        byte[] mbr = new byte[SEC];
        io.read(0, mbr, 0, 1);
        if (u16(mbr, 510) != 0xAA55) throw new IOException("Keine Partitionstabelle gefunden");
        for (int i = 0; i < 4; i++) {
            int o = 446 + i * 16;
            int type = mbr[o + 4] & 0xff;
            long start = u32(mbr, o + 8);
            if ((type == 0x0B || type == 0x0C) && start > 0) return new Fat32(io, start);
        }
        throw new IOException("Keine FAT32-Partition gefunden");
    }

    // ---------------- FAT ----------------

    private byte[] fatSector(long idx) throws IOException {
        byte[] s = fatCache.get(idx);
        if (s == null) {
            s = new byte[SEC];
            io.read(partStart + rsvd + idx, s, 0, 1);
            fatCache.put(idx, s);
        }
        return s;
    }

    private int getFat(int cluster) throws IOException {
        long off = (long) cluster * 4;
        byte[] s = fatSector(off / SEC);
        return (int) (u32(s, (int) (off % SEC)) & 0x0FFFFFFF);
    }

    private void setFat(int cluster, int value) throws IOException {
        long off = (long) cluster * 4;
        long idx = off / SEC;
        byte[] s = fatSector(idx);
        int o = (int) (off % SEC);
        int old = (int) u32(s, o);
        put32(s, o, (old & 0xF0000000) | (value & 0x0FFFFFFF));
        fatDirty.put(idx, true);
    }

    private void flushFat() throws IOException {
        for (Long idx : fatDirty.keySet()) {
            byte[] s = fatCache.get(idx);
            for (int f = 0; f < numFats; f++) io.write(partStart + rsvd + f * fatSize + idx, s, 0, 1);
        }
        fatDirty.clear();
        // Freie-Cluster-Angabe im FSInfo als "unbekannt" markieren – das System zählt beim nächsten Einhängen neu
        if (fsInfoSector > 0 && fsInfoSector < rsvd) {
            byte[] fi = new byte[SEC];
            io.read(partStart + fsInfoSector, fi, 0, 1);
            if (u32(fi, 0) == 0x41615252L) {
                put32(fi, 488, 0xFFFFFFFF);
                put32(fi, 492, 0xFFFFFFFF);
                io.write(partStart + fsInfoSector, fi, 0, 1);
            }
        }
    }

    private List<Integer> chain(int first) throws IOException {
        List<Integer> l = new ArrayList<>();
        int c = first;
        while (c >= 2 && c < 0x0FFFFFF8 && l.size() < 1_000_000) {
            l.add(c);
            c = getFat(c);
        }
        return l;
    }

    private int allocCluster() throws IOException {
        long max = clusterCount + 2;
        for (long c = nextFreeHint; c < max; c++) {
            if (getFat((int) c) == 0) { setFat((int) c, EOC); nextFreeHint = (int) c + 1; return (int) c; }
        }
        for (long c = 2; c < nextFreeHint; c++) {
            if (getFat((int) c) == 0) { setFat((int) c, EOC); nextFreeHint = (int) c + 1; return (int) c; }
        }
        throw new IOException("Boot-Partition ist voll");
    }

    private long clusterLba(int c) { return dataStart + (long) (c - 2) * secPerClus; }

    // ---------------- Verzeichnis ----------------

    private byte[] readDir(List<Integer> clusters) throws IOException {
        byte[] d = new byte[clusters.size() * clusterBytes];
        for (int i = 0; i < clusters.size(); i++) io.read(clusterLba(clusters.get(i)), d, i * clusterBytes, secPerClus);
        return d;
    }

    private void writeDirSlot(List<Integer> clusters, byte[] dir, int slot) throws IOException {
        int byteOff = slot * 32;
        int ci = byteOff / clusterBytes;
        int secInClus = (byteOff % clusterBytes) / SEC;
        io.write(clusterLba(clusters.get(ci)) + secInClus, dir, ci * clusterBytes + secInClus * SEC, 1);
    }

    public List<Entry> list() throws IOException {
        List<Integer> cl = chain(rootCluster);
        byte[] d = readDir(cl);
        List<Entry> out = new ArrayList<>();
        StringBuilder lfn = new StringBuilder();
        int lfnCount = 0;
        String[] parts = new String[64];
        for (int i = 0; i < d.length / 32; i++) {
            int o = i * 32;
            int first = d[o] & 0xff;
            if (first == 0x00) break;
            if (first == 0xE5) { lfnCount = 0; continue; }
            int attr = d[o + 11] & 0xff;
            if (attr == 0x0F) {
                int seq = first & 0x1F;
                if ((first & 0x40) != 0) { lfnCount = 0; java.util.Arrays.fill(parts, null); }
                if (seq >= 1 && seq < 64) parts[seq] = lfnPart(d, o);
                lfnCount++;
                continue;
            }
            if ((attr & 0x08) != 0) { lfnCount = 0; continue; } // Datenträgername
            String sfn = shortName(d, o);
            String name = sfn;
            if (lfnCount > 0) {
                lfn.setLength(0);
                for (int k = 1; k < 64 && parts[k] != null; k++) lfn.append(parts[k]);
                if (lfn.length() > 0) name = lfn.toString();
            } else {
                int nt = d[o + 12] & 0xff;
                String base = sfn.contains(".") ? sfn.substring(0, sfn.indexOf('.')) : sfn;
                String ext = sfn.contains(".") ? sfn.substring(sfn.indexOf('.') + 1) : "";
                if ((nt & 0x08) != 0) base = base.toLowerCase(Locale.ROOT);
                if ((nt & 0x10) != 0) ext = ext.toLowerCase(Locale.ROOT);
                name = ext.isEmpty() ? base : base + "." + ext;
            }
            int fc = (u16(d, o + 20) << 16) | u16(d, o + 26);
            out.add(new Entry(name, sfn, attr, fc, (int) u32(d, o + 28), i, lfnCount));
            lfnCount = 0;
            java.util.Arrays.fill(parts, null);
        }
        return out;
    }

    public Entry find(String name) throws IOException {
        for (Entry e : list()) if (e.name.equalsIgnoreCase(name) || e.shortName.equalsIgnoreCase(name)) return e;
        return null;
    }

    public boolean exists(String name) throws IOException { return find(name) != null; }

    public byte[] readFile(String name) throws IOException {
        Entry e = find(name);
        if (e == null) return null;
        byte[] out = new byte[e.size];
        int pos = 0;
        byte[] buf = new byte[clusterBytes];
        for (int c : chain(e.firstCluster)) {
            if (pos >= e.size) break;
            io.read(clusterLba(c), buf, 0, secPerClus);
            int n = Math.min(clusterBytes, e.size - pos);
            System.arraycopy(buf, 0, out, pos, n);
            pos += n;
        }
        return out;
    }

    /** Legt eine Datei im Stammverzeichnis an oder ersetzt ihren Inhalt. */
    public void writeFile(String name, byte[] data) throws IOException {
        Entry existing = find(name);
        // Daten-Cluster schreiben
        int first = 0;
        if (data.length > 0) {
            int need = (data.length + clusterBytes - 1) / clusterBytes;
            int prev = 0;
            byte[] buf = new byte[clusterBytes];
            for (int i = 0; i < need; i++) {
                int c = allocCluster();
                if (prev != 0) setFat(prev, c); else first = c;
                java.util.Arrays.fill(buf, (byte) 0);
                System.arraycopy(data, i * clusterBytes, buf, 0, Math.min(clusterBytes, data.length - i * clusterBytes));
                io.write(clusterLba(c), buf, 0, secPerClus);
                prev = c;
            }
        }
        List<Integer> cl = chain(rootCluster);
        byte[] dir = readDir(cl);
        if (existing != null) {
            // alte Kette freigeben, Eintrag aktualisieren
            for (int c : chain(existing.firstCluster)) setFat(c, 0);
            int o = existing.dirIndex * 32;
            put16(dir, o + 20, (first >>> 16) & 0xFFFF);
            put16(dir, o + 26, first & 0xFFFF);
            put32(dir, o + 28, data.length);
            stamp(dir, o, false);
            writeDirSlot(cl, dir, existing.dirIndex);
            flushFat();
            return;
        }
        // Neuer Eintrag: Kurzname bestimmen, ggf. lange Namenseinträge
        List<Entry> all = list();
        String sfn11;
        int ntFlags = 0;
        boolean needLfn;
        String[] fits = fits83(name);
        if (fits != null) {
            sfn11 = pad(fits[0].toUpperCase(Locale.ROOT), 8) + pad(fits[1].toUpperCase(Locale.ROOT), 3);
            boolean baseLower = fits[0].equals(fits[0].toLowerCase(Locale.ROOT)) && !fits[0].equals(fits[0].toUpperCase(Locale.ROOT));
            boolean extLower = fits[1].equals(fits[1].toLowerCase(Locale.ROOT)) && !fits[1].equals(fits[1].toUpperCase(Locale.ROOT));
            boolean baseUpper = fits[0].equals(fits[0].toUpperCase(Locale.ROOT));
            boolean extUpper = fits[1].equals(fits[1].toUpperCase(Locale.ROOT));
            needLfn = !((baseLower || baseUpper) && (extLower || extUpper));
            if (!needLfn) ntFlags = (baseLower ? 0x08 : 0) | (extLower ? 0x10 : 0);
        } else {
            needLfn = true;
            sfn11 = null;
        }
        if (needLfn) {
            String base = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
            String b = clean83(base);
            if (b.isEmpty()) b = "FILE";
            String e = clean83(ext);
            if (e.length() > 3) e = e.substring(0, 3);
            for (int n = 1; n < 100; n++) {
                String tail = "~" + n;
                String cand = pad((b.length() + tail.length() > 8 ? b.substring(0, 8 - tail.length()) : b) + tail, 8) + pad(e, 3);
                boolean taken = false;
                for (Entry x : all) if (to11(x.shortName).equals(cand)) { taken = true; break; }
                if (!taken) { sfn11 = cand; break; }
            }
            if (sfn11 == null) throw new IOException("Kein freier Kurzname");
        }
        int lfnEntries = needLfn ? (name.length() + 12) / 13 : 0;
        int slots = lfnEntries + 1;
        // Freie zusammenhängende Plätze suchen
        int total = dir.length / 32;
        int start = -1, run = 0;
        for (int i = 0; i < total; i++) {
            int f = dir[i * 32] & 0xff;
            if (f == 0x00 || f == 0xE5) {
                if (run == 0) start = i;
                run++;
                if (run == slots) break;
            } else run = 0;
        }
        if (run < slots) {
            // Verzeichnis um einen Cluster erweitern
            int c = allocCluster();
            setFat(cl.get(cl.size() - 1), c);
            byte[] zero = new byte[clusterBytes];
            io.write(clusterLba(c), zero, 0, secPerClus);
            cl.add(c);
            byte[] nd = new byte[dir.length + clusterBytes];
            System.arraycopy(dir, 0, nd, 0, dir.length);
            dir = nd;
            if (run == 0) start = total;
        }
        byte[] sfnBytes = sfn11.getBytes(StandardCharsets.US_ASCII);
        int sum = 0;
        for (byte x : sfnBytes) sum = (((sum & 1) << 7) + (sum >> 1) + (x & 0xff)) & 0xff;
        for (int k = 0; k < lfnEntries; k++) {
            int seq = lfnEntries - k;
            int o = (start + k) * 32;
            java.util.Arrays.fill(dir, o, o + 32, (byte) 0);
            dir[o] = (byte) (seq | (k == 0 ? 0x40 : 0));
            dir[o + 11] = 0x0F;
            dir[o + 13] = (byte) sum;
            int[] pos = {1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30};
            for (int j = 0; j < 13; j++) {
                int ci = (seq - 1) * 13 + j;
                int ch = ci < name.length() ? name.charAt(ci) : (ci == name.length() ? 0 : 0xFFFF);
                put16(dir, o + pos[j], ch);
            }
        }
        int o = (start + lfnEntries) * 32;
        java.util.Arrays.fill(dir, o, o + 32, (byte) 0);
        System.arraycopy(sfnBytes, 0, dir, o, 11);
        dir[o + 11] = 0x20; // Archiv
        dir[o + 12] = (byte) ntFlags;
        put16(dir, o + 20, (first >>> 16) & 0xFFFF);
        put16(dir, o + 26, first & 0xFFFF);
        put32(dir, o + 28, data.length);
        stamp(dir, o, true);
        for (int i = start; i <= start + lfnEntries; i++) writeDirSlot(cl, dir, i);
        flushFat();
    }

    public void writeText(String name, String text) throws IOException {
        writeFile(name, text.getBytes(StandardCharsets.UTF_8));
    }

    public String readText(String name) throws IOException {
        byte[] b = readFile(name);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    // ---------------- Hilfen ----------------

    private static void stamp(byte[] d, int o, boolean create) {
        Calendar c = Calendar.getInstance();
        int time = (c.get(Calendar.HOUR_OF_DAY) << 11) | (c.get(Calendar.MINUTE) << 5) | (c.get(Calendar.SECOND) / 2);
        int date = ((c.get(Calendar.YEAR) - 1980) << 9) | ((c.get(Calendar.MONTH) + 1) << 5) | c.get(Calendar.DAY_OF_MONTH);
        if (create) { put16(d, o + 14, time); put16(d, o + 16, date); }
        put16(d, o + 18, date);
        put16(d, o + 22, time);
        put16(d, o + 24, date);
    }

    /** Passt der Name in 8.3? Liefert {basis, endung} oder null. */
    private static String[] fits83(String name) {
        int dot = name.lastIndexOf('.');
        String base = dot >= 0 ? name.substring(0, dot) : name;
        String ext = dot >= 0 ? name.substring(dot + 1) : "";
        if (base.isEmpty() || base.length() > 8 || ext.length() > 3 || base.contains(".")) return null;
        if (!valid83(base) || !valid83(ext)) return null;
        return new String[]{base, ext};
    }

    private static boolean valid83(String s) {
        for (char ch : s.toCharArray()) {
            if (ch > 127 || " \"*+,/:;<=>?[\\]|.".indexOf(ch) >= 0) return false;
        }
        return true;
    }

    private static String clean83(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toUpperCase(Locale.ROOT).toCharArray()) {
            if (ch == ' ' || ch == '.') continue;
            if (ch > 127 || "\"*+,/:;<=>?[\\]|".indexOf(ch) >= 0) b.append('_'); else b.append(ch);
            if (b.length() >= 6) break;
        }
        return b.toString();
    }

    private static String to11(String sfn) {
        int dot = sfn.indexOf('.');
        String base = dot >= 0 ? sfn.substring(0, dot) : sfn;
        String ext = dot >= 0 ? sfn.substring(dot + 1) : "";
        return pad(base, 8) + pad(ext, 3);
    }

    private static String pad(String s, int n) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < n) b.append(' ');
        return b.substring(0, n);
    }

    private static String shortName(byte[] d, int o) {
        String base = new String(d, o, 8, StandardCharsets.US_ASCII).trim();
        String ext = new String(d, o + 8, 3, StandardCharsets.US_ASCII).trim();
        if ((d[o] & 0xff) == 0x05) base = (char) 0xE5 + base.substring(1);
        return ext.isEmpty() ? base : base + "." + ext;
    }

    private static String lfnPart(byte[] d, int o) {
        int[] pos = {1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30};
        StringBuilder b = new StringBuilder();
        for (int p : pos) {
            int ch = u16(d, o + p);
            if (ch == 0 || ch == 0xFFFF) break;
            b.append((char) ch);
        }
        return b.toString();
    }

    static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    static long u32(byte[] b, int o) {
        return (b[o] & 0xffL) | ((b[o + 1] & 0xffL) << 8) | ((b[o + 2] & 0xffL) << 16) | ((b[o + 3] & 0xffL) << 24);
    }
    static void put16(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >>> 8); }
    static void put32(byte[] b, int o, long v) {
        b[o] = (byte) v; b[o + 1] = (byte) (v >>> 8); b[o + 2] = (byte) (v >>> 16); b[o + 3] = (byte) (v >>> 24);
    }
}
