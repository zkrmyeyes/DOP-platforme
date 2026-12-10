package ma.ensa.dop.assujettis;

import ma.ensa.dop.assujettis.amqp.ConsommateurDepots;
import ma.ensa.dop.assujettis.amqp.ConsommateurMisesEnDemeure;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.DepotConstateRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.assujettis.repository.MiseEnDemeureConstateeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S74 - Tableau de bord de conformité : par catégorie, déclarations, défaillants, mises en demeure ; ABAC magistrat. */
@SpringBootTest(properties = "dop.jwt.secret=" + AssujettisFlowTests.SECRET)
@AutoConfigureMockMvc
class TableauDeBordFlowTests {
    private static final String ENTETE = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n";

    @Autowired MockMvc mvc;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository imports;
    @Autowired DepotConstateRepository depots;
    @Autowired MiseEnDemeureConstateeRepository misesEnDemeure;
    @Autowired ConsommateurDepots depot;
    @Autowired ConsommateurMisesEnDemeure miseEnDemeure;

    private static RequestPostProcessor tutelle() {
        return jwt().jwt(j -> j.subject("tutelle@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_AUTORITE_TUTELLE"));
    }

    private static RequestPostProcessor magistrat(String ressort) {
        return jwt().jwt(j -> j.subject("juge@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"),
            new SimpleGrantedAuthority("RESSORT_" + ressort));
    }

    private static Message message(String json) { return new Message(json.getBytes(StandardCharsets.UTF_8)); }

    private void deposer(long id, String email) {
        depot.recevoir(message("""
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"%s","ressort":"CRC_RABAT"}""".formatted(id, id, email, Instant.now())));
    }

    private void mettreEnDemeure(long observationId, String email) {
        miseEnDemeure.recevoir(message("""
            {"dossierId":1,"declarationId":9,"numeroDepot":"DOP-2026-000009","declarantEmail":"%s",
             "observationId":%d,"echeanceObservation":"2026-11-01","miseEnDemeureLe":"%s",
             "echeanceRegularisation":"2026-12-31"}""".formatted(email, observationId, Instant.now())));
    }

    @BeforeEach void preparer() throws Exception {
        assujettis.deleteAll(); imports.deleteAll(); depots.deleteAll(); misesEnDemeure.deleteAll();
        LocalDate recent = LocalDate.now().minusDays(10);
        LocalDate ancien = LocalDate.now().minusYears(2);
        mvc.perform(multipart("/assujettis/import").file(new MockMultipartFile("file", "liste.csv", "text/csv", (ENTETE
                + "AB123456,Alaoui,Sara,sara@test.ma,Chef,Ministère X," + ancien + ",FONCTIONNAIRE_ETAT,CRC_RABAT\n"
                + "CD654321,Benani,Omar,omar@test.ma,Directeur,Ministère Y," + ancien + ",FONCTIONNAIRE_ETAT,CRC_RABAT\n"
                + "EF111222,Idrissi,Karim,karim@test.ma,Président,Commune Z," + recent + ",ELU_COLLECTIVITE_TERRITORIALE,CRC_FES\n"
                + "GH333444,Tazi,Nadia,nadia@test.ma,Présidente,Commune W," + ancien + ",ELU_COLLECTIVITE_TERRITORIALE,CRC_FES\n")
                .getBytes(StandardCharsets.UTF_8))).with(tutelle()))
            .andExpect(status().isCreated());
    }

    @Test void the_authority_sees_rates_by_category_declarations_defaulters_and_formal_notices() throws Exception {
        deposer(1, "sara@test.ma");
        deposer(2, "sara@test.ma");                    // renouvellement : 2 déclarations, 1 assujetti en règle
        mettreEnDemeure(10, "omar@test.ma");
        mettreEnDemeure(11, "nadia@test.ma");

        mvc.perform(get("/assujettis/tableau-de-bord").with(tutelle()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ressort").doesNotExist())
            .andExpect(jsonPath("$.global.assujettis").value(4))
            .andExpect(jsonPath("$.global.deposees").value(1))
            .andExpect(jsonPath("$.global.enAttente").value(1))
            .andExpect(jsonPath("$.global.defaillants").value(2))
            .andExpect(jsonPath("$.global.tauxDepot").value(25))
            .andExpect(jsonPath("$.global.declarations").value(2))
            .andExpect(jsonPath("$.global.misesEnDemeure").value(2))
            .andExpect(jsonPath("$.parCategorie.length()").value(5))
            .andExpect(jsonPath("$.parCategorie[?(@.categorie=='FONCTIONNAIRE_ETAT')].tauxDepot").value(50))
            .andExpect(jsonPath("$.parCategorie[?(@.categorie=='FONCTIONNAIRE_ETAT')].misesEnDemeure").value(1))
            .andExpect(jsonPath("$.parCategorie[?(@.categorie=='ELU_COLLECTIVITE_TERRITORIALE')].defaillants").value(1))
            .andExpect(jsonPath("$.parCategorie[?(@.categorie=='AGENT_ETABLISSEMENT_PUBLIC')].assujettis").value(0))
            .andExpect(jsonPath("$.parCategorie[?(@.categorie=='AGENT_ETABLISSEMENT_PUBLIC')].tauxDepot").value(100));
    }

    @Test void a_magistrate_only_sees_their_jurisdiction() throws Exception {
        mettreEnDemeure(10, "omar@test.ma");
        mvc.perform(get("/assujettis/tableau-de-bord").with(magistrat("CRC_FES")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ressort").value("CRC_FES"))
            .andExpect(jsonPath("$.libelleRessort").value("Cour régionale des comptes de Fès"))
            .andExpect(jsonPath("$.global.assujettis").value(2))
            .andExpect(jsonPath("$.global.misesEnDemeure").value(0));
        mvc.perform(get("/assujettis/tableau-de-bord")
                .with(jwt().jwt(j -> j.subject("juge@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value(containsString("Aucun ressort")));
    }

    @Test void others_are_refused() throws Exception {
        for (String role : new String[] {"ADMIN", "DECLARANT"})
            mvc.perform(get("/assujettis/tableau-de-bord")
                    .with(jwt().jwt(j -> j.subject("x@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/assujettis/tableau-de-bord")).andExpect(status().isUnauthorized());
    }

    @Test void a_repeated_formal_notice_counts_once_and_an_invalid_one_is_rejected() {
        mettreEnDemeure(10, "omar@test.ma");
        mettreEnDemeure(10, "omar@test.ma");
        assertThat(misesEnDemeure.count()).isEqualTo(1);
        assertThatThrownBy(() -> miseEnDemeure.recevoir(message("{\"observationId\":3}")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
}
