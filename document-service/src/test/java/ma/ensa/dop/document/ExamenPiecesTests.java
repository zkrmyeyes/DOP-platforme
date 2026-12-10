package ma.ensa.dop.document;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.document.client.DeclarationResume;
import ma.ensa.dop.document.client.DeclarationsClient;
import ma.ensa.dop.document.repository.PieceJustificativeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S46 - Le magistrat du ressort consulte en lecture seule les pièces d'une déclaration déposée. */
@SpringBootTest
@AutoConfigureMockMvc
class ExamenPiecesTests {
    private static final byte[] PDF = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << >>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired MockMvc mvc;
    @Autowired PieceJustificativeRepository pieces;
    @MockitoBean DeclarationsClient declarations;

    private String pieceId;

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    /** Jeton d'un magistrat : son ressort (claim "ressort") vient de son compte, null s'il n'en a pas. */
    private static RequestPostProcessor magistrat(String email, String ressort) {
        return jwt().jwt(j -> { j.subject(email); if (ressort != null) j.claim("ressort", ressort); })
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor magistrat() { return magistrat("juge.rabat@test.ma", "CRC_RABAT"); }

    @BeforeEach void preparer() throws Exception {
        pieces.deleteAll();
        when(declarations.trouver(anyLong(), anyString(), any())).thenReturn(Optional.empty());
        when(declarations.declarantEnExamen(anyLong(), anyString(), any())).thenReturn(Optional.empty());
        // Sara joint une pièce à son brouillon 42, qu'elle dépose ensuite (ressort de Rabat).
        when(declarations.trouver(eq(42L), anyString(), any())).thenReturn(Optional.of(
            new DeclarationResume(42L, "INITIALE", "BROUILLON", 2026, null, null)));
        String json = mvc.perform(multipart("/declarations/42/pieces")
                .file(new MockMultipartFile("fichiers", "titre-foncier.pdf", "application/pdf", PDF))
                .with(as("DECLARANT", "sara@test.ma")))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        pieceId = JsonPath.read(json, "$[0].id");
        // declaration-service : la déclaration 42 est déposée et du ressort du magistrat appelant.
        when(declarations.declarantEnExamen(eq(42L), anyString(), any())).thenReturn(Optional.of("Sara@test.ma"));
    }

    @Test void the_magistrate_of_the_jurisdiction_lists_and_downloads_the_pieces() throws Exception {
        mvc.perform(get("/examen/declarations/42/pieces").with(magistrat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].nomFichier").value("titre-foncier.pdf"));
        byte[] recu = mvc.perform(get("/examen/declarations/42/pieces/" + pieceId).with(magistrat()))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "application/pdf"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getContentAsByteArray();
        assertThat(recu).isEqualTo(PDF);
        // l'accès est décidé par declaration-service avec le jeton du magistrat
        verify(declarations, org.mockito.Mockito.atLeastOnce()).declarantEnExamen(eq(42L), anyString(), any());
    }

    @Test void outside_the_jurisdiction_or_for_a_draft_nothing_is_revealed() throws Exception {
        // declaration-service répond 404 (autre ressort, brouillon, inconnue) : vide ici
        when(declarations.declarantEnExamen(eq(42L), anyString(), any())).thenReturn(Optional.empty());
        mvc.perform(get("/examen/declarations/42/pieces").with(magistrat("juge.fes@test.ma", "CRC_FES"))).andExpect(status().isNotFound());
        mvc.perform(get("/examen/declarations/42/pieces/" + pieceId).with(magistrat("juge.fes@test.ma", "CRC_FES")))
            .andExpect(status().isNotFound());
    }

    @Test void a_magistrate_without_jurisdiction_is_told_why_before_any_call_to_declaration_service() throws Exception {
        mvc.perform(get("/examen/declarations/42/pieces").with(magistrat("juge.sans.ressort@test.ma", null)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value(containsString("Aucun ressort")));
        mvc.perform(get("/examen/declarations/42/pieces/" + pieceId).with(magistrat("juge.sans.ressort@test.ma", " ")))
            .andExpect(status().isForbidden());
        verify(declarations, never()).declarantEnExamen(anyLong(), anyString(), any());
    }

    @Test void a_piece_of_another_declaration_is_not_reachable_through_this_one() throws Exception {
        when(declarations.declarantEnExamen(eq(99L), anyString(), any())).thenReturn(Optional.of("sara@test.ma"));
        mvc.perform(get("/examen/declarations/99/pieces/" + pieceId).with(magistrat())).andExpect(status().isNotFound());
        mvc.perform(get("/examen/declarations/99/pieces").with(magistrat())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void only_magistrates_and_read_only() throws Exception {
        mvc.perform(get("/examen/declarations/42/pieces").with(as("DECLARANT", "sara@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/examen/declarations/42/pieces").with(as("ADMIN", "admin@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/examen/declarations/42/pieces").with(as("AUTORITE_TUTELLE", "tutelle@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/examen/declarations/42/pieces")).andExpect(status().isUnauthorized());
        // le magistrat ne peut ni supprimer ni passer par l'API du déclarant
        mvc.perform(delete("/examen/declarations/42/pieces/" + pieceId).with(magistrat())).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/declarations/42/pieces").with(magistrat())).andExpect(status().isForbidden());
        assertThat(pieces.count()).isEqualTo(1);
    }
}
