package ma.ensa.dop.declaration.config;

import ma.ensa.dop.commons.parametres.DefinitionParametre;
import ma.ensa.dop.commons.parametres.Unite;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * S73 - Délai légal propre aux déclarations, modifiable par l'administrateur
 * (GET/PUT /declarations/parametres-legaux). Valeur par défaut : application.yml (dop.legal.*).
 * Une échéance déjà calculée garde la valeur en vigueur à sa date.
 */
@Configuration
public class ParametresLegauxConfig {
    public static final String DELAI_DEPOT_CESSATION = "DELAI_DEPOT_CESSATION";

    @Bean
    DefinitionParametre delaiDepotCessation(@Value("${dop.legal.delai-cessation-mois:2}") int defaut) {
        return new DefinitionParametre(DELAI_DEPOT_CESSATION, "Délai de dépôt de la déclaration après la cessation des fonctions",
            Unite.MOIS, defaut, 0, 12, "Loi n° 54-06 : déclaration de fin de fonctions (2 mois)");
    }
}
