package ma.ensa.dop.declaration.event;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * S24/S25/S38 - Chaque dépôt est annoncé aux autres services ("declaration.soumise" sur RabbitMQ).
 * Écrit dans la table d'envoi DANS la transaction du dépôt : si le dépôt est annulé, l'annonce aussi ;
 * s'il est validé, le relais la remettra au broker même après une panne (voir docs/evenements.md).
 */
@Component
public class PublicationDepots {
    private final PublicateurEvenements publicateur;

    public PublicationDepots(PublicateurEvenements publicateur) { this.publicateur = publicateur; }

    @EventListener
    public void depot(DeclarationSoumiseEvent e) {
        publicateur.publier(TopologieAmqp.CLE_DECLARATION_SOUMISE, e);
    }
}
