package ma.ensa.dop.commons.parametres;

import java.time.Instant;

/**
 * S73 - Un paramètre légal tel que servi par l'API : valeur en vigueur, défaut, bornes et référence.
 * L'auteur d'une modification n'est pas exposé ici : il figure dans le journal d'audit.
 */
public record ParametreLegalResponse(String code, String libelle, Unite unite, int valeur, int defaut, int min, int max,
                                     String reference, boolean modifie, Instant modifieLe) {

    static ParametreLegalResponse de(DefinitionParametre d, ParametreLegal modifie) {
        return new ParametreLegalResponse(d.code(), d.libelle(), d.unite(),
            modifie == null ? d.defaut() : modifie.getValeur(), d.defaut(), d.min(), d.max(), d.reference(),
            modifie != null, modifie == null ? null : modifie.getModifieLe());
    }
}
