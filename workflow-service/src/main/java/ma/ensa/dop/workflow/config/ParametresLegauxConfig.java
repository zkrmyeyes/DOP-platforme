package ma.ensa.dop.workflow.config;

import ma.ensa.dop.commons.parametres.DefinitionParametre;
import ma.ensa.dop.commons.parametres.Unite;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * S73 - Délais du contrôle, modifiables par l'administrateur (GET/PUT /workflow/parametres-legaux).
 * Valeurs par défaut : application.yml (dop.legal.*). Un délai modifié s'applique aux observations et mises en
 * demeure suivantes ; les échéances déjà fixées ne changent pas.
 * S37 - Nombre de jours avant l'échéance (réponse ou régularisation) où le déclarant reçoit un rappel (réglage de la
 * plateforme, pas un délai légal).
 */
@Configuration
public class ParametresLegauxConfig {
    public static final String DELAI_REPONSE_OBSERVATION = "DELAI_REPONSE_OBSERVATION";
    public static final String DELAI_REGULARISATION = "DELAI_REGULARISATION";
    public static final String DELAI_RAPPEL_ECHEANCE = "DELAI_RAPPEL_ECHEANCE";

    @Bean
    DefinitionParametre delaiReponseObservation(@Value("${dop.legal.delai-reponse-jours:60}") int defaut) {
        return new DefinitionParametre(DELAI_REPONSE_OBSERVATION, "Délai de réponse du déclarant à une observation",
            Unite.JOURS, defaut, 0, 365, "Loi n° 54-06 : réponse aux observations de la juridiction (60 jours)");
    }

    @Bean
    DefinitionParametre delaiRegularisation(@Value("${dop.legal.delai-regularisation-jours:60}") int defaut) {
        return new DefinitionParametre(DELAI_REGULARISATION, "Délai de régularisation après une mise en demeure",
            Unite.JOURS, defaut, 0, 365, "Mise en demeure (S29) : délai non fixé par le backlog, à confirmer");
    }

    @Bean
    DefinitionParametre delaiRappelEcheance(@Value("${dop.legal.rappel-echeance-jours:15}") int defaut) {
        return new DefinitionParametre(DELAI_RAPPEL_ECHEANCE, "Rappel avant l'échéance d'une réponse ou d'une régularisation",
            Unite.JOURS, defaut, 1, 60, "Plateforme (S37) : rappel au déclarant, pas un délai légal");
    }
}
