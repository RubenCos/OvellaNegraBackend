package com.costasruben.ovellanegra.tenant;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Ejecuta código en una sesión y transacción nuevas con el tenant indicado.
 * Hibernate fija el tenant al abrir la sesión, así que cuando la petición empezó
 * sin restaurante (login, alta) hace falta una sesión nueva.
 * <p>
 * Ojo con open-in-view: la sesión de la petición está ligada al hilo pero sin
 * transacción, y REQUIRES_NEW no la suspende (no ve "transacción existente"):
 * la reutilizaría con el tenant equivocado. Por eso se desliga mientras dura la acción.
 */
@Component
public class TenantRunner {

    private final TransactionTemplate nueva;
    private final EntityManagerFactory emf;

    public TenantRunner(PlatformTransactionManager transactionManager, EntityManagerFactory emf) {
        this.nueva = new TransactionTemplate(transactionManager);
        this.nueva.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.emf = emf;
    }

    public <T> T enTenant(Long restauranteId, Supplier<T> accion) {
        Long previo = TenantContext.get();
        TenantContext.set(restauranteId);
        try {
            return enNuevaTransaccion(accion);
        } finally {
            if (previo == null) TenantContext.clear(); else TenantContext.set(previo);
        }
    }

    /** Sesión y transacción nuevas con el tenant que ya hay en el contexto. */
    public <T> T enNuevaTransaccion(Supplier<T> accion) {
        // Dentro de una transacción real REQUIRES_NEW ya suspende la sesión; fuera, se desliga la de open-in-view.
        Object sesionPeticion = TransactionSynchronizationManager.isActualTransactionActive()
                ? null : TransactionSynchronizationManager.unbindResourceIfPossible(emf);
        try {
            return nueva.execute(estado -> accion.get());
        } finally {
            if (sesionPeticion != null) TransactionSynchronizationManager.bindResource(emf, sesionPeticion);
        }
    }
}
