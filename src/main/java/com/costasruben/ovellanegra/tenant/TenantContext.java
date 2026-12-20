package com.costasruben.ovellanegra.tenant;

/** Restaurante de la petición/mensaje en curso. Lo fijan TenantFilter (HTTP) y StompTenantInterceptor (WebSocket). */
public final class TenantContext {

    private static final ThreadLocal<Long> ACTUAL = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(Long restauranteId) { ACTUAL.set(restauranteId); }
    public static Long get() { return ACTUAL.get(); }
    public static void clear() { ACTUAL.remove(); }

    public static Long requerido() {
        Long id = ACTUAL.get();
        if (id == null) throw new IllegalStateException("No hay restaurante en el contexto de la petición");
        return id;
    }
}
