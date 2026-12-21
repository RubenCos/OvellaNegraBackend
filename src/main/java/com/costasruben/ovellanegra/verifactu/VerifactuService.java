package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.dto.VerifactuResumenDto;
import com.costasruben.ovellanegra.entities.Cliente;
import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import com.costasruben.ovellanegra.enums.TipoIdentificacion;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.RegistroFacturacionRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.costasruben.ovellanegra.verifactu.VerifactuXml.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Genera los registros Verifactu de cada factura (alta, corrección y anulación) y los encadena.
 * Una sola cadena por restaurante, en el servidor: los tickets cobrados sin conexión entran
 * al subir, con su fecha real de expedición.
 */
@Service
public class VerifactuService {

    public static final ZoneId ZONA = ZoneId.of("Europe/Madrid");

    private final RegistroFacturacionRepository registros;
    private final RestauranteRepository restaurantes;
    private final TenantRunner tenantRunner;
    private final String productorNif;
    private final String productorNombre;
    private final String version;
    private final boolean envioActivo;

    public VerifactuService(RegistroFacturacionRepository registros, RestauranteRepository restaurantes,
                            TenantRunner tenantRunner,
                            @Value("${verifactu.productor.nif:}") String productorNif,
                            @Value("${verifactu.productor.nombre:}") String productorNombre,
                            @Value("${project.version:dev}") String version,
                            @Value("${verifactu.url:}") String url) {
        this.registros = registros;
        this.restaurantes = restaurantes;
        this.tenantRunner = tenantRunner;
        this.productorNif = productorNif;
        this.productorNombre = productorNombre;
        this.version = version;
        this.envioActivo = !url.isBlank();
    }

    /**
     * Registro de alta de una factura ya numerada, del tipo que lleve (F1, F2, F3, R1 o R5).
     * Sin NIF del restaurante no hay registro.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(Ticket ticket) {
        Restaurante r = bloquearRestaurante();
        if (r.getNif() == null) return;
        guardarAlta(r, ticket, null);
    }

    /** Registro de anulación de una factura. Si no se llegó a registrar (el restaurante no tenía NIF), nada. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void anular(Ticket ticket) {
        Restaurante r = bloquearRestaurante();
        List<RegistroFacturacion> historial = registros.findByTicketIdOrderByIdAsc(ticket.getId());
        if (!historial.isEmpty()) guardarAnulacion(r, ticket, historial);
    }

    /**
     * Corrige un registro que la AEAT rechazó o aceptó con errores: emite otro de la misma factura con los
     * datos fiscales de ahora. El original no se toca. Con {@code noCensado} el cliente se identifica como tal.
     */
    public VerifactuResumenDto reenviar(Long restauranteId, Long registroId, boolean noCensado) {
        tenantRunner.enTenant(restauranteId, () -> {
            Restaurante r = bloquearRestaurante();
            RegistroFacturacion g = registros.findById(registroId)
                    .orElseThrow(() -> new EntityNotFoundException("Registro no encontrado: " + registroId));
            Ticket ticket = g.getTicket();
            List<RegistroFacturacion> historial = registros.findByTicketIdOrderByIdAsc(ticket.getId());
            if (!historial.getLast().getId().equals(registroId))
                throw new RestauranteException("La factura " + g.getNumSerieFactura() + " ya tiene un registro posterior a este.");
            if (g.getEstado() == EstadoRegistro.PENDIENTE)
                throw new RestauranteException("Este registro aún está pendiente de enviar a la AEAT.");
            if (g.getEstado() == EstadoRegistro.ACEPTADO)
                throw new RestauranteException("La AEAT ya aceptó este registro: no hay nada que corregir.");
            if (g.getOperacion() == OperacionRegistro.ANULACION) {
                guardarAnulacion(r, ticket, historial);
                return null;
            }
            // El NIF del emisor es parte del identificador de la factura: con otro NIF sería otra factura.
            if (!g.getNifEmisor().equals(r.getNif()))
                throw new RestauranteException("La factura se emitió con el NIF " + g.getNifEmisor()
                        + " y el restaurante tiene ahora otro: no se puede corregir así.");
            if (noCensado) {
                if (ticket.getCliente() == null || ticket.getCliente().getTipoId() != TipoIdentificacion.NIF)
                    throw new RestauranteException("«No censado» solo vale para un cliente con NIF español.");
                ticket.setCliente(ticket.getCliente().noCensado());
            }
            guardarAlta(r, ticket, new Subsanacion(
                    !laTieneLaAeat(historial) ? "X" : g.getEstado() == EstadoRegistro.RECHAZADO ? "S" : null));
            return null;
        });
        return resumen(restauranteId);
    }

    /** Hasta el commit nadie más encadena: dos registros a la vez no pueden colgar del mismo eslabón. */
    private Restaurante bloquearRestaurante() {
        return restaurantes.bloquear(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private static boolean laTieneLaAeat(List<RegistroFacturacion> historial) {
        return historial.stream().anyMatch(g -> g.getEstado() == EstadoRegistro.ACEPTADO
                || g.getEstado() == EstadoRegistro.ACEPTADO_CON_ERRORES);
    }

    private void guardarAlta(Restaurante r, Ticket ticket, Subsanacion subsanacion) {
        Anterior anterior = ultimoEslabon();
        String tipo = ticket.getTipoFactura() == null ? "F2" : ticket.getTipoFactura();
        Alta alta = new Alta(new IdFactura(r.getNif(), ticket.getNumeroCompleto(), fechaExpedicion(ticket)),
                r.getRazonSocial(), subsanacion, tipo, relacion(r, ticket),
                ticket.esRectificativa() ? "Devolución" : "Servicio de restauración", ticket.getIvaPorc(),
                ticket.getSubtotal(), ticket.getTotalConIva().subtract(ticket.getSubtotal()), ticket.getTotalConIva(),
                anterior, sistema(r), ahora());
        String huella = VerifactuXml.huella(alta);
        registros.save(new RegistroFacturacion(ticket,
                subsanacion == null ? OperacionRegistro.ALTA : OperacionRegistro.SUBSANACION, r.getNif(), tipo,
                alta.factura().numSerie(), alta.factura().fecha(), alta.fechaHoraHuso(), alta.cuota(), alta.importeTotal(),
                anterior == null ? null : anterior.huella(), huella, VerifactuXml.registroAlta(alta, huella)));
    }

    private void guardarAnulacion(Restaurante r, Ticket ticket, List<RegistroFacturacion> historial) {
        RegistroFacturacion previo = historial.getLast();
        Anterior anterior = ultimoEslabon();
        // Con el alta aún pendiente la AEAT la tendrá antes que la anulación: van en orden.
        boolean sinRegistroPrevio = !laTieneLaAeat(historial)
                && historial.stream().noneMatch(g -> g.getEstado() == EstadoRegistro.PENDIENTE);
        Anulacion a = new Anulacion(
                new IdFactura(previo.getNifEmisor(), previo.getNumSerieFactura(), previo.getFechaExpedicion()),
                sinRegistroPrevio, previo.getOperacion() == OperacionRegistro.ANULACION, anterior, sistema(r), ahora());
        String huella = VerifactuXml.huella(a);
        registros.save(new RegistroFacturacion(ticket, OperacionRegistro.ANULACION, a.factura().nif(),
                previo.getTipoFactura(), a.factura().numSerie(), a.factura().fecha(), a.fechaHoraHuso(),
                previo.getCuotaTotal(), previo.getImporteTotal(), anterior == null ? null : anterior.huella(), huella,
                VerifactuXml.registroAnulacion(a, huella)));
    }

    private Anterior ultimoEslabon() {
        return registros.findFirstByOrderByIdDesc()
                .map(p -> new Anterior(new IdFactura(p.getNifEmisor(), p.getNumSerieFactura(), p.getFechaExpedicion()),
                        p.getHuella()))
                .orElse(null);
    }

    private Sistema sistema(Restaurante r) {
        return new Sistema(productorNombre, productorNif, version, String.valueOf(r.getId()));
    }

    private static String ahora() {
        return VerifactuXml.fechaHoraHuso(OffsetDateTime.now(ZONA));
    }

    private static Relacion relacion(Restaurante r, Ticket t) {
        Ticket rectificada = t.getTicketRectificado();
        Ticket sustituida = "F3".equals(t.getTipoFactura()) ? t.venta() : null;
        LocalDate venta = fechaExpedicion((rectificada != null ? rectificada : t).venta());
        Cliente c = t.getCliente();
        return new Relacion(id(r, rectificada), id(r, sustituida), venta.equals(fechaExpedicion(t)) ? null : venta,
                c == null ? null : new Destinatario(c.getNombre(), c.getTipoId().getCodigoAeat(),
                        // El NIF-IVA ya lleva el país delante (y Grecia no usa su código ISO: es EL).
                        c.getTipoId() == TipoIdentificacion.NIF_IVA ? null : c.getPais(), c.getIdentificacion()));
    }

    private static IdFactura id(Restaurante r, Ticket t) {
        return t == null ? null : new IdFactura(r.getNif(), t.getNumeroCompleto(), fechaExpedicion(t));
    }

    /** Tickets anteriores a la 1.0.8 no guardaban el día de expedición: el de emisión. */
    public static LocalDate fechaExpedicion(Ticket t) {
        return t.getFechaExpedicion() != null ? t.getFechaExpedicion() : t.getFechaEmision().toLocalDate();
    }

    public VerifactuResumenDto resumen(Long restauranteId) {
        Restaurante r = restaurantes.findById(restauranteId)
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado: " + restauranteId));
        return tenantRunner.enTenant(restauranteId, () -> new VerifactuResumenDto(r.getNif() != null, envioActivo,
                registros.countByEstado(EstadoRegistro.PENDIENTE), registros.countByEstado(EstadoRegistro.ACEPTADO),
                registros.countByEstado(EstadoRegistro.ACEPTADO_CON_ERRORES),
                registros.countByEstado(EstadoRegistro.RECHAZADO),
                registros.porCorregir(Limit.of(100)).stream().map(VerifactuService::dto).toList(),
                registros.findAllByOrderByIdDesc(Limit.of(20)).stream().map(VerifactuService::dto).toList()));
    }

    private static VerifactuResumenDto.RegistroVerifactu dto(RegistroFacturacion g) {
        return new VerifactuResumenDto.RegistroVerifactu(g.getId(), g.getOperacion().name(),
                clienteNif(g.getTicket()), g.getNumSerieFactura(), g.getTipoFactura(), g.getFechaExpedicion(),
                g.getImporteTotal(), g.getEstado().name(), g.getError(), g.getIntentos(), g.getFechaEnvio());
    }

    private static String clienteNif(Ticket t) {
        Cliente c = t.getCliente();
        return c != null && c.getTipoId() == TipoIdentificacion.NIF ? c.getIdentificacion() : null;
    }
}
