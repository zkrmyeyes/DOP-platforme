package ma.ensa.dop.auth.exception;

/** 409 (S64) : un administrateur ne réinitialise pas sa propre double authentification. */
public class SelfMfaResetException extends RuntimeException {}
