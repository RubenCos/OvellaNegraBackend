package com.costasruben.ovellanegra.dto;

/**
 * Lo que el TPV imprime en la factura. {@code urlQr} es el servicio de cotejo de la AEAT
 * (pruebas o producción) con el que el TPV monta el QR, también sin conexión.
 * Sin {@code nif} no hay Verifactu: la factura sale sin QR. Una demo nunca lo tiene.
 */
public record DatosFiscalesDto(String nif, String razonSocial, String domicilio, String urlQr, boolean demo) {}
