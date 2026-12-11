package ma.ensa.dop.commons.test;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.DynamicTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S54 / NF-03 - Matrice des accès d'un service, éprouvée de bout en bout à chaque build : filtre JWT réel du service
 * (signature, émetteur, expiration, conversion des claims role / ressort), puis règles {@code @PreAuthorize}.
 * <p>
 * Le test d'un service déclare, pour chacun de ses points d'entrée HTTP, qui y a droit : {@link #publique public}
 * (étapes de connexion), {@link #authentifie tout utilisateur connecté} (le contrôle fin porte alors sur la propriété
 * de la donnée), {@link #reserve réservé à des rôles} ou {@link #interne réservé à un compte de service} (S31 : appel
 * entre services sur /interne/**, HTTP Basic). {@link #verifications()} en tire les tests suivants :
 * <ul>
 *   <li>la matrice couvre exactement les points d'entrée du service : un point d'entrée ajouté sans être déclaré fait
 *       échouer le build ;</li>
 *   <li>chaque point d'entrée non public porte une règle {@code @PreAuthorize} explicite (méthode ou classe) ;</li>
 *   <li>sans jeton, ou avec le jeton intermédiaire de la double authentification (claim {@code purpose}) : 401 ;</li>
 *   <li>chaque rôle non autorisé : 403 émis par la couche d'autorisation (en-tête {@code WWW-Authenticate} portant
 *       {@code insufficient_scope}), et non un refus métier qui masquerait l'absence de règle ;</li>
 *   <li>chaque rôle autorisé : ni le 401 ni le 403 de la couche de sécurité (la réponse métier, 200, 400, 404, 409,
 *       ou même un 401 « code MFA invalide » porteur d'un message, n'est pas jugée ici) ;</li>
 *   <li>ABAC, si le point d'entrée l'exige ({@link Regle#ressortExige()}) : un magistrat sans ressort est refusé (403) ;</li>
 *   <li>jetons altérés (expiré, autre clé, autre émetteur, {@code "alg":"none"}) : 401 ;</li>
 *   <li>point d'entrée interne : 401 sans identifiants, avec un mauvais mot de passe et avec le jeton de chaque rôle
 *       (un utilisateur n'y entre jamais) ; le compte de service déclaré passe les contrôles d'accès.</li>
 * </ul>
 * Les résultats observés sont écrits dans {@code target/rbac-abac/<service>.md}, que la CI publie dans son résumé.
 * Rappel : la validation du corps ({@code @Valid}) précède {@code @PreAuthorize} ; un point d'entrée à corps JSON
 * reçoit donc un {@link Regle#corps(String) corps d'exemple valide}, sans quoi un rôle refusé obtiendrait 400.
 */
public final class MatriceAcces {

    /** Secret HS256 des tests uniquement (même valeur que les autres tests des services). */
    public static final String SECRET_TEST = "test-only-secret-0123456789-abcdefghij";
    /** Ressort porté par le jeton du magistrat de la matrice. */
    public static final String RESSORT = "CRC_RABAT";

    /** Rôles de la plateforme (claim "role" du jeton émis par auth-service). */
    public enum Role { DECLARANT, AUTORITE_TUTELLE, MAGISTRAT, ADMIN }

    enum Acces { PUBLIC, AUTHENTIFIE, RESERVE, INTERNE }

    private static final String ANONYME = "Anonyme";
    private static final String JETON_MFA = "Jeton MFA intermédiaire";
    private static final String SANS_RESSORT = "Magistrat sans ressort";
    private static final String COMPTE_SERVICE = "Compte de service";
    private static final List<String> COLONNES = Stream.concat(
        Stream.of(ANONYME, JETON_MFA), Stream.concat(Arrays.stream(Role.values()).map(Enum::name),
            Stream.of(SANS_RESSORT, COMPTE_SERVICE)))
        .toList();

    /** Règle d'accès d'un point d'entrée, et de quoi fabriquer une requête valide pour l'éprouver. */
    public static final class Regle {
        private final String cle;
        private final String methode;
        private final String motif;
        private final Acces acces;
        private final Set<Role> roles;
        private String corps;
        private MockMultipartFile fichier;
        private String exemple;
        private boolean ressortExige;
        private String compte;

        private Regle(String cle, Acces acces, Set<Role> roles) {
            String[] parties = cle.trim().split("\\s+", 2);
            if (parties.length != 2 || !parties[1].startsWith("/"))
                throw new IllegalArgumentException("Point d'entrée attendu sous la forme \"GET /chemin\" : " + cle);
            this.methode = parties[0].toUpperCase(Locale.ROOT);
            this.motif = parties[1];
            this.cle = methode + " " + motif;
            this.acces = acces;
            this.roles = roles;
        }

        /** Corps JSON d'exemple, valide : la validation précède le contrôle des rôles. */
        public Regle corps(String json) { this.corps = json; return this; }

        /** Fichier d'exemple d'un envoi multipart. */
        public Regle fichier(String parametre, String nom, String type, String contenu) {
            this.fichier = new MockMultipartFile(parametre, nom, type, contenu.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        /** Chemin concret à appeler, quand remplacer chaque variable du motif par 1 ne convient pas. */
        public Regle exemple(String chemin) { this.exemple = chemin; return this; }

        /** ABAC : le point d'entrée ne sert un magistrat que dans son ressort ; sans ressort, il est refusé (403). */
        public Regle ressortExige() {
            if (!roles.contains(Role.MAGISTRAT))
                throw new IllegalStateException(cle + " : ressortExige() ne vaut que pour un point d'entrée du magistrat");
            this.ressortExige = true;
            return this;
        }

        String attendu() {
            return switch (acces) {
                case PUBLIC -> "public";
                case AUTHENTIFIE -> "connecté";
                case RESERVE -> roles.stream().map(Enum::name).collect(Collectors.joining(", "));
                case INTERNE -> "service " + compte;
            };
        }
    }

    private final MockMvc mvc;
    private final Environment env;
    private final String service;
    private final String secret;
    private final String emetteur;
    private final Map<String, HandlerMethod> pointsEntree;
    private final Map<String, Regle> regles = new LinkedHashMap<>();
    private final Map<String, Map<String, String>> observe = new LinkedHashMap<>();
    private final Map<String, String> jetonsAlteres = new LinkedHashMap<>();
    private int verifications;
    private int ecarts;

    private MatriceAcces(ApplicationContext contexte, MockMvc mvc) {
        Environment env = contexte.getEnvironment();
        this.mvc = mvc;
        this.env = env;
        this.service = env.getProperty("spring.application.name", "service");
        this.secret = env.getRequiredProperty("dop.jwt.secret");
        this.emetteur = env.getRequiredProperty("dop.jwt.issuer");
        this.pointsEntree = decouvrir(contexte);
    }

    /** Matrice du service dont {@code contexte} est le contexte Spring de test (avec MockMvc). */
    public static MatriceAcces pour(ApplicationContext contexte, MockMvc mvc) {
        return new MatriceAcces(contexte, mvc);
    }

    /** Point d'entrée public (étape de connexion) : le corps de la requête porte la preuve. */
    public Regle publique(String pointEntree) {
        return ajouter(new Regle(pointEntree, Acces.PUBLIC, EnumSet.noneOf(Role.class)));
    }

    /** Point d'entrée ouvert à tout utilisateur connecté ; chacun n'y atteint que ses propres données. */
    public Regle authentifie(String pointEntree) {
        return ajouter(new Regle(pointEntree, Acces.AUTHENTIFIE, EnumSet.allOf(Role.class)));
    }

    /** Point d'entrée réservé à ces rôles. */
    public Regle reserve(String pointEntree, Role premier, Role... autres) {
        return ajouter(new Regle(pointEntree, Acces.RESERVE, EnumSet.of(premier, autres)));
    }

    /**
     * S31 - Point d'entrée interne (/interne/**), réservé au compte de service {@code compte} (HTTP Basic, mot de
     * passe lu dans {@code dop.interne.comptes.<compte>.password}) : aucun jeton d'utilisateur ne l'ouvre.
     */
    public Regle interne(String pointEntree, String compte) {
        Regle r = new Regle(pointEntree, Acces.INTERNE, EnumSet.noneOf(Role.class));
        r.compte = compte;
        return ajouter(r);
    }

    private Regle ajouter(Regle r) {
        if (regles.putIfAbsent(r.cle, r) != null) throw new IllegalStateException("Point d'entrée déclaré deux fois : " + r.cle);
        return r;
    }

    /** Tous les tests de la matrice, le rapport en dernier. */
    public Stream<DynamicNode> verifications() {
        List<DynamicNode> noeuds = new ArrayList<>();
        noeuds.add(DynamicTest.dynamicTest("la matrice couvre exactement les points d'entrée du service", this::couverture));
        noeuds.add(DynamicTest.dynamicTest("chaque point d'entrée non public porte une règle @PreAuthorize", this::reglesExplicites));
        regles.values().forEach(r -> noeuds.add(DynamicContainer.dynamicContainer(r.cle + " (" + r.attendu() + ")", tests(r))));
        noeuds.add(DynamicContainer.dynamicContainer("jetons altérés", jetonsAlteres()));
        noeuds.add(DynamicTest.dynamicTest("rapport target/rbac-abac/" + service + ".md", this::rapport));
        return noeuds.stream();
    }

    // ------------------------------------------------------------------ découverte et contrôles statiques

    private static Map<String, HandlerMethod> decouvrir(ApplicationContext contexte) {
        RequestMappingHandlerMapping correspondances =
            contexte.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        Map<String, HandlerMethod> points = new TreeMap<>();
        correspondances.getHandlerMethods().forEach((info, methode) -> {
            if (methode.getBeanType().getName().startsWith("org.springframework.")) return;   // /error de Spring Boot
            Set<RequestMethod> verbes = info.getMethodsCondition().getMethods();
            for (String motif : info.getPatternValues()) {
                if (verbes.isEmpty()) points.put("ANY " + motif, methode);
                verbes.forEach(v -> points.put(v.name() + " " + motif, methode));
            }
        });
        return points;
    }

    private void couverture() {
        Set<String> nonDeclares = new TreeSet<>(pointsEntree.keySet());
        nonDeclares.removeAll(regles.keySet());
        Set<String> inexistants = new TreeSet<>(regles.keySet());
        inexistants.removeAll(pointsEntree.keySet());
        assertThat(nonDeclares).as("points d'entrée du service absents de la matrice (déclarez leur règle d'accès)").isEmpty();
        assertThat(inexistants).as("règles de la matrice sans point d'entrée correspondant").isEmpty();
    }

    private void reglesExplicites() {
        List<String> sansRegle = regles.values().stream()
            .filter(r -> r.acces != Acces.PUBLIC && pointsEntree.containsKey(r.cle))
            .filter(r -> regleDe(pointsEntree.get(r.cle)) == null)
            .map(r -> r.cle).toList();
        assertThat(sansRegle).as("points d'entrée protégés sans @PreAuthorize explicite").isEmpty();
    }

    private static PreAuthorize regleDe(HandlerMethod methode) {
        PreAuthorize regle = AnnotatedElementUtils.findMergedAnnotation(methode.getMethod(), PreAuthorize.class);
        return regle != null ? regle : AnnotatedElementUtils.findMergedAnnotation(methode.getBeanType(), PreAuthorize.class);
    }

    // ------------------------------------------------------------------ tests dynamiques d'un point d'entrée

    private Stream<DynamicNode> tests(Regle r) {
        List<DynamicNode> tests = new ArrayList<>();
        tests.add(DynamicTest.dynamicTest("requête d'exemple complète", () -> exempleComplet(r)));
        if (r.acces == Acces.PUBLIC) {
            tests.add(DynamicTest.dynamicTest("sans jeton : accessible", () -> autorise(r, ANONYME, null)));
            return tests.stream();
        }
        tests.add(DynamicTest.dynamicTest("sans jeton : 401", () -> nonAuthentifie(r, ANONYME, null)));
        if (r.acces == Acces.INTERNE) return Stream.concat(tests.stream(), testsInternes(r));
        Role porteur = r.roles.stream().findFirst().orElse(Role.ADMIN);
        tests.add(DynamicTest.dynamicTest("jeton intermédiaire MFA : 401",
            () -> nonAuthentifie(r, JETON_MFA, jeton(porteur, true, c -> c.claim("purpose", "mfa")))));
        for (Role role : Role.values()) {
            String jeton = jeton(role, true, c -> { });
            if (r.roles.contains(role))
                tests.add(DynamicTest.dynamicTest(role + " : autorisé", () -> autorise(r, role.name(), jeton)));
            else
                tests.add(DynamicTest.dynamicTest(role + " : 403", () -> refuse(r, role.name(), jeton)));
        }
        if (r.ressortExige)
            tests.add(DynamicTest.dynamicTest("magistrat sans ressort : 403",
                () -> refusMetier(r, jeton(Role.MAGISTRAT, false, c -> { }))));
        return tests.stream();
    }

    /** Point d'entrée interne : aucun jeton d'utilisateur ne l'ouvre ; seul le compte de service déclaré y entre. */
    private Stream<DynamicNode> testsInternes(Regle r) {
        List<DynamicNode> tests = new ArrayList<>();
        tests.add(DynamicTest.dynamicTest("jeton intermédiaire MFA : 401",
            () -> nonAuthentifie(r, JETON_MFA, jeton(Role.ADMIN, true, c -> c.claim("purpose", "mfa")))));
        for (Role role : Role.values()) {
            String jeton = jeton(role, true, c -> { });
            tests.add(DynamicTest.dynamicTest(role + " : 401 (jeton d'utilisateur refusé)", () -> nonAuthentifie(r, role.name(), jeton)));
        }
        String motDePasse = env.getProperty("dop.interne.comptes." + r.compte + ".password");
        tests.add(DynamicTest.dynamicTest("compte de service " + r.compte + " : autorisé", () -> {
            assertThat(motDePasse).as("dop.interne.comptes." + r.compte + ".password (propriétés de test)").isNotBlank();
            MockHttpServletResponse rep = appeler(r, null, basic(r.compte, motDePasse));
            boolean ok = !refusAuthentification(rep) && !refusAutorisation(rep) && rep.getStatus() != 403;
            noter(r, COMPTE_SERVICE, ok, (ok ? "✅ " : "❌ ") + rep.getStatus());
            assertThat(ok).as(r.cle + " [" + COMPTE_SERVICE + "] doit passer les contrôles d'accès, statut " + rep.getStatus()).isTrue();
        }));
        tests.add(DynamicTest.dynamicTest("compte de service, mauvais mot de passe : 401", () -> {
            MockHttpServletResponse rep = appeler(r, null, basic(r.compte, "mauvais-mot-de-passe-0123456789"));
            assertThat(rep.getStatus()).as(r.cle + " [mauvais mot de passe]").isEqualTo(401);
            assertThat(refusAuthentification(rep)).as("le 401 doit venir de la couche d'authentification").isTrue();
        }));
        return tests.stream();
    }

    private static String basic(String compte, String motDePasse) {
        return "Basic " + Base64.getEncoder().encodeToString((compte + ":" + motDePasse).getBytes(StandardCharsets.UTF_8));
    }

    private void exempleComplet(Regle r) {
        HandlerMethod methode = pointsEntree.get(r.cle);
        if (methode == null) return;   // signalé par le test de couverture
        for (MethodParameter p : methode.getMethodParameters()) {
            RequestBody corps = p.getParameterAnnotation(RequestBody.class);
            if (corps != null && corps.required())
                assertThat(r.corps).as(r.cle + " attend un corps JSON : déclarez un corps d'exemple valide (.corps(...))").isNotNull();
            if (attendFichier(p))
                assertThat(r.fichier).as(r.cle + " attend un fichier : déclarez-le (.fichier(...))").isNotNull();
        }
    }

    private static boolean attendFichier(MethodParameter p) {
        Class<?> type = p.getParameterType();
        if (MultipartFile.class.isAssignableFrom(type)) return true;
        if (type.isArray()) return MultipartFile.class.isAssignableFrom(type.getComponentType());
        return List.class.isAssignableFrom(type)
            && p.getGenericParameterType().getTypeName().contains(MultipartFile.class.getName());
    }

    private void nonAuthentifie(Regle r, String colonne, String jeton) throws Exception {
        MockHttpServletResponse rep = appeler(r, jeton);
        boolean ok = refusAuthentification(rep);
        noter(r, colonne, ok, (ok ? "🔒 " : "❌ ") + rep.getStatus());
        assertThat(rep.getStatus()).as(r.cle + " [" + colonne + "]").isEqualTo(401);
        assertThat(ok).as(r.cle + " [" + colonne + "] : le 401 doit venir de la couche d'authentification").isTrue();
    }

    private void refuse(Regle r, String colonne, String jeton) throws Exception {
        MockHttpServletResponse rep = appeler(r, jeton);
        boolean ok = refusAutorisation(rep);
        noter(r, colonne, ok, (ok ? "⛔ " : "❌ ") + rep.getStatus());
        assertThat(rep.getStatus()).as(r.cle + " [" + colonne + "]").isEqualTo(403);
        assertThat(ok).as(r.cle + " [" + colonne + "] : le 403 doit venir de la couche d'autorisation (insufficient_scope)")
            .isTrue();
    }

    private void autorise(Regle r, String colonne, String jeton) throws Exception {
        MockHttpServletResponse rep = appeler(r, jeton);
        boolean ok = !refusAuthentification(rep) && !refusAutorisation(rep);
        noter(r, colonne, ok, (ok ? "✅ " : "❌ ") + rep.getStatus());
        assertThat(ok).as(r.cle + " [" + colonne + "] doit passer les contrôles d'accès, statut " + rep.getStatus()).isTrue();
    }

    private void refusMetier(Regle r, String jeton) throws Exception {
        MockHttpServletResponse rep = appeler(r, jeton);
        noter(r, SANS_RESSORT, rep.getStatus() == 403, (rep.getStatus() == 403 ? "⛔ " : "❌ ") + rep.getStatus());
        assertThat(rep.getStatus()).as(r.cle + " [" + SANS_RESSORT + "]").isEqualTo(403);
    }

    /**
     * 401 de la couche d'authentification : en-tête WWW-Authenticate (jeton absent ou invalide, RFC 6750) ou réponse
     * sans corps (point d'entrée d'auth-service). Un 401 porteur d'un message vient du métier, après les contrôles
     * d'accès (ex. « Code MFA invalide »).
     */
    private static boolean refusAuthentification(MockHttpServletResponse rep) {
        return rep.getStatus() == 401
            && (rep.getHeader(HttpHeaders.WWW_AUTHENTICATE) != null || rep.getContentAsByteArray().length == 0);
    }

    /** 403 de la couche d'autorisation (BearerTokenAccessDeniedHandler), par opposition à un refus métier. */
    private static boolean refusAutorisation(MockHttpServletResponse rep) {
        String entete = rep.getHeader(HttpHeaders.WWW_AUTHENTICATE);
        return rep.getStatus() == 403 && entete != null && entete.contains("insufficient_scope");
    }

    private MockHttpServletResponse appeler(Regle r, String jeton) throws Exception {
        return appeler(r, jeton == null ? null : "Bearer " + jeton, null);
    }

    private MockHttpServletResponse appeler(Regle r, String bearer, String basic) throws Exception {
        String chemin = r.exemple != null ? r.exemple : r.motif.replaceAll("\\{[^}/]+}", "1");
        MockHttpServletRequestBuilder requete;
        if (r.fichier != null) {
            requete = MockMvcRequestBuilders.multipart(HttpMethod.valueOf(r.methode), chemin).file(r.fichier);
        } else {
            requete = MockMvcRequestBuilders.request(HttpMethod.valueOf(r.methode), chemin);
            if (r.corps != null) requete.contentType(MediaType.APPLICATION_JSON).content(r.corps);
        }
        if (bearer != null) requete.header(HttpHeaders.AUTHORIZATION, bearer);
        if (basic != null) requete.header(HttpHeaders.AUTHORIZATION, basic);
        return mvc.perform(requete).andReturn().getResponse();
    }

    private synchronized void noter(Regle r, String colonne, boolean ok, String cellule) {
        verifications++;
        if (!ok) ecarts++;
        observe.computeIfAbsent(r.cle, k -> new LinkedHashMap<>()).put(colonne, cellule);
    }

    // ------------------------------------------------------------------ jetons

    private String jeton(Role role, boolean avecRessort, Consumer<JwtClaimsSet.Builder> ajustement) {
        return signer(secret, revendications(role, avecRessort, emetteur, Instant.now().plus(Duration.ofMinutes(5)), ajustement));
    }

    private static JwtClaimsSet revendications(Role role, boolean avecRessort, String emetteur, Instant expiration,
                                               Consumer<JwtClaimsSet.Builder> ajustement) {
        JwtClaimsSet.Builder c = JwtClaimsSet.builder()
            .issuer(emetteur)
            .subject(role.name().toLowerCase(Locale.ROOT).replace('_', '-') + "@matrice.test")
            .issuedAt(expiration.minus(Duration.ofMinutes(10)))
            .expiresAt(expiration)
            .claim("role", role.name());
        if (role == Role.MAGISTRAT && avecRessort) c.claim("ressort", RESSORT);
        ajustement.accept(c);
        return c.build();
    }

    private static String signer(String cle, JwtClaimsSet revendications) {
        var encodeur = new NimbusJwtEncoder(new ImmutableSecret<>(
            new SecretKeySpec(cle.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encodeur.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), revendications))
            .getTokenValue();
    }

    /** Jeton non signé ("alg":"none") : doit être refusé, quelles que soient ses revendications. */
    private String jetonNonSigne(Role role) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        long maintenant = Instant.now().getEpochSecond();
        String entete = "{\"alg\":\"none\",\"typ\":\"JWT\"}";
        String contenu = "{\"iss\":\"%s\",\"sub\":\"matrice@matrice.test\",\"role\":\"%s\",\"iat\":%d,\"exp\":%d}"
            .formatted(emetteur, role.name(), maintenant, maintenant + 300);
        return b64.encodeToString(entete.getBytes(StandardCharsets.UTF_8)) + "."
            + b64.encodeToString(contenu.getBytes(StandardCharsets.UTF_8)) + ".";
    }

    private Stream<DynamicNode> jetonsAlteres() {
        Regle cible = regles.values().stream().filter(r -> r.acces == Acces.RESERVE && r.corps == null && r.fichier == null)
            .findFirst()
            .orElseGet(() -> regles.values().stream().filter(r -> r.acces != Acces.PUBLIC && r.acces != Acces.INTERNE)
                .findFirst().orElse(null));
        if (cible == null) return Stream.empty();
        Role role = cible.roles.iterator().next();
        Instant dans5min = Instant.now().plus(Duration.ofMinutes(5));
        Map<String, String> jetons = new LinkedHashMap<>();
        // au-delà de la tolérance d'horloge (60 s) du validateur d'expiration
        jetons.put("expiré", signer(secret, revendications(role, true, emetteur, Instant.now().minus(Duration.ofMinutes(5)), c -> { })));
        jetons.put("signé avec une autre clé", signer("une-autre-cle-de-test-0123456789-abcdef",
            revendications(role, true, emetteur, dans5min, c -> { })));
        jetons.put("autre émetteur", signer(secret, revendications(role, true, "emetteur-inconnu", dans5min, c -> { })));
        jetons.put("non signé (alg none)", jetonNonSigne(role));
        return jetons.entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey() + " : 401 sur " + cible.cle, () -> {
            MockHttpServletResponse rep = appeler(cible, e.getValue());
            boolean ok = refusAuthentification(rep);
            synchronized (this) {
                verifications++;
                if (!ok) ecarts++;
                jetonsAlteres.put(e.getKey(), (ok ? "🔒 " : "❌ ") + rep.getStatus());
            }
            assertThat(rep.getStatus()).as("jeton " + e.getKey() + " sur " + cible.cle).isEqualTo(401);
        }));
    }

    // ------------------------------------------------------------------ rapport

    private synchronized void rapport() {
        StringBuilder md = new StringBuilder();
        md.append("### ").append(service).append("\n\n")
          .append(regles.size()).append(" points d'entrée, ").append(verifications).append(" vérifications, ")
          .append(ecarts == 0 ? "aucun écart" : ecarts + " écart(s)").append(".\n\n");
        // colonne "Magistrat sans ressort" seulement pour un service qui a des points d'entrée liés au ressort
        List<String> colonnes = COLONNES.stream()
            .filter(c -> !c.equals(SANS_RESSORT) || regles.values().stream().anyMatch(r -> r.ressortExige))
            .filter(c -> !c.equals(COMPTE_SERVICE) || regles.values().stream().anyMatch(r -> r.acces == Acces.INTERNE))
            .toList();
        md.append("| Point d'entrée | Accès attendu | ").append(String.join(" | ", colonnes)).append(" |\n")
          .append("|---|---|").append("---|".repeat(colonnes.size())).append('\n');
        regles.values().forEach(r -> {
            Map<String, String> cellules = observe.getOrDefault(r.cle, Map.of());
            md.append("| `").append(r.cle).append("` | ").append(r.attendu()).append(" | ")
              .append(colonnes.stream().map(c -> cellules.getOrDefault(c, "")).collect(Collectors.joining(" | ")))
              .append(" |\n");
        });
        if (!jetonsAlteres.isEmpty()) {
            md.append("\nJetons altérés : ");
            md.append(jetonsAlteres.entrySet().stream().map(e -> e.getKey() + " " + e.getValue())
                .collect(Collectors.joining(", "))).append(".\n");
        }
        md.append("\n🔒 401 : authentification exigée. ⛔ 403 : refus d'autorisation. ✅ : contrôles d'accès franchis ")
          .append("(code de la réponse métier). ❌ : écart avec la matrice.\n\n");
        try {
            Path dossier = Path.of(System.getProperty("basedir", "."), "target", "rbac-abac");
            Files.createDirectories(dossier);
            Files.writeString(dossier.resolve(service + ".md"), md.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
