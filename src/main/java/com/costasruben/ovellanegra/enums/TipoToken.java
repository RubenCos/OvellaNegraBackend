package com.costasruben.ovellanegra.enums;

/**
 * Quién firma el JWT: el restaurante (backoffice), un dispositivo registrado, un empleado
 * en un dispositivo, o el operador del SaaS (PLATAFORMA, sin restaurante).
 */
public enum TipoToken { ADMIN, DISPOSITIVO, EMPLEADO, PLATAFORMA }
