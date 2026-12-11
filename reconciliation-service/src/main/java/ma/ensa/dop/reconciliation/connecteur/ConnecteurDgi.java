package ma.ensa.dop.reconciliation.connecteur;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** S31 - Direction générale des impôts (DGI), simulée : revenus imposables de l'agent pour une année (par CIN). */
@Component
public class ConnecteurDgi extends ConnecteurSimule<RevenusFiscaux> {
    public ConnecteurDgi(ObjectMapper json) { super(json, "dgi.json", RevenusFiscaux.class); }

    @Override
    public Administration source() { return Administration.DGI; }

    public Optional<RevenusFiscaux> revenus(String cin, int annee) {
        return fiches().stream().filter(r -> r.annee() == annee && r.cin().equalsIgnoreCase(cin)).findFirst();
    }
}
