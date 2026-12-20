package com.costasruben.ovellanegra.dto;

/** slug: lo usa el backoffice para generar el QR de la carta (/api/public/{slug}/...). */
public record LoginResponse(String token, String restauranteCodigo, String slug) {}
