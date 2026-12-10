-- S37 / DODP-47 : rappel avant l'échéance de la déclaration initiale.
-- Échéance pour laquelle le rappel est parti : une échéance recalculée (fiche réimportée) appelle un nouveau rappel.
-- Ne jamais modifier une migration livrée : toute évolution passe par un nouveau fichier V<n>__*.sql.
alter table assujettis add column rappel_echeance date;
