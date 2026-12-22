package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.tenant.TenantContext;

/** Las imágenes que se enseñan en público salen de este servidor y de la carpeta del propio restaurante. */
final class Imagenes {

    private Imagenes() {}

    /** La url tal cual si es de una imagen subida por este restaurante; null si viene vacía. */
    static String propia(String url) {
        if (url == null || url.isBlank()) return null;
        if (!url.matches("/uploads/" + TenantContext.requerido() + "/[a-z]+/[A-Za-z0-9._-]+") || url.contains(".."))
            throw new RestauranteException("Sube la imagen antes de usarla.");
        return url;
    }
}
