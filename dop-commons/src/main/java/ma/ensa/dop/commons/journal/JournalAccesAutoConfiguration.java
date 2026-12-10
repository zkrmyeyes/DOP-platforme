package ma.ensa.dop.commons.journal;

import ma.ensa.dop.commons.evenements.EvenementsAutoConfiguration;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

import java.util.List;

/**
 * S67 - Journal des accès, actif dès que le service liste ses chemins métier :
 *   dop.journal.chemins=/declarations/**
 * Proxies dont l'en-tête X-Real-IP est cru : dop.journal.proxies-de-confiance (expression régulière).
 */
@AutoConfiguration(after = EvenementsAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "dop.journal", name = "chemins")
public class JournalAccesAutoConfiguration {

    @Bean
    ResolveurIpClient resolveurIpClient(
        @Value("${dop.journal.proxies-de-confiance:" + ResolveurIpClient.PROXIES_PAR_DEFAUT + "}") String proxies) {
        return new ResolveurIpClient(proxies);
    }

    @Bean
    FilterRegistrationBean<JournalAccesFilter> journalAccesFilter(
        PublicateurEvenements publicateur, ResolveurIpClient ips,
        @Value("${spring.application.name:inconnu}") String service,
        @Value("${dop.journal.chemins}") List<String> chemins) {
        FilterRegistrationBean<JournalAccesFilter> inscription =
            new FilterRegistrationBean<>(new JournalAccesFilter(publicateur, ips, service, chemins));
        inscription.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 10);   // après Spring Security
        return inscription;
    }
}
