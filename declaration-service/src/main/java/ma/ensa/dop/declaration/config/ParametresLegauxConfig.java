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
 * S37 - Nombre de jours avant l'échéance de cessation où le déclarant reçoit un rappel (réglage de la plateforme,
 * pas un délai légal).
 */
@Configuration
public class ParametresLegauxConfig {
    public static final String DELAI_DEPOT_CESSATION = "DELAI_DEPOT_CESSATION";
    public static final String DELAI_RAPPEL_ECHEANCE = "DELAI_RAPPEL_ECHEANCE";

    @Bean
    DefinitionParametre delaiDepotCessation(@Value("${dop.legal.delai-cessation-mois:2}") int defaut) {
        return new DefinitionParametre(DELAI_DEPOT_CESSATION, "Délai de dépôt de la déclaration après la cessation des fonctions",
            Unite.MOIS, defaut, 0, 12, "Loi n° 54-06 : déclaration de fin de fonctions (2 mois)");
    }

    @Bean
    DefinitionParametre delaiRappelEcheance(@Value("${dop.legal.rappel-echeance-jours:15}") int defaut) {
        return new DefinitionParametre(DELAI_RAPPEL_ECHEANCE, "Rappel avant l'échéance de la déclaration de cessation",
            Unite.JOURS, defaut, 1, 60, "Plateforme (S37) : rappel au déclarant, pas un délai légal");
    }
}
