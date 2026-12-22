package com.costasruben.ovellanegra.dto;

/** Código que lleva el QR de una mesa: la carta se abre en {@code /c/{slug}/m/{codigo}}. */
public record MesaQrDto(Long mesaId, Integer numero, String zona, String codigo) {}
