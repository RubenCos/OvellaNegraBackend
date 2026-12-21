package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cómo van los envíos a la AEAT de un restaurante, para el panel de plataforma. {@code porCorregir} son los
 * rechazados o aceptados con errores que aún no tienen un registro posterior que los arregle.
 */
public record VerifactuResumenDto(boolean conNif, boolean envioActivo, long pendientes, long aceptados,
                                  long aceptadosConErrores, long rechazados,
                                  List<RegistroVerifactu> porCorregir, List<RegistroVerifactu> ultimos) {

    /** {@code clienteNif} solo si el destinatario se identificó con un NIF español (puede no estar en el censo). */
    public record RegistroVerifactu(Long id, String operacion, String clienteNif, String numSerieFactura, String tipoFactura, LocalDate fechaExpedicion,
                           BigDecimal importeTotal, String estado, String error, int intentos,
                           LocalDateTime fechaEnvio) {}
}
