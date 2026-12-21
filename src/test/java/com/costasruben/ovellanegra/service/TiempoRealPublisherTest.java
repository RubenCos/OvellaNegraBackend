package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MesaEvento;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Zona;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class TiempoRealPublisherTest {

    private final SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
    private final TiempoRealPublisher publisher = new TiempoRealPublisher(template);

    @BeforeEach
    void tenant() {
        TenantContext.set(7L);
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.clearSynchronization();
    }

    private Mesa mesa() {
        Zona zona = new Zona("Terraza", 0);
        ReflectionTestUtils.setField(zona, "id", 2L);
        return Mesa.builder().id(10L).numero(5).capacidad(4).estado(EstadoMesa.OCUPADA).zona(zona).build();
    }

    @Test
    void sinTransaccion_enviaEnElActo() {
        publisher.mesa(mesa());
        verify(template).convertAndSend("/topic/7/sala", (Object) new MesaEvento(10L, 5, 2L, EstadoMesa.OCUPADA));
    }

    @Test
    void enTransaccion_esperaAlCommit() {
        TransactionSynchronizationManager.initSynchronization();
        publisher.mesa(mesa());
        verifyNoInteractions(template);

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(template).convertAndSend(eq("/topic/7/sala"), any(Object.class));
    }

    @Test
    void enTransaccionDeshecha_noEnviaNada() {
        TransactionSynchronizationManager.initSynchronization();
        publisher.mesa(mesa());
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(template, never()).convertAndSend(anyString(), any(Object.class));
    }
}
