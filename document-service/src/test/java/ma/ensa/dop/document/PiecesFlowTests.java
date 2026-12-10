package ma.ensa.dop.document;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.document.client.DeclarationResume;
import ma.ensa.dop.document.client.DeclarationsClient;
import ma.ensa.dop.document.exception.ServiceIndisponibleException;
import ma.ensa.dop.document.repository.PieceJustificativeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S22 (pièces justificatives : multi-fichiers, types, taille max) et S23 (chiffrement au repos, accès autorisé). */
@SpringBootTest(properties = "dop.document.taille-max=2KB")
@AutoConfigureMockMvc
class PiecesFlowTests {
    private static final byte[] PDF = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << >>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    private static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

    @Autowired MockMvc mvc;
    @Autowired PieceJustificativeRepository pieces;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean DeclarationsClient declarations;

    @BeforeEach void preparer() {
        pieces.deleteAll();
        // Déclaration 42 : brouillon de Sara ; 43 : déposée ; le reste : introuvable (ou pas à l'utilisateur).
        when(declarations.trouver(anyLong(), anyString(), any())).thenReturn(Optional.empty());
        when(declarations.trouver(eq(42L), anyString(), any())).thenReturn(Optional.of(
            new DeclarationResume(42L, "INITIALE", "BROUILLON", 2026, null, null)));
        when(declarations.trouver(eq(43L), anyString(), any())).thenReturn(Optional.of(
            new DeclarationResume(43L, "INITIALE", "SOUMISE", 2026, Instant.now(), "DOP-2026-000043")));
    }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static MockMultipartFile fichier(String nom, byte[] contenu) {
        return new MockMultipartFile("fichiers", nom, "application/octet-stream", contenu);
    }

    private ResultActions deposer(long declarationId, MockMultipartFile... fichiers) throws Exception {
        var r = multipart("/declarations/" + declarationId + "/pieces");
        for (MockMultipartFile f : fichiers) r.file(f);
        return mvc.perform(r.with(sara()));
    }

    // ================= S22 =================

    @Test void several_pdf_and_image_files_can_be_attached_at_once() throws Exception {
        deposer(42, fichier("acte.pdf", PDF), fichier("photo.png", PNG), fichier("scan.jpg", JPEG))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$", hasSize(3)))
            .andExpect(jsonPath("$[0].nomFichier").value("acte.pdf"))
            .andExpect(jsonPath("$[0].typeMime").value("application/pdf"))
            .andExpect(jsonPath("$[1].typeMime").value("image/png"))
            .andExpect(jsonPath("$[2].typeMime").value("image/jpeg"))
            .andExpect(jsonPath("$[0].taille").value(PDF.length))
            .andExpect(jsonPath("$[0].empreinteSha256").isString());
        mvc.perform(get("/declarations/42/pieces").with(sara())).andExpect(jsonPath("$", hasSize(3)));
    }

    @Test void the_type_is_checked_on_the_content_not_on_the_name() throws Exception {
        deposer(42, fichier("facture.pdf", EXE))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(jsonPath("$.fichier").value("facture.pdf"))
            .andExpect(jsonPath("$.error").value("type de fichier non accepté : PDF, PNG ou JPEG uniquement"));
        deposer(42, fichier("notes.txt", "bonjour".getBytes(StandardCharsets.UTF_8))).andExpect(status().isUnsupportedMediaType());
        assertThat(pieces.count()).isZero();
    }

    @Test void the_maximum_size_is_enforced() throws Exception {
        byte[] gros = Arrays.copyOf(PDF, 3 * 1024);                     // 3 Ko > 2 Ko configurés pour ce test
        deposer(42, fichier("gros.pdf", gros))
            .andExpect(status().isPayloadTooLarge())
            .andExpect(jsonPath("$.error").value("fichier trop volumineux : 2 Ko maximum"));
    }

    @Test void a_batch_with_one_bad_file_is_rejected_entirely() throws Exception {
        deposer(42, fichier("ok.pdf", PDF), fichier("virus.pdf", EXE)).andExpect(status().isUnsupportedMediaType());
        assertThat(pieces.count()).isZero();
    }

    @Test void empty_files_and_missing_field_are_rejected() throws Exception {
        deposer(42, fichier("vide.pdf", new byte[0])).andExpect(status().isBadRequest());
        mvc.perform(multipart("/declarations/42/pieces").with(sara())).andExpect(status().isBadRequest());
    }

    @Test void file_names_are_cleaned_of_paths() throws Exception {
        deposer(42, fichier("..\\..\\windows\\acte.pdf", PDF)).andExpect(jsonPath("$[0].nomFichier").value("acte.pdf"));
    }

    @Test void no_attachment_can_be_added_or_removed_once_the_declaration_is_submitted() throws Exception {
        deposer(43, fichier("acte.pdf", PDF)).andExpect(status().isConflict());
        mvc.perform(delete("/declarations/43/pieces/x").with(sara())).andExpect(status().isConflict());
    }

    @Test void a_piece_can_be_removed_from_a_draft() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        mvc.perform(delete("/declarations/42/pieces/" + id).with(sara())).andExpect(status().isNoContent());
        assertThat(pieces.count()).isZero();
    }

    // ================= S23 =================

    @Test void files_and_their_names_are_encrypted_at_rest() throws Exception {
        deposer(42, fichier("acte-villa-rabat.pdf", PDF)).andExpect(status().isCreated());
        byte[] brut = jdbc.queryForObject("select contenu_chiffre from pieces_justificatives", byte[].class);
        String nomBrut = jdbc.queryForObject("select nom_chiffre from pieces_justificatives", String.class);
        assertThat(new String(brut, StandardCharsets.ISO_8859_1)).doesNotContain("%PDF");
        assertThat(brut.length).isGreaterThan(PDF.length);             // IV + tag d'authentification
        assertThat(nomBrut).doesNotContain("villa");
    }

    @Test void the_owner_downloads_the_decrypted_original() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        byte[] recu = mvc.perform(get("/declarations/42/pieces/" + id).with(sara()))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "application/pdf"))
            .andExpect(header().string("Content-Disposition", "attachment; filename=\"acte.pdf\""))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getContentAsByteArray();
        assertThat(recu).isEqualTo(PDF);
    }

    @Test void a_tampered_file_is_never_served() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        byte[] brut = jdbc.queryForObject("select contenu_chiffre from pieces_justificatives", byte[].class);
        brut[brut.length - 1] ^= 1;                                     // un bit modifié en base
        jdbc.update("update pieces_justificatives set contenu_chiffre = ?", (Object) brut);
        assertThat(mvc.perform(get("/declarations/42/pieces/" + id).with(sara())).andReturn().getResponse().getStatus())
            .isEqualTo(500);
    }

    @Test void decryption_only_through_an_authorized_access() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        // declaration-service refuse l'accès à Omar (la déclaration n'est pas à lui) : rien n'est déchiffré.
        when(declarations.trouver(eq(42L), anyString(), any())).thenReturn(Optional.empty());
        mvc.perform(get("/declarations/42/pieces/" + id).with(as("DECLARANT", "omar@test.ma"))).andExpect(status().isNotFound());
        mvc.perform(get("/declarations/42/pieces").with(as("DECLARANT", "omar@test.ma"))).andExpect(status().isNotFound());
        // Les autres rôles n'y ont pas accès (S65), et sans jeton : 401.
        mvc.perform(get("/declarations/42/pieces/" + id).with(as("ADMIN", "admin@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/42/pieces/" + id)).andExpect(status().isUnauthorized());
    }

    @Test void accented_file_names_are_downloaded_with_their_utf8_name() throws Exception {
        String json = deposer(42, fichier("relevé bancaire.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        mvc.perform(get("/declarations/42/pieces/" + id).with(sara()))
            .andExpect(header().string("Content-Disposition",
                "attachment; filename=\"relev_ bancaire.pdf\"; filename*=UTF-8''relev%C3%A9%20bancaire.pdf"));
    }

    @Test void a_piece_is_only_reachable_through_its_own_declaration() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        mvc.perform(get("/declarations/43/pieces/" + id).with(sara())).andExpect(status().isNotFound());
    }

    @Test void pieces_stay_bound_to_their_depositor_even_if_a_declaration_id_is_reused() throws Exception {
        String json = deposer(42, fichier("acte.pdf", PDF)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$[0].id");
        // Cas d'une base de declaration-service réinitialisée seule : le n° 42 désigne alors le brouillon de Karim.
        var karim = as("DECLARANT", "karim@test.ma");
        mvc.perform(get("/declarations/42/pieces").with(karim)).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/declarations/42/pieces/" + id).with(karim)).andExpect(status().isNotFound());
        mvc.perform(delete("/declarations/42/pieces/" + id).with(karim)).andExpect(status().isNotFound());
        assertThat(pieces.count()).isOne();
    }

    @Test void when_declaration_service_is_down_the_answer_is_503() throws Exception {
        when(declarations.trouver(eq(42L), anyString(), any())).thenThrow(new ServiceIndisponibleException("injoignable"));
        mvc.perform(get("/declarations/42/pieces").with(sara())).andExpect(status().isServiceUnavailable());
    }
}
