package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.RevenuRequest;
import ma.ensa.dop.declaration.dto.RevenuResponse;
import ma.ensa.dop.declaration.dto.RevenusResponse;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.Revenu;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.exception.LimiteRevenusAtteinteException;
import ma.ensa.dop.declaration.exception.RevenuNotFoundException;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import ma.ensa.dop.declaration.repository.RevenuRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * S17 - Revenus de l'année précédente d'une déclaration en brouillon.
 * L'année n'est pas saisie : elle est calculée côté serveur (année de la déclaration - 1),
 * pour que l'agent ne puisse pas déclarer par erreur les revenus d'une autre année.
 */
@Service
public class RevenuService {
    /** Garde-fou contre les abus : 50 revenus maximum par déclaration. */
    static final int MAX_REVENUS = 50;

    private final DeclarationRepository declarations;
    private final RevenuRepository revenus;
    private final Clock clock;

    public RevenuService(DeclarationRepository declarations, RevenuRepository revenus, Clock clock) {
        this.declarations = declarations; this.revenus = revenus; this.clock = clock;
    }

    @Transactional
    public RevenuResponse ajouter(String email, Long declarationId, RevenuRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        if (revenus.countByDeclarationId(d.getId()) >= MAX_REVENUS) throw new LimiteRevenusAtteinteException();
        Revenu r = revenus.save(new Revenu(
            d, anneePrecedente(d), req.categorie(), req.source().trim(), req.montantAnnuel(), clock.instant()));
        return RevenuResponse.from(r);
    }

    /** Lecture autorisée même après soumission : détail + total, pour l'affichage et le récapitulatif. */
    @Transactional(readOnly = true)
    public RevenusResponse lister(String email, Long declarationId) {
        return section(declarationDeLAgent(email, declarationId));
    }

    /** Section "revenus" d'une déclaration dont l'accès a déjà été contrôlé (déclarant ou magistrat, S26). */
    RevenusResponse section(Declaration d) {
        List<RevenuResponse> liste = revenus.findByDeclarationIdOrderByIdAsc(d.getId()).stream()
            .map(RevenuResponse::from).toList();
        BigDecimal total = liste.stream().map(RevenuResponse::montantAnnuel).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new RevenusResponse(anneePrecedente(d), liste, total);
    }

    @Transactional
    public RevenuResponse modifier(String email, Long declarationId, Long revenuId, RevenuRequest req) {
        Declaration d = declarationModifiable(email, declarationId);
        Revenu r = revenus.findByIdAndDeclarationId(revenuId, d.getId()).orElseThrow(RevenuNotFoundException::new);
        r.modifier(req.categorie(), req.source().trim(), req.montantAnnuel(), clock.instant());
        return RevenuResponse.from(r);
    }

    @Transactional
    public void supprimer(String email, Long declarationId, Long revenuId) {
        Declaration d = declarationModifiable(email, declarationId);
        Revenu r = revenus.findByIdAndDeclarationId(revenuId, d.getId()).orElseThrow(RevenuNotFoundException::new);
        revenus.delete(r);
    }

    // ---------- règles communes ----------

    /** Année des revenus = année de création de la déclaration - 1 (fuseau du Maroc). */
    private int anneePrecedente(Declaration d) {
        ZoneId zone = clock.getZone();
        return LocalDate.ofInstant(d.getCreatedAt(), zone).getYear() - 1;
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
