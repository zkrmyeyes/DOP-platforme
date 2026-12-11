package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.dto.IdentiteAgent;
import ma.ensa.dop.assujettis.dto.VerificationResponse;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.ListeImport;
import ma.ensa.dop.assujettis.exception.AssujettiIntrouvableException;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/**
 * S12 - L'agent vérifie s'il figure sur la liste (rapprochement par e-mail du compte).
 * S70 - Le dépôt n'est autorisé que si la version actuelle de sa fiche vient d'une liste VALIDÉE ; avant, il peut
 * seulement préparer son brouillon. declaration-service interroge ce point d'accès (avec le jeton de l'agent)
 * avant chaque dépôt.
 */
@Service
public class VerificationService {
    private final AssujettiRepository assujettis;
    private final ListeImportRepository listes;
    private final Clock clock;
    private final String formulaireUrl;

    public VerificationService(AssujettiRepository assujettis, ListeImportRepository listes, Clock clock,
                               @Value("${dop.assujettis.formulaire-url}") String formulaireUrl) {
        this.assujettis = assujettis; this.listes = listes; this.clock = clock; this.formulaireUrl = formulaireUrl;
    }

    @Transactional(readOnly = true)
    public VerificationResponse verifier(String emailDuCompte) {
        return assujettis.findFirstByEmailIgnoreCase(emailDuCompte.trim())
            .map(this::present)
            .orElseGet(this::absent);
    }

    /** S31 - Identité de l'agent (CIN, nom, prénom) pour le rapprochement avec les administrations. */
    @Transactional(readOnly = true)
    public IdentiteAgent identite(String emailDuCompte) {
        return assujettis.findFirstByEmailIgnoreCase(emailDuCompte.trim())
            .map(IdentiteAgent::from)
            .orElseThrow(AssujettiIntrouvableException::new);
    }

    private VerificationResponse present(Assujetti a) {
        boolean validee = listes.findById(a.getImportId()).map(ListeImport::estValidee).orElse(false);
        String message = validee
            ? "Vous figurez sur la liste des assujettis : vous devez déposer votre déclaration avant le "
                + a.getEcheanceDeclaration() + "."
            : "Vous figurez sur la liste des assujettis, mais elle n'a pas encore été validée par l'autorité de "
                + "tutelle : vous pouvez préparer votre déclaration, son dépôt sera possible après la validation.";
        return new VerificationResponse(
            true, true, validee, message,
            formulaireUrl,
            a.getEcheanceDeclaration(), a.getEcheanceRenouvellement(),
            EcheanceCalculator.statut(a.getEcheanceDeclaration(), LocalDate.now(clock)),
            a.getCategorie(), a.getRessort());
    }

    private VerificationResponse absent() {
        return new VerificationResponse(
            false, false, false,
            "Vous ne figurez pas sur la liste des assujettis : aucune déclaration n'est requise pour le moment. "
                + "Si vous pensez qu'il s'agit d'une erreur, contactez l'autorité de tutelle.",
            null, null, null, null, null, null);
    }
}
