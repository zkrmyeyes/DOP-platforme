package ma.ensa.dop.auth.exception;

/** 409 (S64) : la double authentification est obligatoire pour ce rôle, elle ne peut pas être désactivée. */
public class MfaObligatoireException extends RuntimeException {}
