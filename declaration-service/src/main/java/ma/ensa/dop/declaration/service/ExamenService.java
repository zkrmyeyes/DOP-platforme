package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.DeclarationExamenResponse;
import ma.ensa.dop.declaration.dto.DeclarationResponse;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.RessortManquantException;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * S26 - Examen d'une déclaration par un magistrat (ABAC) : seules les déclarations DÉPOSÉES dont le ressort
 * (figé au dépôt depuis la liste validée, S70) est celui du magistrat lui sont accessibles. Un brouillon ou
 * une déclaration d'un autre ressort répond 404 : son existence n'est pas révélée. Lecture seule.
 * Chaque consultation est journalisée avec l'IP du magistrat (S67, chemins /declarations/**).
 */
@Service
public class ExamenService {
    private final DeclarationRepository declarations;
    private final BienImmobilierService immobiliers;
    private final BienMobilierService mobiliers;
    private final RevenuService revenus;
    private final BeneficiaireService beneficiaires;

    public ExamenService(DeclarationRepository declarations, BienImmobilierService immobiliers,
                         BienMobilierService mobiliers, RevenuService revenus, BeneficiaireService beneficiaires) {
        this.declarations = declarations;
        this.immobiliers = immobiliers;
        this.mobiliers = mobiliers;
        this.revenus = revenus;
        this.beneficiaires = beneficiaires;
    }

    @Transactional(readOnly = true)
    public DeclarationExamenResponse consulter(Long id, String ressortDuMagistrat) {
        if (ressortDuMagistrat == null || ressortDuMagistrat.isBlank()) throw new RessortManquantException();
        Declaration d = declarations.findById(id)
            .filter(x -> x.getStatut() != StatutDeclaration.BROUILLON)
            .filter(x -> ressortDuMagistrat.equals(x.getRessort()))
            .orElseThrow(DeclarationNotFoundException::new);
        return new DeclarationExamenResponse(DeclarationResponse.from(d), d.getDeclarantEmail(),
            immobiliers.section(d), mobiliers.section(d), revenus.section(d), beneficiaires.section(d));
    }
}
