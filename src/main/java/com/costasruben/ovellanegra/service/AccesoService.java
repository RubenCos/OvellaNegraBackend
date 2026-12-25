package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.exception.EligeLocalException;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.entities.Empleado;
import com.costasruben.ovellanegra.entities.Propietario;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.repository.DispositivoRepository;
import com.costasruben.ovellanegra.repository.EmpleadoRepository;
import com.costasruben.ovellanegra.repository.PropietarioRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.SerieTicketRepository;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Dispositivos registrados y empleados que entran en ellos con PIN. */
@Service
public class AccesoService {

    static final int MAX_INTENTOS = 3;
    static final Duration BLOQUEO = Duration.ofSeconds(30);

    private final RestauranteRepository restauranteRepository;
    private final DispositivoRepository dispositivoRepository;
    private final EmpleadoRepository empleadoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TenantRunner tenantRunner;
    private final EstadoAccesoCache estadoAcceso;
    private final SerieTicketRepository serieTicketRepository;
    private final IntentosPin intentos;
    private final RedService red;
    private final PropietarioRepository propietarios;

    public AccesoService(RestauranteRepository restauranteRepository, DispositivoRepository dispositivoRepository,
                         EmpleadoRepository empleadoRepository, PasswordEncoder passwordEncoder,
                         JwtService jwtService, TenantRunner tenantRunner, EstadoAccesoCache estadoAcceso,
                         SerieTicketRepository serieTicketRepository, IntentosPin intentos, RedService red,
                         PropietarioRepository propietarios) {
        this.restauranteRepository = restauranteRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.empleadoRepository = empleadoRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tenantRunner = tenantRunner;
        this.estadoAcceso = estadoAcceso;
        this.serieTicketRepository = serieTicketRepository;
        this.intentos = intentos;
        this.red = red;
        this.propietarios = propietarios;
    }

    /** El restaurante activo con ese código, si el PIN es el suyo; 423 si se ha fallado demasiado. */
    public Optional<Restaurante> identificar(String codigo, String pin) {
        return restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue(codigo).filter(r -> pinBueno(r, pin));
    }

    /** El dueño de alta con ese código, si el PIN es el suyo; con el mismo freno que un restaurante. */
    public Optional<Propietario> identificarPropietario(String codigo, String pin) {
        return propietarios.findByCodigoIgnoreCaseAndActivoTrue(codigo).filter(p ->
                intentos.comprobar(IntentosPin.propietario(p.getId()), () -> passwordEncoder.matches(pin, p.getPinHash())));
    }

    private boolean pinBueno(Restaurante r, String pin) {
        return intentos.comprobar(r.getId(), () -> passwordEncoder.matches(pin, r.getPinHash()));
    }

    /** La petición llega sin tenant (son las credenciales del restaurante), así que el alta va en su propia sesión. */
    public DispositivoRegistradoDto registrarDispositivo(RegistrarDispositivoRequest req) {
        Restaurante r = identificar(req.codigo(), req.pin()).orElseGet(() -> localDelPropietario(req));
        Dispositivo d = tenantRunner.enTenant(r.getId(), () -> {
            String prefijo = req.tipo().getPrefijoSerie();
            int n = 1;
            // Tampoco el de uno anterior al prefijo del local: con el número se elige su mesa de barra.
            while (dispositivoRepository.existsBySerie(prefijo + n) || dispositivoRepository.existsBySerie(r.serie(prefijo + n))) n++;
            return dispositivoRepository.save(new Dispositivo(req.nombre(), req.tipo(), r.serie(prefijo + n)));
        });
        String token = jwtService.generarTokenDispositivo(r.getId(), d.getId(), d.getSerie(), d.getTipo());
        return new DispositivoRegistradoDto(token, DispositivoDto.of(d), r.getNombre(), r.getSlug());
    }

    private Restaurante localDelPropietario(RegistrarDispositivoRequest req) {
        Propietario p = identificarPropietario(req.codigo(), req.pin())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Código o PIN incorrectos"));
        List<Restaurante> locales = restauranteRepository.findByPropietarioIdOrderByNombreAsc(p.getId()).stream()
                .filter(Restaurante::isActivo).toList();
        if (locales.isEmpty()) throw new RestauranteException("No tienes ningún establecimiento activo.");
        if (req.restauranteId() != null)
            return locales.stream().filter(r -> r.getId().equals(req.restauranteId())).findFirst()
                    .orElseThrow(() -> new RestauranteException("Ese establecimiento no está entre los tuyos."));
        if (locales.size() > 1)
            throw new EligeLocalException(locales.stream().map(r -> new LocalElegibleDto(r.getId(), r.getNombre())).toList());
        return locales.getFirst();
    }

    @Transactional(readOnly = true)
    public List<EmpleadoDto> empleadosParaEntrar() {
        return empleadoRepository.findByActivoTrueOrderByNombreAsc().stream().map(EmpleadoDto::of).toList();
    }

    /** Quién puede firmar un cierre de caja: los encargados en activo. */
    @Transactional(readOnly = true)
    public List<String> responsables() {
        return empleadoRepository.findByActivoTrueAndRolOrderByNombreAsc(RolEmpleado.ENCARGADO).stream()
                .map(Empleado::getNombre).toList();
    }

    /**
     * PIN del empleado desde un dispositivo activo. Tras {@value #MAX_INTENTOS} fallos
     * seguidos el empleado queda bloqueado {@link #BLOQUEO}; un acierto pone el contador a cero.
     * noRollbackFor: los fallos se cuentan aunque la respuesta sea un error.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public EmpleadoSesionDto entrarConPin(Sesion dispositivo, LoginEmpleadoRequest req) {
        Dispositivo d = dispositivoRepository.findById(dispositivo.dispositivoId()).filter(Dispositivo::isActivo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Dispositivo dado de baja"));
        Empleado e = empleadoRepository.findById(req.empleadoId()).filter(Empleado::isActivo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Empleado o PIN incorrectos"));

        LocalDateTime ahora = LocalDateTime.now();
        if (e.getBloqueadoHasta() != null && e.getBloqueadoHasta().isAfter(ahora)) {
            long segundos = Duration.between(ahora, e.getBloqueadoHasta()).toSeconds() + 1;
            throw new ResponseStatusException(HttpStatus.LOCKED, "Demasiados intentos. Prueba en " + segundos + " s.");
        }
        if (!passwordEncoder.matches(req.pin(), e.getPinHash())) {
            int fallos = e.getIntentosFallidos() + 1;
            if (fallos >= MAX_INTENTOS) {
                e.setIntentosFallidos(0);
                e.setBloqueadoHasta(ahora.plus(BLOQUEO));
                throw new ResponseStatusException(HttpStatus.LOCKED,
                        "Demasiados intentos. Prueba en " + BLOQUEO.toSeconds() + " s.");
            }
            e.setIntentosFallidos(fallos);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "PIN incorrecto. Quedan " + (MAX_INTENTOS - fallos) + " intentos.");
        }
        e.setIntentosFallidos(0);
        e.setBloqueadoHasta(null);
        String token = jwtService.generarTokenEmpleado(dispositivo, d.getTipo(), e.getId(), e.getNombre(), e.getRol());
        long ultimo = dispositivo.serie() == null ? 0 : serieTicketRepository.ultimoDe(dispositivo.serie());
        return new EmpleadoSesionDto(token, EmpleadoDto.of(e), dispositivo.serie(), ultimo);
    }

    // ── Gestión desde el backoffice ─────────────────────────────

    @Transactional(readOnly = true)
    public List<EmpleadoDto> listarEmpleados() {
        return empleadoRepository.findAllByOrderByNombreAsc().stream().map(EmpleadoDto::of).toList();
    }

    @Transactional
    public EmpleadoDto crearEmpleado(EmpleadoRequest req) {
        return EmpleadoDto.of(empleadoRepository.save(
                new Empleado(req.nombre(), req.rol(), passwordEncoder.encode(req.pin()), req.color())));
    }

    @Transactional
    public EmpleadoDto modificarEmpleado(Long id, EmpleadoCambiosRequest req) {
        Empleado e = empleado(id);
        if (req.nombre() != null) e.setNombre(req.nombre());
        if (req.rol() != null) e.setRol(req.rol());
        if (req.color() != null) e.setColor(req.color());
        if (req.activo() != null) e.setActivo(req.activo());
        return EmpleadoDto.of(e);
    }

    @Transactional
    public void cambiarPin(Long id, CambiarPinRequest req) {
        Empleado e = empleado(id);
        e.setPinHash(passwordEncoder.encode(req.pin()));
        e.setIntentosFallidos(0);
        e.setBloqueadoHasta(null);
    }

    /** El PIN del dueño. Uno equivocado es un 400: con un 401 el backoffice daría la sesión por perdida. */
    @Transactional
    public void cambiarPinRestaurante(CambiarMiPinRequest req) {
        Restaurante r = restauranteRepository.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
        if (!pinBueno(r, req.actual())) throw new RestauranteException("El PIN actual no es correcto.");
        r.cambiarPin(passwordEncoder.encode(req.nuevo()));
    }

    @Transactional(readOnly = true)
    public List<DispositivoDto> listarDispositivos() {
        return dispositivoRepository.findAllByOrderByFechaAltaAsc().stream().map(DispositivoDto::of).toList();
    }

    @Transactional
    public DispositivoDto activarDispositivo(Long id, boolean activo) {
        Dispositivo d = dispositivoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Dispositivo no encontrado: " + id));
        if (activo && restauranteRepository.findById(TenantContext.requerido()).filter(r -> !r.serie(d.getSerie()).equals(d.getSerie())).isPresent())
            throw new RestauranteException("Este equipo numera como otro local con el mismo NIF. Regístralo de nuevo.");
        if (d.isActivo() && !activo) red.alDarDeBaja(id);
        d.setActivo(activo);
        estadoAcceso.invalidarDispositivo(id);
        return DispositivoDto.of(d);
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Empleado no encontrado: " + id));
    }
}
