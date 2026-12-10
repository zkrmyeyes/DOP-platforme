package ma.ensa.dop.assujettis.dto;

import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.Categorie;
import ma.ensa.dop.assujettis.entity.Conformite;
import ma.ensa.dop.assujettis.entity.DepotConstate;
import ma.ensa.dop.assujettis.entity.Ressort;
import ma.ensa.dop.assujettis.entity.StatutListe;
import ma.ensa.dop.assujettis.service.EcheanceCalculator;

import java.time.Instant;
import java.util.Optional;
import java.time.LocalDate;

public record AssujettiResponse(
    Long id, String cin, String nom, String prenom, String email, String fonction, String organisme,
    LocalDate dateEntreeFonction,
    Categorie categorie, String libelleCategorie, Ressort ressort,
    LocalDate echeanceDeclaration, LocalDate echeanceRenouvellement,
    EcheanceCalculator.Statut statutEcheance, long joursRestants,
    Long importId, StatutListe statutListe,
    Instant importedAt, String importedBy,
    Instant categorieModifieeLe, String categorieModifieePar,
    Conformite conformite, String libelleConformite, Instant dernierDepotLe, String dernierNumeroDepot) {

    /**
     * statutListe : statut de la liste (import) qui a enregistré la version actuelle de la fiche (S70).
     * conformite et dernier dépôt : indicateur de l'autorité de tutelle (S47).
     */
    public static AssujettiResponse from(Assujetti a, LocalDate aujourdHui, StatutListe statutListe,
                                         Conformite conformite, Optional<DepotConstate> depot) {
        return new AssujettiResponse(
            a.getId(), a.getCin(), a.getNom(), a.getPrenom(), a.getEmail(), a.getFonction(), a.getOrganisme(),
            a.getDateEntreeFonction(),
            a.getCategorie(), a.getCategorie().libelle(), a.getRessort(),
            a.getEcheanceDeclaration(), a.getEcheanceRenouvellement(),
            EcheanceCalculator.statut(a.getEcheanceDeclaration(), aujourdHui),
            EcheanceCalculator.joursRestants(a.getEcheanceDeclaration(), aujourdHui),
            a.getImportId(), statutListe,
            a.getImportedAt(), a.getImportedBy(),
            a.getCategorieModifieeLe(), a.getCategorieModifieePar(),
            conformite, conformite.libelle(),
            depot.map(DepotConstate::getSoumiseLe).orElse(null), depot.map(DepotConstate::getNumeroDepot).orElse(null));
    }
}
