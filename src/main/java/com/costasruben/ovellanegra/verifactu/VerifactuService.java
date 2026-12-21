package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.dto.VerifactuResumenDto;
import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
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

/**
 * Genera el registro de alta Verifactu de cada factura emitida y lo encadena al anterior.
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
     * Registro de alta de un ticket ya numerado (F2, o R5 si rectifica otro). Bloquea la fila del
     * restaurante hasta el commit: dos cobros a la vez no pueden colgar del mismo eslabón.
     * Sin NIF del restaurante no hay registro.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(Ticket ticket) {
        Restaurante r = restaurantes.bloquear(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
        if (r.getNif() == null) return;
        Anterior anterior = registros.findFirstByOrderByIdDesc()
                .map(p -> new Anterior(new IdFactura(p.getNifEmisor(), p.getNumSerieFactura(), p.getFechaExpedicion()),
                        p.getHuella()))
                .orElse(null);
        Ticket original = ticket.getTicketRectificado();
        IdFactura rectificada = original == null ? null
                : new IdFactura(r.getNif(), original.getNumeroCompleto(), fechaExpedicion(original));
        String tipo = original == null ? "F2" : "R5";
        Alta alta = new Alta(new IdFactura(r.getNif(), ticket.getNumeroCompleto(), fechaExpedicion(ticket)),
                r.getRazonSocial(), tipo, rectificada,
                original == null ? "Servicio de restauración" : "Devolución", ticket.getIvaPorc(),
                ticket.getSubtotal(), ticket.getTotalConIva().subtract(ticket.getSubtotal()), ticket.getTotalConIva(),
                anterior, new Sistema(productorNombre, productorNif, version, String.valueOf(r.getId())),
                VerifactuXml.fechaHoraHuso(OffsetDateTime.now(ZONA)));
        String huella = VerifactuXml.huella(alta);
        registros.save(new RegistroFacturacion(ticket, r.getNif(), tipo, alta.factura().numSerie(),
                alta.factura().fecha(), alta.fechaHoraHuso(), alta.cuota(), alta.importeTotal(),
                anterior == null ? null : anterior.huella(), huella, VerifactuXml.registroAlta(alta, huella)));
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
                registros.findAllByOrderByIdDesc(Limit.of(20)).stream().map(VerifactuService::dto).toList()));
    }

    private static VerifactuResumenDto.RegistroVerifactu dto(RegistroFacturacion g) {
        return new VerifactuResumenDto.RegistroVerifactu(g.getNumSerieFactura(), g.getTipoFactura(), g.getFechaExpedicion(),
                g.getImporteTotal(), g.getEstado().name(), g.getError(), g.getIntentos(), g.getFechaEnvio());
    }
}
