package ma.ensa.dop.declaration.repository;

import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DeclarationRepository extends JpaRepository<Declaration, Long> {
    /** Reprise : toutes les déclarations de l'agent, la plus récemment sauvegardée d'abord. */
    List<Declaration> findByDeclarantEmailOrderByUpdatedAtDesc(String declarantEmail);

    /** Filtre par propriétaire : un agent ne voit JAMAIS la déclaration d'un autre. */
    Optional<Declaration> findByIdAndDeclarantEmail(Long id, String declarantEmail);

    /** Règle : un seul brouillon ouvert par type et par agent. */
    Optional<Declaration> findFirstByDeclarantEmailAndTypeAndStatut(
        String declarantEmail, TypeDeclaration type, StatutDeclaration statut);

    /** S66 : dernière déclaration déposée par l'agent (source du pré-remplissage d'un renouvellement). */
    Optional<Declaration> findFirstByDeclarantEmailAndStatutOrderBySoumiseLeDesc(String declarantEmail, StatutDeclaration statut);

    /** S34 : déclaration déposée par l'agent juste avant ce dépôt (évolution du patrimoine). */
    Optional<Declaration> findFirstByDeclarantEmailAndStatutAndSoumiseLeBeforeOrderBySoumiseLeDesc(
        String declarantEmail, StatutDeclaration statut, Instant avant);

    /** S20 : une déclaration initiale a-t-elle déjà été déposée par cet agent ? */
    boolean existsByDeclarantEmailAndTypeAndStatut(String declarantEmail, TypeDeclaration type, StatutDeclaration statut);

    /**
     * S37 - Brouillons de cessation dont l'échéance de dépôt tombe entre deux dates (incluses) et qui n'ont pas encore
     * reçu de rappel pour cette échéance. Seuls les identifiants : chacun est ensuite traité dans sa propre transaction.
     */
    @Query("""
        select d.id from Declaration d
        where d.type = :type and d.statut = :statut
          and d.echeanceDepot between :debut and :fin
          and (d.rappelEcheance is null or d.rappelEcheance <> d.echeanceDepot)
        order by d.echeanceDepot asc, d.id asc""")
    List<Long> idsARappeler(@Param("type") TypeDeclaration type, @Param("statut") StatutDeclaration statut,
                            @Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    /**
     * S37 - Note le rappel de l'échéance actuelle si la déclaration a toujours ce statut, si cette échéance tombe
     * entre deux dates (incluses) et si son rappel n'est pas déjà parti. Renvoie 1 si le rappel est à envoyer, 0 sinon :
     * un seul rappel, même avec plusieurs exemplaires du service. Mise à jour directe : la version (verrou optimiste)
     * ne change pas.
     */
    @Modifying
    @Query("""
        update Declaration d set d.rappelEcheance = d.echeanceDepot
        where d.id = :id and d.statut = :statut and d.echeanceDepot between :debut and :fin
          and (d.rappelEcheance is null or d.rappelEcheance <> d.echeanceDepot)""")
    int noterRappel(@Param("id") Long id, @Param("statut") StatutDeclaration statut,
                    @Param("debut") LocalDate debut, @Param("fin") LocalDate fin);
}
