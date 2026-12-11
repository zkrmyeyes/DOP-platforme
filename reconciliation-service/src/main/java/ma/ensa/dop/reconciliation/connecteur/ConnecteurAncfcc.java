package ma.ensa.dop.reconciliation.connecteur;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.ensa.dop.reconciliation.client.IdentiteAgent;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Fiche;
import org.springframework.stereotype.Component;

import java.util.List;

/** S31 - Conservation foncière (ANCFCC), simulée : titres fonciers de l'agent. */
@Component
public class ConnecteurAncfcc extends ConnecteurSimule<TitreFoncier> {
    public ConnecteurAncfcc(ObjectMapper json) { super(json, "ancfcc.json", TitreFoncier.class); }

    @Override
    public Administration source() { return Administration.ANCFCC; }

    public List<Fiche<TitreFoncier>> titres(IdentiteAgent agent) {
        return fichesDe(agent, TitreFoncier::cin, TitreFoncier::nom, TitreFoncier::prenom);
    }
}
