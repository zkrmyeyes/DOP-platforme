-- S34 à S36 : score de risque de la déclaration (scoring-service, transmis par reconciliation-service avec le
-- rapprochement). Score de 0 à 100 et niveau en clair, pour trier les dossiers par risque (S35) ; facteurs principaux
-- (S36 : indicateur, valeur, part) chiffrés au repos (AES-256-GCM, WORKFLOW_ENCRYPTION_KEY) comme les écarts : leurs
-- valeurs viennent du patrimoine et des revenus déclarés. Nuls pour un rapprochement reçu avant S34.

alter table rapprochements add column score_risque integer;
alter table rapprochements add column niveau_risque varchar(10);
alter table rapprochements add column facteurs_risque varchar(1000);
alter table rapprochements add column modele_risque varchar(40);

alter table rapprochements add constraint ck_rapprochements_score check (score_risque between 0 and 100);
alter table rapprochements add constraint ck_rapprochements_niveau check (niveau_risque in ('FAIBLE','MOYEN','ELEVE'));

create index idx_rapprochement_score on rapprochements (score_risque);
