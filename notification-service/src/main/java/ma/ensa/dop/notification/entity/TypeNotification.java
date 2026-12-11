package ma.ensa.dop.notification.entity;

/** Origine d'une notification. */
public enum TypeNotification {
    /** S38 : confirmation immédiate du dépôt d'une déclaration. */
    DEPOT_CONFIRME,
    /** S71 : observation d'un magistrat, avec le délai de réponse. */
    OBSERVATION,
    /** S71 : mise en demeure, avec le délai de régularisation. */
    MISE_EN_DEMEURE,
    /** S37 : rappel avant une échéance (déclaration initiale ou de cessation, réponse, régularisation). */
    RAPPEL_ECHEANCE,
    /** S32 : écarts détectés par le rapprochement avec les administrations, pour les magistrats du ressort. */
    ECARTS_DETECTES
}
