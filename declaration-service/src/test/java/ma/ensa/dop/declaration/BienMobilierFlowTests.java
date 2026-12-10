package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.repository.BienMobilierRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S16 - Tests d'intégration : biens mobiliers d'un brouillon. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class BienMobilierFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired BienMobilierRepository biens;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() { declarations.deleteAll(); }      // supprime aussi les biens (ON DELETE CASCADE)

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private static String bien(String categorie, String designation, String valeur) {
        return "{\"categorie\":\"%s\",\"designation\":\"%s\",\"valeurEstimee\":%s}".formatted(categorie, designation, valeur);
    }
    private static String bienValide() { return bien("VEHICULE", "Voiture Dacia Logan 2021", "120000"); }

    private long creerDeclaration(RequestPostProcessor user, String type) throws Exception {
        String json = mvc.perform(post("/declarations").with(user).contentType(JSON).content("{\"type\":\"" + type + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private long ajouterBien(RequestPostProcessor user, long declarationId, String body) throws Exception {
        String json = mvc.perform(post(url(declarationId)).with(user).contentType(JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private static String url(long declarationId) { return "/declarations/" + declarationId + "/biens-mobiliers"; }

    @Test void adds_a_movable_asset() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(bienValide()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.categorie").value("VEHICULE"))
            .andExpect(jsonPath("$.designation").value("Voiture Dacia Logan 2021"))
            .andExpect(jsonPath("$.valeurEstimee").value(120000.0));
    }

    @Test void several_assets_are_listed_in_order_with_their_total() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouterBien(sara(), decl, bien("VEHICULE", "Voiture", "120000"));
        ajouterBien(sara(), decl, bien("VALEURS_MOBILIERES", "Actions Maroc Telecom", "15000.50"));
        ajouterBien(sara(), decl, bien("BIJOUX_OBJETS_PRECIEUX", "Bijoux en or", "8000.25"));

        mvc.perform(get(url(decl)).with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.biens.length()").value(3))
            .andExpect(jsonPath("$.biens[0].categorie").value("VEHICULE"))
            .andExpect(jsonPath("$.biens[1].designation").value("Actions Maroc Telecom"))
            .andExpect(jsonPath("$.total").value(143000.75));
    }

    @Test void an_empty_section_has_a_zero_total() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(get(url(decl)).with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.biens.length()").value(0))
            .andExpect(jsonPath("$.total").value(0));
    }

    @Test void all_categories_are_accepted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        for (String c : new String[]{"VEHICULE", "VALEURS_MOBILIERES", "COMPTE_BANCAIRE",
                                     "BIJOUX_OBJETS_PRECIEUX", "MOBILIER", "AUTRE"})
            ajouterBien(sara(), decl, bien(c, "Bien " + c, "1000"));
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.biens.length()").value(6));
    }

    @Test void invalid_assets_are_rejected() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        String[] invalides = {
            bien("VEHICULE", "", "1000"),                       // désignation vide
            bien("VEHICULE", "V", "0"),                         // valeur nulle
            bien("VEHICULE", "V", "-10"),                       // valeur négative
            bien("VEHICULE", "V", "10.123"),                    // trop de décimales
            bien("AVION_PRIVE_INCONNU", "V", "1000"),           // catégorie inconnue
            bien("VEHICULE", "x".repeat(301), "1000"),          // désignation trop longue
            "{\"categorie\":\"AUTRE\",\"designation\":\"V\"}",  // valeur manquante
            "{}"
        };
        for (String corps : invalides)
            mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(corps))
                .andExpect(status().isBadRequest());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.biens.length()").value(0));
    }

    @Test void an_asset_can_be_updated_then_deleted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterBien(sara(), decl, bienValide());

        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON)
                .content(bien("COMPTE_BANCAIRE", "Compte épargne", "50000")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categorie").value("COMPTE_BANCAIRE"))
            .andExpect(jsonPath("$.valeurEstimee").value(50000.0));

        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNoContent());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.biens.length()").value(0));
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    @Test void an_asset_cannot_be_reached_through_another_declaration() throws Exception {
        long initiale = creerDeclaration(sara(), "INITIALE");
        long cessation = creerDeclaration(sara(), "CESSATION");
        long id = ajouterBien(sara(), initiale, bienValide());
        mvc.perform(put(url(cessation) + "/" + id).with(sara()).contentType(JSON).content(bienValide()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(cessation) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    @Test void another_agent_cannot_see_or_touch_my_assets() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterBien(sara(), decl, bienValide());

        mvc.perform(get(url(decl)).with(omar())).andExpect(status().isNotFound());
        mvc.perform(post(url(decl)).with(omar()).contentType(JSON).content(bienValide())).andExpect(status().isNotFound());
        mvc.perform(put(url(decl) + "/" + id).with(omar()).contentType(JSON).content(bienValide()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(decl) + "/" + id).with(omar())).andExpect(status().isNotFound());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.biens.length()").value(1));
    }

    @Test void a_submitted_declaration_is_read_only() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterBien(sara(), decl, bienValide());

        Declaration d = declarations.findById(decl).orElseThrow();
        d.soumettre(Instant.now());
        declarations.save(d);

        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(bienValide())).andExpect(status().isConflict());
        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON).content(bienValide()))
            .andExpect(status().isConflict());
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isConflict());
        mvc.perform(get(url(decl)).with(sara())).andExpect(status().isOk())
            .andExpect(jsonPath("$.biens.length()").value(1));
    }

    @Test void the_number_of_assets_per_declaration_is_capped() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        for (int i = 0; i < 50; i++) ajouterBien(sara(), decl, bien("AUTRE", "Bien " + i, "100"));
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(bienValide()))
            .andExpect(status().isConflict());
    }

    @Test void designation_and_value_are_encrypted_at_rest() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouterBien(sara(), decl, bienValide());
        var ligne = jdbc.queryForMap("SELECT designation, valeur_estimee FROM biens_mobiliers");
        assertThat(String.valueOf(ligne.get("DESIGNATION"))).doesNotContain("Dacia");
        assertThat(String.valueOf(ligne.get("VALEUR_ESTIMEE"))).doesNotContain("120000");
    }

    @Test void deleting_a_declaration_removes_its_assets() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouterBien(sara(), decl, bienValide());
        ajouterBien(sara(), decl, bienValide());
        assertThat(biens.count()).isEqualTo(2);
        declarations.deleteAll();
        assertThat(biens.count()).isZero();
    }

    @Test void only_declarants_can_use_the_endpoints() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(as("AUTORITE_TUTELLE", "t@test.ma")).contentType(JSON).content(bienValide()))
            .andExpect(status().isForbidden());
        mvc.perform(get(url(decl)).with(as("MAGISTRAT", "m@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get(url(decl))).andExpect(status().isUnauthorized());
    }
}
