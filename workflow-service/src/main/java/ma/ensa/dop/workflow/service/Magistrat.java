package ma.ensa.dop.workflow.service;

import ma.ensa.dop.workflow.entity.Ressort;

/** Le magistrat connecté, tel que l'atteste son JWT : e-mail (sub) et ressort (claim "ressort"). */
public record Magistrat(String email, Ressort ressort) {}
