# Guía para agentes · Backend OvellaNegra

SaaS multi-restaurante: carta por QR, comandas, cocina y barra, cobro, caja y Verifactu. Este repo es la API (Spring Boot 4, Java 21, Maven, MySQL 8). El frontend (React + TypeScript) está en otro repo, `../ovellaNegraFrontend`, con su propio `AGENTS.md`.

Aquí está lo que hay que saber para cambiar el código sin romperlo. Qué hace cada función y cada endpoint está en `README.md`.

## Comandos

Desde la raíz del repo. En PowerShell, `.\mvnw.cmd` en lugar de `./mvnw`.

| Para | Comando |
|---|---|
| Arrancar en el 8080 | `./mvnw spring-boot:run` |
| Todos los tests (varios minutos) | `./mvnw test` |
| Una clase o un método | `./mvnw test -Dtest=CobroControllerTest` · `-Dtest='CobroControllerTest#nombre'` |
| Empaquetar | `./mvnw -DskipTests package` |

- Los tests `@SpringBootTest` usan el **MySQL local de verdad** (`restaurante_db`), con las credenciales de `env.properties`. Sin MySQL arrancado fallan.
- El 8080 suele estar ocupado por el backend del usuario. Para probar, arranca otro: `java -jar target/restaurante-app-<versión>.jar --server.port=8081`.
- Para solo los fallos, mira `target/surefire-reports/`; la consola saca mucho SQL.

## Dónde está cada cosa

Paquete base: `com.costasruben.ovellanegra`.

| Paquete | Contenido |
|---|---|
| `controller` | REST. Sin lógica de negocio |
| `service`, `service/impl` | Lógica y transacciones. Los servicios antiguos son interfaz + `impl`; los nuevos, una clase (`DevolucionService`, `PlataformaService`) |
| `entities`, `repository`, `enums` | JPA |
| `dto` | Entrada y salida de la API. Los nuevos son `record` |
| `security` | JWT, permisos por ruta (`SecurityConfig`) y `Sesion`, quién hace la petición |
| `tenant` | Aislamiento por restaurante e idempotencia de los POST |
| `verifactu` | Registros de facturación, huella, XML y envío a la AEAT |
| `exception` | `GlobalExceptionHandler`: todos los errores salen como `{"error": "..."}` |

## Reglas que no se pueden romper

### Aislamiento entre restaurantes
- Toda entidad lleva `restaurante_id` con `@TenantId`; las únicas excepciones son `Restaurante` y `Propietario`. Hibernate filtra solo, así que no se filtra a mano.
- Una tabla nueva lleva un índice que empiece por `restaurante_id`, seguido de lo que más se filtre: todas las consultas pasan por él.
- Cada local tiene una sola marca, y son columnas de `Restaurante`. No hay varias marcas en una cocina.
- El dueño de varios locales (`PropietarioService`) no tiene consultas propias que junten restaurantes: pide cada cifra al servicio del local con `TenantRunner` y suma. Así el total nunca discrepa de lo que enseña cada backoffice. Todo id de local que mande se comprueba contra `Restaurante.propietarioId`.
- Dentro de un local, el dueño lleva un token `ADMIN` con `pid`. `JwtAuthFilter` mira en cada petición que el local siga siendo suyo: si cambias eso, invalida `EstadoAccesoCache`.
- Las consultas **nativas no se filtran**. Las que hay cuentan o buscan en todos los restaurantes a propósito, para la plataforma o las tareas programadas.
- El restaurante sale de `TenantContext`, nunca del cuerpo ni de un parámetro. Las excepciones son `/api/public/{slug}`, `/api/plataforma/**` y `/api/propietario/**`.
- Sin petición HTTP (tareas `@Scheduled`) o para actuar sobre otro restaurante, usa `TenantRunner.enTenant(id, ...)`. `TenantContext.set` solo no basta si ya hay una sesión de Hibernate abierta.

### Imágenes
- `/uploads` es público. `MediaController` decide la extensión por el contenido; no aceptes más tipos sin pensar en qué ejecuta el navegador.
- Una URL de imagen que venga del cliente y se enseñe en público pasa por `Imagenes.propia`.
- El diseño del local (`Diseno`, dentro de `Restaurante`) lo ve cualquiera que abra la carta: lo que acabe en un enlace o en un estilo se valida en `DisenoDto`. Un tema o una letra nuevos son un valor del enum aquí y su definición en `packages/ui/src/temas.ts` del frontend.
- La carta propia (`Restaurante.cartaPropia`, JSON de `CartaPropiaDto`) también es pública: su foto pasa por `Imagenes.propia` y el `id` de cada sección acaba en un enlace. Guarda ids de platos que pueden haberse borrado o no venderse ya sueltos: quien la pinte los salta, y enseña al final los que no estén en ninguna sección.
- El código del QR de una mesa (`Mesa.codigoQr`) solo lo ve el dueño: no va en `MesaDto`.

### Bloqueos
- Lo que toca la cuenta de una mesa (pedir, sacar la cuenta, cobrar, anular) empieza con `mesaRepository.bloquear`. Lo que numera, encadena, devuelve o cierra caja usa `restauranteRepository.bloquear`.
- Lo que resta de una cantidad (raciones, inventario) coge turno antes de leerla: `em.refresh(x, PESSIMISTIC_WRITE)`, de menor a mayor id, como `ComandaServiceImpl.bloquearContados`. Va después de la mesa. Leer, restar y guardar sin eso no solo pierde ventas: MySQL corta a uno de los dos y el TPV ve un error interno.
- Si hacen falta dos mesas (`CambioMesaService`), por id de menor a mayor.
- Si hacen falta los dos, siempre en el mismo orden: **mesa y después restaurante**. Al revés hay interbloqueo.
- Lo que numera o encadena facturas va en `@Transactional(isolation = Isolation.READ_COMMITTED)`. Con el nivel por defecto, buscar bloqueando algo que aún no existe bloquea también el hueco, y dos **restaurantes distintos** que estrenan serie a la vez se cortan el cobro.
- Lo demás en MySQL trabaja en REPEATABLE READ: después de esperar un bloqueo, una lectura normal puede devolver datos viejos. Lo que dependa del último valor se lee también con `@Lock(PESSIMISTIC_WRITE)`, como `RegistroFacturacionRepository.findFirstByOrderByIdDesc`.
- No hagas llamadas HTTP dentro de una transacción. `VerifactuEnvio.enviar` muestra cómo separarlas.

### Dinero y facturas
- `BigDecimal` con 2 decimales y `HALF_UP`. Nunca `double`.
- El precio de los platos va **con el IVA incluido**: el total es la suma de las líneas y la base sale de él con `Iva.base`. Las facturas anteriores a la 1.0.10 guardaron sus líneas sin IVA; valen sus totales.
- `LineaComanda.precioUnitario` es lo que se cobra, con el descuento ya aplicado. El precio de antes está en `precioCarta`, solo si hay descuento.
- Un número ya impreso no se tira aunque su cobro sobre: se registra y se anula (`FacturaCompletaService.anularRepetida`).
- Una factura numerada no se borra ni se modifica. Una venta real se deshace con una rectificativa (`DevolucionService`), con importes negativos; la de algo que no existió, o con el cliente mal, se anula (`FacturaCompletaService`) y conserva su número.
- Las líneas y los cobros están en la factura de la venta: en una F3 o en una completa corregida, `ticket.venta()`. Buscar `PagoLinea` por el id de la completa no encuentra nada.
- Dos locales pueden tener el mismo NIF, y para la AEAT una factura es NIF, número y fecha: el segundo lleva `Restaurante.prefijoSerie` y **toda serie pasa por `Restaurante.serie`**. El TPV numera sin conexión, así que el prefijo se pone antes de registrar sus equipos y ya no se quita.
- Cada tipo de factura lleva su serie: `TPV1` simplificadas, `TPV1F` completas y `...R` sus rectificativas.
- Los `RegistroFacturacion` no se borran, y su huella y su XML no se tocan: cada uno enlaza con el anterior y cambiar uno rompe la cadena. Lo que la AEAT rechaza se corrige con un registro nuevo (`VerifactuService.reenviar`).
- El formato de la huella y del XML lo fija la AEAT. `VerifactuXmlTest` lo comprueba con sus ejemplos oficiales y sus XSD, y `SimuladorAeat` aplica sus reglas de alta, subsanación y anulación: si fallan, lo que está mal es el código, no el test.
- Los informes cuentan por factura y `fechaExpedicion`; la F3 no suma, porque su venta ya la suma la simplificada (`InformesService.cuenta`). La caja va por cobros: no mezcles las dos cuentas.
- Un restaurante `demo` nunca lleva NIF: es lo que impide que sus ventas de mentira lleguen a la AEAT.
- Un cierre Z es inmutable: guarda una copia del informe.

### Pedidos desde el móvil
- Lo público (`/api/public`) nunca crea comandas ni enseña las de una mesa: un pedido es un `PedidoMesa` hasta que el personal lo acepta. Quien pide se identifica con `Mesa.codigoQr`, nunca con el id o el número.
- Por WebSocket, sin login solo se escucha `/carta`.

### Barra
- Las mesas con número desde `Mesa.PRIMERA_BARRA` son las de la venta rápida. No llevan zona ni QR. Lo que recorra mesas tiene que decidir si las quiere (`esBarra`).
- Una comanda puede estar cobrada y seguir en cocina (`porRecoger`), de barra o de una mesa. En la mesa puede haber ya otra gente: lo que sume o cobre mira solo las no pagadas.

### Mesas juntadas
- Una mesa puede tener varias comandas activas: `findComandasActivasPorMesa` es una lista, y lo que se haga con la mesa (marchar, servir, cobrar) va a todas.
- `Mesa.comandas` tiene `orphanRemoval`: para cambiar una comanda de mesa se usa `setMesa`, sin tocar la lista, o Hibernate la borra.

### El día y la carta
- El día empieza a las 6:00 (`JornadaService.dia`). Lo que se reponga o caduque solo va en `Plato.empezarDia`, no en otra tarea programada.
- Un plato de la categoría `SUGERENCIA` que hoy no toca está **guardado** (`Plato.guardada`), que no es lo mismo que agotado. La sugerencia se cambia con `Plato.sugerir`, nunca con el campo a secas.
- Un cambio en la carta que no sea solo de raciones avisa con `TiempoRealPublisher.carta()`.

### Carta común
- Un local que sigue a otro (`Restaurante.modeloId`) tiene sus propios platos, enlazados con `Plato.origenId`. **Nunca se comparte una fila de `Plato`**: guarda también las raciones y si está agotado, y un local descontaría las del otro.
- Lo del día no viaja: raciones, agotado, sugerencias, menús, inventario y recetas. Un campo nuevo en `Plato` tiene que decidir si es de la carta (se copia en `CartaComunService.carta`) o del día (no se toca).
- `Plato` lleva `@DynamicUpdate` por eso mismo: igualar el nombre mientras se vende no puede reescribir las raciones.
- Lo que cambie la carta o el diseño publica `CartaComunService.Cambio`; lo que solo cambie el día, no.

### Menú del día
- Un menú es un `Plato` de la categoría `MENU` más sus `MenuPlato`. Al pedirlo salen una línea que se cobra (`LineaComanda.esMenu`) y las de sus platos, a 0 € (`esDeMenu`), unidas por `menuGrupo`.
- Lo que sume, cobre, descuente o devuelva trabaja con `CobroServiceImpl.cobrables`; lo de cocina, con los platos. Una cosa nueva sobre líneas tiene que decidir cuál de las dos quiere.

### Sin conexión
- La clave de la red del local (`Restaurante.claveRed`) solo se da a los dispositivos registrados (`/api/dispositivo/red`). No va en otro DTO, ni en un aviso ni en un log.
- `ComandaServiceImpl.avanzar` y la vista del TPV (`packages/sinconexion/src/vista.ts` del frontend) aplican las mismas reglas: si cambia una, cambia la otra. Lo mismo entre `construirLineas` y `retenerCursosPosteriores` y su copia en `lineasLocales.ts`.
- Lo que llega tarde ya ha pasado: se aplica lo que se pueda y lo demás se salta. Un rechazo para la cola de esa mesa hasta que alguien lo mire.
- El TPV reenvía POST con la misma `Idempotency-Key` y puede mandar cobros con horas de retraso (`fechaHoraCliente`). Un POST nuevo tiene que funcionar bien en ese caso.
- La caja cuenta un pago por la hora en que **llegó**; la factura lleva el día en que se **cobró**.

### Tiempo real
- Solo se publica con `TiempoRealPublisher`, que espera al commit. No uses `SimpMessagingTemplate` directamente.

### Un solo proceso
- El broker STOMP, `EstadoAccesoCache`, `IntentosPin`, `DispositivosCaidos`, los códigos de `SoporteService` y los tiempos de espera de `VerifactuEnvio` viven en memoria. Con dos instancias dejan de valer.
- Cada arranque hace `alter table`. No arranques otro backend contra la misma base mientras uno trabaja: MySQL puede cortar un cobro a medias con un «Deadlock». Lo mismo pasa con dos `@SpringBootTest` en procesos distintos.

## Cómo hacer lo habitual

**Endpoint nuevo**
1. DTO `record` con validación (`@NotBlank`, `@Valid`...).
2. Lógica en un servicio.
3. Permisos en `SecurityConfig`. Lo no declarado queda abierto a `ADMIN` y a cualquier `EMPLEADO`, incluido un camarero: así estuvieron la carta y el inventario hasta la 1.0.18.
4. Tests positivos y negativos: la capa REST con `@WebMvcTest`, y los permisos en un `@SpringBootTest`, porque los `@WebMvcTest` van con `addFilters = false` y no los comprueban.
5. Petición en la colección de Postman «OvellaNegra SaaS API».
6. Regenerar los tipos del frontend (en su `AGENTS.md`).

**Errores**: `RestauranteException` → 400 con un mensaje que el usuario entienda (la pantalla lo enseña tal cual), `EntityNotFoundException` → 404, `ResponseStatusException` → el resto.

**Cambio en la base de datos**: `ddl-auto=update` crea tablas y columnas al arrancar, pero no rellena las filas que ya existen. Un enum nuevo lleva `@JdbcTypeCode(SqlTypes.VARCHAR)`: como ENUM de MySQL, Hibernate lo vuelve a cambiar (`alter table`) en cada arranque. Los rellenos van en `src/main/resources/db/migracion-<versión>.sql`, que se ejecuta a mano después del primer arranque y debe poder repetirse.

**Versión nueva**: sube el PATCH en `pom.xml`; en `README.md`, actualiza la versión, el número de tests y lo que cambie.

## Tropiezos conocidos

- Dos `record` anidados con el mismo nombre se pisan en el OpenAPI y el frontend recibe tipos equivocados. El nombre simple tiene que ser único: por eso son `LineaFactura` y `LineaDevolucion`, y no `Linea` a secas.
- Si un controlador recibe una dependencia nueva, su `@WebMvcTest` no arranca hasta añadirle el `@MockitoBean`.
- Un componente con dos constructores necesita `@Autowired` en el que usa Spring.
- Un `@SpringBootTest` que crea datos hace su propio restaurante con un código aleatorio y lo borra al acabar, primero lo que depende de otras tablas. Copia el patrón de `VerifactuIntegracionTest`.
- Una entidad nueva hay que añadirla a la limpieza de los tests de integración que la generen; si no, falla el borrado por la clave foránea.

## Secretos

- `env.properties` tiene contraseñas y claves. No lo imprimas, no lo subas y no copies sus valores a tests, documentación o Postman. Si necesitas uno, lee solo esa clave sin mostrarla.
- El certificado de la AEAT y su contraseña, igual. `verifactu_productor_*` son datos legales del usuario: los rellena él, no se inventan.

## Forma de trabajar

- Nombres, comentarios, mensajes y commits en **español**. Los comentarios explican el porqué.
- Commit directo a `master`, **sin ramas ni pull requests**, y solo cuando el usuario lo pida. Mensajes como `feat: ... (1.0.8)`.
- No toques los procesos del usuario (8080, 5173, 5174) ni borres datos que no hayas creado tú.
- Las correcciones del usuario se apuntan en `tasks/lessons.md`. Léelo al empezar.

## Diferencias con `claude.md`

`claude.md` tiene las reglas del usuario y manda sobre esta guía. En estos puntos el proyecto no las sigue hoy; no migres nada por tu cuenta, pregunta antes:

| `claude.md` | Proyecto |
|---|---|
| Paquete y `groupId` `pl.piomin.services` | `com.costasruben.ovellanegra` y `com.restaurante` |
| Artefacto con el nombre de la carpeta | `restaurante-app` |
| Sin Lombok | Lo usan muchas clases antiguas. El código nuevo no lo añade |
| CircleCI y Docker Compose | No existen |
