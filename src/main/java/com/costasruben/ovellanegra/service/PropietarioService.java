package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.CierreCaja;
import com.costasruben.ovellanegra.entities.Propietario;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * El dueño de varios locales: elegir uno y ver las cifras de todos. Cada cifra se pide al servicio del propio local, con
 * su tenant puesto, y aquí solo se suma: el total no puede discrepar de lo que enseña cada backoffice.
 */
@Service
public class PropietarioService {

    private final PropietarioRepository propietarios;
    private final RestauranteRepository restaurantes;
    private final MesaRepository mesas;
    private final PagoRepository pagos;
    private final CierreCajaRepository cierres;
    private final InformesService informes;
    private final DevolucionService facturas;
    private final TenantRunner tenantRunner;
    private final JwtService jwtService;
    private final EstadoAccesoCache estadoAcceso;
    private final PasswordEncoder passwordEncoder;
    private final IntentosPin intentos;
    private final CartaComunService cartaComun;

    public PropietarioService(PropietarioRepository propietarios, RestauranteRepository restaurantes, MesaRepository mesas,
                              PagoRepository pagos, CierreCajaRepository cierres, InformesService informes,
                              DevolucionService facturas, TenantRunner tenantRunner, JwtService jwtService,
                              EstadoAccesoCache estadoAcceso, PasswordEncoder passwordEncoder, IntentosPin intentos,
                              CartaComunService cartaComun) {
        this.propietarios = propietarios;
        this.restaurantes = restaurantes;
        this.mesas = mesas;
        this.pagos = pagos;
        this.cierres = cierres;
        this.informes = informes;
        this.facturas = facturas;
        this.tenantRunner = tenantRunner;
        this.jwtService = jwtService;
        this.estadoAcceso = estadoAcceso;
        this.passwordEncoder = passwordEncoder;
        this.intentos = intentos;
        this.cartaComun = cartaComun;
    }

    // ── El dueño ────────────────────────────────────────────────

    public PropietarioDto obtener(Long id) {
        Propietario p = propietario(id);
        return new PropietarioDto(p.getNombre(), p.getCodigo(), restaurantes.findByPropietarioIdOrderByNombreAsc(id).stream()
                .map(r -> LocalPropietarioDto.of(r, r.isActivo() ? tenantRunner.enTenant(r.getId(), () -> mesas.findAbiertas(EstadoMesa.LIBRE).size()) : 0))
                .toList());
    }

    /** Una sesión de siempre en uno de sus locales, sin su PIN. El de otro no existe para él. */
    public LoginResponse entrar(Long id, Long restauranteId) {
        Restaurante r = restaurantes.findById(restauranteId).filter(x -> id.equals(x.getPropietarioId()))
                .orElseThrow(() -> new EntityNotFoundException("Establecimiento no encontrado"));
        if (!r.isActivo()) throw new RestauranteException(r.getNombre() + " está suspendido. Habla con OvellaNegra.");
        return new LoginResponse(jwtService.generarTokenLocal(r.getCodigo(), r.getId(), id), r.getCodigo(), r.getSlug());
    }

    public VentasLocalesDto ventas(Long id, LocalDate desde, LocalDate hasta) {
        InformesService.exigirPeriodo(desde, hasta);
        List<Restaurante> suyos = activos(id);
        List<VentasLocalDto> locales = suyos.stream().map(r -> tenantRunner.enTenant(r.getId(), () -> new VentasLocalDto(
                r.getId(), r.getNombre(), r.getNif(), informes.ventas(desde, hasta),
                cobrado(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay()),
                cierres.findByFechaFinGreaterThanEqualAndFechaFinLessThanOrderByFechaFinDesc(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay())
                        .stream().map(PropietarioService::cierre).toList()))).toList();
        return new VentasLocalesDto(InformesService.juntar(desde, hasta, locales.stream().map(VentasLocalDto::ventas).toList()),
                locales.stream().map(VentasLocalDto::cobrado).reduce(CobradoDto.CERO, CobradoDto::mas), porNif(suyos, locales), locales);
    }

    public List<FacturaLocalDto> facturas(Long id, LocalDate dia) {
        return activos(id).stream().flatMap(r -> tenantRunner.enTenant(r.getId(), () -> facturas.delDia(dia)).stream()
                .map(f -> new FacturaLocalDto(r.getId(), r.getNombre(), f))).toList();
    }

    /** El de la gestoría de cada local, uno detrás de otro, con dos columnas delante para distinguirlos. */
    public String facturasCsv(Long id, LocalDate desde, LocalDate hasta) {
        return InformesService.cabeceraCsv("Establecimiento", "NIF del emisor") + activos(id).stream()
                .map(r -> tenantRunner.enTenant(r.getId(), () -> informes.filasCsv(desde, hasta, r.getNombre(), r.getNif())))
                .collect(Collectors.joining());
    }

    @Transactional
    public void cambiarPin(Long id, CambiarPinPropietarioRequest req) {
        Propietario p = propietario(id);
        // Un 400 y no un 401, que en el backoffice es una sesión perdida.
        if (!intentos.comprobar(IntentosPin.propietario(id), () -> passwordEncoder.matches(req.actual(), p.getPinHash())))
            throw new RestauranteException("El PIN actual no es correcto.");
        p.cambiarPin(passwordEncoder.encode(req.nuevo()));
    }

    private List<Restaurante> activos(Long id) {
        return restaurantes.findByPropietarioIdOrderByNombreAsc(id).stream().filter(Restaurante::isActivo).toList();
    }

    private CobradoDto cobrado(LocalDateTime desde, LocalDateTime hasta) {
        Map<String, BigDecimal> por = new HashMap<>();
        for (Object[] f : pagos.cobradoPorMetodo(desde, hasta))
            por.merge(f[0] instanceof String m && Set.of("EFECTIVO", "TARJETA", "BIZUM").contains(m) ? m : "OTROS", (BigDecimal) f[1], BigDecimal::add);
        Function<String, BigDecimal> de = m -> por.getOrDefault(m, BigDecimal.ZERO);
        return new CobradoDto(de.apply("EFECTIVO"), de.apply("TARJETA"), de.apply("BIZUM"), de.apply("OTROS"),
                por.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static CierreLocalDto cierre(CierreCaja c) {
        return new CierreLocalDto(c.getId(), c.getNumero(), c.getFechaFin(), c.getTotalGeneral(), c.getDescuadre(), c.getResponsable());
    }

    private static List<VentasNifDto> porNif(List<Restaurante> suyos, List<VentasLocalDto> locales) {
        Map<String, VentasNifDto> por = new LinkedHashMap<>();
        for (int i = 0; i < suyos.size(); i++) {
            Restaurante r = suyos.get(i);
            InformeVentasDto v = locales.get(i).ventas();
            por.merge(r.getNif() == null ? "" : r.getNif(), new VentasNifDto(r.getNif(), r.getRazonSocial(), v.base(), v.cuota(), v.total(), v.ventas()),
                    (a, b) -> new VentasNifDto(a.nif(), a.razonSocial(), a.base().add(b.base()), a.cuota().add(b.cuota()),
                            a.total().add(b.total()), a.ventas() + b.ventas()));
        }
        return List.copyOf(por.values());
    }

    // ── Desde la plataforma ─────────────────────────────────────

    public List<PropietarioResumenDto> listar() {
        Map<Long, List<LocalElegibleDto>> locales = restaurantes.findAllByOrderByNombreAsc().stream().filter(r -> r.getPropietarioId() != null)
                .collect(Collectors.groupingBy(Restaurante::getPropietarioId,
                        Collectors.mapping(r -> new LocalElegibleDto(r.getId(), r.getNombre()), Collectors.toList())));
        return propietarios.findAllByOrderByNombreAsc().stream().map(p -> resumen(p, locales.getOrDefault(p.getId(), List.of()))).toList();
    }

    @Transactional
    public PropietarioResumenDto crear(CrearPropietarioRequest req) {
        String codigo = req.codigo().trim().toUpperCase(Locale.ROOT);
        if (propietarios.existsByCodigoIgnoreCase(codigo)) throw new RestauranteException("Ya hay un dueño con el código '" + codigo + "'.");
        if (restaurantes.existsByCodigoIgnoreCase(codigo)) throw new RestauranteException("El código '" + codigo + "' es el de un restaurante. Elige otro.");
        return resumen(propietarios.save(new Propietario(req.nombre().trim(), codigo, passwordEncoder.encode(req.pin()))), List.of());
    }

    /** De baja, sus sesiones dejan de valer; sus locales siguen funcionando con su propio código. */
    @Transactional
    public PropietarioResumenDto modificar(Long id, PropietarioCambiosRequest req) {
        Propietario p = propietario(id);
        if (req.nombre() != null) p.setNombre(req.nombre().trim());
        if (req.activo() != null) p.setActivo(req.activo());
        estadoAcceso.invalidarPropietario(id);
        return resumen(p, restaurantes.findByPropietarioIdOrderByNombreAsc(id).stream().map(r -> new LocalElegibleDto(r.getId(), r.getNombre())).toList());
    }

    @Transactional
    public void restablecerPin(Long id, String pin) {
        propietario(id).cambiarPin(passwordEncoder.encode(pin));
        intentos.olvidar(IntentosPin.propietario(id));
    }

    @Transactional
    public RestauranteDto asignar(Long restauranteId, Long propietarioId) {
        Restaurante r = restaurantes.findById(restauranteId)
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado: " + restauranteId));
        if (propietarioId != null) {
            propietario(propietarioId);
            if (restaurantes.findByPropietarioIdOrderByNombreAsc(propietarioId).stream().anyMatch(x -> x.isDemo() != r.isDemo()))
                throw new RestauranteException("Un dueño no puede mezclar demostraciones con restaurantes reales: se sumarían ventas de mentira.");
        }
        Long anterior = r.getPropietarioId();
        if (!Objects.equals(anterior, propietarioId)) cartaComun.soltar(r);
        r.setPropietarioId(propietarioId);
        if (anterior != null) estadoAcceso.invalidarPropietario(anterior);
        if (propietarioId != null) estadoAcceso.invalidarPropietario(propietarioId);
        return RestauranteDto.of(r);
    }

    private Propietario propietario(Long id) {
        return propietarios.findById(id).orElseThrow(() -> new EntityNotFoundException("Dueño no encontrado: " + id));
    }

    private static PropietarioResumenDto resumen(Propietario p, List<LocalElegibleDto> locales) {
        return new PropietarioResumenDto(p.getId(), p.getNombre(), p.getCodigo(), p.isActivo(), p.getFechaAlta(), locales);
    }
}
