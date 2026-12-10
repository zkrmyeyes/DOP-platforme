package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.amqp.AnnonceDepot;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.Conformite;
import ma.ensa.dop.assujettis.entity.DepotConstate;
import ma.ensa.dop.assujettis.repository.DepotConstateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * S47 - Indicateur de conformité : un assujetti est « en règle » dès qu'une déclaration a été déposée depuis
 * son entrée en fonction ; sinon il est « en attente » tant que son échéance n'est pas dépassée, puis
 * « en retard ». Les dépôts viennent de l'événement "declaration.soumise" (rapprochement par e-mail, S12).
 */
@Service
public class ConformiteService {
    private final DepotConstateRepository depots;
    private final Clock clock;

    public ConformiteService(DepotConstateRepository depots, Clock clock) {
        this.depots = depots;
        this.clock = clock;
    }

    @Transactional
    public void noterDepot(AnnonceDepot a) {
        if (depots.existsById(a.declarationId())) return;            // annonce reçue deux fois
        depots.save(new DepotConstate(a.declarationId(), a.declarantEmail(), a.numeroDepot(), a.type(), a.soumiseLe()));
    }

    /** Dernier dépôt de chaque e-mail (en minuscules) parmi ceux demandés. */
    @Transactional(readOnly = true)
    public Map<String, DepotConstate> derniersDepots(Collection<String> emails) {
        Map<String, DepotConstate> derniers = new HashMap<>();
        depots.findByDeclarantEmailIn(emails.stream().map(ConformiteService::normaliser).toList())
            .forEach(d -> derniers.merge(d.getDeclarantEmail(), d,
                (x, y) -> Comparator.comparing(DepotConstate::getSoumiseLe).compare(x, y) >= 0 ? x : y));
        return derniers;
    }

    public Optional<DepotConstate> depotDe(Assujetti a, Map<String, DepotConstate> derniers) {
        return Optional.ofNullable(derniers.get(normaliser(a.getEmail())))
            .filter(d -> !d.getSoumiseLe().isBefore(debut(a.getDateEntreeFonction())));
    }

    public Conformite situation(Assujetti a, Optional<DepotConstate> depot) {
        if (depot.isPresent()) return Conformite.DEPOSEE;
        LocalDate echeance = a.getEcheanceDeclaration();
        return echeance != null && LocalDate.now(clock).isAfter(echeance) ? Conformite.EN_RETARD : Conformite.EN_ATTENTE;
    }

    private Instant debut(LocalDate jour) {
        return jour == null ? Instant.EPOCH : jour.atStartOfDay(clock.getZone()).toInstant();
    }

    static String normaliser(String email) { return email == null ? "" : email.trim().toLowerCase(Locale.ROOT); }
}
