package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.repository.BeneficiaireRepository;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S18 - Tests d'intégration : conjoint et enfants mineurs d'un brouillon. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class BeneficiaireFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final LocalDate AUJOURDHUI = LocalDate.now(ZoneId.of("Africa/Casablanca"));

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired BeneficiaireRepository beneficiaires;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() { declarations.deleteAll(); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private static String beneficiaire(String lien, String nom, String prenom, LocalDate naissance) {
        return "{\"lienParente\":\"%s\",\"nom\":\"%s\",\"prenom\":\"%s\",\"dateNaissance\":\"%s\"}"
            .formatted(lien, nom, prenom, naissance);
    }
    private static String conjoint() { return beneficiaire("CONJOINT", "Alaoui", "Nadia", LocalDate.of(1985, 3, 12)); }
    private static String enfant(int ans) {
        return beneficiaire("ENFANT_MINEUR", "Alaoui", "Yassine", AUJOURDHUI.minusYears(ans));
    }

    private long creerDeclaration(RequestPostProcessor user, String type) throws Exception {
        String json = mvc.perform(post("/declarations").with(user).contentType(JSON).content("{\"type\":\"" + type + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private long ajouter(RequestPostProcessor user, long declarationId, String body) throws Exception {
        String json = mvc.perform(post(url(declarationId)).with(user).contentType(JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private static String url(long declarationId) { return "/declarations/" + declarationId + "/beneficiaires"; }

    // ================= Ajout =================

    @Test void adds_a_spouse_and_minor_children_with_their_relationship() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(conjoint()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.lienParente").value("CONJOINT"))
            .andExpect(jsonPath("$.nom").value("Alaoui"))
            .andExpect(jsonPath("$.prenom").value("Nadia"))
            .andExpect(jsonPath("$.dateNaissance").value("1985-03-12"));
        ajouter(sara(), decl, enfant(10));
        ajouter(sara(), decl, enfant(3));

        mvc.perform(get(url(decl)).with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[0].lienParente").value("CONJOINT"))
            .andExpect(jsonPath("$[1].lienParente").value("ENFANT_MINEUR"));
    }

    // ================= Âge des enfants =================

    @Test void a_child_aged_17_is_accepted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        String presqueMajeur = beneficiaire("ENFANT_MINEUR", "A", "B", AUJOURDHUI.minusYears(18).plusDays(1));
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(presqueMajeur)).andExpect(status().isCreated());
    }

    @Test void an_adult_child_is_rejected_with_a_clear_message() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(enfant(18)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].champ").value("dateNaissance"))
            .andExpect(jsonPath("$.details[0].message").value("un enfant déclaré doit être mineur (moins de 18 ans)"));
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(enfant(25))).andExpect(status().isBadRequest());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void a_minor_cannot_be_turned_into_an_adult_child_by_update() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouter(sara(), decl, enfant(5));
        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON).content(enfant(30)))
            .andExpect(status().isBadRequest());
    }

    // ================= Validation =================

    @Test void invalid_beneficiaries_are_rejected() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        String[] invalides = {
            beneficiaire("CONJOINT", "", "Nadia", LocalDate.of(1985, 1, 1)),            // nom vide
            beneficiaire("CONJOINT", "Alaoui", "", LocalDate.of(1985, 1, 1)),           // prénom vide
            beneficiaire("ONCLE", "Alaoui", "Nadia", LocalDate.of(1985, 1, 1)),         // lien inconnu
            beneficiaire("ENFANT_MINEUR", "A", "B", AUJOURDHUI.plusDays(1)),            // né dans le futur
            "{\"lienParente\":\"CONJOINT\",\"nom\":\"A\",\"prenom\":\"B\",\"dateNaissance\":\"12/03/1985\"}", // mauvais format
            "{\"lienParente\":\"CONJOINT\",\"nom\":\"A\",\"prenom\":\"B\"}",              // date manquante
            "{}"
        };
        for (String corps : invalides)
            mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(corps)).andExpect(status().isBadRequest());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.length()").value(0));
    }

    // ================= Modification / suppression =================

    @Test void a_beneficiary_can_be_updated_then_deleted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouter(sara(), decl, conjoint());
        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON)
                .content(beneficiaire("CONJOINT", "Bennani", "Nadia", LocalDate.of(1986, 3, 12))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nom").value("Bennani"));
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNoContent());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    @Test void a_beneficiary_cannot_be_reached_through_another_declaration() throws Exception {
        long initiale = creerDeclaration(sara(), "INITIALE");
        long cessation = creerDeclaration(sara(), "CESSATION");
        long id = ajouter(sara(), initiale, conjoint());
        mvc.perform(put(url(cessation) + "/" + id).with(sara()).contentType(JSON).content(conjoint()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(cessation) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    // ================= Isolation, verrouillage, sécurité =================

    @Test void another_agent_cannot_see_or_touch_my_beneficiaries() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouter(sara(), decl, conjoint());
        mvc.perform(get(url(decl)).with(omar())).andExpect(status().isNotFound());
        mvc.perform(post(url(decl)).with(omar()).contentType(JSON).content(conjoint())).andExpect(status().isNotFound());
        mvc.perform(put(url(decl) + "/" + id).with(omar()).contentType(JSON).content(conjoint()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(decl) + "/" + id).with(omar())).andExpect(status().isNotFound());
    }

    @Test void a_submitted_declaration_is_read_only() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouter(sara(), decl, conjoint());
        Declaration d = declarations.findById(decl).orElseThrow();
        d.soumettre(Instant.now());
        declarations.save(d);

        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(enfant(4))).andExpect(status().isConflict());
        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON).content(conjoint()))
            .andExpect(status().isConflict());
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isConflict());
        mvc.perform(get(url(decl)).with(sara())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void the_number_of_beneficiaries_is_capped() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        for (int i = 0; i < 30; i++) ajouter(sara(), decl, enfant(1 + i % 17));
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(enfant(2))).andExpect(status().isConflict());
    }

    @Test void names_and_birth_dates_are_encrypted_in_the_database() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouter(sara(), decl, conjoint());
        Map<String, Object> ligne = jdbc.queryForMap("SELECT nom, prenom, date_naissance FROM beneficiaires");
        assertThat(ligne.get("NOM").toString()).startsWith("v1:").doesNotContain("Alaoui");
        assertThat(ligne.get("PRENOM").toString()).startsWith("v1:").doesNotContain("Nadia");
        assertThat(ligne.get("DATE_NAISSANCE").toString()).startsWith("v1:").doesNotContain("1985");
    }

    @Test void deleting_a_declaration_removes_its_beneficiaries() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouter(sara(), decl, conjoint());
        assertThat(beneficiaires.count()).isEqualTo(1);
        declarations.deleteAll();
        assertThat(beneficiaires.count()).isZero();
    }

    @Test void only_declarants_can_use_the_endpoints() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(as("MAGISTRAT", "m@test.ma")).contentType(JSON).content(conjoint()))
            .andExpect(status().isForbidden());
        mvc.perform(get(url(decl)).with(as("ADMIN", "a@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get(url(decl))).andExpect(status().isUnauthorized());
    }
}
