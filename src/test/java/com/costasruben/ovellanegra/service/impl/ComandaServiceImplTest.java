package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.entities.Comanda;
import com.costasruben.ovellanegra.entities.LineaComanda;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.security.Sesion;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.costasruben.ovellanegra.service.InventarioService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComandaServiceImplTest {

    @Mock private ComandaRepository comandaRepository;
    @Mock private MesaRepository mesaRepository;
    @Mock private PlatoRepository platoRepository;
    @Mock private LineaComandaRepository lineaComandaRepository;
    @Mock private InventarioService inventarioService;
    @Mock private ModuloInventarioGuard moduloInventario;
    @Mock private TiempoRealPublisher tiempoReal;
    @Mock private PagoLineaRepository pagoLineaRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private LineaAnuladaRepository lineaAnuladaRepository;

    private ComandaServiceImpl comandaService;

    @BeforeEach
    void setUp() {
        comandaService = new ComandaServiceImpl(comandaRepository, mesaRepository, platoRepository,
                lineaComandaRepository, inventarioService, moduloInventario, tiempoReal,
                pagoLineaRepository, ticketRepository, lineaAnuladaRepository);
    }

    private Mesa mesa(EstadoMesa estado) {
        return Mesa.builder().id(10L).numero(5).capacidad(4).estado(estado).build();
    }

    private Plato plato(boolean disponible) {
        return Plato.builder().id(3L).nombre("Croquetas").precio(new BigDecimal("8.50"))
                .categoria(CategoriaPlato.ENTRANTE).disponible(disponible).build();
    }

    private Plato platoConRaciones(BigDecimal raciones) {
        return Plato.builder().id(3L).nombre("Sugerencia del día").precio(new BigDecimal("8.50"))
                .categoria(CategoriaPlato.SUGERENCIA).disponible(true).racionesDisponibles(raciones).build();
    }

    private Plato platoConMedia(boolean permiteMediaRacion) {
        return Plato.builder().id(3L).nombre("Croquetas").precio(new BigDecimal("8.50"))
                .precioMediaRacion(new BigDecimal("4.50")).permiteMediaRacion(permiteMediaRacion)
                .categoria(CategoriaPlato.ENTRANTE).disponible(true).build();
    }

    private CrearComandaRequest requestConTamano(TamanoRacion tamano, int cantidad) {
        CrearComandaRequest.LineaRequest linea = new CrearComandaRequest.LineaRequest();
        linea.setPlatoId(3L);
        linea.setCantidad(cantidad);
        linea.setTamano(tamano);
        CrearComandaRequest req = new CrearComandaRequest();
        req.setMesaId(10L);
        req.setLineas(List.of(linea));
        return req;
    }

    private CrearComandaRequest request() {
        CrearComandaRequest.LineaRequest linea = new CrearComandaRequest.LineaRequest();
        linea.setPlatoId(3L);
        linea.setCantidad(2);
        CrearComandaRequest req = new CrearComandaRequest();
        req.setMesaId(10L);
        req.setLineas(List.of(linea));
        return req;
    }

    @Test
    void crearComanda_conMesaEsperandoCobro_permiteRondaExtra() {
        Mesa mesa = mesa(EstadoMesa.ESPERANDO_COBRO);
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(true)));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(request());

        assertThat(dto).isNotNull();
        assertThat(mesa.getEstado()).isEqualTo(EstadoMesa.ESPERANDO_COBRO);
        verify(mesaRepository, never()).save(any());
    }

    @Test
    void crearComanda_conMesaLibre_pasaAOcupada() {
        Mesa mesa = mesa(EstadoMesa.LIBRE);
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(true)));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        comandaService.crearComanda(request());

        assertThat(mesa.getEstado()).isEqualTo(EstadoMesa.OCUPADA);
        verify(mesaRepository).save(mesa);
    }

    @Test
    void crearComanda_conPlatoNoDisponible_lanzaExcepcion() {
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.LIBRE)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(false)));

        assertThatThrownBy(() -> comandaService.crearComanda(request()))
                .isInstanceOf(RestauranteException.class);
    }

    @Test
    void crearComanda_conMesaInexistente_lanzaEntityNotFound() {
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.empty());

        assertThatThrownBy(() -> comandaService.crearComanda(request()))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void crearComanda_conComandaActivaExistente_fusionaLineas() {
        Mesa mesa = mesa(EstadoMesa.OCUPADA);
        Comanda existente = Comanda.builder().id(99L).mesa(mesa).estado(EstadoComanda.PENDIENTE).build();
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa));
        when(comandaRepository.findComandasActivasPorMesa(10L)).thenReturn(List.of(existente));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(true)));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(request());

        assertThat(dto.getId()).isEqualTo(99L);
        assertThat(existente.getLineas()).hasSize(1);
        verify(comandaRepository, times(1)).save(existente);
        verify(mesaRepository, never()).save(any());
    }

    @Test
    void crearComanda_sobreComandaLista_reabreAEnPreparacion() {
        Mesa mesa = mesa(EstadoMesa.OCUPADA);
        Plato platoExistente = plato(true);
        Comanda existente = Comanda.builder().id(99L).mesa(mesa).estado(EstadoComanda.LISTA).build();
        existente.getLineas().add(LineaComanda.builder().id(1L).comanda(existente).plato(platoExistente)
                .cantidad(1).precioUnitario(platoExistente.getPrecio()).estado(EstadoLinea.LISTA).build());
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa));
        when(comandaRepository.findComandasActivasPorMesa(10L)).thenReturn(List.of(existente));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(platoExistente));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(request());

        assertThat(dto.getEstado()).isEqualTo(EstadoComanda.EN_PREPARACION);
    }

    private Comanda comandaConCocinaYBarra() {
        Mesa mesa = mesa(EstadoMesa.OCUPADA);
        Plato platoCocina = plato(true);
        Plato platoBarra = Plato.builder().id(4L).nombre("Cerveza").precio(new BigDecimal("2.50"))
                .categoria(CategoriaPlato.BEBIDA).disponible(true).responsable(Responsable.BARRA).build();
        Comanda comanda = Comanda.builder().id(99L).mesa(mesa).estado(EstadoComanda.LISTA).build();
        comanda.getLineas().add(LineaComanda.builder().id(1L).comanda(comanda).plato(platoCocina)
                .cantidad(1).precioUnitario(platoCocina.getPrecio()).estado(EstadoLinea.LISTA).build());
        comanda.getLineas().add(LineaComanda.builder().id(2L).comanda(comanda).plato(platoBarra)
                .cantidad(1).precioUnitario(platoBarra.getPrecio()).estado(EstadoLinea.LISTA).build());
        return comanda;
    }

    @Test
    void entregarLineasResponsable_marcaSoloLasDeEseResponsable_yNoCierraLaComanda() {
        Comanda comanda = comandaConCocinaYBarra();
        when(comandaRepository.findByIdWithLineas(99L)).thenReturn(java.util.Optional.of(comanda));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.entregarLineasResponsable(99L, Responsable.BARRA);

        LineaComanda lineaCocina = comanda.getLineas().get(0);
        LineaComanda lineaBarra = comanda.getLineas().get(1);
        assertThat(lineaBarra.getEntregada()).isTrue();
        assertThat(lineaCocina.getEntregada()).isFalse();
        assertThat(dto.getEstado()).isEqualTo(EstadoComanda.LISTA);
    }

    @Test
    void entregarLineasResponsable_ultimoResponsablePendiente_cierraComandaAEntregado() {
        Comanda comanda = comandaConCocinaYBarra();
        comanda.getLineas().get(0).setEntregada(true); // cocina ya entregó su parte
        when(comandaRepository.findByIdWithLineas(99L)).thenReturn(java.util.Optional.of(comanda));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.entregarLineasResponsable(99L, Responsable.BARRA);

        assertThat(dto.getEstado()).isEqualTo(EstadoComanda.ENTREGADO);
    }

    @Test
    void crearComanda_racionEntera_descuenta1DelContador() {
        Plato plato = platoConRaciones(new BigDecimal("15.0"));
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        comandaService.crearComanda(requestConTamano(TamanoRacion.ENTERA, 2));

        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("13.0");
        assertThat(plato.getDisponible()).isTrue();
        verify(platoRepository).save(plato);
        // La carta del cliente se entera en directo del nuevo contador.
        verify(tiempoReal).plato(plato);
    }

    @Test
    void crearComanda_platoSinLimiteDeRaciones_noPublicaEnCarta() {
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(true)));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        comandaService.crearComanda(requestConTamano(TamanoRacion.ENTERA, 2));

        verify(tiempoReal, never()).plato(any());
        verify(tiempoReal).comanda(any());
    }

    @Test
    void crearComanda_mediaRacion_descuentaMitadYUsaPrecioMedia() {
        Plato plato = platoConMedia(true);
        plato.setRacionesDisponibles(new BigDecimal("5.0"));
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(requestConTamano(TamanoRacion.MEDIA, 1));

        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("4.5");
        assertThat(dto.getLineas().get(0).getPrecioUnitario()).isEqualByComparingTo("4.50");
        assertThat(dto.getLineas().get(0).getTamano()).isEqualTo(TamanoRacion.MEDIA);
    }

    @Test
    void crearComanda_mediaRacionNoPermitida_lanzaExcepcion() {
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(platoConMedia(false)));

        assertThatThrownBy(() -> comandaService.crearComanda(requestConTamano(TamanoRacion.MEDIA, 1)))
                .isInstanceOf(RestauranteException.class);
    }

    @Test
    void crearComanda_pideMasDeLoQueQueda_ajustaCantidadYAgotaElPlato() {
        Plato plato = platoConRaciones(new BigDecimal("2.0"));
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(requestConTamano(TamanoRacion.ENTERA, 3));

        assertThat(dto.getLineas().get(0).getCantidad()).isEqualTo(2);
        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("0.0");
        assertThat(plato.getDisponible()).isFalse();
        assertThat(dto.getAvisos()).hasSize(1);
    }

    @Test
    void cambiarEstado_aLista_conModuloInventarioActivo_descuentaStock() {
        Comanda comanda = Comanda.builder().id(50L).mesa(mesa(EstadoMesa.OCUPADA)).estado(EstadoComanda.EN_PREPARACION).build();
        when(comandaRepository.findByIdWithLineas(50L)).thenReturn(java.util.Optional.of(comanda));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(moduloInventario.habilitado()).thenReturn(true);

        ComandaDto dto = comandaService.cambiarEstado(50L, EstadoComanda.LISTA);

        assertThat(dto.getEstado()).isEqualTo(EstadoComanda.LISTA);
        verify(inventarioService).descontarStockPorComanda(50L);
        verify(tiempoReal).comanda(dto);
    }

    @Test
    void cambiarEstado_aLista_conModuloInventarioDesactivado_noLanzaExcepcionYNoLlamaAlServicio() {
        when(moduloInventario.habilitado()).thenReturn(false);
        Comanda comanda = Comanda.builder().id(51L).mesa(mesa(EstadoMesa.OCUPADA)).estado(EstadoComanda.EN_PREPARACION).build();
        when(comandaRepository.findByIdWithLineas(51L)).thenReturn(java.util.Optional.of(comanda));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.cambiarEstado(51L, EstadoComanda.LISTA);

        assertThat(dto.getEstado()).isEqualTo(EstadoComanda.LISTA);
        verifyNoInteractions(inventarioService);
    }

    // ── Comandas tomadas sin conexión ───────────────────────────

    private void comoEmpleado() {
        Sesion sesion = new Sesion("Ana", 1L, TipoToken.EMPLEADO, 1L, "TPV1", 2L, "Ana", RolEmpleado.CAMARERO);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(sesion, null, List.of()));
    }

    @AfterEach
    void limpiarSeguridad() {
        SecurityContextHolder.clearContext();
    }

    private CrearComandaRequest sinConexion(int cantidad) {
        CrearComandaRequest req = requestConTamano(TamanoRacion.ENTERA, cantidad);
        req.setCreadaSinConexion(true);
        req.setFechaHoraCliente(LocalDateTime.of(2026, 12, 20, 21, 5));
        return req;
    }

    @Test
    void crearComanda_sinConexion_noRecortaYDejaLasRacionesACero() {
        comoEmpleado();
        Plato plato = platoConRaciones(new BigDecimal("2.0"));
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(sinConexion(5));

        assertThat(dto.getLineas()).singleElement().satisfies(l -> assertThat(l.getCantidad()).isEqualTo(5));
        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("0");
        assertThat(plato.getDisponible()).isFalse();
        assertThat(dto.getAvisos()).singleElement().asString().contains("sin conexión");
        verify(tiempoReal).plato(plato);
    }

    @Test
    void crearComanda_sinConexion_aceptaUnPlatoYaAgotadoYUsaLaHoraDelDispositivo() {
        comoEmpleado();
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato(false)));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(sinConexion(1));

        assertThat(dto.getLineas()).hasSize(1);
        assertThat(dto.getFechaHora()).isEqualTo(LocalDateTime.of(2026, 12, 20, 21, 5));
    }

    @Test
    void crearComanda_sinConexionDesdeLaCartaPublica_ignoraElFlagYRecorta() {
        // Sin sesión de personal (carta QR): el flag no sirve para saltarse las raciones.
        Plato plato = platoConRaciones(new BigDecimal("2.0"));
        when(mesaRepository.bloquear(10L)).thenReturn(java.util.Optional.of(mesa(EstadoMesa.OCUPADA)));
        when(platoRepository.findById(3L)).thenReturn(java.util.Optional.of(plato));
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.crearComanda(sinConexion(5));

        assertThat(dto.getLineas()).singleElement().satisfies(l -> assertThat(l.getCantidad()).isEqualTo(2));
        assertThat(dto.getAvisos()).singleElement().asString().contains("Solo quedaban");
    }

    // ── anularLinea ───────────────────────────────────────────

    private void como(TipoToken tipo, RolEmpleado rol) {
        Sesion sesion = new Sesion("x", 1L, tipo, 1L, "TPV1", 2L, tipo == TipoToken.ADMIN ? null : "Ana", rol);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(sesion, null, List.of()));
    }

    /** Mesa 5 con una comanda de una línea de 3 croquetas (raciones limitadas a 1) en el estado dado. */
    private Comanda comandaCon(EstadoLinea estado) {
        Mesa mesa = mesa(EstadoMesa.OCUPADA);
        Comanda comanda = Comanda.builder().id(20L).mesa(mesa).build();
        mesa.getComandas().add(comanda);
        Plato plato = platoConRaciones(new BigDecimal("0"));
        plato.setDisponible(false);
        comanda.getLineas().add(LineaComanda.builder().id(30L).comanda(comanda).plato(plato).cantidad(3)
                .tamano(TamanoRacion.ENTERA).precioUnitario(new BigDecimal("8.50")).estado(estado).build());
        when(comandaRepository.findByIdWithLineas(20L)).thenReturn(java.util.Optional.of(comanda));
        return comanda;
    }

    private static com.costasruben.ovellanegra.dto.AnularLineaRequest anular(int cantidad, String motivo) {
        return new com.costasruben.ovellanegra.dto.AnularLineaRequest(cantidad, motivo);
    }

    @Test
    void anularLinea_pendienteComoCamarero_restaYDevuelveRaciones() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        Comanda comanda = comandaCon(EstadoLinea.PENDIENTE);
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ComandaDto dto = comandaService.anularLinea(20L, 30L, anular(2, null)).orElseThrow();

        assertThat(dto.getLineas()).singleElement().satisfies(l -> assertThat(l.getCantidad()).isEqualTo(1));
        Plato plato = comanda.getLineas().get(0).getPlato();
        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("2");
        assertThat(plato.getDisponible()).isTrue();
        verify(tiempoReal).plato(plato);
        verify(lineaAnuladaRepository).save(argThat(a -> a.getCantidad() == 2 && a.getEmpleadoNombre().equals("Ana")
                && a.getEstadoPrevio() == EstadoLinea.PENDIENTE && a.getMesaNumero() == 5));
    }

    @Test
    void anularLinea_enPreparacionComoCamarero_403() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        comandaCon(EstadoLinea.EN_PREPARACION);

        assertThatThrownBy(() -> comandaService.anularLinea(20L, 30L, anular(1, "Se equivocó")))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("encargado");
        verifyNoInteractions(lineaAnuladaRepository);
    }

    @Test
    void anularLinea_enPreparacionComoEncargadoSinMotivo_400() {
        como(TipoToken.EMPLEADO, RolEmpleado.ENCARGADO);
        comandaCon(EstadoLinea.LISTA);

        assertThatThrownBy(() -> comandaService.anularLinea(20L, 30L, anular(1, "  ")))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("motivo");
    }

    @Test
    void anularLinea_enPreparacionComoAdminConMotivo_seAnulaYFirmaAdministracion() {
        como(TipoToken.ADMIN, null);
        comandaCon(EstadoLinea.EN_PREPARACION);
        when(comandaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(comandaService.anularLinea(20L, 30L, anular(1, "Plato frío"))).isPresent();
        verify(lineaAnuladaRepository).save(argThat(a -> a.getEmpleadoNombre().equals("Administración")
                && a.getMotivo().equals("Plato frío")));
    }

    @Test
    void anularLinea_unidadesYaCobradas_400() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        Comanda comanda = comandaCon(EstadoLinea.PENDIENTE);
        when(pagoLineaRepository.findByLineaIdIn(List.of(30L))).thenReturn(List.of(
                com.costasruben.ovellanegra.entities.PagoLinea.builder().linea(comanda.getLineas().get(0)).cantidad(2).build()));

        assertThatThrownBy(() -> comandaService.anularLinea(20L, 30L, anular(2, null)))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("Solo se pueden anular 1");
    }

    @Test
    void anularLinea_dejarLaCuentaPorDebajoDeLoCobrado_400() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        Comanda comanda = comandaCon(EstadoLinea.PENDIENTE);
        com.costasruben.ovellanegra.entities.Ticket ticket = com.costasruben.ovellanegra.entities.Ticket.builder()
                .id(40L).pagadoHastaAhora(new BigDecimal("20.00")).build();
        when(ticketRepository.findByMesaIdAndPagadoFalse(10L)).thenReturn(java.util.Optional.of(ticket));
        when(comandaRepository.findComandasActivasPorMesa(10L)).thenReturn(List.of(comanda));

        // 3 × 8,50 = 25,50 → quitando 1 quedan 17 + IVA = 18,70 < 20 ya cobrados
        assertThatThrownBy(() -> comandaService.anularLinea(20L, 30L, anular(1, null)))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("por debajo");
    }

    @Test
    void anularLinea_todo_borraLaComandaLiberaLaMesaYBorraElTicket() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        Comanda comanda = comandaCon(EstadoLinea.PENDIENTE);
        Mesa mesa = comanda.getMesa();
        com.costasruben.ovellanegra.entities.Ticket ticket = com.costasruben.ovellanegra.entities.Ticket.builder().id(40L).build();
        when(ticketRepository.findByMesaIdAndPagadoFalse(10L)).thenReturn(java.util.Optional.of(ticket));
        when(comandaRepository.findComandasActivasPorMesa(10L)).thenReturn(List.of());

        assertThat(comandaService.anularLinea(20L, 30L, anular(3, null))).isEmpty();

        verify(comandaRepository).delete(comanda);
        verify(ticketRepository).delete(ticket);
        assertThat(mesa.getEstado()).isEqualTo(EstadoMesa.LIBRE);
        assertThat(mesa.getComandas()).isEmpty();
        verify(tiempoReal).mesa(mesa);
        verify(tiempoReal).comanda(argThat(d -> d.getLineas().isEmpty()));
    }

    @Test
    void anularLinea_lineaInexistente_404() {
        como(TipoToken.EMPLEADO, RolEmpleado.CAMARERO);
        comandaCon(EstadoLinea.PENDIENTE);
        assertThatThrownBy(() -> comandaService.anularLinea(20L, 99L, anular(1, null)))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
