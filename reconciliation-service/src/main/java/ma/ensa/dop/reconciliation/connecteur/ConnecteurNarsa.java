package ma.ensa.dop.reconciliation.connecteur;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.ensa.dop.reconciliation.client.IdentiteAgent;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Fiche;
import org.springframework.stereotype.Component;

import java.util.List;

/** S31 - Sécurité routière (NARSA), simulée : véhicules immatriculés au nom de l'agent. */
@Component
public class ConnecteurNarsa extends ConnecteurSimule<Vehicule> {
    public ConnecteurNarsa(ObjectMapper json) { super(json, "narsa.json", Vehicule.class); }

    @Override
    public Administration source() { return Administration.NARSA; }

    public List<Fiche<Vehicule>> vehicules(IdentiteAgent agent) {
        return fichesDe(agent, Vehicule::cin, Vehicule::nom, Vehicule::prenom);
    }
}
