package ma.ensa.dop.reconciliation.connecteur;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.ensa.dop.reconciliation.client.IdentiteAgent;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Correspondance;
import ma.ensa.dop.reconciliation.comparaison.Fiche;
import ma.ensa.dop.reconciliation.comparaison.Texte;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * S31 - Connecteur simulé : l'administration est remplacée par un fichier de données de test (resources/simulations,
 * personnes fictives, CIN au préfixe « ZZ »), lu au démarrage. Un vrai connecteur interrogerait le service de
 * l'administration ; le reste du rapprochement ne changerait pas.
 */
abstract class ConnecteurSimule<T> {
    private final List<T> fiches;

    protected ConnecteurSimule(ObjectMapper json, String fichier, Class<T> type) {
        try (InputStream in = new ClassPathResource("simulations/" + fichier).getInputStream()) {
            this.fiches = List.copyOf(json.readValue(in, json.getTypeFactory().constructCollectionType(List.class, type)));
        } catch (IOException e) {
            throw new UncheckedIOException("Données simulées illisibles : simulations/" + fichier, e);
        }
    }

    public abstract Administration source();

    protected List<T> fiches() { return fiches; }

    /**
     * Fiches de l'agent : celles qui portent son CIN, et celles qui n'ont pas de CIN mais portent son nom (fiches
     * anciennes : homonymie possible, signalée au magistrat).
     */
    protected List<Fiche<T>> fichesDe(IdentiteAgent agent, Function<T, String> cin, Function<T, String> nom,
                                       Function<T, String> prenom) {
        return fiches.stream().map(f -> {
            String c = cin.apply(f);
            if (c != null && !c.isBlank())
                return c.trim().equalsIgnoreCase(agent.cin()) ? new Fiche<>(f, Correspondance.CIN) : null;
            return Texte.memeNom(agent.nom(), agent.prenom(), nom.apply(f), prenom.apply(f))
                ? new Fiche<>(f, Correspondance.NOM) : null;
        }).filter(Objects::nonNull).toList();
    }
}
