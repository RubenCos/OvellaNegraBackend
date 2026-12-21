package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Cómo van los envíos a la AEAT de un restaurante, para el panel de plataforma. */
public record VerifactuResumenDto(boolean conNif, boolean envioActivo, long pendientes, long aceptados,
                                  long aceptadosConErrores, long rechazados, List<RegistroVerifactu> ultimos) {

    public record RegistroVerifactu(String numSerieFactura, String tipoFactura, LocalDate fechaExpedicion,
                           BigDecimal importeTotal, String estado, String error, int intentos,
                           LocalDateTime fechaEnvio) {}
}
