package com.costasruben.ovellanegra.enums;

/**
 * Quién firma el JWT: el restaurante (backoffice), un dispositivo registrado, un empleado
 * en un dispositivo, el operador del SaaS (PLATAFORMA) o el dueño de varios locales antes de elegir uno
 * (PROPIETARIO). Los dos últimos van sin restaurante; dentro de un local, el dueño es ADMIN.
 */
public enum TipoToken { ADMIN, DISPOSITIVO, EMPLEADO, PLATAFORMA, PROPIETARIO }
