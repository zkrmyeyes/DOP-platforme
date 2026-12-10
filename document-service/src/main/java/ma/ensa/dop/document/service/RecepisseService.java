package ma.ensa.dop.document.service;

import ma.ensa.dop.document.client.DeclarationResume;
import ma.ensa.dop.document.client.DeclarationsClient;
import ma.ensa.dop.document.crypto.ChiffrementFichiers;
import ma.ensa.dop.document.entity.Recepisse;
import ma.ensa.dop.document.exception.DeclarationIntrouvableException;
import ma.ensa.dop.document.exception.DeclarationNonDeposeeException;
import ma.ensa.dop.document.recepisse.DepotDeclaration;
import ma.ensa.dop.document.recepisse.GenerateurRecepisse;
import ma.ensa.dop.document.repository.RecepisseRepository;
import ma.ensa.dop.document.service.PieceService.Appelant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * S24 - Récépissé PDF signé de chaque dépôt.
 * Généré dès l'annonce du dépôt (événement "declaration.soumise"), ou au premier téléchargement si l'événement
 * n'est pas encore arrivé ; dans les deux cas une seule fois par dépôt, puis toujours le même fichier.
 */
@Service
public class RecepisseService {
    private static final Logger log = LoggerFactory.getLogger(RecepisseService.class);
    /** Base 32 de Crockford : sans I, L, O, U (pas de confusion à la lecture). */
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();

    private final RecepisseRepository recepisses;
    private final DeclarationsClient declarations;
    private final GenerateurRecepisse generateur;
    private final ChiffrementFichiers chiffrement;
    private final Clock clock;
    private final SecureRandom aleatoire = new SecureRandom();

    public RecepisseService(RecepisseRepository recepisses, DeclarationsClient declarations, GenerateurRecepisse generateur,
                            ChiffrementFichiers chiffrement, Clock clock) {
        this.recepisses = recepisses; this.declarations = declarations; this.generateur = generateur;
        this.chiffrement = chiffrement; this.clock = clock;
    }

    /** Téléchargement par le déclarant : declaration-service confirme (avec son jeton) que le dépôt est le sien. */
    public RecepisseDechiffre telecharger(long declarationId, Appelant appelant) {
        DeclarationResume d = declarations.trouver(declarationId, appelant.jeton(), appelant.ip())
            .orElseThrow(DeclarationIntrouvableException::new);
        if (!d.estSoumise() || d.numeroDepot() == null || d.soumiseLe() == null) throw new DeclarationNonDeposeeException();
        Recepisse r = obtenir(new DepotDeclaration(d.id(), d.numeroDepot(), appelant.email(), d.type(),
            d.anneeReference(), d.soumiseLe()));
        return new RecepisseDechiffre(r.getNumero(), "recepisse-" + r.getNumeroDepot() + ".pdf",
            chiffrement.dechiffrer(r.getContenuChiffre(), Recepisse.contexte(r.getNumero())));
    }

    /** Idempotent : renvoie le récépissé existant du dépôt, sinon le génère et l'enregistre. */
    public Recepisse obtenir(DepotDeclaration depot) {
        return existant(depot).orElseGet(() -> creer(depot));
    }

    private Optional<Recepisse> existant(DepotDeclaration depot) {
        return recepisses.findByDeclarationIdAndNumeroDepotAndDeclarantEmail(depot.declarationId(), depot.numeroDepot(),
            depot.declarantEmail());
    }

    private Recepisse creer(DepotDeclaration depot) {
        Instant maintenant = clock.instant();
        String numero = nouveauNumero(maintenant);
        byte[] pdf = generateur.generer(depot, numero, maintenant);
        try {
            Recepisse r = recepisses.saveAndFlush(new Recepisse(numero, depot.declarationId(), depot.numeroDepot(),
                depot.declarantEmail(), maintenant, PieceService.sha256(pdf),
                chiffrement.chiffrer(pdf, Recepisse.contexte(numero))));
            log.info("Récépissé {} établi pour le dépôt {}", numero, depot.numeroDepot());
            return r;
        } catch (DataIntegrityViolationException doublon) {
            // Créé au même instant par l'autre voie (événement ou téléchargement) : on garde le premier.
            return existant(depot).orElseThrow(() -> doublon);
        }
    }

    /** "REC-2026-7K3M9Q2XHD" : année + 50 bits aléatoires (unicité garantie par la base). */
    private String nouveauNumero(Instant maintenant) {
        StringBuilder sb = new StringBuilder("REC-").append(maintenant.atZone(GenerateurRecepisse.FUSEAU).getYear()).append('-');
        for (int i = 0; i < 10; i++) sb.append(ALPHABET[aleatoire.nextInt(ALPHABET.length)]);
        return sb.toString();
    }

    /**
     * Récépissé déchiffré, prêt à être servi. Égalité sur le contenu du tableau (et non sur sa référence) ;
     * toString n'affiche pas le contenu du PDF.
     */
    public record RecepisseDechiffre(String numero, String nomFichier, byte[] contenu) {
        @Override
        public boolean equals(Object autre) {
            return autre instanceof RecepisseDechiffre r && Objects.equals(numero, r.numero)
                && Objects.equals(nomFichier, r.nomFichier) && Arrays.equals(contenu, r.contenu);
        }

        @Override
        public int hashCode() { return 31 * Objects.hash(numero, nomFichier) + Arrays.hashCode(contenu); }

        @Override
        public String toString() {
            return "RecepisseDechiffre[numero=" + numero + ", taille=" + (contenu == null ? 0 : contenu.length) + " octets]";
        }
    }
}
