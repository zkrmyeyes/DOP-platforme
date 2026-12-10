package ma.ensa.dop.assujettis.dto;

import ma.ensa.dop.assujettis.entity.Categorie;

import java.util.List;

/**
 * S74 - Tableau de bord de conformité : chiffres globaux et par catégorie d'assujettis.
 * {@code ressort} est renseigné quand le tableau est limité à une juridiction (magistrat).
 *
 * @param declarations   déclarations déposées par les assujettis du périmètre (toutes, renouvellements compris)
 * @param defaillants    assujettis sans dépôt après leur échéance
 * @param misesEnDemeure mises en demeure adressées aux assujettis du périmètre
 */
public record TableauDeBordResponse(String ressort, String libelleRessort, Ligne global, List<Ligne> parCategorie) {

    public record Ligne(Categorie categorie, String libelle, int assujettis, int deposees, int enAttente,
                        int defaillants, int tauxDepot, int declarations, int misesEnDemeure) {}

    public static int taux(int deposees, int total) {
        return total == 0 ? 100 : (int) Math.round(100.0 * deposees / total);
    }
}
