package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.BeneficiaireRequest;
import ma.ensa.dop.declaration.dto.BeneficiaireResponse;
import ma.ensa.dop.declaration.entity.Beneficiaire;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.LienParente;
import ma.ensa.dop.declaration.exception.BeneficiaireNotFoundException;
import ma.ensa.dop.declaration.exception.ChampInvalideException;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.exception.LimiteBeneficiairesAtteinteException;
import ma.ensa.dop.declaration.repository.BeneficiaireRepository;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Locale;

/**
 * S18 - Conjoint(s) et enfants mineurs d'une déclaration en brouillon.
 * Règle : un enfant déclaré doit être mineur (moins de 18 ans par défaut) à la date de saisie.
 */
@Service
public class BeneficiaireService {
    /** Garde-fou contre les abus : 30 bénéficiaires maximum par déclaration. */
    static final int MAX_BENEFICIAIRES = 30;

    private final DeclarationRepository declarations;
    private final BeneficiaireRepository beneficiaires;
    private final Clock clock;
    private final int ageMajorite;

    public BeneficiaireService(DeclarationRepository declarations, BeneficiaireRepository beneficiaires, Clock clock,
                               @Value("${dop.legal.age-majorite:18}") int ageMajorite) {
        this.declarations = declarations; this.beneficiaires = beneficiaires; this.clock = clock;
        this.ageMajorite = ageMajorite;
    }

    @Transactional
    public BeneficiaireResponse ajouter(String email, Long declarationId, BeneficiaireRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        verifierAge(req);
        if (beneficiaires.countByDeclarationId(d.getId()) >= MAX_BENEFICIAIRES)
            throw new LimiteBeneficiairesAtteinteException();
        Beneficiaire b = beneficiaires.save(new Beneficiaire(d, req.lienParente(), req.nom().trim(), req.prenom().trim(),
            req.dateNaissance(), clock.instant()));
        return BeneficiaireResponse.from(b);
    }

    @Transactional(readOnly = true)
    public List<BeneficiaireResponse> lister(String email, Long declarationId) {
        return section(declarationDeLAgent(email, declarationId));
    }

    /** Section "conjoint et enfants" d'une déclaration dont l'accès a déjà été contrôlé (déclarant ou magistrat, S26). */
    List<BeneficiaireResponse> section(Declaration d) {
        return beneficiaires.findByDeclarationIdOrderByIdAsc(d.getId()).stream().map(BeneficiaireResponse::from).toList();
    }

    @Transactional
    public BeneficiaireResponse modifier(String email, Long declarationId, Long beneficiaireId, BeneficiaireRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        verifierAge(req);
        Beneficiaire b = beneficiaires.findByIdAndDeclarationId(beneficiaireId, d.getId())
            .orElseThrow(BeneficiaireNotFoundException::new);
        b.modifier(req.lienParente(), req.nom().trim(), req.prenom().trim(), req.dateNaissance(), clock.instant());
        return BeneficiaireResponse.from(b);
    }

    @Transactional
    public void supprimer(String email, Long declarationId, Long beneficiaireId) {
        Declaration d = declarationModifiable(email, declarationId);
        Beneficiaire b = beneficiaires.findByIdAndDeclarationId(beneficiaireId, d.getId())
            .orElseThrow(BeneficiaireNotFoundException::new);
        beneficiaires.delete(b);
    }

    // ---------- règles communes ----------

    /** Critère d'acceptation : un enfant déclaré doit être mineur aujourd'hui. */
    private void verifierAge(BeneficiaireRequest req) {
        if (req.lienParente() != LienParente.ENFANT_MINEUR) return;
        int age = Period.between(req.dateNaissance(), LocalDate.now(clock)).getYears();
        if (age >= ageMajorite)
            throw new ChampInvalideException("dateNaissance",
                "un enfant déclaré doit être mineur (moins de " + ageMajorite + " ans)");
    }

    private Declaration declarationDeLAgent(String email, Long declarationId) {
        return declarations.findByIdAndDeclarantEmail(declarationId, email.trim().toLowerCase(Locale.ROOT))
            .orElseThrow(DeclarationNotFoundException::new);
    }

    private Declaration declarationModifiable(String email, Long declarationId) {
        Declaration d = declarationDeLAgent(email, declarationId);
        if (!d.estBrouillon()) throw new DeclarationVerrouilleeException();
        return d;
    }
}
