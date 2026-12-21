package com.costasruben.ovellanegra.dto;

/** {@code noCensado}: el NIF del cliente es correcto pero la AEAT no lo tiene en su censo. */
public record ReenviarRegistroRequest(boolean noCensado) {}
