package ma.ensa.dop.declaration;

import ma.ensa.dop.declaration.client.AssujettisClient;
import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.entity.Beneficiaire;
import ma.ensa.dop.declaration.entity.LienParente;
import ma.ensa.dop.declaration.repository.BeneficiaireRepository;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S66 - Renouvellement pré-rempli depuis la dernière déclaration soumise ; échéance de cessation (+2 mois). */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class RenouvellementCessationFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final LocalDate AUJOURDHUI = LocalDate.now(ZoneId.of("Africa/Casablanca"));
    private static final int ANNEE = AUJOURDHUI.getYear();

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired BeneficiaireRepository beneficiaires;

    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void clean() { declarations.deleteAll(); AgentHabilite.parDefaut(assujettis); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private ResultActions creer(RequestPostProcessor qui, String corps) throws Exception {
        return mvc.perform(post("/declarations").with(qui).contentType(JSON).content(corps));
    }
    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
    private void ajouter(long id, String section, String corps) throws Exception {
        mvc.perform(post("/declarations/" + id + "/" + section).with(sara()).contentType(JSON).content(corps))
            .andExpect(status().isCreated());
    }
    private ResultActions soumettre(long id) throws Exception {
        return mvc.perform(post("/declarations/" + id + "/soumission").with(sara()).contentType(JSON)
            .content("{\"attestationSurLHonneur\":true}"));
    }
    private void completer(long id) throws Exception {
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
            .content("{\"anneeReference\":" + ANNEE + "}")).andExpect(status().isOk());
        ajouter(id, "revenus", "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":180000}");
    }

    /** Déclaration initiale déposée avec un bien de chaque sorte, un conjoint et un enfant mineur. */
    private long initialeSoumise() throws Exception {
        long id = id(creer(sara(), "{\"type\":\"INITIALE\"}").andExpect(status().isCreated()));
        completer(id);
        ajouter(id, "biens-immobiliers",
            "{\"adresse\":\"12 rue des Orangers, Rabat\",\"superficie\":120,\"valeur\":1500000,\"modeAcquisition\":\"ACHAT\"}");
        ajouter(id, "biens-mobiliers",
            "{\"categorie\":\"VEHICULE\",\"designation\":\"Voiture 2020\",\"valeurEstimee\":150000}");
        ajouter(id, "beneficiaires",
            "{\"lienParente\":\"CONJOINT\",\"nom\":\"Alaoui\",\"prenom\":\"Nadia\",\"dateNaissance\":\"1985-04-12\"}");
        ajouter(id, "beneficiaires", "{\"lienParente\":\"ENFANT_MINEUR\",\"nom\":\"Alaoui\",\"prenom\":\"Yanis\","
            + "\"dateNaissance\":\"" + AUJOURDHUI.minusYears(10) + "\"}");
        soumettre(id).andExpect(status().isOk());
        return id;
    }

    // ================= renouvellement pré-rempli =================

    @Test void a_renewal_is_prefilled_with_assets_and_family_of_the_last_submission() throws Exception {
        long initiale = initialeSoumise();
        long renouvellement = id(creer(sara(), "{\"type\":\"RENOUVELLEMENT\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("BROUILLON"))
            .andExpect(jsonPath("$.preRemplieDepuis").value(initiale))
            .andExpect(jsonPath("$.anneeReference").doesNotExist()));

        mvc.perform(get("/declarations/" + renouvellement + "/biens-immobiliers").with(sara()))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].adresse").value("12 rue des Orangers, Rabat"))
            .andExpect(jsonPath("$[0].valeur").value(1500000));
        mvc.perform(get("/declarations/" + renouvellement + "/biens-mobiliers").with(sara()))
            .andExpect(jsonPath("$.biens", hasSize(1)))
            .andExpect(jsonPath("$.biens[0].designation").value("Voiture 2020"));
        mvc.perform(get("/declarations/" + renouvellement + "/beneficiaires").with(sara()))
            .andExpect(jsonPath("$[*].prenom", containsInAnyOrder("Nadia", "Yanis")));
        // Les revenus sont propres à chaque année : ils ne sont pas repris.
        mvc.perform(get("/declarations/" + renouvellement + "/revenus").with(sara()))
            .andExpect(jsonPath("$.revenus", hasSize(0)));
        // La déclaration d'origine reste intacte et verrouillée.
        mvc.perform(get("/declarations/" + initiale + "/biens-immobiliers").with(sara()))
            .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test void the_prefilled_renewal_can_be_updated_then_submitted_and_becomes_the_next_source() throws Exception {
        initialeSoumise();
        long premier = id(creer(sara(), "{\"type\":\"RENOUVELLEMENT\"}"));
        ajouter(premier, "biens-mobiliers", "{\"categorie\":\"COMPTE_BANCAIRE\",\"designation\":\"Compte épargne\",\"valeurEstimee\":40000}");
        completer(premier);
        soumettre(premier).andExpect(status().isOk());

        long second = id(creer(sara(), "{\"type\":\"RENOUVELLEMENT\"}")
            .andExpect(jsonPath("$.preRemplieDepuis").value(premier)));
        mvc.perform(get("/declarations/" + second + "/biens-mobiliers").with(sara()))
            .andExpect(jsonPath("$.biens", hasSize(2)));
    }

    @Test void children_who_have_become_adults_are_not_carried_over() throws Exception {
        initialeSoumise();
        // Simule le temps qui passe : l'enfant déclaré a aujourd'hui 19 ans.
        Beneficiaire enfant = beneficiaires.findAll().stream()
            .filter(b -> b.getLienParente() == LienParente.ENFANT_MINEUR).findFirst().orElseThrow();
        enfant.modifier(LienParente.ENFANT_MINEUR, enfant.getNom(), enfant.getPrenom(),
            AUJOURDHUI.minusYears(19), Instant.now());
        beneficiaires.save(enfant);

        long renouvellement = id(creer(sara(), "{\"type\":\"RENOUVELLEMENT\"}"));
        mvc.perform(get("/declarations/" + renouvellement + "/beneficiaires").with(sara()))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].lienParente").value("CONJOINT"));
    }

    @Test void a_renewal_without_any_previous_submission_starts_empty() throws Exception {
        long id = id(creer(sara(), "{\"type\":\"RENOUVELLEMENT\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.preRemplieDepuis").doesNotExist()));
        mvc.perform(get("/declarations/" + id + "/biens-immobiliers").with(sara())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void another_agents_submission_is_never_used_to_prefill() throws Exception {
        initialeSoumise();                                        // déposée par Sara
        long id = id(creer(omar(), "{\"type\":\"RENOUVELLEMENT\"}")
            .andExpect(jsonPath("$.preRemplieDepuis").doesNotExist()));
        mvc.perform(get("/declarations/" + id + "/biens-immobiliers").with(omar())).andExpect(jsonPath("$", hasSize(0)));
    }

    // ================= cessation : échéance +2 mois =================

    @Test void a_cessation_gets_a_deadline_two_months_after_the_end_of_duties() throws Exception {
        LocalDate fin = AUJOURDHUI.minusDays(10);
        creer(sara(), "{\"type\":\"CESSATION\",\"dateCessation\":\"" + fin + "\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.dateCessation").value(fin.toString()))
            .andExpect(jsonPath("$.echeanceDepot").value(fin.plusMonths(2).toString()));
    }

    @Test void the_end_of_duties_date_can_be_given_later_on_the_draft() throws Exception {
        long id = id(creer(sara(), "{\"type\":\"CESSATION\"}").andExpect(jsonPath("$.echeanceDepot").doesNotExist()));
        LocalDate fin = AUJOURDHUI.minusDays(3);
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
                .content("{\"dateCessation\":\"" + fin + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.echeanceDepot").value(fin.plusMonths(2).toString()));
    }

    @Test void the_end_of_duties_date_is_controlled() throws Exception {
        creer(sara(), "{\"type\":\"CESSATION\",\"dateCessation\":\"" + AUJOURDHUI.plusDays(1) + "\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].champ").value("dateCessation"));
        creer(sara(), "{\"type\":\"INITIALE\",\"dateCessation\":\"" + AUJOURDHUI + "\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].message").value("réservée à une déclaration de cessation"));
        long initiale = id(creer(sara(), "{\"type\":\"INITIALE\"}"));
        mvc.perform(patch("/declarations/" + initiale + "/brouillon").with(sara()).contentType(JSON)
                .content("{\"dateCessation\":\"" + AUJOURDHUI + "\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test void a_cessation_cannot_be_submitted_without_its_end_of_duties_date() throws Exception {
        long id = id(creer(sara(), "{\"type\":\"CESSATION\"}"));
        completer(id);
        soumettre(id)
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.details[0].champ").value("dateCessation"));
    }

    @Test void a_timely_cessation_is_not_flagged() throws Exception {
        long id = id(creer(sara(), "{\"type\":\"CESSATION\",\"dateCessation\":\"" + AUJOURDHUI.minusDays(5) + "\"}"));
        completer(id);
        soumettre(id).andExpect(status().isOk()).andExpect(jsonPath("$.horsDelai").value(false));
    }

    @Test void a_late_cessation_is_accepted_but_flagged_out_of_time() throws Exception {
        LocalDate fin = AUJOURDHUI.minusMonths(3);
        long id = id(creer(sara(), "{\"type\":\"CESSATION\",\"dateCessation\":\"" + fin + "\"}"));
        completer(id);
        soumettre(id)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("SOUMISE"))
            .andExpect(jsonPath("$.echeanceDepot").value(fin.plusMonths(2).toString()))
            .andExpect(jsonPath("$.horsDelai").value(true));
    }
}
