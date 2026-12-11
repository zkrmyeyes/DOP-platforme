package ma.ensa.dop.assujettis;

import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S31 - Identité d'un agent lue par reconciliation-service (compte de service, HTTP Basic) pour interroger les
 * administrations : CIN, nom et prénom seulement ; aucun utilisateur n'y accède, même l'autorité de tutelle.
 */
@SpringBootTest(properties = "dop.jwt.secret=" + AssujettisFlowTests.SECRET)
@AutoConfigureMockMvc
class IdentiteInterneTests {
    static final String COMPTE = "reconciliation-service";
    static final String MOT_DE_PASSE = "mot-de-passe-de-test-rapprochement";

    @Autowired MockMvc mvc;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository imports;

    @BeforeEach void liste() throws Exception {
        assujettis.deleteAll();
        imports.deleteAll();
        String csv = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n"
            + "AB123456,Alaoui,Sara,Sara.Alaoui@test.ma,Chef,Ministère X,2026-03-15,FONCTIONNAIRE_ETAT,CRC_RABAT\n";
        mvc.perform(multipart("/assujettis/import")
                .file(new MockMultipartFile("file", "liste.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .with(jwt().jwt(j -> j.subject("tutelle@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_AUTORITE_TUTELLE"))))
            .andExpect(status().isCreated());
    }

    @Test void the_reconciliation_service_reads_the_agents_identity_by_account_email() throws Exception {
        mvc.perform(post("/interne/assujettis/identite").with(httpBasic(COMPTE, MOT_DE_PASSE))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"sara.alaoui@test.ma\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.cin").value("AB123456"))
            .andExpect(jsonPath("$.nom").value("Alaoui"))
            .andExpect(jsonPath("$.prenom").value("Sara"))
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.ressort").doesNotExist());
    }

    @Test void an_unknown_agent_is_not_found() throws Exception {
        mvc.perform(post("/interne/assujettis/identite").with(httpBasic(COMPTE, MOT_DE_PASSE))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"inconnu@test.ma\"}"))
            .andExpect(status().isNotFound());
    }

    @Test void a_malformed_request_is_rejected() throws Exception {
        mvc.perform(post("/interne/assujettis/identite").with(httpBasic(COMPTE, MOT_DE_PASSE))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"pas-une-adresse\"}"))
            .andExpect(status().isBadRequest());
    }

    /** Les jetons d'utilisateur (refusés : 401) sont éprouvés pour chaque rôle par MatriceAccesTests. */
    @Test void wrong_credentials_never_reach_internal_endpoints() throws Exception {
        mvc.perform(post("/interne/assujettis/identite").with(httpBasic(COMPTE, "mauvais-mot-de-passe-0123"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"sara.alaoui@test.ma\"}"))
            .andExpect(status().isUnauthorized());
        // le compte de service n'ouvre pas les points d'entrée des utilisateurs (chaîne JWT)
        mvc.perform(post("/assujettis/imports/1/validation").with(httpBasic(COMPTE, MOT_DE_PASSE)))
            .andExpect(status().isUnauthorized());
    }
}
