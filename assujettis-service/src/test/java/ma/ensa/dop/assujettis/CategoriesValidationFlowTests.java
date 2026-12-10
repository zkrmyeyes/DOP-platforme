package ma.ensa.dop.assujettis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S69 (catégories : obligatoires, modifiables, filtre) et S70 (validation de la liste avant tout dépôt). */
@SpringBootTest(properties = "dop.jwt.secret=" + AssujettisFlowTests.SECRET)
@AutoConfigureMockMvc
class CategoriesValidationFlowTests {
    private static final String ENTETE = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n";
    private static final String SARA = "AB123456,Alaoui,Sara,sara@test.ma,Chef,Ministère X,2026-03-15,FONCTIONNAIRE_ETAT,COUR_DES_COMPTES\n";
    private static final String OMAR = "CD654321,Benani,Omar,omar@test.ma,Conseiller,Commune de Fès,2025-01-10,ELU_COLLECTIVITE_TERRITORIALE,CRC_FES\n";

    @Autowired MockMvc mvc;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository imports;
    @Autowired EvenementSortantRepository journal;
    @Autowired ObjectMapper json;

    @BeforeEach void clean() { assujettis.deleteAll(); imports.deleteAll(); journal.deleteAll(); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor tutelle() { return as("AUTORITE_TUTELLE", "tutelle@test.ma"); }

    private long importer(String lignes) throws Exception {
        String r = mvc.perform(multipart("/assujettis/import").file(new MockMultipartFile("file", "liste.csv", "text/csv",
                (ENTETE + lignes).getBytes(StandardCharsets.UTF_8))).with(tutelle()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("BROUILLON"))
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(r, "$.importId")).longValue();
    }

    private long idDe(String cin) { return assujettis.findByCin(cin).orElseThrow().getId(); }

    // ================= S69 =================

    @Test void the_list_can_be_filtered_by_category() throws Exception {
        importer(SARA + OMAR);
        mvc.perform(get("/assujettis?categorie=ELU_COLLECTIVITE_TERRITORIALE").with(tutelle()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].cin").value("CD654321"))
            .andExpect(jsonPath("$[0].libelleCategorie").value("Élu d'un conseil de collectivité territoriale"))
            .andExpect(jsonPath("$[0].ressort").value("CRC_FES"));
        mvc.perform(get("/assujettis").with(tutelle())).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/assujettis?categorie=MINISTRE").with(tutelle()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].champ").value("categorie"))
            .andExpect(jsonPath("$.details[0].message").value(containsString("FONCTIONNAIRE_ETAT")));
    }

    @Test void the_category_can_be_changed_and_the_change_is_traced() throws Exception {
        importer(SARA);
        mvc.perform(patch("/assujettis/" + idDe("AB123456") + "/categorie").with(tutelle())
                .contentType(MediaType.APPLICATION_JSON).content("{\"categorie\":\"AGENT_ETABLISSEMENT_PUBLIC\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categorie").value("AGENT_ETABLISSEMENT_PUBLIC"))
            .andExpect(jsonPath("$.categorieModifieePar").value("tutelle@test.ma"))
            .andExpect(jsonPath("$.categorieModifieeLe").isNotEmpty());
        assertThat(actions()).contains("MODIFICATION /assujettis/" + idDe("AB123456") + "/categorie");
    }

    @Test void a_category_change_is_checked_and_reserved_to_the_supervising_authority() throws Exception {
        importer(SARA);
        String url = "/assujettis/" + idDe("AB123456") + "/categorie";
        mvc.perform(patch(url).with(tutelle()).contentType(MediaType.APPLICATION_JSON).content("{\"categorie\":\"MINISTRE\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].champ").value("categorie"));
        mvc.perform(patch(url).with(tutelle()).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
        mvc.perform(patch("/assujettis/999999/categorie").with(tutelle()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\":\"FONCTIONNAIRE_ETAT\"}")).andExpect(status().isNotFound());
        mvc.perform(patch(url).with(as("DECLARANT", "sara@test.ma")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\":\"FONCTIONNAIRE_ETAT\"}")).andExpect(status().isForbidden());
        mvc.perform(patch(url).with(as("ADMIN", "admin@test.ma")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"categorie\":\"FONCTIONNAIRE_ETAT\"}")).andExpect(status().isForbidden());
    }

    @Test void the_reference_lists_give_codes_and_labels() throws Exception {
        mvc.perform(get("/assujettis/referentiels").with(tutelle()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categories.length()").value(5))
            .andExpect(jsonPath("$.ressorts.length()").value(5))
            .andExpect(jsonPath("$.ressorts[0].code").value("COUR_DES_COMPTES"))
            .andExpect(jsonPath("$.ressorts[0].libelle").value("Cour des comptes"));
    }

    // ================= S70 =================

    @Test void an_imported_list_is_a_draft_until_the_authority_validates_it() throws Exception {
        long liste = importer(SARA);
        mvc.perform(get("/assujettis").with(tutelle())).andExpect(jsonPath("$[0].statutListe").value("BROUILLON"));

        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(as("AUTORITE_TUTELLE", "chef@test.ma")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("VALIDEE"))
            .andExpect(jsonPath("$.valideePar").value("chef@test.ma"))
            .andExpect(jsonPath("$.valideeLe").isNotEmpty());

        mvc.perform(get("/assujettis").with(tutelle())).andExpect(jsonPath("$[0].statutListe").value("VALIDEE"));
        mvc.perform(get("/assujettis/imports").with(tutelle()))
            .andExpect(jsonPath("$[0].statut").value("VALIDEE"))
            .andExpect(jsonPath("$[0].valideePar").value("chef@test.ma"));
        assertThat(actions()).contains("VALIDATION /assujettis/imports/" + liste + "/validation");
    }

    @Test void a_validated_list_cannot_be_validated_again_and_validation_is_reserved() throws Exception {
        long liste = importer(SARA);
        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(as("DECLARANT", "sara@test.ma")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(as("ADMIN", "admin@test.ma")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(tutelle())).andExpect(status().isOk());
        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(tutelle()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Cette liste est déjà validée"));
        mvc.perform(post("/assujettis/imports/999999/validation").with(tutelle())).andExpect(status().isNotFound());
    }

    @Test void only_agents_of_a_validated_list_may_submit() throws Exception {
        long liste = importer(SARA);
        mvc.perform(get("/assujettis/me/verification").with(as("DECLARANT", "sara@test.ma")))
            .andExpect(jsonPath("$.assujetti").value(true))
            .andExpect(jsonPath("$.accesFormulaire").value(true))        // il peut préparer son brouillon
            .andExpect(jsonPath("$.depotAutorise").value(false))
            .andExpect(jsonPath("$.message").value(containsString("pas encore été validée")));

        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(tutelle())).andExpect(status().isOk());
        mvc.perform(get("/assujettis/me/verification").with(as("DECLARANT", "sara@test.ma")))
            .andExpect(jsonPath("$.depotAutorise").value(true))
            .andExpect(jsonPath("$.categorie").value("FONCTIONNAIRE_ETAT"))
            .andExpect(jsonPath("$.ressort").value("COUR_DES_COMPTES"));

        mvc.perform(get("/assujettis/me/verification").with(as("DECLARANT", "inconnu@test.ma")))
            .andExpect(jsonPath("$.assujetti").value(false))
            .andExpect(jsonPath("$.depotAutorise").value(false));
    }

    @Test void an_agent_updated_by_a_new_draft_list_waits_for_its_validation() throws Exception {
        long premiere = importer(SARA);
        mvc.perform(post("/assujettis/imports/" + premiere + "/validation").with(tutelle())).andExpect(status().isOk());
        importer(SARA.replace("COUR_DES_COMPTES", "CRC_RABAT"));            // mutation : nouvelle juridiction
        mvc.perform(get("/assujettis/me/verification").with(as("DECLARANT", "sara@test.ma")))
            .andExpect(jsonPath("$.depotAutorise").value(false));
    }

    /** Entrées du journal des accès (S67) : "ACTION ressource". */
    private List<String> actions() throws Exception {
        List<String> r = new ArrayList<>();
        for (EvenementSortant e : journal.findAll()) {
            JsonNode m = json.readTree(e.getContenu());
            r.add(m.get("action").asText() + " " + m.get("resource").asText());
        }
        return r;
    }
}
