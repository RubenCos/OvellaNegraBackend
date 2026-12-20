package com.costasruben.ovellanegra.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PagarTicketRequest {

    @NotNull
    private Integer mesaNumero;

    @NotBlank
    private String metodoPago;

    @NotNull
    @DecimalMin(value = "0.01", inclusive = true)
    private BigDecimal importe;

    @JsonAlias({ "pagoTotal", "pagototal" })
    private Boolean pagoTotal;

    /**
     * Desglose opcional de qué líneas/cantidades cubre este cobro. Sin esto
     * solo se conoce el importe agregado y no hay forma de saber, al
     * reabrir el modal de cobro, qué platos concretos ya se pagaron.
     */
    @Valid
    private List<LineaPagoRequest> lineas;

    /**
     * Solo para cobros hechos sin conexión: el número que el dispositivo ya usó
     * en su serie. Si no viene, lo asigna el servidor.
     */
    @Min(1)
    private Long numeroTicket;

    public boolean isPagoTotal() {
        return Boolean.TRUE.equals(pagoTotal);
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineaPagoRequest {
        @NotNull
        private Long lineaId;

        @NotNull
        @Min(1)
        private Integer cantidad;
    }
}