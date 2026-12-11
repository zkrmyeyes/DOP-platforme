package ma.ensa.dop.assujettis.dto;

import ma.ensa.dop.assujettis.entity.Assujetti;

/**
 * S31 - Identité d'un agent pour le rapprochement avec les administrations (DGI, ANCFCC, NARSA) : le CIN, qui les
 * interroge, et le nom, qui sert aux fiches anciennes sans CIN (risque d'homonymie, S33). Rien d'autre.
 */
public record IdentiteAgent(String cin, String nom, String prenom) {
    public static IdentiteAgent from(Assujetti a) {
        return new IdentiteAgent(a.getCin(), a.getNom(), a.getPrenom());
    }
}
