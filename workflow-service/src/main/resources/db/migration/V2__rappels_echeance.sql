-- S37 : moment où le déclarant a été prévenu de l'échéance de sa réponse, puis de celle de sa régularisation
-- (un seul rappel de chaque sorte par observation).
alter table observations add column rappel_reponse_le timestamp(6) with time zone;
alter table observations add column rappel_regularisation_le timestamp(6) with time zone;
