package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.BienImmobilierResponse;
import ma.ensa.dop.declaration.dto.ContenuRapprochement;
import ma.ensa.dop.declaration.dto.ContenuRapprochement.DeclarationPrecedente;
import ma.ensa.dop.declaration.dto.RevenusResponse;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * S31 - Contenu d'une déclaration DÉPOSÉE pour le rapprochement avec les administrations (reconciliation-service,
 * compte de service). Un brouillon ou un identifiant inconnu répond 404. Lecture seule.
 */
@Service
public class RapprochementInterneService {
    private final DeclarationRepository declarations;
    private final BienImmobilierService immobiliers;
    private final BienMobilierService mobiliers;
    private final RevenuService revenus;

    public RapprochementInterneService(DeclarationRepository declarations, BienImmobilierService immobiliers,
                                       BienMobilierService mobiliers, RevenuService revenus) {
        this.declarations = declarations;
        this.immobiliers = immobiliers;
        this.mobiliers = mobiliers;
        this.revenus = revenus;
    }

    @Transactional(readOnly = true)
    public ContenuRapprochement contenu(Long id) {
        Declaration d = declarations.findById(id)
            .filter(x -> x.getStatut() != StatutDeclaration.BROUILLON)
            .orElseThrow(DeclarationNotFoundException::new);
        RevenusResponse sectionRevenus = revenus.section(d);
        return new ContenuRapprochement(d.getId(), d.getNumeroDepot(), d.getDeclarantEmail(), d.getRessort(),
            d.getType().name(), d.getAnneeReference(), d.getSoumiseLe(),
            immobiliers.section(d).stream().map(RapprochementInterneService::immobilier).toList(),
            mobiliers.section(d).biens().stream()
                .map(b -> new ContenuRapprochement.BienMobilier(b.categorie().name(), b.designation(), b.valeurEstimee()))
                .toList(),
            sectionRevenus.annee(),
            sectionRevenus.revenus().stream()
                .map(r -> new ContenuRapprochement.Revenu(r.categorie().name(), r.montantAnnuel()))
                .toList(),
            Boolean.TRUE.equals(d.getHorsDelai()),
            precedente(d));
    }

    /** S34 - Totaux de la déclaration déposée juste avant celle-ci par le même agent, s'il y en a une. */
    private DeclarationPrecedente precedente(Declaration d) {
        if (d.getSoumiseLe() == null) return null;
        return declarations.findFirstByDeclarantEmailAndStatutAndSoumiseLeBeforeOrderBySoumiseLeDesc(
                d.getDeclarantEmail(), StatutDeclaration.SOUMISE, d.getSoumiseLe())
            .map(p -> new DeclarationPrecedente(p.getType().name(), p.getAnneeReference(), p.getSoumiseLe(),
                patrimoine(p), revenus.section(p).total()))
            .orElse(null);
    }

    private BigDecimal patrimoine(Declaration d) {
        BigDecimal immobilier = immobiliers.section(d).stream().map(BienImmobilierResponse::valeur)
            .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return immobilier.add(mobiliers.section(d).total());
    }

    private static ContenuRapprochement.BienImmobilier immobilier(BienImmobilierResponse b) {
        return new ContenuRapprochement.BienImmobilier(b.adresse(), b.superficie(), b.valeur(), b.modeAcquisition().name());
    }
}
