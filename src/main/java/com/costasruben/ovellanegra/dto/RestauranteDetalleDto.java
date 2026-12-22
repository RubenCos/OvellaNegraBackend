package com.costasruben.ovellanegra.dto;

import java.util.List;

public record RestauranteDetalleDto(RestauranteDto restaurante, List<DispositivoDto> dispositivos,
                                    List<ContactoDto> contactos) {}
