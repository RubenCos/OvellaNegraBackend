package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MesaPlanoRequest;
import com.costasruben.ovellanegra.dto.ZonaDto;
import com.costasruben.ovellanegra.dto.ZonaRequest;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Zona;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.FormaMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.ComandaRepository;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.repository.ZonaRepository;
import com.costasruben.ovellanegra.service.impl.MesaServiceImpl;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Zonas del local y el plano de mesas de cada una. */
@Service
public class ZonaService {

    public static final String ZONA_POR_DEFECTO = "Sala";

    private final ZonaRepository zonaRepository;
    private final MesaRepository mesaRepository;
    private final ComandaRepository comandaRepository;
    private final TicketRepository ticketRepository;
    private final TenantRunner tenantRunner;

    public ZonaService(ZonaRepository zonaRepository, MesaRepository mesaRepository, ComandaRepository comandaRepository,
                       TicketRepository ticketRepository, TenantRunner tenantRunner) {
        this.zonaRepository = zonaRepository;
        this.mesaRepository = mesaRepository;
        this.comandaRepository = comandaRepository;
        this.ticketRepository = ticketRepository;
        this.tenantRunner = tenantRunner;
    }

    @Transactional(readOnly = true)
    public List<ZonaDto> listar() {
        return zonaRepository.findAllByOrderByOrdenAscNombreAsc().stream().map(this::toDto).toList();
    }

    @Transactional
    public ZonaDto crear(ZonaRequest req) {
        if (zonaRepository.existsByNombreIgnoreCase(req.nombre()))
            throw new RestauranteException("Ya hay una zona llamada '" + req.nombre() + "'.");
        int orden = req.orden() != null ? req.orden() : (int) zonaRepository.count();
        return toDto(zonaRepository.save(new Zona(req.nombre(), orden)));
    }

    @Transactional
    public ZonaDto modificar(Long id, ZonaRequest req) {
        Zona z = zona(id);
        if (zonaRepository.existsByNombreIgnoreCaseAndIdNot(req.nombre(), id))
            throw new RestauranteException("Ya hay una zona llamada '" + req.nombre() + "'.");
        z.setNombre(req.nombre());
        if (req.orden() != null) z.setOrden(req.orden());
        return toDto(z);
    }

    @Transactional
    public ZonaDto cambiarFondo(Long id, String url) {
        Zona z = zona(id);
        z.setFondoUrl(Imagenes.propia(url));
        return toDto(z);
    }

    @Transactional
    public void borrar(Long id) {
        Zona z = zona(id);
        if (mesaRepository.existsByZonaId(id))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La zona tiene mesas: muévelas o quítalas antes.");
        zonaRepository.delete(z);
    }

    /**
     * Guarda el plano entero de la zona en una transacción: crea las mesas sin id,
     * actualiza las que traen id y quita las que ya no vienen. Una mesa con comandas
     * o tickets no se quita (409): borrarla se llevaría su historial por la cascada.
     */
    @Transactional
    public ZonaDto guardarPlano(Long zonaId, List<MesaPlanoRequest> plano) {
        Zona zona = zona(zonaId);

        Set<Integer> numeros = new HashSet<>();
        for (MesaPlanoRequest m : plano)
            if (!numeros.add(m.numero())) throw new RestauranteException("La mesa " + m.numero() + " está repetida en el plano.");

        Set<Long> idsPlano = plano.stream().map(MesaPlanoRequest::id).filter(Objects::nonNull).collect(Collectors.toSet());
        // La numeración es única en todo el restaurante: el cobro y la carta QR buscan las mesas por número.
        for (Mesa otra : mesaRepository.findAll())
            if (!idsPlano.contains(otra.getId()) && numeros.contains(otra.getNumero())
                    && (otra.getZona() == null || !otra.getZona().getId().equals(zonaId)))
                throw new RestauranteException("Ya existe la mesa " + otra.getNumero() + " en otra zona.");

        List<Mesa> quitar = mesaRepository.findByZonaIdOrderByNumeroAsc(zonaId).stream()
                .filter(m -> !idsPlano.contains(m.getId())).toList();
        for (Mesa m : quitar)
            if (comandaRepository.existsByMesaId(m.getId()) || ticketRepository.existsByMesaId(m.getId()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La mesa " + m.getNumero() + " tiene pedidos o tickets y no se puede quitar.");
        mesaRepository.deleteAll(quitar);

        Map<Long, Mesa> existentes = mesaRepository.findAllById(idsPlano).stream()
                .collect(Collectors.toMap(Mesa::getId, Function.identity()));
        for (Long id : idsPlano)
            if (!existentes.containsKey(id)) throw new EntityNotFoundException("Mesa no encontrada: " + id);

        // Intercambiar números (la 1 pasa a 2 y la 2 a 1) chocaría con el índice único
        // al volcar: primero se aparcan en negativos las que cambian de número.
        boolean aparcadas = false;
        for (MesaPlanoRequest m : plano) {
            Mesa mesa = m.id() == null ? null : existentes.get(m.id());
            if (mesa != null && !mesa.getNumero().equals(m.numero())) {
                mesa.setNumero((int) -mesa.getId());
                aparcadas = true;
            }
        }
        if (aparcadas || !quitar.isEmpty()) mesaRepository.flush();

        for (MesaPlanoRequest m : plano) {
            Mesa mesa = m.id() == null ? Mesa.builder().estado(EstadoMesa.LIBRE).build() : existentes.get(m.id());
            mesa.setZona(zona);
            mesa.setNumero(m.numero());
            mesa.setCapacidad(m.capacidad());
            mesa.setForma(m.forma() != null ? m.forma() : FormaMesa.RECTANGULAR);
            mesa.setGirada(Boolean.TRUE.equals(m.girada()));
            mesa.setPosX(m.posX());
            mesa.setPosY(m.posY());
            mesaRepository.save(mesa);
        }
        mesaRepository.flush();
        return toDto(zona);
    }

    /** Zona inicial de un restaurante recién dado de alta (la petición llega sin tenant). */
    public void crearZonaPorDefecto(Long restauranteId) {
        tenantRunner.enTenant(restauranteId, () -> zonaRepository.save(new Zona(ZONA_POR_DEFECTO, 0)));
    }

    private Zona zona(Long id) {
        return zonaRepository.findById(id).orElseThrow(() -> new EntityNotFoundException("Zona no encontrada: " + id));
    }

    private ZonaDto toDto(Zona z) {
        return new ZonaDto(z.getId(), z.getNombre(), z.getOrden(), z.getFondoUrl(),
                mesaRepository.findByZonaIdOrderByNumeroAsc(z.getId()).stream().map(MesaServiceImpl::toDto).toList());
    }
}
