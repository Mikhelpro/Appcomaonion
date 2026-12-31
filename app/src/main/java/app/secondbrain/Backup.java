package app.secondbrain;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Portable backup: "SB1" + salt(16) + iv(12) + AES-GCM, key from the passphrase. */
public final class Backup {
    private static Cipher cipher(int mode, String pass, byte[] salt, byte[] iv) throws Exception {
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(pass.toCharArray(), salt, 310000, 256)).getEncoded();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return c;
    }

    public static byte[] seal(String text, String pass) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);
        byte[] body = cipher(Cipher.ENCRYPT_MODE, pass, salt, iv).doFinal(text.getBytes(StandardCharsets.UTF_8));
        byte[] out = Arrays.copyOf("SB1".getBytes(StandardCharsets.US_ASCII), 31 + body.length);
        System.arraycopy(salt, 0, out, 3, 16);
        System.arraycopy(iv, 0, out, 19, 12);
        System.arraycopy(body, 0, out, 31, body.length);
        return out;
    }

    public static String open(byte[] data, String pass) throws Exception {
        if (data.length < 47 || data[0] != 'S' || data[1] != 'B' || data[2] != '1') throw new IllegalArgumentException("Not a backup");
        Cipher c = cipher(Cipher.DECRYPT_MODE, pass, Arrays.copyOfRange(data, 3, 19), Arrays.copyOfRange(data, 19, 31));
        return new String(c.doFinal(data, 31, data.length - 31), StandardCharsets.UTF_8);
    }
}
