-- S37 / DODP-47 : nouveau type de notification RAPPEL_ECHEANCE (rappel avant une échéance du déclarant).
-- Ne jamais modifier une migration livrée : toute évolution passe par un nouveau fichier V<n>__*.sql.
alter table notifications drop constraint ck_notifications_type;
alter table notifications add constraint ck_notifications_type
    check (type in ('DEPOT_CONFIRME','OBSERVATION','MISE_EN_DEMEURE','RAPPEL_ECHEANCE'));
