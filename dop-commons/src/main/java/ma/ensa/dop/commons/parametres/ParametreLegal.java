package ma.ensa.dop.commons.parametres;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/** S73 - Valeur d'un paramètre légal modifiée par un administrateur (absente : la valeur par défaut s'applique). */
@Entity
@Table(name = "parametres_legaux")
public class ParametreLegal {
    @Id
    @Column(length = 60)
    private String code;

    @Column(nullable = false)
    private int valeur;

    @Column(name = "modifie_le", nullable = false)
    private Instant modifieLe;

    @Column(name = "modifie_par", nullable = false, length = 254)
    private String modifiePar;

    @Version
    private Long version;                        // deux administrateurs en même temps : le second reçoit 409

    protected ParametreLegal() { }

    public ParametreLegal(String code, int valeur, Instant modifieLe, String modifiePar) {
        this.code = code;
        this.valeur = valeur;
        this.modifieLe = modifieLe;
        this.modifiePar = modifiePar;
    }

    public void modifier(int nouvelle, Instant quand, String par) {
        this.valeur = nouvelle;
        this.modifieLe = quand;
        this.modifiePar = par;
    }

    public String getCode() { return code; }
    public int getValeur() { return valeur; }
    public Instant getModifieLe() { return modifieLe; }
    public String getModifiePar() { return modifiePar; }
}
