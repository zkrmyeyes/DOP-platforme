package ma.ensa.dop.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S61 - « Aucun secret versionné » : dans config-repo/, chaque mot de passe, clé ou jeton n'est qu'une ${VARIABLE}
 * sans valeur par défaut, déclarée dans .env.example (pour que l'exploitant sache qu'il doit la fournir). Même règle
 * pour un mot de passe placé dans une adresse (http://compte:${VARIABLE}@hote).
 */
class ConfigRepoSansSecretTests {
    static final Path CONFIG_REPO = Path.of("..", "config-repo");
    static final Path ENV_EXEMPLE = Path.of("..", ".env.example");

    /** Clés qui désignent un secret : nom de propriété terminé par l'un de ces mots. */
    static final Pattern CLE_SECRETE = Pattern.compile(
        "(?i).*(password|passwd|secret|token|credentials?|private[-_]?key|api[-_]?key|encryption[-_]?key|keystore)$");
    /** Une variable seule, sans valeur par défaut : ${NOM}. */
    static final Pattern VARIABLE_SEULE = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)}");
    /** Mot de passe dans une adresse : schema://compte:motdepasse@hote */
    static final Pattern MOT_DE_PASSE_DANS_URL = Pattern.compile("://[^/\\s:@]+:([^@\\s]+)@");

    static Map<String, Map<String, String>> proprietesDuDepot() throws IOException {
        Map<String, Map<String, String>> parFichier = new TreeMap<>();
        try (Stream<Path> fichiers = Files.list(CONFIG_REPO)) {
            for (Path f : fichiers.sorted().toList()) {
                String nom = f.getFileName().toString();
                Properties p = new Properties();
                if (nom.endsWith(".yml") || nom.endsWith(".yaml")) {
                    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
                    yaml.setResources(new FileSystemResource(f));
                    p = yaml.getObject();
                } else if (nom.endsWith(".properties")) {
                    try (var lecteur = Files.newBufferedReader(f)) { p.load(lecteur); }
                } else {
                    throw new AssertionError("config-repo/" + nom + " : seuls des fichiers .yml ou .properties sont attendus");
                }
                Map<String, String> valeurs = new TreeMap<>();
                p.forEach((k, v) -> valeurs.put(k.toString(), v.toString()));
                parFichier.put(nom, valeurs);
            }
        }
        return parFichier;
    }

    static Set<String> variablesDeEnvExemple() throws IOException {
        return Files.readAllLines(ENV_EXEMPLE).stream()
            .map(String::trim)
            .filter(l -> l.matches("[A-Z][A-Z0-9_]*=.*"))
            .map(l -> l.substring(0, l.indexOf('=')))
            .collect(Collectors.toSet());
    }

    @Test void secrets_are_only_variables_without_default_value_declared_in_env_example() throws IOException {
        Set<String> declarees = variablesDeEnvExemple();
        List<String> fautes = new ArrayList<>();
        List<String> secretsVus = new ArrayList<>();
        proprietesDuDepot().forEach((fichier, valeurs) -> valeurs.forEach((cle, valeur) -> {
            String ou = "config-repo/" + fichier + " : " + cle;
            if (CLE_SECRETE.matcher(cle).matches()) {
                Matcher m = VARIABLE_SEULE.matcher(valeur);
                if (!m.matches()) fautes.add(ou + " doit valoir ${VARIABLE}, sans valeur par défaut");
                else secretsVus.add(m.group(1));
            }
            Matcher url = MOT_DE_PASSE_DANS_URL.matcher(valeur);
            while (url.find()) {
                Matcher m = VARIABLE_SEULE.matcher(url.group(1));
                if (!m.matches()) fautes.add(ou + " : mot de passe en clair dans une adresse");
                else secretsVus.add(m.group(1));
            }
        }));
        secretsVus.stream().filter(v -> !declarees.contains(v))
            .forEach(v -> fautes.add("${" + v + "} utilisée dans config-repo/ mais absente de .env.example"));

        assertThat(fautes).isEmpty();
        // Le contrôle porte bien sur quelque chose : le mot de passe de l'annuaire est dans l'adresse de l'annuaire.
        assertThat(secretsVus).contains("EUREKA_PASSWORD");
    }

    @Test void the_rule_catches_secrets_written_in_clear() {
        assertThat(CLE_SECRETE.matcher("spring.datasource.password").matches()).isTrue();
        assertThat(CLE_SECRETE.matcher("dop.jwt.secret").matches()).isTrue();
        assertThat(CLE_SECRETE.matcher("dop.recepisse.keystore-password").matches()).isTrue();
        assertThat(CLE_SECRETE.matcher("dop.declaration.encryption-key").matches()).isTrue();
        assertThat(CLE_SECRETE.matcher("dop.recepisse.keystore").matches()).isTrue();
        assertThat(CLE_SECRETE.matcher("spring.cloud.gateway.server.webflux.default-filters[0].args.key-resolver").matches())
            .isFalse();
        assertThat(CLE_SECRETE.matcher("default-filters[0].args.redis-rate-limiter.requestedTokens").matches()).isFalse();
        assertThat(VARIABLE_SEULE.matcher("${DB_PASSWORD}").matches()).isTrue();
        assertThat(VARIABLE_SEULE.matcher("${DB_PASSWORD:valeur-par-defaut}").matches()).isFalse();
        assertThat(VARIABLE_SEULE.matcher("motdepasse").matches()).isFalse();
        Matcher url = MOT_DE_PASSE_DANS_URL.matcher("http://eureka:en-clair@discovery-service:8761/eureka/");
        assertThat(url.find()).isTrue();
        assertThat(url.group(1)).isEqualTo("en-clair");
    }
}
