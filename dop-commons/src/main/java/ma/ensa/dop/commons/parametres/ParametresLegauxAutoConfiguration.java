package ma.ensa.dop.commons.parametres;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Clock;

/**
 * S73 - Active les paramètres légaux dans un service qui déclare leur chemin (dop.parametres-legaux.chemin, ex. :
 * /declarations/parametres-legaux) et ses DefinitionParametre comme beans. Table : parametres_legaux.
 */
@AutoConfiguration(before = {HibernateJpaAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class})
@ConditionalOnProperty(prefix = "dop.parametres-legaux", name = "chemin")
@AutoConfigurationPackage(basePackageClasses = ParametreLegal.class)   // entité + dépôt des valeurs modifiées
@Import(ParametresLegauxController.class)
public class ParametresLegauxAutoConfiguration {

    @Bean
    ParametresLegaux parametresLegaux(ObjectProvider<DefinitionParametre> definitions, ParametreLegalRepository depot,
                                      ObjectProvider<Clock> horloge) {
        return new ParametresLegaux(definitions.orderedStream().toList(), depot, horloge.getIfAvailable(Clock::systemUTC));
    }
}
