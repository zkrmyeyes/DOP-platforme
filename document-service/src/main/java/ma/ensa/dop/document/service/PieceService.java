package ma.ensa.dop.document.service;

import ma.ensa.dop.document.client.DeclarationResume;
import ma.ensa.dop.document.client.DeclarationsClient;
import ma.ensa.dop.document.crypto.ChiffrementFichiers;
import ma.ensa.dop.document.dto.PieceResponse;
import ma.ensa.dop.document.entity.PieceJustificative;
import ma.ensa.dop.document.exception.DeclarationIntrouvableException;
import ma.ensa.dop.document.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.document.exception.FichierRefuseException;
import ma.ensa.dop.document.exception.PieceIntrouvableException;
import ma.ensa.dop.document.repository.PieceJustificativeRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * S22 - Dépôt de plusieurs pièces (PDF, PNG, JPEG) sur un brouillon, taille maximale contrôlée.
 * S23 - Chiffrement au repos ; déchiffrement seulement pour le propriétaire de la déclaration, dont l'accès
 *       est vérifié par declaration-service à chaque requête (relais du jeton).
 * S46 - Lecture seule pour le magistrat du ressort d'une déclaration déposée (vérifié de même).
 */
@Service
public class PieceService {
    private final PieceJustificativeRepository pieces;
    private final DeclarationsClient declarations;
    private final ChiffrementFichiers chiffrement;
    private final Clock clock;
    private final long tailleMax;
    private final int nombreMax;

    public PieceService(PieceJustificativeRepository pieces, DeclarationsClient declarations,
                        ChiffrementFichiers chiffrement, Clock clock,
                        @Value("${dop.document.taille-max:5MB}") DataSize tailleMax,
                        @Value("${dop.document.pieces-max:20}") int nombreMax) {
        this.pieces = pieces; this.declarations = declarations; this.chiffrement = chiffrement; this.clock = clock;
        this.tailleMax = tailleMax.toBytes(); this.nombreMax = nombreMax;
    }

    /** Lecture (liste ou téléchargement) : la déclaration doit être accessible à l'utilisateur. */
    private DeclarationResume accessible(long declarationId, Appelant appelant) {
        return declarations.trouver(declarationId, appelant.jeton(), appelant.ip())
            .orElseThrow(DeclarationIntrouvableException::new);
    }

    /** Écriture : en plus, la déclaration doit être un brouillon (S20). */
    private void modifiable(long declarationId, Appelant appelant) {
        if (!accessible(declarationId, appelant).estBrouillon()) throw new DeclarationVerrouilleeException();
    }

    @Transactional
    public List<PieceResponse> deposer(long declarationId, List<MultipartFile> fichiers, Appelant appelant) {
        if (fichiers == null || fichiers.isEmpty())
            throw new FichierRefuseException(HttpStatus.BAD_REQUEST, null, "aucun fichier reçu (champ \"fichiers\")");
        modifiable(declarationId, appelant);
        if (pieces.countByDeclarationIdAndDeclarantEmail(declarationId, appelant.email()) + fichiers.size() > nombreMax)
            throw new FichierRefuseException(HttpStatus.CONFLICT, null, "au plus " + nombreMax + " pièces par déclaration");

        List<PieceResponse> deposees = new ArrayList<>();
        for (MultipartFile f : fichiers) {                       // tout est contrôlé avant d'enregistrer
            controler(f);
        }
        for (MultipartFile f : fichiers) {
            byte[] contenu = lire(f);
            TypeFichier type = TypeFichier.reconnaitre(contenu).orElseThrow();
            String id = UUID.randomUUID().toString();
            String nom = nomPropre(f.getOriginalFilename());
            PieceJustificative p = pieces.save(new PieceJustificative(id, declarationId, appelant.email(),
                chiffrement.chiffrerTexte(nom, PieceJustificative.contexte(id)), type.typeMime(), contenu.length,
                sha256(contenu), chiffrement.chiffrer(contenu, PieceJustificative.contexte(id)), clock.instant()));
            deposees.add(new PieceResponse(id, nom, p.getTypeMime(), p.getTaille(), p.getEmpreinteSha256(), p.getDeposeeLe()));
        }
        return deposees;
    }

    @Transactional(readOnly = true)
    public List<PieceResponse> lister(long declarationId, Appelant appelant) {
        accessible(declarationId, appelant);
        return pieces.findByDeclarationIdAndDeclarantEmailOrderByDeposeeLeAsc(declarationId, appelant.email()).stream()
            .map(this::metadonnees).toList();
    }

    /** S23 - Déchiffrement uniquement ici, après contrôle d'accès. */
    @Transactional(readOnly = true)
    public FichierDechiffre telecharger(long declarationId, String pieceId, Appelant appelant) {
        accessible(declarationId, appelant);
        return dechiffrer(pieces.findByIdAndDeclarationIdAndDeclarantEmail(pieceId, declarationId, appelant.email())
            .orElseThrow(PieceIntrouvableException::new));
    }

    // ================= S46 : consultation par le magistrat du ressort =================

    /** Le magistrat ne voit les pièces que d'une déclaration déposée de son ressort (contrôlé par declaration-service). */
    private String declarantEnExamen(long declarationId, Appelant magistrat) {
        return declarations.declarantEnExamen(declarationId, magistrat.jeton(), magistrat.ip())
            .map(e -> e.trim().toLowerCase(Locale.ROOT))
            .orElseThrow(DeclarationIntrouvableException::new);
    }

    @Transactional(readOnly = true)
    public List<PieceResponse> listerPourExamen(long declarationId, Appelant magistrat) {
        String declarant = declarantEnExamen(declarationId, magistrat);
        return pieces.findByDeclarationIdAndDeclarantEmailOrderByDeposeeLeAsc(declarationId, declarant).stream()
            .map(this::metadonnees).toList();
    }

    @Transactional(readOnly = true)
    public FichierDechiffre telechargerPourExamen(long declarationId, String pieceId, Appelant magistrat) {
        String declarant = declarantEnExamen(declarationId, magistrat);
        return dechiffrer(pieces.findByIdAndDeclarationIdAndDeclarantEmail(pieceId, declarationId, declarant)
            .orElseThrow(PieceIntrouvableException::new));
    }

    private FichierDechiffre dechiffrer(PieceJustificative p) {
        return new FichierDechiffre(chiffrement.dechiffrerTexte(p.getNomChiffre(), PieceJustificative.contexte(p.getId())),
            p.getTypeMime(), chiffrement.dechiffrer(p.getContenuChiffre(), PieceJustificative.contexte(p.getId())));
    }

    @Transactional
    public void supprimer(long declarationId, String pieceId, Appelant appelant) {
        modifiable(declarationId, appelant);
        pieces.delete(pieces.findByIdAndDeclarationIdAndDeclarantEmail(pieceId, declarationId, appelant.email())
            .orElseThrow(PieceIntrouvableException::new));
    }

    private void controler(MultipartFile f) {
        String nom = nomPropre(f.getOriginalFilename());
        if (f.isEmpty()) throw new FichierRefuseException(HttpStatus.BAD_REQUEST, nom, "fichier vide");
        if (f.getSize() > tailleMax)
            throw new FichierRefuseException(HttpStatus.PAYLOAD_TOO_LARGE, nom,
                "fichier trop volumineux : " + lisible(DataSize.ofBytes(tailleMax)) + " maximum");
        if (TypeFichier.reconnaitre(lire(f)).isEmpty())
            throw new FichierRefuseException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, nom,
                "type de fichier non accepté : PDF, PNG ou JPEG uniquement");
    }

    private PieceResponse metadonnees(PieceJustificative p) {
        return new PieceResponse(p.getId(), chiffrement.dechiffrerTexte(p.getNomChiffre(), PieceJustificative.contexte(p.getId())),
            p.getTypeMime(), p.getTaille(), p.getEmpreinteSha256(), p.getDeposeeLe());
    }

    private static byte[] lire(MultipartFile f) {
        try {
            return f.getBytes();
        } catch (IOException e) {
            throw new FichierRefuseException(HttpStatus.BAD_REQUEST, f.getOriginalFilename(), "fichier illisible");
        }
    }

    /** Nom affichable : sans chemin ni caractère de contrôle, 150 caractères au plus. */
    static String nomPropre(String original) {
        String nom = original == null ? "" : original.replace('\\', '/');
        nom = nom.substring(nom.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (nom.isEmpty()) nom = "piece";
        return nom.length() > 150 ? nom.substring(nom.length() - 150) : nom;
    }

    /** "5 Mo", ou "512 Ko" sous le mégaoctet. */
    public static String lisible(DataSize taille) {
        return taille.toMegabytes() >= 1 ? taille.toMegabytes() + " Mo" : taille.toKilobytes() + " Ko";
    }

    static String sha256(byte[] contenu) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenu));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Qui appelle : e-mail (sub du JWT, normalisé), jeton à relayer, IP d'origine à relayer (journal). */
    public record Appelant(String email, String jeton, String ip) {
        public Appelant {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Pièce déchiffrée, prête à être servie. Égalité sur le contenu du tableau (et non sur sa référence) ;
     * toString n'affiche ni le nom ni le contenu, pour ne rien laisser fuiter dans les journaux.
     */
    public record FichierDechiffre(String nomFichier, String typeMime, byte[] contenu) {
        @Override
        public boolean equals(Object autre) {
            return autre instanceof FichierDechiffre f && Objects.equals(nomFichier, f.nomFichier)
                && Objects.equals(typeMime, f.typeMime) && Arrays.equals(contenu, f.contenu);
        }

        @Override
        public int hashCode() { return 31 * Objects.hash(nomFichier, typeMime) + Arrays.hashCode(contenu); }

        @Override
        public String toString() {
            return "FichierDechiffre[typeMime=" + typeMime + ", taille=" + (contenu == null ? 0 : contenu.length) + " octets]";
        }
    }
}
