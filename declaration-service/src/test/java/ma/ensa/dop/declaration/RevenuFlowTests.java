package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import ma.ensa.dop.declaration.repository.RevenuRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S17 - Tests d'intégration : revenus de l'année précédente d'un brouillon. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class RevenuFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final int ANNEE_PRECEDENTE = LocalDate.now(ZoneId.of("Africa/Casablanca")).getYear() - 1;

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired RevenuRepository revenus;

    @BeforeEach void clean() { declarations.deleteAll(); }      // supprime aussi les revenus (ON DELETE CASCADE)

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private static String revenu(String categorie, String source, String montant) {
        return "{\"categorie\":\"%s\",\"source\":\"%s\",\"montantAnnuel\":%s}".formatted(categorie, source, montant);
    }
    private static String revenuValide() { return revenu("TRAITEMENT_SALAIRE", "Ministère de la Justice", "180000"); }

    private long creerDeclaration(RequestPostProcessor user, String type) throws Exception {
        String json = mvc.perform(post("/declarations").with(user).contentType(JSON).content("{\"type\":\"" + type + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private long ajouterRevenu(RequestPostProcessor user, long declarationId, String body) throws Exception {
        String json = mvc.perform(post(url(declarationId)).with(user).contentType(JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
    private static String url(long declarationId) { return "/declarations/" + declarationId + "/revenus"; }

    // ================= Ajout =================

    @Test void adds_an_income_for_the_previous_year() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(revenuValide()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.annee").value(ANNEE_PRECEDENTE))
            .andExpect(jsonPath("$.categorie").value("TRAITEMENT_SALAIRE"))
            .andExpect(jsonPath("$.source").value("Ministère de la Justice"))
            .andExpect(jsonPath("$.montantAnnuel").value(180000.0));
    }

    @Test void the_year_sent_by_the_client_is_ignored() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON)
                .content("{\"categorie\":\"AUTRE\",\"source\":\"X\",\"montantAnnuel\":10,\"annee\":1990}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.annee").value(ANNEE_PRECEDENTE));
    }

    @Test void several_incomes_are_listed_in_order_with_their_total() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouterRevenu(sara(), decl, revenu("TRAITEMENT_SALAIRE", "Ministère", "180000"));
        ajouterRevenu(sara(), decl, revenu("REVENU_FONCIER", "Loyer appartement Rabat", "36000.50"));
        ajouterRevenu(sara(), decl, revenu("REVENU_CAPITAUX_MOBILIERS", "Dividendes", "1200.25"));

        mvc.perform(get(url(decl)).with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.annee").value(ANNEE_PRECEDENTE))
            .andExpect(jsonPath("$.revenus.length()").value(3))
            .andExpect(jsonPath("$.revenus[0].categorie").value("TRAITEMENT_SALAIRE"))
            .andExpect(jsonPath("$.revenus[1].source").value("Loyer appartement Rabat"))
            .andExpect(jsonPath("$.total").value(217200.75));
    }

    @Test void an_empty_section_has_a_zero_total() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(get(url(decl)).with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revenus.length()").value(0))
            .andExpect(jsonPath("$.total").value(0));
    }

    @Test void all_categories_are_accepted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        for (String c : new String[]{"TRAITEMENT_SALAIRE", "PENSION_RETRAITE", "REVENU_FONCIER",
                                     "REVENU_CAPITAUX_MOBILIERS", "ACTIVITE_PROFESSIONNELLE", "AUTRE"})
            ajouterRevenu(sara(), decl, revenu(c, "Source " + c, "1000"));
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.revenus.length()").value(6));
    }

    @Test void incomes_of_two_declarations_stay_separate() throws Exception {
        long initiale = creerDeclaration(sara(), "INITIALE");
        long cessation = creerDeclaration(sara(), "CESSATION");
        ajouterRevenu(sara(), initiale, revenuValide());
        mvc.perform(get(url(cessation)).with(sara())).andExpect(jsonPath("$.revenus.length()").value(0));
    }

    // ================= Validation =================

    @Test void invalid_incomes_are_rejected() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        String[] invalides = {
            revenu("TRAITEMENT_SALAIRE", "", "1000"),                  // source vide
            revenu("TRAITEMENT_SALAIRE", "S", "0"),                    // montant nul
            revenu("TRAITEMENT_SALAIRE", "S", "-10"),                  // montant négatif
            revenu("TRAITEMENT_SALAIRE", "S", "10.123"),               // trop de décimales
            revenu("LOTO", "S", "1000"),                               // catégorie inconnue
            revenu("TRAITEMENT_SALAIRE", "x".repeat(301), "1000"),     // source trop longue
            "{\"categorie\":\"AUTRE\",\"source\":\"S\"}",              // montant manquant
            "{\"categorie\":\"AUTRE\",\"source\":\"S\",\"montantAnnuel\":\"abc\"}",   // texte dans un nombre
            "{}"
        };
        for (String corps : invalides)
            mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(corps))
                .andExpect(status().isBadRequest());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.revenus.length()").value(0));
    }

    // ================= Modification / suppression =================

    @Test void an_income_can_be_updated_then_deleted() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterRevenu(sara(), decl, revenuValide());

        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON)
                .content(revenu("PENSION_RETRAITE", "CMR", "95000")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categorie").value("PENSION_RETRAITE"))
            .andExpect(jsonPath("$.montantAnnuel").value(95000.0))
            .andExpect(jsonPath("$.annee").value(ANNEE_PRECEDENTE));

        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.total").value(95000.0));

        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNoContent());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.revenus.length()").value(0));
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    @Test void an_income_cannot_be_reached_through_another_declaration() throws Exception {
        long initiale = creerDeclaration(sara(), "INITIALE");
        long cessation = creerDeclaration(sara(), "CESSATION");
        long id = ajouterRevenu(sara(), initiale, revenuValide());
        mvc.perform(put(url(cessation) + "/" + id).with(sara()).contentType(JSON).content(revenuValide()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(cessation) + "/" + id).with(sara())).andExpect(status().isNotFound());
    }

    // ================= Isolation entre agents =================

    @Test void another_agent_cannot_see_or_touch_my_incomes() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterRevenu(sara(), decl, revenuValide());

        mvc.perform(get(url(decl)).with(omar())).andExpect(status().isNotFound());
        mvc.perform(post(url(decl)).with(omar()).contentType(JSON).content(revenuValide())).andExpect(status().isNotFound());
        mvc.perform(put(url(decl) + "/" + id).with(omar()).contentType(JSON).content(revenuValide()))
            .andExpect(status().isNotFound());
        mvc.perform(delete(url(decl) + "/" + id).with(omar())).andExpect(status().isNotFound());
        mvc.perform(get(url(decl)).with(sara())).andExpect(jsonPath("$.revenus.length()").value(1));
    }

    // ================= Verrouillage après soumission =================

    @Test void a_submitted_declaration_is_read_only() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        long id = ajouterRevenu(sara(), decl, revenuValide());

        Declaration d = declarations.findById(decl).orElseThrow();
        d.soumettre(Instant.now());
        declarations.save(d);

        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(revenuValide())).andExpect(status().isConflict());
        mvc.perform(put(url(decl) + "/" + id).with(sara()).contentType(JSON).content(revenuValide()))
            .andExpect(status().isConflict());
        mvc.perform(delete(url(decl) + "/" + id).with(sara())).andExpect(status().isConflict());
        mvc.perform(get(url(decl)).with(sara())).andExpect(status().isOk())
            .andExpect(jsonPath("$.revenus.length()").value(1));
    }

    // ================= Limite =================

    @Test void the_number_of_incomes_per_declaration_is_capped() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        for (int i = 0; i < 50; i++) ajouterRevenu(sara(), decl, revenu("AUTRE", "Source " + i, "100"));
        mvc.perform(post(url(decl)).with(sara()).contentType(JSON).content(revenuValide()))
            .andExpect(status().isConflict());
    }

    // ================= Suppression de la déclaration =================

    @Test void deleting_a_declaration_removes_its_incomes() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        ajouterRevenu(sara(), decl, revenuValide());
        ajouterRevenu(sara(), decl, revenuValide());
        assertThat(revenus.count()).isEqualTo(2);
        declarations.deleteAll();
        assertThat(revenus.count()).isZero();
    }

    // ================= Sécurité =================

    @Test void only_declarants_can_use_the_endpoints() throws Exception {
        long decl = creerDeclaration(sara(), "INITIALE");
        mvc.perform(post(url(decl)).with(as("AUTORITE_TUTELLE", "t@test.ma")).contentType(JSON).content(revenuValide()))
            .andExpect(status().isForbidden());
        mvc.perform(get(url(decl)).with(as("MAGISTRAT", "m@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get(url(decl))).andExpect(status().isUnauthorized());
    }
}
