package ma.ensa.dop.commons.evenements;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * S62 - Événement en attente d'envoi ("outbox"). Il est écrit dans la base du service, dans la même
 * transaction que le changement métier quand il y en a un, puis relayé vers RabbitMQ par {@link RelaisEvenements}.
 * Si le broker est arrêté, rien n'est perdu : les événements attendent ici et partent à son retour.
 * Le contenu est du JSON sans donnée patrimoniale (identifiants techniques, statuts, adresses IP).
 */
@Entity
@Table(name = "evenements_sortants")
public class EvenementSortant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;                            // ordre d'envoi

    @Column(name = "evenement_id", nullable = false, unique = true, length = 36)
    private String evenementId;                 // UUID, sert au consommateur à écarter un doublon

    @Column(name = "cle_routage", nullable = false, length = 100)
    private String cleRoutage;

    @Column(nullable = false, length = 8000)
    private String contenu;                     // JSON

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(nullable = false)
    private int tentatives;

    @Column(name = "derniere_erreur", length = 500)
    private String derniereErreur;

    protected EvenementSortant() { }            // exigé par JPA

    public EvenementSortant(String evenementId, String cleRoutage, String contenu, Instant creeLe) {
        this.evenementId = evenementId;
        this.cleRoutage = cleRoutage;
        this.contenu = contenu;
        this.creeLe = creeLe;
    }

    /** Envoi échoué : on garde l'événement pour le prochain passage du relais. */
    public void echec(String erreur) {
        this.tentatives++;
        this.derniereErreur = erreur == null ? null : erreur.substring(0, Math.min(erreur.length(), 500));
    }

    public Long getId() { return id; }
    public String getEvenementId() { return evenementId; }
    public String getCleRoutage() { return cleRoutage; }
    public String getContenu() { return contenu; }
    public Instant getCreeLe() { return creeLe; }
    public int getTentatives() { return tentatives; }
    public String getDerniereErreur() { return derniereErreur; }
}
