package br.com.fernandothedev.exemplo;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Hash do PIN de bloqueio.
 *
 * Formato atual: "pbkdf2$<iterações>$<saltHex>$<hashHex>" com
 * PBKDF2-HmacSHA256. PIN tem só 4 a 6 dígitos, então hash rápido
 * (SHA-256 puro, formato antigo) cai em força bruta em segundos se
 * alguém extrair as preferências; PBKDF2 encarece cada tentativa.
 * O formato antigo continua verificável para não trancar quem já
 * tem PIN, e é migrado no primeiro desbloqueio correto.
 */
final class PinHash {

    static final int ITERATIONS = 120000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private PinHash() { }

    static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    static byte[] fromHex(String hex) {
        if (hex == null || (hex.length() % 2) != 0) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return new byte[0];
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    /** Novo hash no formato atual, com salt aleatório de 16 bytes. */
    static String create(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return "pbkdf2$" + ITERATIONS + "$" + toHex(salt) + "$"
                + toHex(derive(pin, salt, ITERATIONS));
    }

    static boolean isCurrentFormat(String stored) {
        return stored != null && stored.startsWith("pbkdf2$");
    }

    /**
     * Verifica nos dois formatos. {@code legacySalt} só é usado no
     * formato antigo (SHA-256 de "salt:pin", salt em chave separada).
     */
    static boolean verify(String stored, String legacySalt, String pin) {
        if (stored == null || stored.isEmpty() || pin == null) return false;
        if (isCurrentFormat(stored)) {
            String[] parts = stored.split("\\$");
            if (parts.length != 4) return false;
            int iterations;
            try {
                iterations = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return false;
            }
            if (iterations <= 0 || iterations > 2000000) return false;
            byte[] expected = fromHex(parts[3]);
            byte[] actual = derive(pin, fromHex(parts[2]), iterations);
            return expected.length > 0 && MessageDigest.isEqual(expected, actual);
        }
        String actual = legacyHash(legacySalt == null ? "" : legacySalt, pin);
        return MessageDigest.isEqual(
                stored.getBytes(UTF8), actual.getBytes(UTF8));
    }

    static String legacyHash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest((salt + ":" + pin).getBytes(UTF8)));
        } catch (Exception e) {
            return "";
        }
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } catch (Exception e) {
            return new byte[0];
        }
    }
}
