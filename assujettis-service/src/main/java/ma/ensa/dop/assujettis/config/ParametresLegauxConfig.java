package ma.ensa.dop.assujettis.config;

import ma.ensa.dop.commons.parametres.DefinitionParametre;
import ma.ensa.dop.commons.parametres.Unite;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * S73 - Délai légal de la déclaration initiale, modifiable par l'administrateur
 * (GET/PUT /assujettis/parametres-legaux). Valeur par défaut : application.yml (dop.legal.*).
 * Il s'applique aux agents importés ou mis à jour ensuite ; les échéances déjà calculées ne changent pas.
 * S37 - Nombre de jours avant l'échéance où l'agent reçoit un rappel (réglage de la plateforme, pas un délai légal).
 */
@Configuration
public class ParametresLegauxConfig {
    public static final String DELAI_DECLARATION_INITIALE = "DELAI_DECLARATION_INITIALE";
    public static final String DELAI_RAPPEL_ECHEANCE = "DELAI_RAPPEL_ECHEANCE";

    @Bean
    DefinitionParametre delaiDeclarationInitiale(@Value("${dop.legal.delai-declaration-mois:3}") int defaut) {
        return new DefinitionParametre(DELAI_DECLARATION_INITIALE, "Délai de la déclaration initiale après l'entrée en fonction",
            Unite.MOIS, defaut, 0, 12, "Loi n° 54-06 : déclaration dans les 3 mois suivant la nomination");
    }

    @Bean
    DefinitionParametre delaiRappelEcheance(@Value("${dop.legal.rappel-echeance-jours:15}") int defaut) {
        return new DefinitionParametre(DELAI_RAPPEL_ECHEANCE, "Rappel avant l'échéance de la déclaration initiale",
            Unite.JOURS, defaut, 1, 60, "Plateforme (S37) : rappel à l'agent, pas un délai légal");
    }
}
