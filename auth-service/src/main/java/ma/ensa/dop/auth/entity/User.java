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

    /** S48 - Compte créé par un administrateur : mot de passe à remplacer à la première connexion. */
    public void definirMotDePasseProvisoire(String hash) { this.passwordHash = hash; this.motDePasseProvisoire = true; }

    public void changerMotDePasse(String hash) { this.passwordHash = hash; this.motDePasseProvisoire = false; }
}
