package com.costasruben.ovellanegra.dto;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PagarTicketRequestTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldDeserializeRequestWithoutPagoTotalField() {
        String json = """
                {
                  \"mesaNumero\": 1,
                  \"metodoPago\": \"EFECTIVO\",
                  \"importe\": 10.50
                }
                """;

        PagarTicketRequest request = assertDoesNotThrow(() -> objectMapper.readValue(json, PagarTicketRequest.class));

        assertEquals(1, request.getMesaNumero());
        assertEquals("EFECTIVO", request.getMetodoPago());
        assertEquals(new BigDecimal("10.50"), request.getImporte());
        assertNull(request.getPagoTotal());
    }
}
