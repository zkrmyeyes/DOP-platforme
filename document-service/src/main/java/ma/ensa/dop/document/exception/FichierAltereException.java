package ma.ensa.dop.document.exception;

/** S23 - Le contrôle d'intégrité AES-GCM a échoué : fichier modifié en base ou mauvaise clé. Jamais servi. */
public class FichierAltereException extends RuntimeException {
    public FichierAltereException(Throwable cause) {
        super("Document altéré : son intégrité n'a pas pu être vérifiée", cause);
    }
}
