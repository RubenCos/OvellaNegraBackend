package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.OperacionIdempotente;
import com.costasruben.ovellanegra.repository.OperacionIdempotenteRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Acceso a las operaciones idempotentes, cada llamada en su propia transacción (el filtro va fuera de la del controlador). */
@Component
public class IdempotenciaStore {

    private final OperacionIdempotenteRepository repository;
    private final TenantRunner tenantRunner;

    public IdempotenciaStore(OperacionIdempotenteRepository repository, TenantRunner tenantRunner) {
        this.repository = repository;
        this.tenantRunner = tenantRunner;
    }

    public Optional<OperacionIdempotente> buscar(String clave) {
        return tenantRunner.enNuevaTransaccion(() -> repository.findByClave(clave));
    }

    /** @return false si otra petición ya reservó la clave (índice único). */
    public boolean reservar(String clave, String ruta) {
        try {
            tenantRunner.enNuevaTransaccion(() -> repository.saveAndFlush(new OperacionIdempotente(clave, ruta)));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    public void completar(String clave, int status, String contentType, String cuerpo) {
        tenantRunner.enNuevaTransaccion(() -> {
            repository.findByClave(clave).ifPresent(op -> op.completar(status, contentType, cuerpo));
            return null;
        });
    }

    /** La petición falló: se borra la reserva para que el reintento se procese de nuevo. */
    public void liberar(String clave) {
        tenantRunner.enNuevaTransaccion(() -> {
            repository.findByClave(clave).ifPresent(repository::delete);
            return null;
        });
    }
}
