package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.BienMobilierRequest;
import ma.ensa.dop.declaration.dto.BienMobilierResponse;
import ma.ensa.dop.declaration.dto.BiensMobiliersResponse;
import ma.ensa.dop.declaration.entity.BienMobilier;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.exception.BienMobilierNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.exception.LimiteBiensMobiliersAtteinteException;
import ma.ensa.dop.declaration.repository.BienMobilierRepository;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Locale;

/** S16 - Biens mobiliers d'une déclaration en brouillon (mêmes règles que les revenus et biens immobiliers). */
@Service
public class BienMobilierService {
    /** Garde-fou contre les abus : 50 biens mobiliers maximum par déclaration. */
    static final int MAX_BIENS = 50;

    private final DeclarationRepository declarations;
    private final BienMobilierRepository biens;
    private final Clock clock;

    public BienMobilierService(DeclarationRepository declarations, BienMobilierRepository biens, Clock clock) {
        this.declarations = declarations; this.biens = biens; this.clock = clock;
    }

    @Transactional
    public BienMobilierResponse ajouter(String email, Long declarationId, BienMobilierRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        if (biens.countByDeclarationId(d.getId()) >= MAX_BIENS) throw new LimiteBiensMobiliersAtteinteException();
        BienMobilier b = biens.save(new BienMobilier(
            d, req.categorie(), req.designation().trim(), req.valeurEstimee(), clock.instant()));
        return BienMobilierResponse.from(b);
    }

    /** Lecture autorisée même après soumission : détail + total. */
    @Transactional(readOnly = true)
    public BiensMobiliersResponse lister(String email, Long declarationId) {
        return section(declarationDeLAgent(email, declarationId));
    }

    /** Section "biens mobiliers" d'une déclaration dont l'accès a déjà été contrôlé (déclarant ou magistrat, S26). */
    BiensMobiliersResponse section(Declaration d) {
        List<BienMobilierResponse> liste = biens.findByDeclarationIdOrderByIdAsc(d.getId()).stream()
            .map(BienMobilierResponse::from).toList();
        BigDecimal total = liste.stream().map(BienMobilierResponse::valeurEstimee).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new BiensMobiliersResponse(liste, total);
    }

    @Transactional
    public BienMobilierResponse modifier(String email, Long declarationId, Long bienId, BienMobilierRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        BienMobilier b = biens.findByIdAndDeclarationId(bienId, d.getId()).orElseThrow(BienMobilierNotFoundException::new);
        b.modifier(req.categorie(), req.designation().trim(), req.valeurEstimee(), clock.instant());
        return BienMobilierResponse.from(b);
    }

    @Transactional
    public void supprimer(String email, Long declarationId, Long bienId) {
        Declaration d = declarationModifiable(email, declarationId);
        BienMobilier b = biens.findByIdAndDeclarationId(bienId, d.getId()).orElseThrow(BienMobilierNotFoundException::new);
        biens.delete(b);
    }

    /** La déclaration existe ET m'appartient (sinon 404, on ne révèle rien). */
    private Declaration declarationDeLAgent(String email, Long declarationId) {
        return declarations.findByIdAndDeclarantEmail(declarationId, email.trim().toLowerCase(Locale.ROOT))
            .orElseThrow(DeclarationNotFoundException::new);
    }

    /** ... ET c'est encore un brouillon (sinon 409 : déclaration soumise = verrouillée). */
    private Declaration declarationModifiable(String email, Long declarationId) {
        Declaration d = declarationDeLAgent(email, declarationId);
        if (!d.estBrouillon()) throw new DeclarationVerrouilleeException();
        return d;
    }
}
