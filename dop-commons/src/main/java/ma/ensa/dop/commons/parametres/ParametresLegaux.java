package ma.ensa.dop.commons.parametres;

import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * S73 - Paramètres légaux d'un service (délais de la loi 54-06...) : valeur en vigueur = valeur modifiée par un
 * administrateur, sinon valeur par défaut. Lue à chaque usage : une modification s'applique aussitôt, à tous les
 * exemplaires du service. Les décisions déjà prises (échéances calculées) gardent la valeur de leur date.
 */
public class ParametresLegaux {
    private final Map<String, DefinitionParametre> definitions = new LinkedHashMap<>();
    private final ParametreLegalRepository depot;
    private final Clock clock;

    /** Résultat d'une modification : ancienne valeur (pour le journal d'audit) et paramètre à jour. */
    public record Modification(int ancienneValeur, ParametreLegalResponse parametre) { }

    public ParametresLegaux(List<DefinitionParametre> definitions, ParametreLegalRepository depot, Clock clock) {
        for (DefinitionParametre d : definitions) {
            if (this.definitions.putIfAbsent(d.code(), d) != null)
                throw new IllegalStateException("Paramètre légal déclaré deux fois : " + d.code());
        }
        this.depot = depot;
        this.clock = clock;
    }

    /** Valeur en vigueur d'un paramètre déclaré par ce service. */
    @Transactional(readOnly = true)
    public int valeur(String code) {
        DefinitionParametre d = definition(code);
        return depot.findById(code).map(ParametreLegal::getValeur).orElse(d.defaut());
    }

    @Transactional(readOnly = true)
    public List<ParametreLegalResponse> lister() {
        Map<String, ParametreLegal> modifies = depot.findAllById(definitions.keySet()).stream()
            .collect(Collectors.toMap(ParametreLegal::getCode, Function.identity()));
        return definitions.values().stream().map(d -> ParametreLegalResponse.de(d, modifies.get(d.code()))).toList();
    }

    @Transactional
    public Modification modifier(String code, int valeur, String auteur) {
        DefinitionParametre d = definition(code);
        if (!d.accepte(valeur)) throw new ValeurParametreInvalideException(d);
        Instant maintenant = clock.instant();
        ParametreLegal p = depot.findById(code).orElse(null);
        int ancienne = p == null ? d.defaut() : p.getValeur();
        if (p == null) p = new ParametreLegal(code, valeur, maintenant, auteur);
        else p.modifier(valeur, maintenant, auteur);
        return new Modification(ancienne, ParametreLegalResponse.de(d, depot.saveAndFlush(p)));
    }

    public DefinitionParametre definition(String code) {
        DefinitionParametre d = definitions.get(code);
        if (d == null) throw new ParametreInconnuException(code);
        return d;
    }
}
