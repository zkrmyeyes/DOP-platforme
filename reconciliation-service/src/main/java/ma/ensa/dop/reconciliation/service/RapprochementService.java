package ma.ensa.dop.reconciliation.service;

import ma.ensa.dop.reconciliation.amqp.DepotDeclaration;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration;
import ma.ensa.dop.reconciliation.client.IdentiteAgent;
import ma.ensa.dop.reconciliation.client.RefusDefinitifException;
import ma.ensa.dop.reconciliation.client.ResultatRapprochement;
import ma.ensa.dop.reconciliation.client.ServicesInternes;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Comparateur;
import ma.ensa.dop.reconciliation.comparaison.Ecart;
import ma.ensa.dop.reconciliation.connecteur.ConnecteurAncfcc;
import ma.ensa.dop.reconciliation.connecteur.ConnecteurDgi;
import ma.ensa.dop.reconciliation.connecteur.ConnecteurNarsa;
import ma.ensa.dop.reconciliation.risque.Indicateurs;
import ma.ensa.dop.reconciliation.risque.Risque;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S31 - Rapprochement d'un dépôt : identité de l'agent (assujettis-service), biens et revenus déclarés
 * (declaration-service), fiches des administrations (connecteurs simulés DGI, ANCFCC, NARSA), comparaison, puis envoi
 * du résultat à workflow-service, qui le rattache au dossier et prévient les magistrats du ressort (S32).
 * S34 - Avant l'envoi, score de risque de la déclaration (scoring-service), à partir d'indicateurs chiffrés : écarts
 * trouvés, patrimoine au regard des revenus, évolution depuis la déclaration précédente, dépôt hors délai.
 * Rien n'est gardé ici ; les journaux ne contiennent que le numéro de dépôt et le nombre d'écarts.
 */
@Service
public class RapprochementService {
    private static final Logger log = LoggerFactory.getLogger(RapprochementService.class);
    private static final List<Administration> SOURCES = List.of(Administration.DGI, Administration.ANCFCC,
        Administration.NARSA);

    private final ServicesInternes services;
    private final ConnecteurDgi dgi;
    private final ConnecteurAncfcc ancfcc;
    private final ConnecteurNarsa narsa;
    private final Comparateur comparateur;

    public RapprochementService(ServicesInternes services, ConnecteurDgi dgi, ConnecteurAncfcc ancfcc,
                                ConnecteurNarsa narsa, Comparateur comparateur) {
        this.services = services;
        this.dgi = dgi;
        this.ancfcc = ancfcc;
        this.narsa = narsa;
        this.comparateur = comparateur;
    }

    public ResultatRapprochement rapprocher(DepotDeclaration depot) {
        IdentiteAgent agent = services.identite(depot.declarantEmail());
        if (agent.cin() == null || agent.cin().isBlank())
            throw new RefusDefinitifException("Dépôt " + depot.numeroDepot() + " : agent sans CIN");
        ContenuDeclaration contenu = services.contenu(depot.declarationId());
        if (!depot.declarationId().equals(contenu.declarationId()))
            throw new RefusDefinitifException("Dépôt " + depot.numeroDepot() + " : déclaration inattendue");

        List<Ecart> ecarts = new ArrayList<>();
        Optional<Integer> annee = Comparateur.anneeDesRevenus(contenu);
        annee.ifPresent(a -> ecarts.addAll(comparateur.revenus(dgi.revenus(agent.cin(), a), contenu)));
        ecarts.addAll(comparateur.biensImmobiliers(ancfcc.titres(agent), contenu));
        ecarts.addAll(comparateur.vehicules(narsa.vehicules(agent), contenu));

        Risque risque = services.score(Indicateurs.calculer(contenu, ecarts));

        String ressort = contenu.ressort() != null ? contenu.ressort() : depot.ressort();
        ResultatRapprochement resultat = new ResultatRapprochement(depot.declarationId(), depot.numeroDepot(), ressort,
            SOURCES, List.copyOf(ecarts), risque);
        services.deposer(resultat);
        log.info("Dépôt {} rapproché avec {} : {} écart(s)", depot.numeroDepot(), SOURCES, ecarts.size());
        return resultat;
    }
}
