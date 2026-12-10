package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import ma.ensa.dop.workflow.crypto.TexteChiffreConverter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * S27 - Observation d'un magistrat sur un dossier, avec le délai de réponse déclenché à l'émission (60 jours par
 * défaut) ; S28 - réponse horodatée du déclarant ; S29 - mise en demeure si l'échéance passe sans réponse.
 * Les textes sont chiffrés au repos (AES-256-GCM).
 * L'échéance est une date (heure du Maroc) : une réponse reçue ce jour-là est dans le délai.
 */
@Entity
@Table(name = "observations", indexes = {
    @Index(name = "idx_observation_dossier", columnList = "dossier_id"),
    @Index(name = "idx_observation_echeance", columnList = "echeance")})   // S29 : contrôle quotidien des délais
public class Observation {
    /** Longueur maximale d'une observation ou d'une réponse (caractères) et colonne qui en contient le chiffré. */
    public static final int TEXTE_MAX = 4000;
    public static final int COLONNE_TEXTE = 21400;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dossier_id", nullable = false, updatable = false)
    private Dossier dossier;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(nullable = false, updatable = false, length = COLONNE_TEXTE)
    private String texte;

    @Column(nullable = false, updatable = false, length = 254)
    private String auteur;                       // magistrat (jamais montré au déclarant)

    @Column(name = "emise_le", nullable = false, updatable = false)
    private Instant emiseLe;

    @Column(name = "delai_jours", nullable = false, updatable = false)
    private int delaiJours;                      // délai appliqué à l'émission (paramètre légal en vigueur)

    @Column(nullable = false, updatable = false)
    private LocalDate echeance;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(length = COLONNE_TEXTE)
    private String reponse;

    @Column(name = "repondue_le")
    private Instant repondueLe;

    @Column(name = "hors_delai")
    private Boolean horsDelai;

    @Column(name = "mise_en_demeure_le")
    private Instant miseEnDemeureLe;             // S29 : aucune réponse à l'échéance

    @Column(name = "echeance_regularisation")
    private LocalDate echeanceRegularisation;    // S29 : date limite pour régulariser après la mise en demeure

    // S37 : moment où le rappel avant l'échéance de réponse, puis celui avant l'échéance de régularisation, sont partis.
    // Écrits seulement par les mises à jour conditionnelles d'ObservationRepository (un seul rappel de chaque sorte).
    @Column(name = "rappel_reponse_le", insertable = false, updatable = false)
    private Instant rappelReponseLe;

    @Column(name = "rappel_regularisation_le", insertable = false, updatable = false)
    private Instant rappelRegularisationLe;

    protected Observation() { }

    public Observation(Dossier dossier, String texte, String auteur, Instant emiseLe, int delaiJours, LocalDate echeance) {
        this.dossier = dossier;
        this.texte = texte;
        this.auteur = auteur;
        this.emiseLe = emiseLe;
        this.delaiJours = delaiJours;
        this.echeance = echeance;
    }

    /** S28 - Réponse horodatée ; une réponse après l'échéance est acceptée mais signalée hors délai. */
    public void repondre(String texteReponse, Instant quand, boolean apresEcheance) {
        this.reponse = texteReponse;
        this.repondueLe = quand;
        this.horsDelai = apresEcheance;
    }

    /** S29 - Mise en demeure : un nouveau délai court pour régulariser. */
    public void mettreEnDemeure(Instant quand, LocalDate dateLimite) {
        this.miseEnDemeureLe = quand;
        this.echeanceRegularisation = dateLimite;
    }

    public boolean enAttente() { return repondueLe == null; }

    public boolean misEnDemeure() { return miseEnDemeureLe != null; }

    public Long getId() { return id; }
    public Dossier getDossier() { return dossier; }
    public String getTexte() { return texte; }
    public String getAuteur() { return auteur; }
    public Instant getEmiseLe() { return emiseLe; }
    public int getDelaiJours() { return delaiJours; }
    public LocalDate getEcheance() { return echeance; }
    public String getReponse() { return reponse; }
    public Instant getRepondueLe() { return repondueLe; }
    public Boolean getHorsDelai() { return horsDelai; }
    public Instant getMiseEnDemeureLe() { return miseEnDemeureLe; }
    public LocalDate getEcheanceRegularisation() { return echeanceRegularisation; }
    public Instant getRappelReponseLe() { return rappelReponseLe; }
    public Instant getRappelRegularisationLe() { return rappelRegularisationLe; }
}
