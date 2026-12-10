package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.config.ParametresLegauxConfig;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
import ma.ensa.dop.assujettis.dto.AssujettiRequest;
import ma.ensa.dop.assujettis.dto.AssujettiResponse;
import ma.ensa.dop.assujettis.dto.ConformiteResponse;
import ma.ensa.dop.assujettis.dto.ImportResultResponse;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.Categorie;
import ma.ensa.dop.assujettis.entity.Conformite;
import ma.ensa.dop.assujettis.entity.DepotConstate;
import ma.ensa.dop.assujettis.entity.ListeImport;
import ma.ensa.dop.assujettis.entity.StatutListe;
import ma.ensa.dop.assujettis.exception.AssujettiIntrouvableException;
import ma.ensa.dop.assujettis.exception.ListeDejaValideeException;
import ma.ensa.dop.assujettis.exception.ListeIntrouvableException;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** S11 (import + liste horodatée), S13 (échéances à notifier), S69 (catégories) et S70 (validation de la liste). */
@Service
public class AssujettiService {
    private final AssujettiRepository assujettis;
    private final ListeImportRepository imports;
    private final AssujettiCsvParser parser;
    private final ParametresLegaux parametres;
    private final Clock clock;
    private final ConformiteService conformite;

    public AssujettiService(AssujettiRepository assujettis, ListeImportRepository imports,
                            AssujettiCsvParser parser, ParametresLegaux parametres,
                            ConformiteService conformite, Clock clock) {
        this.assujettis = assujettis; this.conformite = conformite;
        this.imports = imports; this.parser = parser; this.parametres = parametres;
        this.clock = clock;
    }

    // ---------- S11 : import ----------

    @Transactional
    public ImportResultResponse importerCsv(MultipartFile file, String par) {
        List<AssujettiRequest> lignes = parser.parse(file);       // lève une exception si invalide
        return enregistrer(lignes, "CSV:" + nomFichierSur(file), par);
    }

    @Transactional
    public ImportResultResponse ajouterParFormulaire(AssujettiRequest req, String par) {
        return enregistrer(List.of(req.normalise()), "FORMULAIRE", par);
    }

    /** Insère les nouveaux CIN, met à jour ceux qui existent déjà (upsert), et trace l'import. */
    private ImportResultResponse enregistrer(List<AssujettiRequest> lignes, String source, String par) {
        Instant maintenant = clock.instant();
        int delaiDeclarationMois = parametres.valeur(ParametresLegauxConfig.DELAI_DECLARATION_INITIALE);   // S73
        ListeImport imp = imports.save(new ListeImport(source, maintenant, par, lignes.size()));

        int crees = 0, misAJour = 0;
        for (AssujettiRequest l : lignes) {
            Assujetti a = assujettis.findByCin(l.cin()).orElse(null);
            if (a == null) { a = new Assujetti(l.cin()); crees++; } else { misAJour++; }
            a.remplir(l.nom(), l.prenom(), l.email(), l.fonction(), l.organisme(),
                      l.dateEntreeFonction(), l.categorie(), l.ressort(), delaiDeclarationMois,
                      maintenant, par, imp.getId());   // recalcule aussi les échéances (S13)
            assujettis.save(a);
        }
        imp.bilan(crees, misAJour);
        return ImportResultResponse.from(imp);
    }

    // ---------- S11 : consultation ----------

    /** S11 + S69 : liste complète, ou filtrée par catégorie. */
    @Transactional(readOnly = true)
    public List<AssujettiResponse> lister(Categorie categorie) {
        List<Assujetti> trouves = categorie == null
            ? assujettis.findAllByOrderByNomAscPrenomAsc()
            : assujettis.findByCategorieOrderByNomAscPrenomAsc(categorie);
        return reponses(trouves);
    }

    /** S47 : indicateur de conformité sur toute la liste. */
    @Transactional(readOnly = true)
    public ConformiteResponse conformite() {
        Map<Conformite, Long> parSituation = lister(null).stream()
            .collect(Collectors.groupingBy(AssujettiResponse::conformite, Collectors.counting()));
        return ConformiteResponse.de(parSituation.getOrDefault(Conformite.DEPOSEE, 0L).intValue(),
            parSituation.getOrDefault(Conformite.EN_ATTENTE, 0L).intValue(),
            parSituation.getOrDefault(Conformite.EN_RETARD, 0L).intValue());
    }

    // ---------- S69 : catégorie modifiable ----------

    @Transactional
    public AssujettiResponse changerCategorie(Long id, Categorie categorie, String par) {
        Assujetti a = assujettis.findById(id).orElseThrow(AssujettiIntrouvableException::new);
        a.changerCategorie(categorie, clock.instant(), par);
        return reponses(List.of(a)).get(0);
    }

    // ---------- S70 : validation de la liste ----------

    @Transactional
    public ImportResultResponse valider(Long importId, String par) {
        ListeImport liste = imports.findById(importId).orElseThrow(ListeIntrouvableException::new);
        if (liste.estValidee()) throw new ListeDejaValideeException();
        liste.valider(clock.instant(), par);
        return ImportResultResponse.from(liste);
    }

    /** Statut de la liste qui a enregistré la version actuelle de chaque fiche. */
    private List<AssujettiResponse> reponses(List<Assujetti> trouves) {
        LocalDate today = aujourdHui();
        Map<Long, StatutListe> statuts = new HashMap<>();
        imports.findAllById(trouves.stream().map(Assujetti::getImportId).collect(Collectors.toSet()))
            .forEach(l -> statuts.put(l.getId(), l.getStatut()));
        Map<String, DepotConstate> depots = conformite.derniersDepots(trouves.stream().map(Assujetti::getEmail).toList());
        return trouves.stream()
            .map(a -> {
                Optional<DepotConstate> depot = conformite.depotDe(a, depots);
                return AssujettiResponse.from(a, today, statuts.getOrDefault(a.getImportId(), StatutListe.BROUILLON),
                    conformite.situation(a, depot), depot);
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public List<ImportResultResponse> historiqueImports() {
        return imports.findAllByOrderByImportedAtDesc().stream().map(ImportResultResponse::from).toList();
    }

    // ---------- S13 : échéances à notifier ----------

    /** Assujettis dont l'échéance de déclaration tombe dans les N prochains jours (ou est déjà dépassée). */
    @Transactional(readOnly = true)
    public List<AssujettiResponse> echeancesAvant(int jours) {
        LocalDate limite = aujourdHui().plusDays(jours);
        return reponses(assujettis.findByEcheanceDeclarationLessThanEqualOrderByEcheanceDeclarationAsc(limite));
    }

    private LocalDate aujourdHui() { return LocalDate.now(clock); }

    /** Nom de fichier nettoyé avant stockage/affichage (pas de caractères exotiques, 100 car. max). */
    private static String nomFichierSur(MultipartFile file) {
        String nom = file.getOriginalFilename() == null ? "import.csv" : file.getOriginalFilename();
        nom = nom.replaceAll("[^A-Za-z0-9._-]", "_");
        return nom.length() > 100 ? nom.substring(nom.length() - 100) : nom;
    }
}
