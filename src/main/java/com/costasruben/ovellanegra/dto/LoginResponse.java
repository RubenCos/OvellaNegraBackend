package com.costasruben.ovellanegra.dto;

/**
 * slug: lo usa el backoffice para generar el QR de la carta (/api/public/{slug}/...). Con {@code propietario} aún no
 * hay restaurante: va sin slug y toca elegirlo en /api/propietario.
 */
public record LoginResponse(String token, String restauranteCodigo, String slug, boolean propietario) {
    public LoginResponse(String token, String restauranteCodigo, String slug) {
        this(token, restauranteCodigo, slug, false);
    }
}
