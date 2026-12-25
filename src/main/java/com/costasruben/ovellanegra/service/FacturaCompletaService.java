package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.AnularFacturaRequest;
import com.costasruben.ovellanegra.dto.ClienteDto;
import com.costasruben.ovellanegra.dto.CobroRepetidoRequest;
import com.costasruben.ovellanegra.dto.FacturaDto;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.verifactu.Nif;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * Facturas completas, con los datos del cliente, y anulaciones. Una factura emitida no se modifica:
 * se sustituye por otra (canje de una simplificada) o se anula. Solo mueve dinero anular la que se cobró.
 */
@Service
public class FacturaCompletaService {

    /** Por encima, IVA incluido, la hostelería no puede dar una simplificada (RD 1619/2012, art. 4.2). */
    static final BigDecimal MAXIMO_SIMPLIFICADA = new BigDecimal("3000.00");

    private static final Set<String> PAISES = Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA2);
    /** Países con NIF-IVA comunitario, con el prefijo que usa (XI es Irlanda del Norte). */
    private static final Set<String> PREFIJOS_IVA = Set.of("AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "EL", "FI", "FR",
            "HR", "HU", "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PL", "PT", "RO", "SE", "SI", "SK", "XI");

    private final TicketRepository tickets;
    private final RestauranteRepository restaurantes;
    private final NumeracionTicketService numeracion;
    private final VerifactuService verifactu;
    private final DevolucionService facturas;
    private final MesaRepository mesas;

    public FacturaCompletaService(TicketRepository tickets, RestauranteRepository restaurantes,
                                  NumeracionTicketService numeracion, VerifactuService verifactu,
                                  DevolucionService facturas, MesaRepository mesas) {
        this.tickets = tickets;
        this.restaurantes = restaurantes;
        this.numeracion = numeracion;
        this.verifactu = verifactu;
        this.facturas = facturas;
        this.mesas = mesas;
    }

    /**
     * Convierte en factura completa (F1) la cuenta que se acaba de liquidar, con su número. Sin cliente
     * no hace nada, salvo que el importe no admita una simplificada.
     *
     * @param yaCobrada cobro hecho sin conexión: el dinero ya se cobró y no se puede rechazar por el importe
     */
    @Transactional
    public void alCobrar(Ticket ticket, ClienteDto cliente, boolean yaCobrada) {
        if (cliente != null) {
            ticket.setCliente(cliente(cliente));
            ticket.setTipoFactura("F1");
            numeracion.asignarCompleta(ticket, NumeracionTicketService.serieActual());
        } else if (!yaCobrada && ticket.getTotalConIva().compareTo(MAXIMO_SIMPLIFICADA) > 0 && tieneDatosFiscales()) {
            throw new RestauranteException("Una cuenta de más de 3.000 € necesita factura completa: pide el NIF y los datos del cliente.");
        }
    }

    /** Canjea una simplificada ya cobrada por una completa (F3) a nombre del cliente. La caja no cambia. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FacturaDto emitir(Long ticketId, ClienteDto cliente) {
        restaurantes.bloquear(TenantContext.requerido());
        Ticket simplificada = facturas.factura(ticketId);
        if (simplificada.esRectificativa() || simplificada.esCompleta())
            throw new RestauranteException("Solo se canjea una factura simplificada.");
        facturas.exigirEnVigor(simplificada);
        exigirSinDevoluciones(simplificada);
        return facturas.detalle(copia(simplificada, "F3", simplificada, cliente(cliente)));
    }

    /**
     * Una completa con los datos del cliente mal se anula y se emite otra igual con los buenos,
     * que es lo que pide la AEAT para los datos de identificación. La caja no cambia.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FacturaDto corregirCliente(Long ticketId, ClienteDto cliente) {
        restaurantes.bloquear(TenantContext.requerido());
        Ticket completa = facturas.factura(ticketId);
        if (!completa.esCompleta())
            throw new RestauranteException("Solo una factura completa lleva datos del cliente.");
        facturas.exigirEnVigor(completa);
        exigirSinDevoluciones(completa);
        Cliente nuevo = cliente(cliente);
        marcarAnulada(completa, "Datos del cliente corregidos");
        return facturas.detalle(copia(completa, completa.getTipoFactura(), completa.venta(), nuevo));
    }

    /**
     * Anula la factura de una operación que no existió (una prueba, un cobro duplicado). Si es la que se
     * cobró, el dinero sale de la caja; si es el canje de una simplificada, vuelve a valer la simplificada.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FacturaDto anular(Long ticketId, AnularFacturaRequest req) {
        restaurantes.bloquear(TenantContext.requerido());
        Ticket t = facturas.factura(ticketId);
        if (t.esRectificativa())
            throw new RestauranteException("Una rectificativa no se anula.");
        facturas.exigirEnVigor(t);
        exigirSinDevoluciones(t);
        marcarAnulada(t, req.motivo().trim());
        if (!"F3".equals(t.getTipoFactura())) {
            t.getPagos().add(DevolucionService.pago(t, t.getTotalConIva().negate(), req.metodoPago()));
        }
        return facturas.detalle(t);
    }

    /**
     * La factura que un TPV imprimió sin conexión por una mesa que otro ya había cobrado. El cliente la tiene en la mano:
     * se registra con su número y se anula, para que exista y no falte en la serie. El dinero entra y sale de la caja.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void anularRepetida(CobroRepetidoRequest req) {
        restaurantes.bloquear(TenantContext.requerido());
        if (tickets.existsBySerieAndNumero(NumeracionTicketService.serieActual(), req.numeroTicket())) return; // ya está hecho
        LocalDateTime cobrada = req.fechaHoraCliente() == null || req.fechaHoraCliente().isAfter(LocalDateTime.now())
                ? LocalDateTime.now() : req.fechaHoraCliente();
        BigDecimal total = (req.total() == null ? req.importe() : req.total()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal importe = req.importe().setScale(2, RoundingMode.HALF_UP);
        Ticket t = Ticket.builder()
                .mesa(mesas.findByNumero(req.mesaNumero()).orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + req.mesaNumero())))
                .totalConIva(total).pagadoHastaAhora(total).metodoPago(req.metodoPago()).pagado(true)
                .fechaExpedicion(cobrada.toLocalDate())
                .build();
        t.setSubtotal(Iva.base(total, t.getIvaPorc()));
        numeracion.asignar(t, req.numeroTicket());
        tickets.save(t);
        verifactu.registrar(t);
        marcarAnulada(t, "Cobrada dos veces: otro TPV ya había cobrado la mesa");
        Pago cobro = DevolucionService.pago(t, importe, req.metodoPago());
        cobro.setFechaCliente(cobrada);
        t.getPagos().add(cobro);
        t.getPagos().add(DevolucionService.pago(t, importe.negate(), req.metodoPago()));
    }

    /** Datos de la última factura de ese cliente, para no volver a teclearlos. */
    @Transactional(readOnly = true)
    public ClienteDto buscarCliente(String identificacion) {
        return tickets.findFirstByClienteIdentificacionOrderByIdDesc(Nif.normalizar(identificacion))
                .map(t -> ClienteDto.of(t.getCliente()))
                .orElseThrow(() -> new EntityNotFoundException("Cliente nuevo"));
    }

    private Ticket copia(Ticket de, String tipo, Ticket venta, Cliente cliente) {
        Ticket nueva = Ticket.builder()
                .mesa(de.getMesa())
                .ivaPorc(de.getIvaPorc())
                .subtotal(de.getSubtotal())
                .totalConIva(de.getTotalConIva())
                .pagadoHastaAhora(de.getTotalConIva())
                .metodoPago(de.getMetodoPago())
                .pagado(true)
                .tipoFactura(tipo)
                .ticketOrigen(venta)
                .cliente(cliente)
                .fechaExpedicion(LocalDate.now(VerifactuService.ZONA))
                .build();
        numeracion.asignarCompleta(nueva, de.getSerie());
        tickets.save(nueva);
        verifactu.registrar(nueva);
        return nueva;
    }

    private void marcarAnulada(Ticket t, String motivo) {
        t.setFechaAnulacion(LocalDateTime.now());
        t.setMotivoAnulacion(motivo);
        verifactu.anular(t);
    }

    private void exigirSinDevoluciones(Ticket t) {
        if (!tickets.findByTicketRectificadoIdOrderByIdAsc(t.getId()).isEmpty())
            throw new RestauranteException("La factura " + t.getNumeroCompleto() + " ya tiene devoluciones.");
    }

    private boolean tieneDatosFiscales() {
        return restaurantes.findById(TenantContext.requerido()).map(Restaurante::getNif).isPresent();
    }

    /** Valida y normaliza los datos del cliente tal como los pide la AEAT. */
    private Cliente cliente(ClienteDto c) {
        if (!tieneDatosFiscales())
            throw new RestauranteException("Faltan los datos fiscales del restaurante: sin ellos no se puede emitir una factura completa.");
        String id = c.identificacion().replaceAll("[\\s.-]", "").toUpperCase(Locale.ROOT);
        String pais = c.pais() == null ? "" : c.pais().trim().toUpperCase(Locale.ROOT);
        switch (c.tipoId()) {
            case NIF, NO_CENSADO -> {
                if (!Nif.valido(id)) throw new RestauranteException("El NIF del cliente no es correcto: revisa los números y la letra.");
                pais = "ES";
            }
            case NIF_IVA -> {
                exigirPaisExtranjero(pais);
                String prefijo = "GR".equals(pais) ? "EL" : "GB".equals(pais) ? "XI" : pais;
                if (!PREFIJOS_IVA.contains(prefijo))
                    throw new RestauranteException("El NIF-IVA solo vale para países de la UE: usa el pasaporte u otro documento.");
                if (!id.startsWith(prefijo)) id = prefijo + id;
                if (!id.matches("[A-Z]{2}[0-9A-Z+*]{2,12}")) throw new RestauranteException("El NIF-IVA del cliente no es correcto.");
            }
            case PASAPORTE, DOCUMENTO -> {
                exigirPaisExtranjero(pais);
                if (!id.matches("[0-9A-Z/]{3,20}")) throw new RestauranteException("El número de documento del cliente no es correcto.");
            }
        }
        return new Cliente(c.tipoId(), id, pais, c.nombre().trim(), c.domicilio().trim());
    }

    private static void exigirPaisExtranjero(String pais) {
        if (!PAISES.contains(pais)) throw new RestauranteException("Elige el país del cliente.");
        if ("ES".equals(pais)) throw new RestauranteException("Un cliente de España se identifica con su NIF.");
    }
}
