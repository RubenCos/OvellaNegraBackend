package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventarioServiceImplTest {

    @Mock private InventarioRepository inventarioRepository;
    @Mock private ComandaRepository comandaRepository;
    @Mock private PlatoIngredienteRepository platoIngredienteRepository;

    @Mock private jakarta.persistence.EntityManager em;

    @InjectMocks
    private InventarioServiceImpl inventarioService;

    private Inventario ingrediente(BigDecimal cantidad) {
        return Inventario.builder().id(1L).nombreIngrediente("Bechamel").cantidad(cantidad)
                .unidad("kg").stockMinimo(new BigDecimal("1.000")).build();
    }

    private Plato plato() {
        return Plato.builder().id(3L).nombre("Croquetas").precio(new BigDecimal("8.50"))
                .categoria(CategoriaPlato.ENTRANTE).disponible(true).build();
    }

    private Comanda comandaConLinea(TamanoRacion tamano, int cantidad) {
        Comanda comanda = Comanda.builder().id(99L).build();
        comanda.getLineas().add(LineaComanda.builder().id(1L).comanda(comanda).plato(plato())
                .cantidad(cantidad).tamano(tamano).precioUnitario(new BigDecimal("8.50"))
                .estado(EstadoLinea.LISTA).build());
        return comanda;
    }

    @Test
    void descontarStockPorComanda_racionEntera_consumeCantidadUsadaCompleta() {
        Inventario inv = ingrediente(new BigDecimal("10.000"));
        PlatoIngrediente pi = PlatoIngrediente.builder().id(1L).plato(plato()).ingrediente(inv)
                .cantidadUsada(new BigDecimal("0.100")).build();
        when(comandaRepository.findByIdWithLineas(99L)).thenReturn(Optional.of(comandaConLinea(TamanoRacion.ENTERA, 2)));
        when(platoIngredienteRepository.findByPlatoIdWithIngrediente(3L)).thenReturn(List.of(pi));

        inventarioService.descontarStockPorComanda(99L);

        assertThat(inv.getCantidad()).isEqualByComparingTo("9.800");
    }

    @Test
    void descontarStockPorComanda_mediaRacion_consumeLaMitadRedondeando() {
        Inventario inv = ingrediente(new BigDecimal("10.000"));
        PlatoIngrediente pi = PlatoIngrediente.builder().id(1L).plato(plato()).ingrediente(inv)
                .cantidadUsada(new BigDecimal("0.005")).build();
        when(comandaRepository.findByIdWithLineas(99L)).thenReturn(Optional.of(comandaConLinea(TamanoRacion.MEDIA, 1)));
        when(platoIngredienteRepository.findByPlatoIdWithIngrediente(3L)).thenReturn(List.of(pi));

        inventarioService.descontarStockPorComanda(99L);

        // 0.005 / 2 = 0.0025 -> redondeado HALF_UP a escala 3 = 0.003
        assertThat(inv.getCantidad()).isEqualByComparingTo("9.997");
    }
}
