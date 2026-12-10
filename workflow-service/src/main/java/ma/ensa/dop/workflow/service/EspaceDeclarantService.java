package ma.ensa.dop.workflow.service;

import ma.ensa.dop.workflow.dto.MonDossierResponse;
import ma.ensa.dop.workflow.dto.ObservationDeclarant;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.exception.DossierIntrouvableException;
import ma.ensa.dop.workflow.exception.ObservationIntrouvableException;
import ma.ensa.dop.workflow.exception.TransitionInterditeException;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * S28 - Espace du déclarant : suivi du contrôle de SES déclarations (autres dossiers : 404) et réponse aux
 * observations. La réponse est horodatée ; après l'échéance elle reste acceptée mais est signalée hors délai.
 * S29 - Après une mise en demeure, la réponse vaut régularisation, tant que le dossier n'est pas transmis au parquet.
 */
@Service
public class EspaceDeclarantService {
    private final DossierRepository dossiers;
    private final ObservationRepository observations;
    private final DossierService cycle;
    private final Clock clock;

    public EspaceDeclarantService(DossierRepository dossiers, ObservationRepository observations,
                                  DossierService cycle, Clock clock) {
        this.dossiers = dossiers;
        this.observations = observations;
        this.cycle = cycle;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MonDossierResponse> mesDossiers(String email) {
        return dossiers.findByDeclarantEmailOrderByOuvertLeDescIdDesc(email).stream().map(this::vue).toList();
    }

    @Transactional(readOnly = true)
    public MonDossierResponse monDossier(String email, Long id) {
        return vue(dossierDuDeclarant(email, id));
    }

    @Transactional
    public MonDossierResponse repondre(String email, Long dossierId, Long observationId, String texte) {
        Dossier d = dossierDuDeclarant(email, dossierId);
        if (d.getStatut().definitif()) throw TransitionInterditeException.dossierDefinitif(d.getStatut());
        Observation o = observations.findByIdAndDossierId(observationId, d.getId())
            .orElseThrow(ObservationIntrouvableException::new);
        if (!o.enAttente())
            throw new TransitionInterditeException(d.getStatut(), "Cette observation a déjà reçu une réponse");
        Instant maintenant = clock.instant();
        LocalDate aujourdhui = LocalDate.ofInstant(maintenant, clock.getZone());
        boolean horsDelai = aujourdhui.isAfter(o.getEcheance());
        o.repondre(texte.trim(), maintenant, horsDelai);
        StatutDossier ancien = d.getStatut();
        d.reponseRecue(maintenant);
        cycle.historiser(d, ancien, email, maintenant, libelle(o, aujourdhui, horsDelai));
        return vue(dossiers.saveAndFlush(d));
    }

    private static String libelle(Observation o, LocalDate aujourdhui, boolean horsDelai) {
        if (o.misEnDemeure())
            return aujourdhui.isAfter(o.getEcheanceRegularisation())
                ? "Régularisation reçue après le délai fixé par la mise en demeure"
                : "Régularisation reçue dans le délai de la mise en demeure";
        return horsDelai ? "Réponse reçue hors délai" : "Réponse reçue dans le délai";
    }

    private Dossier dossierDuDeclarant(String email, Long id) {
        return dossiers.findByIdAndDeclarantEmail(id, email).orElseThrow(DossierIntrouvableException::new);
    }

    private MonDossierResponse vue(Dossier d) {
        return MonDossierResponse.from(d, observations.findByDossierIdOrderByEmiseLeAscIdAsc(d.getId()).stream()
            .map(ObservationDeclarant::from).toList());
    }
}
