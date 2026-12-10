package ma.ensa.dop.declaration.service;

import ma.ensa.dop.commons.parametres.ParametresLegaux;
import ma.ensa.dop.declaration.config.ParametresLegauxConfig;
import ma.ensa.dop.declaration.dto.CreateDeclarationRequest;
import ma.ensa.dop.declaration.dto.DeclarationResponse;
import ma.ensa.dop.declaration.dto.HistoriqueEntree;
import ma.ensa.dop.declaration.dto.UpdateBrouillonRequest;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;
import ma.ensa.dop.declaration.exception.BrouillonDejaExistantException;
import ma.ensa.dop.declaration.exception.ChampInvalideException;
import ma.ensa.dop.declaration.exception.ConflitVersionException;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * S14 - Création, sauvegarde automatique et reprise des brouillons.
 * S66 - Renouvellement pré-rempli et échéance de la déclaration de cessation.
 */
@Service
public class DeclarationService {
    private final DeclarationRepository declarations;
    private final PreRemplissageService preRemplissage;
    private final ParametresLegaux parametres;
    private final Clock clock;

    public DeclarationService(DeclarationRepository declarations, PreRemplissageService preRemplissage,
                              ParametresLegaux parametres, Clock clock) {
        this.declarations = declarations; this.preRemplissage = preRemplissage; this.parametres = parametres;
        this.clock = clock;
    }

    /**
     * Crée un brouillon du type choisi (initiale, renouvellement ou cessation).
     * S66 : un renouvellement reprend le contenu de la dernière déclaration soumise ;
     * une cessation peut recevoir dès maintenant sa date de fin de fonctions (échéance calculée).
     */
    @Transactional
    public DeclarationResponse creer(String email, CreateDeclarationRequest req) {
        String proprietaire = normaliser(email);
        TypeDeclaration type = req.type();
        verifierDateCessation(type, req.dateCessation());
        declarations.findFirstByDeclarantEmailAndTypeAndStatut(proprietaire, type, StatutDeclaration.BROUILLON)
            .ifPresent(existant -> { throw new BrouillonDejaExistantException(existant.getId()); });
        Declaration d = declarations.save(new Declaration(proprietaire, type, clock.instant()));
        if (req.dateCessation() != null) appliquerCessation(d, req.dateCessation());
        if (type == TypeDeclaration.RENOUVELLEMENT) {
            declarations.findFirstByDeclarantEmailAndStatutOrderBySoumiseLeDesc(proprietaire, StatutDeclaration.SOUMISE)
                .ifPresent(source -> preRemplissage.reprendre(source, d));
        }
        return DeclarationResponse.from(declarations.saveAndFlush(d));
    }

    /** Reprise : liste de MES déclarations, la plus récente en premier. */
    @Transactional(readOnly = true)
    public List<DeclarationResponse> lister(String email) {
        return declarations.findByDeclarantEmailOrderByUpdatedAtDesc(normaliser(email))
            .stream().map(DeclarationResponse::from).toList();
    }

    /**
     * S21 - Historique chronologique de MES déclarations (brouillons et dépôts), avec le statut de chacune.
     * Par défaut la plus récente d'abord ; "croissant" = la plus ancienne d'abord.
     */
    @Transactional(readOnly = true)
    public List<HistoriqueEntree> historique(String email, boolean croissant) {
        Comparator<HistoriqueEntree> ordre = Comparator.comparing(HistoriqueEntree::date)
            .thenComparing(HistoriqueEntree::id);
        return declarations.findByDeclarantEmailOrderByUpdatedAtDesc(normaliser(email)).stream()
            .map(HistoriqueEntree::from)
            .sorted(croissant ? ordre : ordre.reversed())
            .toList();
    }

    /** Reprise : recharge un brouillon pour continuer à le remplir. */
    @Transactional(readOnly = true)
    public DeclarationResponse obtenir(String email, Long id) {
        return DeclarationResponse.from(trouver(email, id));
    }

    /** Sauvegarde automatique : appelée régulièrement par le front, même si le brouillon est incomplet. */
    @Transactional
    public DeclarationResponse sauvegarder(String email, Long id, UpdateBrouillonRequest req) {
        Declaration d = trouver(email, id);
        if (!d.estBrouillon()) throw new DeclarationVerrouilleeException();
        if (req.version() != null && !req.version().equals(d.getVersion())) throw new ConflitVersionException();
        verifierDateCessation(d.getType(), req.dateCessation());
        d.sauvegarder(req.anneeReference(), req.observations(), clock.instant());
        if (req.dateCessation() != null) appliquerCessation(d, req.dateCessation());
        return DeclarationResponse.from(declarations.saveAndFlush(d));   // flush : la nouvelle version est renvoyée
    }

    /** S66 - Contrôles de la date de cessation : réservée à la cessation, ni future. */
    private void verifierDateCessation(TypeDeclaration type, LocalDate dateCessation) {
        if (dateCessation == null) return;
        if (type != TypeDeclaration.CESSATION)
            throw new ChampInvalideException("dateCessation", "réservée à une déclaration de cessation");
        if (dateCessation.isAfter(LocalDate.now(clock)))
            throw new ChampInvalideException("dateCessation", "la date de cessation ne peut pas être dans le futur");
    }

    /**
     * S66 - Échéance légale de la déclaration de cessation : date de fin de fonctions + 2 mois (loi 54-06),
     * délai modifiable par l'administrateur (S73).
     */
    private void appliquerCessation(Declaration d, LocalDate dateCessation) {
        int delaiMois = parametres.valeur(ParametresLegauxConfig.DELAI_DEPOT_CESSATION);
        d.definirCessation(dateCessation, dateCessation.plusMonths(delaiMois), clock.instant());
    }

    private Declaration trouver(String email, Long id) {
        return declarations.findByIdAndDeclarantEmail(id, normaliser(email))
            .orElseThrow(DeclarationNotFoundException::new);
    }

    private static String normaliser(String email) { return email.trim().toLowerCase(Locale.ROOT); }
}
