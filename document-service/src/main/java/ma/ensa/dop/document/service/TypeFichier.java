package ma.ensa.dop.document.service;

import java.util.Arrays;
import java.util.Optional;

/**
 * S22 - Types acceptés, reconnus à leur signature (premiers octets) : le type annoncé par le navigateur
 * et l'extension ne suffisent pas (un exécutable renommé en .pdf est refusé).
 */
public enum TypeFichier {
    PDF("application/pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
    PNG("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
    JPEG("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

    private final String typeMime;
    private final byte[] signature;

    TypeFichier(String typeMime, byte[] signature) {
        this.typeMime = typeMime;
        this.signature = signature;
    }

    public String typeMime() { return typeMime; }

    public static Optional<TypeFichier> reconnaitre(byte[] contenu) {
        return Arrays.stream(values()).filter(t -> commencePar(contenu, t.signature)).findFirst();
    }

    private static boolean commencePar(byte[] contenu, byte[] prefixe) {
        if (contenu.length < prefixe.length) return false;
        for (int i = 0; i < prefixe.length; i++) if (contenu[i] != prefixe[i]) return false;
        return true;
    }
}
