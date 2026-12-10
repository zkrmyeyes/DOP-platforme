package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.amqp.AnnonceMiseEnDemeure;
import ma.ensa.dop.assujettis.dto.TableauDeBordResponse;
import ma.ensa.dop.assujettis.dto.TableauDeBordResponse.Ligne;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.Categorie;
import ma.ensa.dop.assujettis.entity.Conformite;
import ma.ensa.dop.assujettis.entity.DepotConstate;
import ma.ensa.dop.assujettis.entity.MiseEnDemeureConstatee;
import ma.ensa.dop.assujettis.entity.Ressort;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.DepotConstateRepository;
import ma.ensa.dop.assujettis.repository.MiseEnDemeureConstateeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * S74 (FR-39) - Tableau de bord de conformité : taux de dépôt par catégorie, nombre de déclarations, de défaillants
 * et de mises en demeure. Toute la liste pour l'autorité de tutelle ; le ressort du magistrat pour un magistrat.
 * Uniquement des nombres : aucune donnée nominative.
 */
@Service
public class TableauDeBordService {
    private final AssujettiRepository assujettis;
    private final DepotConstateRepository depots;
    private final MiseEnDemeureConstateeRepository misesEnDemeure;
    private final ConformiteService conformite;

    public TableauDeBordService(AssujettiRepository assujettis, DepotConstateRepository depots,
                                MiseEnDemeureConstateeRepository misesEnDemeure, ConformiteService conformite) {
        this.assujettis = assujettis;
        this.depots = depots;
        this.misesEnDemeure = misesEnDemeure;
        this.conformite = conformite;
    }

    @Transactional
    public void noterMiseEnDemeure(AnnonceMiseEnDemeure a) {
        if (misesEnDemeure.existsById(a.observationId())) return;     // annonce reçue deux fois
        misesEnDemeure.save(new MiseEnDemeureConstatee(a.observationId(), a.declarantEmail(), a.numeroDepot(),
            a.miseEnDemeureLe()));
    }

    /** @param ressort null : toute la liste (autorité de tutelle) ; sinon la juridiction du magistrat. */
    @Transactional(readOnly = true)
    public TableauDeBordResponse calculer(Ressort ressort) {
        List<Assujetti> perimetre = assujettis.findAllByOrderByNomAscPrenomAsc().stream()
            .filter(a -> ressort == null || a.getRessort() == ressort).toList();
        List<String> emails = perimetre.stream().map(a -> ConformiteService.normaliser(a.getEmail())).distinct().toList();
        Map<String, DepotConstate> derniers = conformite.derniersDepots(emails);
        Map<String, Long> declarationsParEmail = depots.findByDeclarantEmailIn(emails).stream()
            .collect(Collectors.groupingBy(DepotConstate::getDeclarantEmail, Collectors.counting()));
        Map<String, Long> medParEmail = misesEnDemeure.findByDeclarantEmailIn(emails).stream()
            .collect(Collectors.groupingBy(MiseEnDemeureConstatee::getDeclarantEmail, Collectors.counting()));

        Map<Categorie, List<Assujetti>> parCategorie = perimetre.stream()
            .collect(Collectors.groupingBy(Assujetti::getCategorie));
        Function<List<Assujetti>, int[]> compter = liste -> {
            int[] c = new int[5];                     // déposées, en attente, défaillants, déclarations, mises en demeure
            for (Assujetti a : liste) {
                Optional<DepotConstate> depot = conformite.depotDe(a, derniers);
                Conformite s = conformite.situation(a, depot);
                c[s == Conformite.DEPOSEE ? 0 : s == Conformite.EN_ATTENTE ? 1 : 2]++;
                String email = ConformiteService.normaliser(a.getEmail());
                c[3] += declarationsParEmail.getOrDefault(email, 0L).intValue();
                c[4] += medParEmail.getOrDefault(email, 0L).intValue();
            }
            return c;
        };

        List<Ligne> lignes = new ArrayList<>();
        for (Categorie cat : Categorie.values()) {
            List<Assujetti> liste = parCategorie.getOrDefault(cat, List.of());
            lignes.add(ligne(cat, cat.libelle(), liste.size(), compter.apply(liste)));
        }
        Ligne global = ligne(null, "Ensemble", perimetre.size(), compter.apply(perimetre));
        return new TableauDeBordResponse(ressort == null ? null : ressort.name(),
            ressort == null ? null : ressort.libelle(), global, lignes);
    }

    private static Ligne ligne(Categorie categorie, String libelle, int total, int[] c) {
        return new Ligne(categorie, libelle, total, c[0], c[1], c[2], TableauDeBordResponse.taux(c[0], total), c[3], c[4]);
    }

    /** Ressort du magistrat, lu dans ses droits (claim "ressort" du JWT -> autorité RESSORT_xxx). */
    public static Optional<Ressort> ressortDe(java.util.Collection<String> autorites) {
        return autorites.stream().filter(x -> x.startsWith("RESSORT_")).map(x -> x.substring("RESSORT_".length()))
            .map(Ressort::lire).flatMap(Optional::stream).findFirst();
    }
}
