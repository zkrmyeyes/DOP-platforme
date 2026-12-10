package ma.ensa.dop.auth.repository;

import ma.ensa.dop.auth.entity.JetonReinitialisation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface JetonReinitialisationRepository extends JpaRepository<JetonReinitialisation, Long> {
    Optional<JetonReinitialisation> findByEmpreinte(String empreinte);

    Optional<JetonReinitialisation> findTopByUtilisateurIdOrderByCreeLeDesc(Long utilisateurId);

    /** Annule les liens encore valables d'un utilisateur (nouvelle demande, ou mot de passe changé). */
    @Modifying
    @Query("update JetonReinitialisation j set j.utiliseLe = :quand where j.utilisateurId = :id and j.utiliseLe is null")
    int annulerPour(@Param("id") Long utilisateurId, @Param("quand") Instant quand);
}
