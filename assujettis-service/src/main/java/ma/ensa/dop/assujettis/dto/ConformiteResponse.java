package ma.ensa.dop.assujettis.dto;

/**
 * S47 - Indicateur de conformité de l'autorité de tutelle : nombre d'assujettis par situation et taux de dépôt
 * (déposées / total, en pourcentage arrondi ; 100 quand la liste est vide).
 */
public record ConformiteResponse(int total, int deposees, int enAttente, int enRetard, int tauxDepot) {
    public static ConformiteResponse de(int deposees, int enAttente, int enRetard) {
        int total = deposees + enAttente + enRetard;
        return new ConformiteResponse(total, deposees, enAttente, enRetard,
            total == 0 ? 100 : (int) Math.round(100.0 * deposees / total));
    }
}
