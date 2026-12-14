package de.firemay.picommand.flash;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** SHA-512-crypt ($6$…) wie von Linux (/etc/shadow, chpasswd -e, cloud-init) erwartet. Standard: 5000 Runden. */
public final class Sha512Crypt {
    private static final String ITOA = "./0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private Sha512Crypt() {}

    public static String hash(String password) {
        SecureRandom r = new SecureRandom();
        StringBuilder salt = new StringBuilder();
        for (int i = 0; i < 16; i++) salt.append(ITOA.charAt(r.nextInt(64)));
        return hash(password, salt.toString());
    }

    public static String hash(String password, String salt) {
        try {
            byte[] p = password.getBytes(StandardCharsets.UTF_8);
            byte[] s = salt.getBytes(StandardCharsets.UTF_8);
            if (s.length > 16) { byte[] t = new byte[16]; System.arraycopy(s, 0, t, 0, 16); s = t; }
            int rounds = 5000;

            MessageDigest b = MessageDigest.getInstance("SHA-512");
            b.update(p); b.update(s); b.update(p);
            byte[] bRes = b.digest();

            MessageDigest a = MessageDigest.getInstance("SHA-512");
            a.update(p); a.update(s);
            int cnt;
            for (cnt = p.length; cnt > 64; cnt -= 64) a.update(bRes, 0, 64);
            a.update(bRes, 0, cnt);
            for (cnt = p.length; cnt > 0; cnt >>= 1) {
                if ((cnt & 1) != 0) a.update(bRes, 0, 64); else a.update(p);
            }
            byte[] aRes = a.digest();

            MessageDigest dp = MessageDigest.getInstance("SHA-512");
            for (int i = 0; i < p.length; i++) dp.update(p);
            byte[] dpRes = dp.digest();
            byte[] pSeq = new byte[p.length];
            for (int i = 0; i < p.length; i++) pSeq[i] = dpRes[i % 64];

            MessageDigest ds = MessageDigest.getInstance("SHA-512");
            for (int i = 0; i < 16 + (aRes[0] & 0xff); i++) ds.update(s);
            byte[] dsRes = ds.digest();
            byte[] sSeq = new byte[s.length];
            for (int i = 0; i < s.length; i++) sSeq[i] = dsRes[i % 64];

            byte[] c = aRes;
            for (int i = 0; i < rounds; i++) {
                MessageDigest d = MessageDigest.getInstance("SHA-512");
                if ((i & 1) != 0) d.update(pSeq); else d.update(c, 0, 64);
                if (i % 3 != 0) d.update(sSeq);
                if (i % 7 != 0) d.update(pSeq);
                if ((i & 1) != 0) d.update(c, 0, 64); else d.update(pSeq);
                c = d.digest();
            }

            StringBuilder out = new StringBuilder("$6$").append(new String(s, StandardCharsets.UTF_8)).append('$');
            int[][] order = {
                {0, 21, 42}, {22, 43, 1}, {44, 2, 23}, {3, 24, 45}, {25, 46, 4}, {47, 5, 26}, {6, 27, 48}, {28, 49, 7},
                {50, 8, 29}, {9, 30, 51}, {31, 52, 10}, {53, 11, 32}, {12, 33, 54}, {34, 55, 13}, {56, 14, 35},
                {15, 36, 57}, {37, 58, 16}, {59, 17, 38}, {18, 39, 60}, {40, 61, 19}, {62, 20, 41}
            };
            for (int[] o : order) b64(out, c[o[0]], c[o[1]], c[o[2]], 4);
            b64(out, (byte) 0, (byte) 0, c[63], 2);
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void b64(StringBuilder sb, byte b2, byte b1, byte b0, int n) {
        int w = ((b2 & 0xff) << 16) | ((b1 & 0xff) << 8) | (b0 & 0xff);
        while (n-- > 0) { sb.append(ITOA.charAt(w & 0x3f)); w >>>= 6; }
    }
}
