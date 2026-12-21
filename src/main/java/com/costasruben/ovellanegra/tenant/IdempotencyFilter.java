package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.OperacionIdempotente;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Hace idempotente cualquier POST que traiga la cabecera {@value #CABECERA}: el TPV
 * que estuvo sin conexión reenvía su cola con la misma clave y el servidor responde
 * lo mismo que la primera vez, sin volver a crear la comanda o el cobro.
 * <ul>
 *   <li>Clave nueva: se reserva, se procesa y, si sale 2xx, se guarda la respuesta.
 *       Si no, se libera para poder reintentar.</li>
 *   <li>Clave ya completada: se devuelve la respuesta guardada con {@value #REPETIDA}: true.</li>
 *   <li>Clave en curso: 409 con Retry-After. Clave usada en otra ruta: 422.</li>
 * </ul>
 * Va detrás de TenantFilter: las claves son por restaurante. Se construye en SecurityConfig.
 */
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String CABECERA = "Idempotency-Key";
    public static final String REPETIDA = "Idempotent-Replay";
    private static final int MAX_CLAVE = 100;

    private final IdempotenciaStore store;

    public IdempotencyFilter(IdempotenciaStore store) {
        this.store = store;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || request.getHeader(CABECERA) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (TenantContext.get() == null) { // sin restaurante no hay dónde guardar: el 401/403 llega más abajo
            chain.doFilter(request, response);
            return;
        }
        String clave = request.getHeader(CABECERA).trim();
        if (clave.isEmpty() || clave.length() > MAX_CLAVE) {
            error(response, HttpServletResponse.SC_BAD_REQUEST, "Idempotency-Key vacía o de más de " + MAX_CLAVE + " caracteres");
            return;
        }
        String ruta = request.getRequestURI();
        Optional<OperacionIdempotente> previa = store.buscar(clave);
        if (previa.isEmpty() && !store.reservar(clave, ruta)) previa = store.buscar(clave);
        if (previa.isPresent()) {
            responderPrevia(previa.get(), ruta, response);
            return;
        }

        ContentCachingResponseWrapper copia = new ContentCachingResponseWrapper(response);
        boolean guardada = false;
        try {
            chain.doFilter(request, copia);
            int status = copia.getStatus();
            if (status >= 200 && status < 300) {
                store.completar(clave, status, copia.getContentType(),
                        new String(copia.getContentAsByteArray(), StandardCharsets.UTF_8));
                guardada = true;
            }
        } finally {
            if (!guardada) store.liberar(clave);
            copia.copyBodyToResponse();
        }
    }

    private void responderPrevia(OperacionIdempotente op, String ruta, HttpServletResponse response) throws IOException {
        if (!op.getRuta().equals(ruta)) {
            error(response, 422, "Esta Idempotency-Key ya se usó en otra operación");
        } else if (op.getStatus() == null) {
            // Retry-After distingue este 409 (vuelve a intentarlo) de uno de negocio, como un número de ticket repetido.
            response.setHeader("Retry-After", "1");
            error(response, HttpServletResponse.SC_CONFLICT, "La operación con esta Idempotency-Key aún se está procesando");
        } else {
            response.setStatus(op.getStatus());
            response.setHeader(REPETIDA, "true");
            if (op.getContentType() != null) response.setContentType(op.getContentType());
            if (op.getCuerpo() != null) response.getOutputStream().write(op.getCuerpo().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void error(HttpServletResponse response, int status, String mensaje) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(("{\"error\":\"" + mensaje + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
