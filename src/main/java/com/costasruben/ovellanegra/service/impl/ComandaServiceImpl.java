package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.dto.LineaComandaDto;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.InventarioService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.repository.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ComandaServiceImpl implements ComandaService {

    private final ComandaRepository      comandaRepository;
    private final MesaRepository         mesaRepository;
    private final PlatoRepository        platoRepository;
    private final LineaComandaRepository lineaComandaRepository;
    private final InventarioService      inventarioService;
    private final SimpMessagingTemplate  messagingTemplate;

    @Override
    @Transactional
    public ComandaDto crearComanda(CrearComandaRequest request) {
        Mesa mesa = mesaRepository.findById(request.getMesaId())
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + request.getMesaId()));

        // Una mesa solo tiene una comanda activa a la vez: si ya existe, el pedido
        // es un "sigue" y sus líneas se añaden a esa comanda en vez de crear una
        // fila nueva. No se bloquea si la mesa está ESPERANDO_COBRO: el cliente
        // puede seguir pidiendo rondas extra mientras el camarero cobra la cuenta
        // anterior; CobroServiceImpl ya suma todas las líneas de la comanda activa.
        List<Comanda> activas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        boolean esNueva = activas.isEmpty();
        Comanda comanda = esNueva
                ? Comanda.builder().mesa(mesa).notas(request.getNotas()).build()
                : activas.get(activas.size() - 1);

        if (!esNueva && request.getNotas() != null && !request.getNotas().isBlank()) {
            comanda.setNotas(comanda.getNotas() == null || comanda.getNotas().isBlank()
                    ? request.getNotas()
                    : comanda.getNotas() + " | " + request.getNotas());
        }

        for (CrearComandaRequest.LineaRequest lr : request.getLineas()) {
            comanda.getLineas().add(construirLinea(comanda, lr));
        }

        if (!esNueva) {
            comanda.setEstado(derivarEstado(comanda));
        }

        Comanda saved = comandaRepository.save(comanda);
        if (mesa.getEstado() == EstadoMesa.LIBRE) {
            mesa.setEstado(EstadoMesa.OCUPADA);
            mesaRepository.save(mesa);
        }

        ComandaDto dto = toDto(saved);
        messagingTemplate.convertAndSend("/topic/cocina", dto);
        messagingTemplate.convertAndSend("/topic/mesa/" + mesa.getId(), dto);
        log.info("{} #{} enviada a cocina — mesa {}", esNueva ? "Comanda" : "Sigue sobre comanda", saved.getId(), mesa.getNumero());
        return dto;
    }

    private LineaComanda construirLinea(Comanda comanda, CrearComandaRequest.LineaRequest lr) {
        Plato plato = platoRepository.findById(lr.getPlatoId())
                .orElseThrow(() -> new EntityNotFoundException("Plato no encontrado: " + lr.getPlatoId()));
        if (!plato.getDisponible())
            throw new RestauranteException("El plato '" + plato.getNombre() + "' no está disponible.");
        return LineaComanda.builder()
                .comanda(comanda).plato(plato).cantidad(lr.getCantidad())
                .precioUnitario(plato.getPrecio()).observaciones(lr.getObservaciones())
                .estado(EstadoLinea.PENDIENTE).build();
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstadoLinea(Long comandaId, Long lineaId, EstadoLinea nuevoEstado) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        LineaComanda linea = comanda.getLineas().stream()
                .filter(l -> l.getId().equals(lineaId)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Línea no encontrada: " + lineaId));

        linea.setEstado(nuevoEstado);
        lineaComandaRepository.save(linea);

        EstadoComanda estadoAnterior = comanda.getEstado();
        EstadoComanda estadoNuevo   = derivarEstado(comanda);
        comanda.setEstado(estadoNuevo);
        Comanda saved = comandaRepository.save(comanda);

        if (estadoAnterior != EstadoComanda.LISTA && estadoNuevo == EstadoComanda.LISTA) {
            inventarioService.descontarStockPorComanda(comandaId);
            log.info("Comanda #{} completada — stock descontado", comandaId);
        }

        ComandaDto dto = toDto(saved);
        messagingTemplate.convertAndSend("/topic/cocina", dto);
        messagingTemplate.convertAndSend("/topic/mesa/" + comanda.getMesa().getId(), dto);
        return dto;
    }

    private EstadoComanda derivarEstado(Comanda comanda) {
        List<LineaComanda> lineas = comanda.getLineas();
        boolean todasListas  = lineas.stream().allMatch(l -> l.getEstado() == EstadoLinea.LISTA);
        if (todasListas) return EstadoComanda.LISTA;
        boolean algunaActiva = lineas.stream().anyMatch(l ->
                l.getEstado() == EstadoLinea.EN_PREPARACION || l.getEstado() == EstadoLinea.LISTA);
        if (algunaActiva) return EstadoComanda.EN_PREPARACION;
        return EstadoComanda.PENDIENTE;
    }

    @Override
    @Transactional
    public ComandaDto marcarPagada(Long comandaId) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        comanda.setEstado(EstadoComanda.ENTREGADO);
        comanda.setPagada(true);
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        messagingTemplate.convertAndSend("/topic/cocina", dto);
        messagingTemplate.convertAndSend("/topic/mesa/" + comanda.getMesa().getId(), dto);
        return dto;
    }

    @Override
    @Transactional
    public ComandaDto entregarLineasResponsable(Long comandaId, Responsable responsable) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        comanda.getLineas().stream()
                .filter(l -> responsableDe(l) == responsable)
                .forEach(l -> l.setEntregada(true));

        if (comanda.getLineas().stream().allMatch(LineaComanda::getEntregada)) {
            comanda.setEstado(EstadoComanda.ENTREGADO);
        }

        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        messagingTemplate.convertAndSend("/topic/cocina", dto);
        messagingTemplate.convertAndSend("/topic/mesa/" + comanda.getMesa().getId(), dto);
        return dto;
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstado(Long comandaId, EstadoComanda nuevoEstado) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        EstadoComanda anterior = comanda.getEstado();
        comanda.setEstado(nuevoEstado);
        if (anterior != EstadoComanda.LISTA && nuevoEstado == EstadoComanda.LISTA)
            inventarioService.descontarStockPorComanda(comandaId);
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        messagingTemplate.convertAndSend("/topic/cocina", dto);
        messagingTemplate.convertAndSend("/topic/mesa/" + comanda.getMesa().getId(), dto);
        return dto;
    }

    @Override @Transactional(readOnly = true)
    public List<ComandaDto> obtenerComandasActivas() {
        return comandaRepository.findComandasActivas().stream().map(this::toDto).toList();
    }
    @Override @Transactional(readOnly = true)
    public List<ComandaDto> obtenerPorMesa(Long mesaId) {
        return comandaRepository.findComandasActivasPorMesa(mesaId).stream().map(this::toDto).toList();
    }
    @Override @Transactional(readOnly = true)
    public ComandaDto obtenerPorId(Long id) {
        return toDto(comandaRepository.findByIdWithLineas(id)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + id)));
    }

    private ComandaDto toDto(Comanda c) {
        ComandaDto dto = new ComandaDto();
        dto.setId(c.getId());
        dto.setMesaId(c.getMesa().getId());
        dto.setMesaNumero(c.getMesa().getNumero());
        dto.setFechaHora(c.getFechaHora());
        dto.setEstado(c.getEstado());
        dto.setPagada(c.getPagada());
        dto.setNotas(c.getNotas());
        dto.setLineas(c.getLineas() == null ? List.of() :
                c.getLineas().stream().map(this::lineaToDto).toList());
        return dto;
    }

    private LineaComandaDto lineaToDto(LineaComanda l) {
        LineaComandaDto dto = new LineaComandaDto();
        dto.setId(l.getId());
        dto.setPlatoId(l.getPlato().getId());
        dto.setPlatoNombre(l.getPlato().getNombre());
        dto.setCantidad(l.getCantidad());
        dto.setPrecioUnitario(l.getPrecioUnitario());
        dto.setObservaciones(l.getObservaciones());
        dto.setEstado(l.getEstado());
        dto.setFechaHora(l.getFechaHora());
        dto.setEntregada(l.getEntregada());
        dto.setResponsable(responsableDe(l));
        return dto;
    }

    /** Hereda el responsable del plato para que el frontend pueda filtrar. */
    private Responsable responsableDe(LineaComanda l) {
        return l.getPlato().getResponsable() != null ? l.getPlato().getResponsable() : Responsable.COCINA;
    }
}
