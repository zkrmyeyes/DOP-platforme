package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.entity.Beneficiaire;
import ma.ensa.dop.declaration.entity.BienImmobilier;
import ma.ensa.dop.declaration.entity.BienMobilier;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.LienParente;
import ma.ensa.dop.declaration.repository.BeneficiaireRepository;
import ma.ensa.dop.declaration.repository.BienImmobilierRepository;
import ma.ensa.dop.declaration.repository.BienMobilierRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;

/**
 * S66 - Renouvellement pré-rempli depuis la dernière déclaration soumise.
 * Repris : le patrimoine (biens immobiliers et mobiliers) et la famille (conjoint, enfants encore mineurs).
 * Non repris : les revenus, propres à chaque année (l'agent saisit ceux de l'année écoulée),
 * et les enfants devenus majeurs depuis (ils ne sont plus à déclarer, règle de S18).
 * L'agent vérifie et met à jour chaque section avant de déposer.
 */
@Service
public class PreRemplissageService {
    private final BienImmobilierRepository immobiliers;
    private final BienMobilierRepository mobiliers;
    private final BeneficiaireRepository beneficiaires;
    private final Clock clock;
    private final int ageMajorite;

    public PreRemplissageService(BienImmobilierRepository immobiliers, BienMobilierRepository mobiliers,
                                 BeneficiaireRepository beneficiaires, Clock clock,
                                 @Value("${dop.legal.age-majorite:18}") int ageMajorite) {
        this.immobiliers = immobiliers; this.mobiliers = mobiliers; this.beneficiaires = beneficiaires;
        this.clock = clock; this.ageMajorite = ageMajorite;
    }

    @Transactional
    public void reprendre(Declaration source, Declaration cible) {
        Instant maintenant = clock.instant();
        LocalDate aujourdhui = LocalDate.now(clock);
        immobiliers.findByDeclarationIdOrderByIdAsc(source.getId()).forEach(b -> immobiliers.save(
            new BienImmobilier(cible, b.getAdresse(), b.getSuperficie(), b.getValeur(), b.getModeAcquisition(), maintenant)));
        mobiliers.findByDeclarationIdOrderByIdAsc(source.getId()).forEach(b -> mobiliers.save(
            new BienMobilier(cible, b.getCategorie(), b.getDesignation(), b.getValeurEstimee(), maintenant)));
        beneficiaires.findByDeclarationIdOrderByIdAsc(source.getId()).stream()
            .filter(b -> b.getLienParente() != LienParente.ENFANT_MINEUR
                || Period.between(b.getDateNaissance(), aujourdhui).getYears() < ageMajorite)
            .forEach(b -> beneficiaires.save(new Beneficiaire(cible, b.getLienParente(), b.getNom(), b.getPrenom(),
                b.getDateNaissance(), maintenant)));
        cible.marquerPreRemplieDepuis(source.getId());
    }
}
