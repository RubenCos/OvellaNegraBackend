package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.ContactoRestaurante;
import com.costasruben.ovellanegra.repository.ContactoRestauranteRepository;
import com.costasruben.ovellanegra.verifactu.Nif;
import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lo que hace el operador del SaaS: entrar al panel y gestionar los restaurantes. */
@Service
public class PlataformaService {

    static final int MAX_INTENTOS = 5;
    static final Duration BLOQUEO = Duration.ofMinutes(5);

    private final RestauranteRepository restauranteRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ZonaService zonaService;
    private final AccesoService accesoService;
    private final TenantRunner tenantRunner;
    private final EstadoAccesoCache estadoAcceso;
    private final ContactoRestauranteRepository contactos;
    private final DemoService demoService;
    private final IntentosPin intentosPin;
    private final String usuario;
    private final String passwordHash;
    private final SecureRandom random = new SecureRandom();

    // Un solo operador: el contador de fallos es global y vive en memoria.
    private int intentosFallidos;
    private long bloqueadoHasta;

    public PlataformaService(RestauranteRepository restauranteRepository, PasswordEncoder passwordEncoder,
                             JwtService jwtService, ZonaService zonaService, AccesoService accesoService,
                             TenantRunner tenantRunner, EstadoAccesoCache estadoAcceso,
                             ContactoRestauranteRepository contactos, DemoService demoService, IntentosPin intentosPin,
                             @Value("${plataforma.usuario:}") String usuario,
                             @Value("${plataforma.password-hash:}") String passwordHash) {
        this.restauranteRepository = restauranteRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.zonaService = zonaService;
        this.accesoService = accesoService;
        this.tenantRunner = tenantRunner;
        this.estadoAcceso = estadoAcceso;
        this.contactos = contactos;
        this.demoService = demoService;
        this.intentosPin = intentosPin;
        this.usuario = usuario;
        this.passwordHash = passwordHash;
    }

    /** Tras {@value #MAX_INTENTOS} fallos seguidos el login queda bloqueado {@link #BLOQUEO} (423). */
    public synchronized TokenDto login(LoginPlataformaRequest req) {
        if (usuario.isBlank() || passwordHash.isBlank())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "El acceso de plataforma no está configurado");
        long ahora = System.currentTimeMillis();
        if (bloqueadoHasta > ahora)
            throw new ResponseStatusException(HttpStatus.LOCKED,
                    "Demasiados intentos. Prueba en " + ((bloqueadoHasta - ahora) / 1000 + 1) + " s");
        boolean usuarioOk = MessageDigest.isEqual(req.usuario().getBytes(StandardCharsets.UTF_8),
                usuario.getBytes(StandardCharsets.UTF_8));
        if (!(passwordEncoder.matches(req.password(), passwordHash) && usuarioOk)) {
            if (++intentosFallidos >= MAX_INTENTOS) {
                intentosFallidos = 0;
                bloqueadoHasta = ahora + BLOQUEO.toMillis();
                throw new ResponseStatusException(HttpStatus.LOCKED, "Demasiados intentos. Acceso bloqueado 5 minutos");
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario o contraseña incorrectos");
        }
        intentosFallidos = 0;
        return new TokenDto(jwtService.generarTokenPlataforma(usuario));
    }

    public RestauranteDto crear(CrearRestauranteRequest req) {
        if (restauranteRepository.existsBySlug(req.slug()))
            throw new RestauranteException("Ya existe un restaurante con el slug '" + req.slug() + "'.");
        if (restauranteRepository.esCodigoDePropietario(req.codigo()))
            throw new RestauranteException("El código '" + req.codigo() + "' es el de un dueño. Elige otro.");
        if (restauranteRepository.existsByCodigoIgnoreCase(req.codigo()))
            throw new RestauranteException("Ya existe un restaurante con el código '" + req.codigo() + "'.");
        boolean demo = Boolean.TRUE.equals(req.demo());
        if (demo && req.nif() != null && !req.nif().isBlank()) throw demoSinNif();
        Restaurante nuevo = new Restaurante(req.nombre(), req.slug(),
                req.codigo().toUpperCase(), passwordEncoder.encode(req.pin()), req.inventarioHabilitado());
        String nif = req.nif() == null || req.nif().isBlank() ? null : nifValido(req.nif());
        if (demo) nuevo.marcarDemo();
        Restaurante creado = restauranteRepository.save(nuevo);
        if (nif != null) { // después de guardarlo: el prefijo sale de su id
            facturarCon(creado, nif,
                    req.razonSocial() == null || req.razonSocial().isBlank() ? req.nombre() : req.razonSocial().trim(),
                    req.domicilio() == null || req.domicilio().isBlank() ? null : req.domicilio().trim());
            creado = restauranteRepository.save(creado);
        }
        if (demo) tenantRunner.enTenant(creado.getId(), () -> { demoService.cargar(); return null; });
        else zonaService.crearZonaPorDefecto(creado.getId());
        return RestauranteDto.of(creado);
    }

    public List<RestauranteDto> listar() {
        Map<Long, Long> dispositivos = porRestaurante(restauranteRepository.contarDispositivosActivos());
        Map<Long, Long> empleados = porRestaurante(restauranteRepository.contarEmpleadosActivos());
        Map<Long, LocalDateTime> actividad = new HashMap<>();
        for (Object[] fila : restauranteRepository.ultimaComanda())
            actividad.put(((Number) fila[0]).longValue(), fecha(fila[1]));
        return restauranteRepository.findAllByOrderByNombreAsc().stream()
                .map(r -> RestauranteDto.of(r, dispositivos.getOrDefault(r.getId(), 0L),
                        empleados.getOrDefault(r.getId(), 0L), actividad.get(r.getId())))
                .toList();
    }

    public RestauranteDetalleDto detalle(Long id) {
        RestauranteDto resumen = listar().stream().filter(r -> r.id().equals(id)).findFirst()
                .orElseThrow(() -> noExiste(id));
        return tenantRunner.enTenant(id, () -> new RestauranteDetalleDto(resumen, accesoService.listarDispositivos(),
                contactos.findAllByOrderByNombreAsc().stream().map(ContactoDto::of).toList()));
    }

    public ContactoDto crearContacto(Long id, ContactoDto dto) {
        restaurante(id);
        return tenantRunner.enTenant(id, () -> guardar(new ContactoRestaurante(), dto));
    }

    public ContactoDto modificarContacto(Long id, Long contactoId, ContactoDto dto) {
        return tenantRunner.enTenant(id, () -> guardar(contacto(contactoId), dto));
    }

    public void borrarContacto(Long id, Long contactoId) {
        tenantRunner.enTenant(id, () -> { contactos.delete(contacto(contactoId)); return null; });
    }

    /** Con el tenant puesto: el contacto de otro restaurante no aparece. */
    private ContactoRestaurante contacto(Long contactoId) {
        return contactos.findById(contactoId)
                .orElseThrow(() -> new EntityNotFoundException("Contacto no encontrado: " + contactoId));
    }

    private ContactoDto guardar(ContactoRestaurante c, ContactoDto dto) {
        c.cambiar(dto.nombre().trim(), limpio(dto.cargo()), limpio(dto.telefono()), limpio(dto.correo()), limpio(dto.notas()));
        return ContactoDto.of(contactos.save(c));
    }

    private static String limpio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Transactional
    public RestauranteDto suspender(Long id, String motivo) {
        Restaurante r = restaurante(id);
        r.suspender(motivo);
        estadoAcceso.invalidarRestaurante(id);
        return RestauranteDto.of(r);
    }

    @Transactional
    public RestauranteDto reactivar(Long id) {
        Restaurante r = restaurante(id);
        r.reactivar();
        estadoAcceso.invalidarRestaurante(id);
        return RestauranteDto.of(r);
    }

    /** El PIN elegido o, sin él, uno de 6 cifras al azar. Se devuelve una sola vez: en BD solo queda el bcrypt. */
    @Transactional
    public PinGeneradoDto restablecerPin(Long id, String elegido) {
        Restaurante r = restaurante(id);
        String pin = elegido != null ? elegido : String.format("%06d", random.nextInt(1_000_000));
        r.cambiarPin(passwordEncoder.encode(pin));
        intentosPin.olvidar(id); // el dueño puede entrar ya con el nuevo
        return new PinGeneradoDto(pin);
    }

    @Transactional
    public ModulosConfigDto cambiarModulos(Long id, ModulosConfigDto modulos) {
        Restaurante r = restaurante(id);
        r.setInventarioHabilitado(modulos.isInventario());
        return new ModulosConfigDto(r.isInventarioHabilitado());
    }

    @Transactional
    public RestauranteDto cambiarDatosFiscales(Long id, DatosFiscalesRequest req) {
        Restaurante r = restaurante(id);
        if (r.isDemo()) throw demoSinNif();
        facturarCon(r, nifValido(req.nif()), req.razonSocial().trim(), req.domicilio().trim());
        return RestauranteDto.of(r);
    }

    /** Para la AEAT una factura es su NIF, su número y su fecha: dos locales con el mismo NIF no pueden numerar igual. */
    private void facturarCon(Restaurante r, String nif, String razonSocial, String domicilio) {
        if (r.getPrefijoSerie() == null && (restauranteRepository.existsByNifAndPrefijoSerieIsNullAndIdNot(nif, r.getId())
                || restauranteRepository.facturasDeOtroCon(nif, r.getId()) > 0)) {
            // El TPV imprime sus números sin preguntar al servidor: a uno ya registrado no se le puede cambiar la serie.
            if (porRestaurante(restauranteRepository.contarDispositivosActivos()).getOrDefault(r.getId(), 0L) > 0)
                throw new RestauranteException("Otro local factura con el NIF " + nif + " y este ya tiene equipos con la misma"
                        + " numeración. Da de baja sus equipos cuando no les quede nada por subir, guarda el NIF y regístralos de nuevo.");
            r.numerarAparte();
        }
        r.cambiarDatosFiscales(nif, razonSocial, domicilio);
    }

    private static RestauranteException demoSinNif() {
        return new RestauranteException("Una demo no lleva datos fiscales. Para facturar, da de alta un restaurante real.");
    }

    private static String nifValido(String nif) {
        if (!Nif.valido(nif)) throw new RestauranteException("El NIF «" + nif + "» no es válido.");
        return Nif.normalizar(nif);
    }

    public DispositivoDto activarDispositivo(Long restauranteId, Long dispositivoId, boolean activo) {
        restaurante(restauranteId);
        return tenantRunner.enTenant(restauranteId, () -> accesoService.activarDispositivo(dispositivoId, activo));
    }

    private Restaurante restaurante(Long id) {
        return restauranteRepository.findById(id).orElseThrow(() -> noExiste(id));
    }

    private static EntityNotFoundException noExiste(Long id) {
        return new EntityNotFoundException("Restaurante no encontrado: " + id);
    }

    private static Map<Long, Long> porRestaurante(List<Object[]> filas) {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] f : filas) m.put(((Number) f[0]).longValue(), ((Number) f[1]).longValue());
        return m;
    }

    private static LocalDateTime fecha(Object valor) {
        if (valor instanceof Timestamp t) return t.toLocalDateTime();
        return (LocalDateTime) valor;
    }
}
