package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.PedidoMesa;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstadoPedido;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.PedidoMesaRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Pedidos que hace el cliente con el QR de su mesa. Se guardan aparte hasta que un camarero los acepta; entonces
 * entran como una comanda más y se cobran en el TPV con el resto de la mesa. Desde el móvil no se paga.
 */
@Service
public class PedidoMesaService {

    /** Pedidos sin atender que admite una mesa: frena a quien mande muchos, a propósito o por impaciencia. */
    static final int MAX_PENDIENTES = 3;
    static final int MAX_UNIDADES = 50;

    private final PedidoMesaRepository pedidos;
    private final MesaRepository mesas;
    private final RestauranteRepository restaurantes;
    private final ComandaService comandas;
    private final TiempoRealPublisher tiempoReal;
    private final JsonMapper json;

    public PedidoMesaService(PedidoMesaRepository pedidos, MesaRepository mesas, RestauranteRepository restaurantes,
                             ComandaService comandas, TiempoRealPublisher tiempoReal, JsonMapper json) {
        this.pedidos = pedidos;
        this.mesas = mesas;
        this.restaurantes = restaurantes;
        this.comandas = comandas;
        this.tiempoReal = tiempoReal;
        this.json = json;
    }

    // ── Cliente ───────────────────────────────────────────────

    @Transactional(readOnly = true)
    public MesaPublicaDto mesa(String codigo) {
        return new MesaPublicaDto(porCodigo(codigo).getNumero(), restaurante().isPedidosMesa());
    }

    @Transactional
    public PedidoMesaDto pedir(String codigo, PedidoMesaRequest req) {
        // Con la mesa bloqueada desde la primera lectura, dos envíos a la vez no se saltan el máximo de pendientes.
        Mesa mesa = mesas.bloquearPorCodigo(codigo).orElseThrow(PedidoMesaService::qrCaducado);
        if (!restaurante().isPedidosMesa())
            throw new RestauranteException("Ahora no se puede pedir desde la mesa: avisa a un camarero.");
        if (pedidos.countByMesaIdAndEstadoAndFechaAfter(mesa.getId(), EstadoPedido.PENDIENTE, LocalDateTime.now().minus(PedidoMesa.CADUCA)) >= MAX_PENDIENTES)
            throw new RestauranteException("Ya hay " + MAX_PENDIENTES + " pedidos de esta mesa esperando: avisa a un camarero.");
        if (req.lineas().stream().mapToLong(CrearComandaRequest.LineaRequest::getCantidad).sum() > MAX_UNIDADES)
            throw new RestauranteException("Es un pedido muy grande para hacerlo desde el móvil: avisa a un camarero.");

        List<LineaComandaDto> vista = comandas.presupuestar(req.lineas());
        PedidoMesa p = pedidos.save(new PedidoMesa(UUID.randomUUID().toString(), mesa,
                json.writeValueAsString(req.lineas()), json.writeValueAsString(vista)));
        tiempoReal.pedido(paraPersonal(p));
        return paraCliente(p);
    }

    @Transactional(readOnly = true)
    public PedidoMesaDto consultar(String clave) {
        return paraCliente(pedidos.findByClave(clave).orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado")));
    }

    // ── Personal ──────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PedidoMesaDto> pendientes() {
        return pedidos.desde(EstadoPedido.PENDIENTE, LocalDateTime.now().minus(PedidoMesa.CADUCA)).stream().map(this::paraPersonal).toList();
    }

    @Transactional
    public PedidoMesaDto aceptar(Long id, Set<Integer> quitar) {
        PedidoMesa p = pendiente(id);
        Set<Integer> fuera = quitar == null ? Set.of() : quitar;
        List<CrearComandaRequest.LineaRequest> lineas = sin(leer(p.getLineas(), new TypeReference<List<CrearComandaRequest.LineaRequest>>() {}), fuera);
        if (lineas.isEmpty()) throw new RestauranteException("Has quitado todos los platos: recházalo.");
        // Se vuelve a comprobar: si algo se ha agotado mientras tanto, el camarero lo sabe y lo quita, en vez de recortarse solo.
        p.setVista(json.writeValueAsString(comandas.presupuestar(lineas)));
        CrearComandaRequest comanda = new CrearComandaRequest();
        comanda.setMesaId(p.getMesa().getId());
        comanda.setLineas(lineas);
        comandas.crearComanda(comanda);
        return atender(p, EstadoPedido.ACEPTADO, null);
    }

    @Transactional
    public PedidoMesaDto rechazar(Long id, String motivo) {
        return atender(pendiente(id), EstadoPedido.RECHAZADO, motivo == null || motivo.isBlank() ? null : motivo.trim());
    }

    @Transactional(readOnly = true)
    public PedidosConfigDto config() {
        return new PedidosConfigDto(restaurante().isPedidosMesa());
    }

    @Transactional
    public PedidosConfigDto guardarConfig(PedidosConfigDto config) {
        restaurante().setPedidosMesa(config.activo());
        return config;
    }

    // ── helpers ───────────────────────────────────────────────

    private static final TypeReference<List<LineaComandaDto>> VISTA = new TypeReference<>() {};

    private PedidoMesaDto atender(PedidoMesa p, EstadoPedido estado, String motivo) {
        p.atender(estado, motivo, Sesion.actual().map(Sesion::empleadoNombre).orElse("Administración"));
        PedidoMesaDto dto = paraPersonal(p);
        tiempoReal.pedido(dto); // los demás TPV quitan el aviso
        return dto;
    }

    private PedidoMesa pendiente(Long id) {
        PedidoMesa p = pedidos.bloquear(id).orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        switch (p.getEstado()) {
            case PENDIENTE -> { return p; }
            case CADUCADO -> throw new RestauranteException("Este pedido ha caducado: pregunta en la mesa.");
            default -> throw new RestauranteException("Este pedido ya lo ha atendido " + p.getAtendidoPor() + ".");
        }
    }

    private Mesa porCodigo(String codigo) {
        return mesas.findByCodigoQr(codigo).orElseThrow(PedidoMesaService::qrCaducado);
    }

    private static EntityNotFoundException qrCaducado() {
        return new EntityNotFoundException("Este QR ya no vale: pide a un camarero el nuevo.");
    }

    private Restaurante restaurante() {
        return restaurantes.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private static <T> List<T> sin(List<T> lineas, Set<Integer> fuera) {
        return new ArrayList<>(IntStream.range(0, lineas.size()).filter(i -> !fuera.contains(i)).mapToObj(lineas::get).toList());
    }

    private <T> T leer(String texto, TypeReference<T> tipo) {
        return json.readValue(texto, tipo);
    }

    private PedidoMesaDto paraPersonal(PedidoMesa p) { return dto(p, p.getId(), null); }

    private PedidoMesaDto paraCliente(PedidoMesa p) { return dto(p, null, p.getClave()); }

    private PedidoMesaDto dto(PedidoMesa p, Long id, String clave) {
        List<LineaComandaDto> lineas = leer(p.getVista(), VISTA);
        BigDecimal total = lineas.stream().map(l -> l.getPrecioUnitario().multiply(BigDecimal.valueOf(l.getCantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PedidoMesaDto(id, clave, p.getMesa().getId(), p.getMesa().getNumero(), p.getFecha(), p.getEstado(), p.getMotivo(), total, lineas);
    }
}
