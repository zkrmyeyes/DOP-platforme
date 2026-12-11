package ma.ensa.dop.commons.evenements;

/**
 * S62 - Noms partagés de la topologie RabbitMQ (contrat entre services, documenté dans docs/evenements.md).
 * Un échange "topic" unique reçoit tous les événements ; chaque consommateur lie sa propre file.
 * Les messages refusés par un consommateur partent dans une file de lettres mortes (DLQ) à examiner.
 * Toutes les files sont déclarées par chaque service qui dépend de dop-commons (émetteurs compris) :
 * un message n'est jamais perdu parce que son consommateur démarre après l'émetteur.
 * ATTENTION : audit-service déclare les mêmes files avec les mêmes arguments ; les garder identiques.
 */
public final class TopologieAmqp {
    public static final String ECHANGE = "dop.evenements";
    public static final String ECHANGE_LETTRES_MORTES = "dop.evenements.dlx";

    /** Journal d'audit : toutes les clés "audit.<service>" y arrivent. */
    public static final String FILE_AUDIT = "dop.audit";
    public static final String FILE_AUDIT_DLQ = "dop.audit.dlq";
    public static final String MOTIF_AUDIT = "audit.#";

    /** S24/S25/S38 - Déclaration déposée (publiée par declaration-service via sa table d'envoi). */
    public static final String CLE_DECLARATION_SOUMISE = "declaration.soumise";

    /** S24 - document-service génère le récépissé signé de chaque déclaration déposée. */
    public static final String FILE_RECEPISSES = "dop.document.recepisses";
    public static final String FILE_RECEPISSES_DLQ = "dop.document.recepisses.dlq";

    /** S25 - workflow-service ouvre le dossier de suivi de chaque déclaration déposée. */
    public static final String FILE_DOSSIERS = "dop.workflow.dossiers";
    public static final String FILE_DOSSIERS_DLQ = "dop.workflow.dossiers.dlq";

    /** S47 - assujettis-service note chaque dépôt pour l'indicateur de conformité de l'autorité de tutelle. */
    public static final String FILE_CONFORMITE = "dop.assujettis.depots";
    public static final String FILE_CONFORMITE_DLQ = "dop.assujettis.depots.dlq";

    /** S74 - assujettis-service note chaque mise en demeure pour le tableau de bord de conformité. */
    public static final String FILE_TABLEAU_MISES_EN_DEMEURE = "dop.assujettis.mises-en-demeure";
    public static final String FILE_TABLEAU_MISES_EN_DEMEURE_DLQ = "dop.assujettis.mises-en-demeure.dlq";

    /** S27/S71 - workflow-service : observation émise, le délai de réponse court (notification du déclarant). */
    public static final String CLE_OBSERVATION_EMISE = "dossier.observation.emise";

    /** S29/S71 - workflow-service : mise en demeure (aucune réponse à l'échéance), le délai de régularisation court. */
    public static final String CLE_MISE_EN_DEMEURE = "dossier.mise-en-demeure";

    /** S38/S71 - notification-service : confirmation de dépôt, observation émise, mise en demeure (une file chacune). */
    public static final String FILE_NOTIF_DEPOTS = "dop.notification.depots";
    public static final String FILE_NOTIF_DEPOTS_DLQ = "dop.notification.depots.dlq";
    public static final String FILE_NOTIF_OBSERVATIONS = "dop.notification.observations";
    public static final String FILE_NOTIF_OBSERVATIONS_DLQ = "dop.notification.observations.dlq";
    public static final String FILE_NOTIF_MISES_EN_DEMEURE = "dop.notification.mises-en-demeure";
    public static final String FILE_NOTIF_MISES_EN_DEMEURE_DLQ = "dop.notification.mises-en-demeure.dlq";

    /** S68 - auth-service : lien de réinitialisation du mot de passe (jeton à durée limitée) à envoyer par courriel. */
    public static final String CLE_REINITIALISATION = "compte.reinitialisation.demandee";
    public static final String FILE_NOTIF_REINITIALISATIONS = "dop.notification.reinitialisations";
    public static final String FILE_NOTIF_REINITIALISATIONS_DLQ = "dop.notification.reinitialisations.dlq";

    /**
     * S37 - Rappel avant une échéance du déclarant (déclaration initiale, cessation, réponse à une observation,
     * régularisation), publié par le service qui suit cette échéance : assujettis-, declaration- ou workflow-service.
     */
    public static final String CLE_RAPPEL_ECHEANCE = "echeance.rappel";
    public static final String FILE_NOTIF_RAPPELS = "dop.notification.rappels";
    public static final String FILE_NOTIF_RAPPELS_DLQ = "dop.notification.rappels.dlq";

    /**
     * S31 - reconciliation-service recoupe chaque déclaration déposée avec les administrations (simulées) : DGI,
     * ANCFCC, NARSA. Il déclare aussi cette file (TopologieRapprochement, mêmes arguments : les garder identiques).
     */
    public static final String FILE_RAPPROCHEMENTS = "dop.reconciliation.depots";
    public static final String FILE_RAPPROCHEMENTS_DLQ = "dop.reconciliation.depots.dlq";

    /**
     * S32 - workflow-service : des écarts entre une déclaration et les administrations attendent l'examen du magistrat
     * (références et nombre d'écarts seulement, jamais leur contenu). notification-service prévient les magistrats
     * du ressort.
     */
    public static final String CLE_ECARTS_DETECTES = "rapprochement.ecarts-detectes";
    public static final String FILE_NOTIF_ECARTS = "dop.notification.ecarts";
    public static final String FILE_NOTIF_ECARTS_DLQ = "dop.notification.ecarts.dlq";

    private TopologieAmqp() { }

    /** Clé de routage d'une entrée de journal émise par un service. */
    public static String cleAudit(String service) { return "audit." + service; }
}
