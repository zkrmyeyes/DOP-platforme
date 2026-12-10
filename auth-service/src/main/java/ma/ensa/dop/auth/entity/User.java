package ma.ensa.dop.auth.entity;

import jakarta.persistence.*;
import ma.ensa.dop.auth.Ressort;
import ma.ensa.dop.auth.Role;

// User.java
@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Role role;

    // S48 : compte désactivé par un administrateur (connexion refusée) ; mot de passe provisoire à changer
    @Column(nullable = false)
    private boolean actif = true;

    @Column(name = "mot_de_passe_provisoire", nullable = false)
    private boolean motDePasseProvisoire;

    // S68 : un mot de passe provisoire non changé à temps ne permet plus de se connecter
    @Column(name = "provisoire_expire_le")
    private java.time.Instant provisoireExpireLe;

    protected User() {}  // exigé par JPA

    @Enumerated(EnumType.STRING)
    private Ressort ressort;                       // nullable : seuls les magistrats en ont un

    public Ressort getRessort() { return ressort; }
    public void assignRessort(Ressort r) { this.ressort = r; }
    public void clearRessort() { this.ressort = null; }

    public User(String email, String passwordHash, Role role) {
        this.email = email; this.passwordHash = passwordHash; this.role = role;
    }
    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }
    public boolean isMotDePasseProvisoire() { return motDePasseProvisoire; }

    /**
     * S48/S68 - Compte créé (ou mot de passe réinitialisé) par un administrateur : mot de passe à remplacer à la
     * première connexion, avant {@code expireLe}.
     */
    public void definirMotDePasseProvisoire(String hash, java.time.Instant expireLe) {
        this.passwordHash = hash;
        this.motDePasseProvisoire = true;
        this.provisoireExpireLe = expireLe;
    }

    public boolean provisoireExpire(java.time.Instant maintenant) {
        return motDePasseProvisoire && provisoireExpireLe != null && !maintenant.isBefore(provisoireExpireLe);
    }

    public void changerMotDePasse(String hash) {
        this.passwordHash = hash;
        this.motDePasseProvisoire = false;
        this.provisoireExpireLe = null;
    }
}
