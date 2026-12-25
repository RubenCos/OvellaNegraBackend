package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.CierreCaja;
import com.costasruben.ovellanegra.entities.Cliente;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lo que se ha vendido, contado por facturas y por el día de su expedición, que es lo que se declara. La caja, en
 * cambio, cuenta cobros por la hora en que llegan: un día suelto puede no coincidir.
 */
@Service
public class InformesService {

    /** Un ejercicio completo, y algo más para quien lo pida a caballo entre dos. */
    static final long MAX_DIAS = 400;
    private static final int DIAS_RESUMEN = 7;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Map<String, String> TIPOS = Map.of("F1", "Completa", "F2", "Simplificada", "F3", "Completa (canje)",
            "R1", "Rectificativa de completa", "R5", "Rectificativa de simplificada");

    private final TicketRepository tickets;
    private final PagoLineaRepository pagoLineas;
    private final MesaRepository mesas;
    private final CierreCajaRepository cierres;

    public InformesService(TicketRepository tickets, PagoLineaRepository pagoLineas, MesaRepository mesas,
                           CierreCajaRepository cierres) {
        this.tickets = tickets;
        this.pagoLineas = pagoLineas;
        this.mesas = mesas;
        this.cierres = cierres;
    }

    @Transactional(readOnly = true)
    public ResumenDto resumen() {
        LocalDate hoy = LocalDate.now(VerifactuService.ZONA);
        LocalDate desde = hoy.minusDays(DIAS_RESUMEN - 1);
        List<VentasDiaDto> dias = porDia(hoy.minusDays(DIAS_RESUMEN), hoy); // uno más: el mismo día de la semana pasada
        CierreCaja ultimo = cierres.findTopByOrderByFechaFinDesc().orElse(null);
        return new ResumenDto(dias.getLast(), dias.getFirst(), dias.subList(1, dias.size()),
                pagoLineas.masVendidos(desde, hoy, PageRequest.of(0, 5)),
                mesas.findAbiertas(EstadoMesa.LIBRE).size(),
                ultimo == null ? null : new ResumenDto.UltimoCierre(ultimo.getId(), ultimo.getNumero(), ultimo.getFechaFin(), ultimo.getDescuadre()));
    }

    /** La suma de varios informes del mismo periodo, también día a día. */
    static InformeVentasDto juntar(LocalDate desde, LocalDate hasta, List<InformeVentasDto> informes) {
        Map<LocalDate, VentasDiaDto> dias = new TreeMap<>();
        desde.datesUntil(hasta.plusDays(1)).forEach(d -> dias.put(d, vacio(d)));
        informes.forEach(i -> i.dias().forEach(d -> dias.merge(d.dia(), d, InformesService::sumar)));
        return informe(desde, hasta, List.copyOf(dias.values()));
    }

    @Transactional(readOnly = true)
    public InformeVentasDto ventas(LocalDate desde, LocalDate hasta) {
        exigirPeriodo(desde, hasta);
        return informe(desde, hasta, porDia(desde, hasta));
    }

    private static InformeVentasDto informe(LocalDate desde, LocalDate hasta, List<VentasDiaDto> dias) {
        VentasDiaDto t = dias.stream().reduce(vacio(desde), InformesService::sumar);
        return new InformeVentasDto(desde, hasta, t.base(), t.cuota(), t.total(), t.ventas(), dias);
    }

    /**
     * Todas las facturas del periodo para la gestoría, también las anuladas y las canjeadas: la última columna dice
     * cuáles cuentan, y sumándolas sale lo mismo que en la pantalla. Separado por «;» y con coma decimal, como lo
     * abre un Excel en español.
     */
    @Transactional(readOnly = true)
    public String facturasCsv(LocalDate desde, LocalDate hasta) {
        return cabeceraCsv() + filasCsv(desde, hasta);
    }

    /** {@code antes}: columnas que van delante de las de la factura. */
    static String cabeceraCsv(String... antes) {
        StringBuilder csv = new StringBuilder("\uFEFF"); // sin la marca, Excel lee mal los acentos
        fila(csv, antes, "Número", "Fecha", "Tipo", "NIF del cliente", "Cliente", "Base", "IVA %", "Cuota", "Total",
                "Forma de pago", "Observaciones", "Cuenta en el total");
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String filasCsv(LocalDate desde, LocalDate hasta, String... antes) {
        exigirPeriodo(desde, hasta);
        List<Ticket> facturas = facturas(desde, hasta);
        Map<Long, String> canjeadas = facturas.isEmpty() ? Map.of()
                : tickets.findByTicketOrigenIdInAndFechaAnulacionIsNull(facturas.stream().map(Ticket::getId).toList()).stream()
                .filter(t -> "F3".equals(t.getTipoFactura()))
                .collect(Collectors.toMap(t -> t.getTicketOrigen().getId(), Ticket::getNumeroCompleto, (a, b) -> b));
        StringBuilder csv = new StringBuilder();
        for (Ticket t : facturas) {
            Cliente c = t.getCliente();
            fila(csv, antes, t.getNumeroCompleto(), FECHA.format(t.getFechaExpedicion()), TIPOS.getOrDefault(tipo(t), tipo(t)),
                    c == null ? "" : c.getIdentificacion(), c == null ? "" : c.getNombre(),
                    numero(t.getSubtotal()), numero(t.getIvaPorc()), numero(t.getTotalConIva().subtract(t.getSubtotal())),
                    numero(t.getTotalConIva()), t.getMetodoPago(), observaciones(t, canjeadas.get(t.getId())), cuenta(t) ? "Sí" : "No");
        }
        return csv.toString();
    }

    /**
     * Si la factura suma en las ventas. La anulada no; y la completa que sale de canjear una simplificada (F3)
     * tampoco, porque es la misma venta y ya suma la simplificada.
     */
    private static boolean cuenta(Ticket t) {
        return t.getFechaAnulacion() == null && !"F3".equals(t.getTipoFactura());
    }

    private static String observaciones(Ticket t, String completa) {
        if (t.getFechaAnulacion() != null) return "Anulada: " + t.getMotivoAnulacion();
        if ("F3".equals(t.getTipoFactura())) return "Sustituye a " + t.venta().getNumeroCompleto();
        if (completa != null) return "Canjeada por " + completa;
        return t.getTicketRectificado() == null ? "" : "Rectifica " + t.getTicketRectificado().getNumeroCompleto();
    }

    private List<Ticket> facturas(LocalDate desde, LocalDate hasta) {
        return tickets.findByNumeroIsNotNullAndFechaExpedicionBetweenOrderByFechaExpedicionAscIdAsc(desde, hasta);
    }

    private List<VentasDiaDto> porDia(LocalDate desde, LocalDate hasta) {
        Map<LocalDate, VentasDiaDto> dias = new TreeMap<>();
        desde.datesUntil(hasta.plusDays(1)).forEach(d -> dias.put(d, vacio(d)));
        for (Ticket t : facturas(desde, hasta)) {
            if (!cuenta(t)) continue;
            dias.merge(t.getFechaExpedicion(), new VentasDiaDto(t.getFechaExpedicion(), t.getSubtotal(),
                    t.getTotalConIva().subtract(t.getSubtotal()), t.getTotalConIva(), t.esRectificativa() ? 0 : 1), InformesService::sumar);
        }
        return List.copyOf(dias.values());
    }

    private static VentasDiaDto vacio(LocalDate dia) {
        BigDecimal cero = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        return new VentasDiaDto(dia, cero, cero, cero, 0);
    }

    private static VentasDiaDto sumar(VentasDiaDto a, VentasDiaDto b) {
        return new VentasDiaDto(a.dia(), a.base().add(b.base()), a.cuota().add(b.cuota()), a.total().add(b.total()), a.ventas() + b.ventas());
    }

    static void exigirPeriodo(LocalDate desde, LocalDate hasta) {
        if (desde.isAfter(hasta)) throw new RestauranteException("La primera fecha tiene que ser anterior a la segunda.");
        if (ChronoUnit.DAYS.between(desde, hasta) > MAX_DIAS) throw new RestauranteException("Pide como mucho un año de cada vez.");
    }

    private static String tipo(Ticket t) {
        return t.getTipoFactura() == null ? "F2" : t.getTipoFactura();
    }

    private static String numero(BigDecimal n) {
        return n.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    private static void fila(StringBuilder csv, String[] antes, String... celdas) {
        csv.append(Stream.concat(Arrays.stream(antes), Arrays.stream(celdas)).map(InformesService::celda).collect(Collectors.joining(";"))).append("\r\n");
    }

    /** Un texto que empieza como una fórmula se ejecutaría al abrirlo en Excel: el nombre del cliente lo escribe cualquiera. */
    static String celda(String texto) {
        if (texto == null) return "";
        String t = texto.matches("(?s)^[=+@\\t\\r].*") || texto.matches("(?s)^-(?![0-9]+(,[0-9]+)?$).*") ? "'" + texto : texto;
        return t.matches("(?s).*[;\"\\r\\n].*") ? '"' + t.replace("\"", "\"\"") + '"' : t;
    }
}
