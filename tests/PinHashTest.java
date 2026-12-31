package br.com.fernandothedev.exemplo;

/** Testes do hash do PIN: formato novo, legado e migração. */
public class PinHashTest {
    static int checks = 0;
    static int failures = 0;

    static void ok(boolean cond, String label) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("FALHA " + label);
        }
    }

    public static void main(String[] args) {
        String stored = PinHash.create("1234");
        ok(PinHash.isCurrentFormat(stored), "formato atual");
        ok(PinHash.verify(stored, "", "1234"), "PIN certo verifica");
        ok(!PinHash.verify(stored, "", "9999"), "PIN errado não verifica");
        ok(!PinHash.verify(stored, "", null), "PIN nulo não verifica");
        ok(!stored.contains("1234"), "PIN não aparece no hash");
        String other = PinHash.create("1234");
        ok(!stored.equals(other), "salt aleatório muda o hash");

        // Formato antigo (SHA-256 com salt separado) continua abrindo.
        String legacySalt = "aabbcc";
        String legacy = PinHash.legacyHash(legacySalt, "4321");
        ok(!PinHash.isCurrentFormat(legacy), "legado reconhecido");
        ok(PinHash.verify(legacy, legacySalt, "4321"), "legado verifica");
        ok(!PinHash.verify(legacy, legacySalt, "0000"), "legado errado não verifica");
        ok(!PinHash.verify("", legacySalt, "4321"), "vazio não verifica");
        ok(!PinHash.verify("pbkdf2$lixo", "", "1234"), "formato quebrado não verifica");

        System.out.println("PinHash: " + checks + " verificações, " + failures + " falhas");
        if (failures > 0) System.exit(1);
    }
}
