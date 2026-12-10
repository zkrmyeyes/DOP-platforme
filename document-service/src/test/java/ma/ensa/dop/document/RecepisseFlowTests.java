package ma.ensa.dop.document;

import ma.ensa.dop.document.amqp.ConsommateurDepots;
import ma.ensa.dop.document.client.DeclarationResume;
import ma.ensa.dop.document.client.DeclarationsClient;
import ma.ensa.dop.document.entity.Recepisse;
import ma.ensa.dop.document.exception.ServiceIndisponibleException;
import ma.ensa.dop.document.recepisse.VerificationSignature;
import ma.ensa.dop.document.repository.RecepisseRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S24 - Récépissé signé : généré à l'annonce du dépôt (RabbitMQ) ou au premier téléchargement, une seule fois. */
@SpringBootTest
@AutoConfigureMockMvc
class RecepisseFlowTests {
    private static final Instant DEPOT = Instant.parse("2026-12-10T09:59:58Z");

    @Autowired MockMvc mvc;
    @Autowired RecepisseRepository recepisses;
    @Autowired ConsommateurDepots consommateur;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean DeclarationsClient declarations;

    @BeforeEach void preparer() {
        recepisses.deleteAll();
        // 42 : brouillon ; 43 : déposée ; le reste : introuvable (ou pas à l'utilisateur, selon declaration-service).
        when(declarations.trouver(anyLong(), anyString(), any())).thenReturn(Optional.empty());
        when(declarations.trouver(eq(42L), anyString(), any())).thenReturn(Optional.of(
            new DeclarationResume(42L, "INITIALE", "BROUILLON", 2026, null, null)));
        when(declarations.trouver(eq(43L), anyString(), any())).thenReturn(Optional.of(
            new DeclarationResume(43L, "RENOUVELLEMENT", "SOUMISE", 2026, DEPOT, "DOP-2026-000043")));
    }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }

    private byte[] telecharger(RequestPostProcessor qui) throws Exception {
        return mvc.perform(get("/declarations/43/recepisse").with(qui))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsByteArray();
    }

    private static String texte(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }

    private static Message annonce(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).setMessageId("evt-1").build();
    }

    private static final String ANNONCE_43 = """
        {"declarationId":43,"numeroDepot":"DOP-2026-000043","declarantEmail":"sara@test.ma",
         "type":"RENOUVELLEMENT","anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z"}""";

    @Test void the_agent_downloads_a_signed_pdf_receipt_of_the_deposit() throws Exception {
        byte[] pdf = mvc.perform(get("/declarations/43/recepisse").with(sara()))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "application/pdf"))
            .andExpect(header().string("Content-Disposition", "attachment; filename=\"recepisse-DOP-2026-000043.pdf\""))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(header().string("X-Recepisse-Numero", org.hamcrest.Matchers.matchesPattern("REC-2026-[0-9A-Z]{10}")))
            .andReturn().getResponse().getContentAsByteArray();
        assertThat(texte(pdf)).contains("DOP-2026-000043").contains("Déclaration de renouvellement")
            .contains("sara@test.ma")
            .contains(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm:ss")
                .format(DEPOT.atZone(ma.ensa.dop.document.recepisse.GenerateurRecepisse.FUSEAU)));
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("/ETSI.CAdES.detached");
        assertThat(VerificationSignature.valide(pdf)).isTrue();
    }

    @Test void the_receipt_is_generated_once_and_then_always_the_same() throws Exception {
        byte[] premier = telecharger(sara());
        byte[] second = telecharger(sara());
        assertThat(second).isEqualTo(premier);
        assertThat(recepisses.count()).isOne();
    }

    @Test void the_deposit_announcement_produces_the_receipt_before_any_download() throws Exception {
        consommateur.recevoir(annonce(ANNONCE_43));
        consommateur.recevoir(annonce(ANNONCE_43));                    // message rejoué : sans effet
        List<Recepisse> enBase = recepisses.findAll();
        assertThat(enBase).hasSize(1);
        mvc.perform(get("/declarations/43/recepisse").with(sara()))
            .andExpect(header().string("X-Recepisse-Numero", enBase.get(0).getNumero()));
        assertThat(recepisses.count()).isOne();
    }

    @Test void invalid_or_unreadable_announcements_go_to_the_dead_letter_queue() {
        assertThatThrownBy(() -> consommateur.recevoir(annonce("pas du json")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(annonce(ANNONCE_43.replace("sara@test.ma", "pas-un-email"))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(annonce("{\"declarationId\":43}")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(recepisses.count()).isZero();
    }

    @Test void the_receipt_is_encrypted_at_rest() throws Exception {
        telecharger(sara());
        byte[] brut = jdbc.queryForObject("select contenu_chiffre from recepisses", byte[].class);
        assertThat(new String(brut, StandardCharsets.ISO_8859_1)).doesNotContain("%PDF").doesNotContain("DOP-2026");
    }

    @Test void a_draft_has_no_receipt() throws Exception {
        mvc.perform(get("/declarations/42/recepisse").with(sara()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Aucun récépissé : la déclaration n'est pas encore déposée"));
        assertThat(recepisses.count()).isZero();
    }

    @Test void only_the_depositor_can_download_it() throws Exception {
        telecharger(sara());
        // declaration-service refuse la déclaration 43 à Omar : 404, rien n'est déchiffré.
        when(declarations.trouver(eq(43L), anyString(), any())).thenReturn(Optional.empty());
        mvc.perform(get("/declarations/43/recepisse").with(as("DECLARANT", "omar@test.ma"))).andExpect(status().isNotFound());
        // Autres rôles (S65) et absence de jeton.
        mvc.perform(get("/declarations/43/recepisse").with(as("ADMIN", "admin@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/43/recepisse").with(as("MAGISTRAT", "juge@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/43/recepisse")).andExpect(status().isUnauthorized());
    }

    @Test void a_receipt_stays_bound_to_its_depositor_even_if_a_declaration_id_is_reused() throws Exception {
        byte[] celuiDeSara = telecharger(sara());
        // Base de declaration-service réinitialisée seule : le n° 43 est maintenant le dépôt de Karim.
        byte[] celuiDeKarim = telecharger(as("DECLARANT", "karim@test.ma"));
        assertThat(texte(celuiDeKarim)).contains("karim@test.ma").doesNotContain("sara@test.ma");
        assertThat(celuiDeKarim).isNotEqualTo(celuiDeSara);
        assertThat(recepisses.count()).isEqualTo(2);
    }

    @Test void when_declaration_service_is_down_the_answer_is_503() throws Exception {
        when(declarations.trouver(eq(43L), anyString(), any())).thenThrow(new ServiceIndisponibleException("injoignable"));
        mvc.perform(get("/declarations/43/recepisse").with(sara())).andExpect(status().isServiceUnavailable());
    }
}
