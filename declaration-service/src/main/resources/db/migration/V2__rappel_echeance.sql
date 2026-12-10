-- S37 : échéance de cessation pour laquelle le rappel au déclarant est parti (une nouvelle échéance, après correction
-- de la date de cessation, appelle un nouveau rappel).
alter table declarations add column rappel_echeance date;
