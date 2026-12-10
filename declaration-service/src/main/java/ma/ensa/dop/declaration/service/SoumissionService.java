package ma.ensa.dop.declaration.service;

import ma.ensa.dop.declaration.dto.DeclarationResponse;
import ma.ensa.dop.declaration.dto.SoumissionRequest;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;
import ma.ensa.dop.declaration.event.DeclarationSoumiseEvent;
import ma.ensa.dop.declaration.exception.ConflitVersionException;
import ma.ensa.dop.declaration.exception.DeclarationIncompleteException;
import ma.ensa.dop.declaration.exception.DeclarationInitialeDejaSoumiseException;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import ma.ensa.dop.declaration.repository.RevenuRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * S19 - Dépôt d'une déclaration : vérification de complétude, passage au statut SOUMISE, numéro de dépôt.
 * S20 - Après dépôt, plus aucune modification : seul un renouvellement permet une mise à jour.
 */
@Service
public class SoumissionService {
    private final DeclarationRepository declarations;
    private final RevenuRepository revenus;
    private final ApplicationEventPublisher evenements;
    private final Clock clock;

    public SoumissionService(DeclarationRepository declarations, RevenuRepository revenus,
                             ApplicationEventPublisher evenements, Clock clock) {
        this.declarations = declarations; this.revenus = revenus; this.evenements = evenements; this.clock = clock;
    }

    @Transactional
    public DeclarationResponse soumettre(String email, Long declarationId, SoumissionRequest req) {
        String proprietaire = email.trim().toLowerCase(Locale.ROOT);
        Declaration d = declarations.findByIdAndDeclarantEmail(declarationId, proprietaire)
            .orElseThrow(DeclarationNotFoundException::new);
        if (!d.estBrouillon()) throw new DeclarationVerrouilleeException();
        if (req.version() != null && !req.version().equals(d.getVersion())) throw new ConflitVersionException();

        List<Map<String, String>> manquants = verifierCompletude(d);
        if (!manquants.isEmpty()) throw new DeclarationIncompleteException(manquants);

        // S20 : une seule déclaration initiale ; ensuite, la mise à jour passe par un renouvellement.
        if (d.getType() == TypeDeclaration.INITIALE
            && declarations.existsByDeclarantEmailAndTypeAndStatut(proprietaire, TypeDeclaration.INITIALE, StatutDeclaration.SOUMISE))
            throw new DeclarationInitialeDejaSoumiseException();

        d.soumettre(clock.instant());
        Declaration enregistree = declarations.saveAndFlush(d);
        evenements.publishEvent(new DeclarationSoumiseEvent(enregistree.getId(), enregistree.getNumeroDepot(),
            enregistree.getDeclarantEmail(), enregistree.getType().name(), enregistree.getAnneeReference(),
            enregistree.getSoumiseLe()));
        return DeclarationResponse.from(enregistree);
    }

    /** Critère d'acceptation : vérification de complétude avant soumission. */
    private List<Map<String, String>> verifierCompletude(Declaration d) {
        List<Map<String, String>> manquants = new ArrayList<>();
        if (d.getAnneeReference() == null)
            manquants.add(Map.of("champ", "anneeReference", "message", "l'année de référence est obligatoire"));
        if (revenus.countByDeclarationId(d.getId()) == 0)
            manquants.add(Map.of("champ", "revenus",
                "message", "au moins un revenu de l'année précédente doit être déclaré (S17)"));
        if (d.getType() == TypeDeclaration.CESSATION && d.getDateCessation() == null)
            manquants.add(Map.of("champ", "dateCessation",
                "message", "la date de cessation des fonctions est obligatoire pour une déclaration de cessation"));
        return manquants;
    }
}
