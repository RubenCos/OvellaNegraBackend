# 🍽️ Sistema Integral de Gestión de Restaurante

**Backend SaaS multi-restaurante (REST + WebSocket) en Spring Boot que orquesta todo el ciclo de un restaurante:** carta digital para el cliente, comandas en tiempo real a cocina y barra, cobro, cierre de caja y backoffice de administración.

[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](#)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0-brightgreen?logo=springboot)](#)
[![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)](#)
[![WebSocket](https://img.shields.io/badge/WebSocket-STOMP%2FSockJS-blue)](#)
[![Tests](https://img.shields.io/badge/tests-519-success)](#testing)
[![Version](https://img.shields.io/badge/version-1.0.29-informational)](#)

---

## ¿Qué es esto?

Un sistema de gestión de restaurante de extremo a extremo, pensado para un servicio real: el cliente pide desde la mesa escaneando un QR, cocina y barra ven las comandas entrar en directo, el camarero sabe qué mesa está lista para cobrar, y al cerrar el turno la caja cuadra sola.

No es un CRUD de ejemplo: modela problemas reales de un servicio de sala — mesas que acumulan varias rondas de pedidos, medias raciones con su propio precio, raciones limitadas que se agotan a mitad de servicio, cobro parcial de una mesa compartida, descuadres de caja al cierre — y los resuelve con reglas de negocio explícitas en la capa de servicio, no en el frontend.

El repositorio contiene el **backend** (Spring Boot). El **frontend** —backoffice de administración y carta digital del cliente— es una SPA en JavaScript puro (sin build step, sin framework) que consume esta API vía REST y WebSocket.

## Funcionalidades

**📱 Carta digital (cliente, por mesa vía QR)**
- Nombre, logo y diseño del local (`GET /api/public/{slug}/marca`): tema, colores, letra, portada y contacto. Fotos y sugerencias del día (`sugerencia` en el plato: sale destacado sin dejar su categoría).
- **Pedir desde la mesa**, si el dueño lo activa (`PATCH /api/config/pedidos`). Desde el móvil no se paga.
  - `POST /api/public/{slug}/mesa/{codigo}/pedidos` deja el pedido pendiente. No va a cocina ni a la cuenta hasta que un camarero lo acepta en el TPV (`POST /api/pedidos/{id}/aceptar {quitar}`) o lo rechaza con un motivo.
  - Con la clave que recibe, el móvil consulta cómo va su pedido y solo el suyo. Como mucho hay 3 pendientes por mesa, y caducan a los 45 minutos.
- Navegación por categorías, alérgenos visibles por plato, ración entera o media con precio propio.
- Pedido directo desde el móvil, sin app ni registro — la mesa identifica la sesión.
- Seguimiento en vivo de "mis pedidos" (estado por línea: pendiente → en preparación → lista).

**🔥 Cocina y barra (tiempo real)**
- Tablero por responsable (cocina/barra): cada plato se enruta solo a quien lo prepara.
- Cambios de estado empujados por WebSocket (STOMP sobre SockJS) — sin polling.
- El estado de la comanda se deriva automáticamente del estado de sus líneas.
- **Pantalla tipo KDS**: el ticket se empieza (los platos pasan a preparando), cada plato se tacha como listo y el ticket se despacha. Lo despachado y aún no servido se puede recuperar. Estados en bloque con `POST /api/comandas/{id}/lineas/estado` (`{lineaIds, estado}`): solo se avanza (pendiente → preparando → lista) y lo único que vuelve atrás es recuperar lo no servido.
- **Cursos y marchar**: cada plato de cocina va de 1º, 2º o postre (por defecto según su categoría, o el que elija el camarero). Del envío sale ya el primer curso; lo posterior queda **en espera** hasta `POST /api/comandas/{id}/marchar?curso=SEGUNDO`. `marcharTodo: true` en el envío lo saca todo a la vez. La barra no tiene cursos y sale siempre. Cada línea lleva `horaMarcha`, de la que cuenta el temporizador de cocina.
- El inventario se descuenta plato a plato al despacharse, una sola vez aunque se recupere.

**🧑‍🍳 Camarero y mesas**
- Mapa de mesas con estado (libre / ocupada / esperando cobro) y posición editable.
- Entrega de líneas por responsable, independiente entre cocina y barra: «Servido» (`PATCH /api/comandas/{id}/entregar?responsable=COCINA`) marca solo lo que está listo.
- **Extras y opciones** (`/api/opciones`, los cambia ADMIN): grupos con mínimo, máximo y suplemento, propios de un plato (`grupoIds`) o para todos. Al pedir, cada línea manda `opcionIds`; el precio lo calcula el servidor y la línea guarda una copia, así que cambiar la carta no altera lo pedido.
- **Alergias** de quien come cada plato (`alergias` en la línea): cocina las ve destacadas.
- **Menú del día** (`/api/menus`): un precio y, de cada parte (primero, segundo, postre, bebida), los platos a elegir, con suplemento si lo llevan. En la cuenta es una línea; a cocina van sus platos, cada uno en su curso y a 0 €. Se anula, se invita y se cobra entero.
  - Con `dias` sale solo esos días de la semana. Sin ellos se enciende y se apaga a mano.
  - Un plato `soloMenu` no tiene precio ni se pide suelto: solo se elige dentro de un menú.
- **Preparar el día** (dueño o encargado). A las 6:00 `JornadaService` deja la carta lista: vuelven las raciones habituales (`PATCH /api/carta/{id}/raciones-habituales`), se quitan las sugerencias de «solo hoy» (`PATCH /api/carta/{id}/sugerencia?activa&soloHoy`) y sale el menú que toca. Lo demás, también lo agotado sin raciones habituales, se queda como esté. Si el servidor estaba apagado a esa hora, se hace al arrancar.
- Anulación de platos sin cobrar (`POST /api/comandas/{id}/lineas/{lineaId}/anular`, `{cantidad, motivo}`): lo que cocina aún no ha empezado lo anula cualquiera; lo que ya está en preparación o listo, solo encargado o admin y con motivo. Devuelve las raciones a la carta, queda registrado quién, qué y por qué, y si la mesa se queda vacía vuelve a estar libre. No deja la cuenta por debajo de lo ya cobrado.

**💳 Cobro y caja**
- **Los precios llevan el IVA incluido** (10 %): el total es la suma de los platos y la base sale de él.
- Generación de ticket por mesa, pago total o por platos (efectivo, tarjeta o Bizum) y reimpresión de recibos. El pago que completa la cuenta se lleva los platos que ningún otro cubría. Pedir, sacar la cuenta, cobrar y anular bloquean la fila de la mesa durante la transacción: dos TPV sobre la misma mesa a la vez se ponen en cola en vez de chocar o duplicar el ticket.
- **Descuentos e invitaciones** (encargado o admin): `POST /api/cobro/mesas/{numero}/descuento {porcentaje, lineaId?, cantidad?, motivo?}` rebaja una línea, unas unidades o toda la mesa. El 100 % es una invitación y el 0 % quita el descuento. No toca lo ya pagado. Si lo que queda está todo invitado, `POST /api/cobro/mesas/{numero}/cerrar {numeroTicket?}` libera la mesa: sin factura si no se cobró nada, o con la de lo cobrado.
- **Venta rápida de barra**: cada TPV tiene su mesa reservada (`POST /api/mesas/barra`, número 9001 en adelante), fuera del plano. Se pide y se cobra de una vez, sin cursos. Al cobrar, lo de barra se da por servido y lo de cocina sigue en su pantalla (`porRecoger`) hasta que se recoge. Los platos con `accesoDirecto` salen los primeros.
- **Cobrar con platos por salir**: con `sigueEnCocina` en `POST /api/cobro/pagar`, la mesa queda libre y lo que falta sigue en las pantallas (`porRecoger`) hasta servirse; lo que esperaba curso sale ya. Sin él se da por servido. En los dos casos el inventario se descuenta al cobrar, una sola vez. `TicketDto.pantallas` dice qué estaciones tienen pantalla, para saber cuándo preguntar.
- **Aviso al cerrar caja**: `GET /api/caja/hoy` trae en `sinConexion` los otros TPV que han perdido la conexión, porque pueden tener cobros sin subir. Salir con normalidad no cuenta.
- Informe X en vivo: totales por método, lo descontado, IVA por tipo (base y cuota), ventas por empleado, mesas aún abiertas y número del próximo Z.
- Entradas y salidas de efectivo que no son cobros (proveedor, propinas, cambio), con concepto y quién las anotó; no se editan ni se borran.
- Cierre Z numerado por restaurante e inmutable: guarda una instantánea del informe, así que un cobro posterior no lo cambia. Efectivo contado directo o por billetes y monedas; descuadre = contado − (fondo + efectivo cobrado + entradas − salidas).
- **Facturas Verifactu**: cada ticket cobrado entero genera su registro de alta encadenado y se envía a la AEAT; la factura lleva el NIF del emisor y el QR de cotejo. Ver [Verifactu y devoluciones](#verifactu-y-devoluciones).
- **Factura completa** con los datos del cliente, español o extranjero: al cobrar, o después canjeando la simplificada.
- **Devoluciones**: el encargado devuelve una factura entera o por líneas; se emite una rectificativa y el dinero sale de la caja. También corrige los datos del cliente y anula lo que no existió.
- Arqueo ciego opcional: quien cierra en el TPV cuenta sin ver cuánto debería haber. Con mesas abiertas, el cierre pide confirmación (`409` con la lista) y el Z deja constancia de quién lo forzó.

**🍽️ Backoffice de administración**
- Gestión de carta (dueño y encargado; borrar, solo el dueño): alta/edición de platos, disponibilidad, raciones disponibles hoy, alérgenos, fotos.
- Dashboard con pulso del servicio en vivo (mesas, comandas activas, cobros pendientes).
- **Módulo de inventariado contratable por restaurante**: control de stock de ingredientes, recetas (relación plato↔ingrediente) y descuento automático de stock al despachar cada plato. Lo activa o desactiva la plataforma según lo contratado (`PATCH /api/plataforma/restaurantes/{id}/modulos`); si no lo tiene, sus endpoints responden 403 y no se descuenta stock.

**🏢 Multi-restaurante (SaaS)**
- Varios restaurantes comparten instancia y base de datos sin ver datos ni comandas de los demás.
- Alta de restaurantes por la plataforma; cada uno con su código + PIN, su slug público para el QR y sus módulos.

## Arquitectura

```mermaid
flowchart LR
    subgraph Cliente["📱 Cliente (por mesa)"]
        C1["Carta digital"]
    end
    subgraph Sala["🍽️ Sala"]
        S1["Cocina"]
        S2["Barra"]
        S3["Camarero"]
    end
    subgraph Admin["🖥️ Backoffice"]
        A1["Carta / Dashboard"]
        A2["Inventario · opcional"]
        A3["Cobros / Caja"]
    end

    C1 -- "REST: crear pedido" --> API
    API -- "WebSocket: STOMP/topic" --> S1
    API -- "WebSocket: STOMP/topic" --> S2
    S1 & S2 & S3 -- "REST: cambiar estado" --> API
    A1 & A2 & A3 -- REST --> API

    API["⚙️ Spring Boot API"] --> DB[("MySQL")]

    style API fill:#3b7a57,color:#fff
    style DB fill:#4479A1,color:#fff
```

Un único backend Spring Boot expone REST para todas las operaciones y un canal WebSocket (`/ws`, tópicos bajo `/topic`) para empujar los cambios de comanda a cocina, barra y al propio cliente en tiempo real, sin que nadie tenga que refrescar la página.

## Multi-tenant

Cada restaurante es un *tenant*. Todas las tablas de negocio llevan `restaurante_id` marcado con `@TenantId` de Hibernate 7: Hibernate rellena la columna al insertar y **filtra automáticamente todas las consultas** (JPQL, derivadas y `findById`), así que ningún repositorio o servicio puede olvidarse de filtrar.

| Quién | Cómo se identifica el restaurante | Rutas |
|---|---|---|
| Personal (backoffice, TPV, cocina, barra) | Claim `rid` del JWT (ver *Empleados y dispositivos*) | `/api/**` |
| Cliente en mesa (QR, sin login) | Slug en la URL y, para pedir, el código de su mesa | `/api/public/{slug}/marca`, `/carta`, `/menus`, `/opciones`, `/mesa/{codigo}`, `/mesa/{codigo}/pedidos`, `/pedidos/{clave}` |
| Plataforma (operador del SaaS) | Token `PLATAFORMA` (sin restaurante) | `/api/plataforma/**` (ver *Plataforma*) |
| Dueño de varios locales, antes de elegir uno | Token `PROPIETARIO` (sin restaurante) | `/api/propietario/**` (ver *Varios establecimientos*) |

**WebSocket** (`/ws`, STOMP sobre SockJS): los tópicos llevan el id del restaurante.

| Tópico | Qué se publica | Quién puede suscribirse |
|---|---|---|
| `/topic/{rid}/cocina` | Cada alta o cambio de comanda | Solo personal (CONNECT con `Authorization: Bearer <jwt>`) |
| `/topic/{rid}/mesa/{mesaId}` | Estado de los pedidos de esa mesa | Solo personal |
| `/topic/{rid}/carta` | `{platoId, disponible, racionesDisponibles}` al cambiar raciones o disponibilidad. Sin `platoId` ha cambiado algo más y hay que volver a pedir la carta | Personal y cliente (CONNECT con cabecera `restaurante: <slug>`) |
| `/topic/{rid}/pedidos` | Un pedido hecho desde un móvil, al llegar y al atenderlo | Solo personal |
| `/topic/{rid}/sala` | `{id, numero, zonaId, estado}` cada vez que una mesa se ocupa, pide la cuenta o se libera | Solo personal |

Los avisos salen después del commit de la transacción: quien los recibe y recarga ya ve los datos nuevos, y si algo falla no se avisa de nada. Un `ChannelInterceptor` rechaza suscripciones a otro restaurante, impide que una sesión pública escuche `/cocina` o `/sala` o envíe mensajes, y fija el tenant en el hilo que procesa cada mensaje.

**Configuración** (`env.properties` o variables de entorno):
- `plataforma_usuario` / `plataforma_password_hash`: usuario y bcrypt de la contraseña del operador del SaaS (vacíos = panel de plataforma deshabilitado).
- `restaurante_codigo` / `restaurante_pin_hash`: solo se usan en el primer arranque para crear el restaurante inicial (`ovella-negra`).

**Migrar una BD con datos de la 1.0.0**: arrancar la 1.0.1 una vez y ejecutar [`db/migracion-multitenant.sql`](src/main/resources/db/migracion-multitenant.sql), que asigna las filas existentes al restaurante inicial y elimina los índices únicos antiguos.

**Migrar a la 1.0.2**: arrancar una vez y ejecutar [`db/migracion-1.0.2.sql`](src/main/resources/db/migracion-1.0.2.sql), que crea la zona "Sala" de cada restaurante y le asigna las mesas existentes.

**Migrar a la 1.0.3**: arrancar una vez y ejecutar [`db/migracion-1.0.3.sql`](src/main/resources/db/migracion-1.0.3.sql), que rellena la fecha de alta de los restaurantes existentes. La clave `plataforma_api_key` deja de usarse: hay que sustituirla por `plataforma_usuario` y `plataforma_password_hash`.

**Migrar a la 1.0.4**: arrancar una vez y ejecutar [`db/migracion-1.0.4.sql`](src/main/resources/db/migracion-1.0.4.sql), que numera los cierres de caja anteriores (Z 1, 2, 3... por restaurante) y rellena su efectivo esperado.

## Empleados y dispositivos

El acceso tiene tres niveles, cada uno con su tipo de JWT (claim `typ`):

| Token | Cómo se obtiene | Para qué sirve |
|---|---|---|
| `ADMIN` | `POST /api/auth/login` con código + PIN del restaurante | Backoffice: todo, incluida la gestión de empleados, dispositivos y zonas |
| `DISPOSITIVO` (1 año) | `POST /api/auth/dispositivo` con código + PIN del restaurante, nombre y tipo (`TPV`, `COCINA`, `BARRA`) | Solo listar quién puede entrar (`GET /api/dispositivo/empleados`) y validar el PIN |
| `EMPLEADO` (12 h) | `POST /api/auth/empleado` con `empleadoId` + PIN de 4 cifras, enviando el token del dispositivo | El trabajo del día; lleva el rol (`CAMARERO`, `ENCARGADO`, `BARRA`, `COCINA`) |

- Cada dispositivo recibe una serie propia (`TPV1`, `COC1`...) que numera los tickets que cobra.
- Los tokens de dispositivo y de empleado llevan el claim `estacion` (`TPV`, `COCINA`, `BARRA`): el TPV abre la sala o la pantalla de cocina según el dispositivo.
- Tras 3 PIN erróneos seguidos el empleado queda bloqueado 30 s (`423`).
- **PIN del restaurante** (`IntentosPin`): desde el quinto fallo seguido hay que esperar 1 minuto, el doble con cada fallo más y como mucho 1 hora (`423`). Cuenta igual en el backoffice, al registrar un dispositivo y al cambiar el PIN. Acertar, 24 h sin fallos o un PIN nuevo desde la plataforma lo ponen a cero. Los dispositivos registrados y las sesiones abiertas siguen trabajando.
- Cerrar caja (`POST /api/caja/cierre`) y anotar entradas o salidas de efectivo (`POST /api/caja/movimientos`) exige `ADMIN` o `ENCARGADO`. El arqueo ciego lo activa solo el dueño (`PATCH /api/config/caja`).
- Cada pago guarda quién lo cobró y desde qué dispositivo; el cierre de caja firma con el empleado si no se indica responsable.
- Los tokens antiguos sin `typ` siguen valiendo como `ADMIN`. El WebSocket no admite tokens de dispositivo sin empleado.
- Gestión (ADMIN): `GET/POST/PATCH /api/empleados`, `PATCH /api/empleados/{id}/pin`, `GET /api/dispositivos`, `PATCH /api/dispositivos/{id}?activo=false`.

## Varios establecimientos

Un **dueño** (`propietarios`) entra con un solo código en todos sus restaurantes y ve sus cifras juntas. Cada restaurante sigue siendo un *tenant* aparte, con su NIF, su carta, su caja y su cocina: nada se mezcla.

- `POST /api/auth/login` admite también el código y el PIN del dueño (`propietario: true`). Ese token solo vale para `/api/propietario/**`. Quien entra con el código de un local va directo al suyo y no sabe de los demás.
- `POST /api/auth/dispositivo` con las credenciales del dueño: si tiene varios locales y no manda `restauranteId`, `409 {"codigo":"ELIGE_LOCAL","locales":[{id, nombre}]}`.

| Endpoint | Qué hace |
|---|---|
| `GET /api/propietario` | Sus establecimientos, con las mesas abiertas de cada uno |
| `POST /api/propietario/locales/{id}/entrar` | Un token `ADMIN` de ese local, como el de `/api/auth/login` |
| `GET /api/propietario/ventas?desde&hasta` | Ventas por días, cobrado por forma de pago y cierres: la suma, cada local y, si hay varios, cada NIF |
| `GET /api/propietario/facturas?dia` | Las facturas de un día, cada una con su local |
| `GET /api/propietario/facturas.csv?desde&hasta` | El CSV de la gestoría de todos, con dos columnas delante: establecimiento y NIF del emisor |
| `PATCH /api/propietario/pin {actual, nuevo}` | Cambia su PIN (6 caracteres como mínimo) |

### Carta común

Un local puede seguir la **carta**, los **precios** y el **diseño** de otro del mismo dueño, el modelo (`PUT /api/propietario/locales/{id}/modelo`). Lo que se cambia en el modelo llega solo a los que le siguen; nunca al revés, y sin cadenas.

| Llega del modelo | Es siempre de cada local |
|---|---|
| Platos con su foto, descripción, categoría, alérgenos y extras; secciones de la carta | Agotado, raciones, sugerencias, menús del día y platos de la categoría Sugerencias |
| Precios y suplementos, si los sigue | Inventario y recetas |
| Tema, colores, letra, logo y portada | Nombre, textos, contacto, «La casa» y pie del ticket |

- Cada local tiene sus propias filas, enlazadas con las del modelo (`origen_id`): **vender en uno no descuenta nada en otro**.
- La primera vez los platos se emparejan por el nombre, sin mirar mayúsculas ni acentos. `GET .../modelo?modeloId=` enseña antes qué pasaría.
- En el local que sigue, un plato común (`comun: true`) solo admite cambiar lo suyo; lo demás de la petición no se tiene en cuenta. Además puede tener platos propios.
- Un plato borrado en el modelo se borra también en los demás, salvo que ya se haya vendido, esté en un menú o tenga receta: entonces solo queda como no disponible.
- Al dejar de seguir, o si cambia de dueño, se queda con la carta que tenía.
- Si un local no se puede igualar en el momento, se reintenta cada 10 minutos.

Un local suspendido sale en la lista, pero no se abre ni suma. Al dar de baja al dueño o quitarle un local, sus sesiones dejan de valer (`401 {"codigo":"ACCESO_RETIRADO"}`); el local sigue con su propio código.

## Zonas y plano de mesas

- `GET /api/zonas` devuelve cada zona con sus mesas (número, plazas, `forma` `REDONDA`/`RECTANGULAR`, `girada`, `posX`/`posY` en % del lienzo).
- `PUT /api/zonas/{id}/mesas` guarda el plano entero de una zona en una transacción: crea las mesas sin id, actualiza las demás y quita las que faltan. Una mesa con pedidos o tickets no se quita (`409`).
- **Cambiar de mesa**: `POST /api/mesas/{id}/mover {destinoId, juntar?}` pasa toda la cuenta a otra mesa, con lo que está en cocina y lo ya pagado. Si el destino está ocupado hace falta `juntar`, y queda una sola cuenta. No se puede con la barra, con un pedido del móvil sin atender ni si las dos mesas tienen cobros a medias.
- El número de mesa es único en todo el restaurante, porque el cobro y la carta QR buscan las mesas por número.
- `PUT /api/zonas/{id}/fondo {url}` pone una imagen del local debajo de las mesas (subida antes a `POST /api/media/planos`).
- Crear una mesa suelta, moverla o cambiarle el estado a mano (`POST /api/mesas`, `PATCH /api/mesas/{id}/posicion` y `/estado`) es solo de ADMIN. En la sala el estado lo llevan las comandas y el cobro.
- **QR de las mesas** (ADMIN): `GET /api/mesas/qr` da el código al azar de cada mesa, y su carta se abre en `/c/{slug}/m/{codigo}`. `POST /api/mesas/{id}/qr` lo cambia y el impreso deja de valer.
- Al dar de alta un restaurante se crea la zona "Sala".

## Imagen del restaurante

- `GET /api/config/marca` devuelve nombre, logo, color y `diseno`, también a un dispositivo sin nadie dentro. `PATCH` los cambia (ADMIN); sin `diseno` o sin `carta` se queda lo que hay. El informe X y el Z llevan el nombre, la razón social y el NIF de ese momento.
- `carta` es lo que la hace de cada local: sus `secciones` (nombre, línea debajo, cómo se enseñan y sus platos, en orden; hasta 20), cómo llama a las sugerencias y «La casa» (historia, firma, foto, horario y dirección). Null en quien usa las de siempre; se vacía con `"carta": {}`. Solo cambia lo que ve el cliente: el TPV y cocina siguen con la categoría del plato. Un plato puede llevar además el sello `deLaCasa`, su `historia` y su `maridaje`.
- `diseno` lleva el tema de la carta (`CLASICO`, `TABERNA`, `NOCHE`, `MARINO`, `MERCADO`, `ELEGANTE`), el color de fondo, la letra, la portada, cómo se ven los platos (`LISTA`, `TARJETAS`, `COMPACTA`), la bienvenida, teléfono, web e Instagram, el texto de los carteles de las mesas y el pie del ticket. Lo que va vacío es «lo del tema»: aquí solo se guarda lo elegido, y cómo es cada tema está en el frontend. La web solo puede ser `http(s)` y de Instagram se guarda el usuario, porque acaban en un enlace público.
- `POST /api/media/{tipo}` (`platos`, `ingredientes`, `logos`, `planos`, `portadas`) acepta solo JPG, PNG y WebP, comprobado por el contenido y no por la extensión: los ficheros se sirven en abierto y un SVG puede llevar código. Cada subida tiene un nombre único. El logo, la portada y los planos tienen que ser imágenes subidas por el propio restaurante.

## Modo sin conexión

El TPV puede seguir tomando comandas y cobrando sin internet y enviar su cola al recuperarla:

- **Idempotencia**: cualquier `POST` con cabecera `Idempotency-Key` se procesa una sola vez. Un reintento con la misma clave recibe la respuesta guardada (con `Idempotent-Replay: true`); si aún se está procesando, `409`; si la clave se usó en otra ruta, `422`. Las respuestas de error no se guardan, para poder reintentar.
- **Clave de cada línea**: el TPV pone una `clave` única a cada línea al apuntarla. Con ella cocina y sala hablan de un plato que el servidor aún no conoce. La de un menú termina en `#1`, `#2`... y la de sus platos, además, en su parte (`#1.PRIMERO`).
- **Avances**: `POST /api/comandas/avances {hora, cambios: [{clave o lineaId, accion, cantidad?, motivo?}]}` aplica lo hecho sin conexión: `EMPEZAR`, `LISTA`, `RECUPERAR`, `MARCHAR`, `SERVIR` y `ANULAR`. Ya ha pasado, así que lo que no se pueda aplicar se salta en vez de fallar. Solo se rechaza anular sin permiso o sin motivo algo ya empezado.
- **Lo ya pagado**: `GET /api/cobro/abiertos` da lo que lleva pagado cada mesa a medio cobrar, para poder terminar de cobrarla sin conexión desde cualquier TPV.
- **Red del local**: sin internet los equipos se hablan entre ellos a través de un TPV que hace de puente; los mensajes no pasan por aquí. `GET /api/dispositivo/red` (con el token del dispositivo) da la clave con la que cifran, propia de cada restaurante, y dónde está el puente. El encargado lo pone o lo quita desde un TPV con `PUT /api/red/puente {activo, direcciones}`, y el puente dice sus direcciones al arrancar con `PUT /api/dispositivo/red`. Dar de baja un dispositivo cambia la clave. Cada cambio avisa por `/topic/{rid}/red`, sin la clave.
- **Comandas atrasadas**: con `creadaSinConexion: true` (y `fechaHoraCliente`) la comanda no se recorta ni se rechaza por falta de raciones, porque la comida ya salió; las raciones quedan a 0 y se avisa. `cursosEnEspera` dice qué cursos seguían sin marchar. Desde la carta pública el flag se ignora.
- **Numeración**: al cobrar un ticket entero recibe serie y número (`TPV1-000141`). Cada dispositivo tiene su serie, así que dos TPV sin conexión nunca repiten número. Un cobro hecho sin conexión manda en `numeroTicket` el número que usó; si ya existe, `409`. Para saber por dónde va, `POST /api/auth/empleado` devuelve `ultimoTicket`, el último número de la serie del dispositivo.
- **Cobros atrasados**: el pago lleva `fechaHoraCliente`, la hora en que se cobró en el TPV. Solo se acepta desde un dispositivo y nunca en el futuro. El recibo y el registro de la caja enseñan esa hora con `sinConexion: true`, pero la caja cuenta el pago por la hora en que llegó: un cobro que se sube después de un Z entra en la caja abierta en vez de perderse.
- **App Tauri**: el TPV instalable llama al backend desde `http://tauri.localhost`, que ya va en el valor por defecto de `cors.allowed-origins` (REST y WebSocket). El CORS lo aplica Spring Security antes de autenticar, así que también los 401 y 403 llevan sus cabeceras: si no, la app de otro origen no podría leerlos y un token caducado le parecería un fallo de red. Se exponen `Idempotent-Replay` y `Retry-After`.

## Verifactu y devoluciones

Sistema **VERI\*FACTU** (RD 1007/2023, Orden HAC/1177/2024): cada factura se registra y se envía a la AEAT.

- **Datos fiscales**: sin NIF el restaurante cobra igual, pero sus facturas no generan registros. El TPV los lee de `GET /api/config/fiscal` junto con `urlQr`, el servicio de cotejo de la AEAT con el que monta el QR, también sin conexión.
- **Registro de alta**: al cobrar un ticket entero se genera su `RegistroAlta` (F2, factura simplificada), con la huella SHA-256 del documento de la AEAT encadenada a la del registro anterior. Una sola cadena por restaurante, en el servidor. Un ticket cobrado sin conexión entra en la cadena al subir, con su día de expedición real (el del QR impreso). Numerar y encadenar bloquean la fila del restaurante, y el último eslabón se lee con bloqueo: dos cobros a la vez no bifurcan la cadena. Los registros nunca se borran.
- **Envío**: cada 30 s se mandan los registros pendientes de cada restaurante (hasta 1000 por envío, respetando el `TiempoEsperaEnvio` de la respuesta) al servicio SOAP `RegFactuSistemaFacturacion`, con TLS mutuo y el certificado del SaaS, que presenta en nombre de cada restaurante por apoderamiento o colaboración social. Cada registro queda `ACEPTADO` (con el CSV), `ACEPTADO_CON_ERRORES` o `RECHAZADO` (con el código de la AEAT). Si la AEAT no responde o rechaza el envío entero, siguen `PENDIENTE` y se reintenta. Sin `verifactu.url` no se envía nada.
- **Devoluciones**: `POST /api/cobro/tickets/{id}/devolucion {metodoPago, lineas?, motivo?}` (encargado o admin) devuelve todo lo que quede o solo esas unidades. Emite una **rectificativa por diferencias** con importes negativos, en una serie propia: R5 (`TPV1R-000001`) si la factura es simplificada y R1 (`TPV1FR-000001`), a nombre del cliente, si es completa. El pago negativo lo resta la caja. Devolver más de lo que queda da 400. Las facturas del día están en `GET /api/cobro/tickets?dia=` y cada una, con lo devuelto y sus rectificativas, en `GET /api/cobro/tickets/{id}`.
- **Factura completa**: lleva los datos del cliente (`{tipoId, identificacion, pais?, nombre, domicilio}`) y serie propia (`TPV1F-000001`), que numera siempre el servidor.
  - Al cobrar, con `cliente` en el pago que liquida la cuenta (`POST /api/cobro/pagar`): sale una **F1**. Por encima de 3.000 € es obligatorio, porque la ley no admite una simplificada; la excepción es un cobro ya hecho sin conexión.
  - Después, `POST /api/cobro/tickets/{id}/completa {cliente}` canjea la simplificada por una **F3** que la sustituye. La hace cualquiera que cobre y la caja no cambia.
  - `GET /api/cobro/clientes?nif=` devuelve los datos de su última factura, para no volver a teclearlos.
  - `tipoId`: `NIF`, `NIF_IVA` (UE), `PASAPORTE`, `DOCUMENTO` o `NO_CENSADO` (NIF español correcto que la AEAT no tiene en su censo).
- **Corregir y anular** (encargado o admin), solo con la factura en vigor y sin devoluciones:
  - `POST /api/cobro/tickets/{id}/cliente {cliente}` anula una completa con los datos del cliente mal y emite otra. No mueve dinero.
  - `POST /api/cobro/tickets/repetido {mesaNumero, importe, total?, metodoPago, numeroTicket, fechaHoraCliente?}` es para una mesa cobrada dos veces, una sin conexión: registra la factura que ese TPV ya imprimió y la anula en el momento. La serie no deja huecos y la caja no cambia.
  - `POST /api/cobro/tickets/{id}/anular {motivo, metodoPago}` anula la factura de algo que no existió. Si es la que se cobró, el dinero sale de la caja; si es una F3, vuelve a valer la simplificada.
- **Registros rechazados**: `POST /api/plataforma/restaurantes/{id}/verifactu/{registroId}/reenviar {noCensado}` emite otro registro de la misma factura con los datos fiscales de ahora (`Subsanacion`, y `RechazoPrevio` o `SinRegistroPrevio` según lo que la AEAT tenga de ella). El rechazado no se toca.

Configuración (`env.properties`, nunca en el repositorio):

| Propiedad | Para qué |
|---|---|
| `verifactu_url` | Servicio SOAP. Pruebas: `https://prewww1.aeat.es/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP` |
| `verifactu_url_qr` | Cotejo del QR (por defecto el de pruebas, `https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR`) |
| `verifactu_certificado_ruta` / `verifactu_certificado_contrasena` | Certificado cualificado del SaaS (PKCS12) |
| `verifactu_productor_nif` / `verifactu_productor_nombre` | Productor del sistema informático, en cada registro |

Pendiente: la declaración responsable del productor y el envío real con el certificado. Al actualizar desde 1.0.7, `src/main/resources/db/migracion-1.0.8.sql` rellena los tickets que ya existían, y desde 1.0.8, `migracion-1.0.9.sql` los registros. La 1.0.12 lleva `migracion-1.0.12.sql`, que asegura el cambio de tipo de `platos.categoria`. La 1.0.10 no lleva script, pero los precios pasan a leerse con el IVA dentro: hay que revisarlos en la carta y actualizar a la vez el backend y los TPV, sin mesas abiertas ni cobros por subir.

## OpenAPI

El contrato del API está en `/v3/api-docs` y Swagger UI en `/swagger-ui/index.html` (públicos). El frontend genera sus tipos a partir de ahí.

## Plataforma

El operador del SaaS entra con `POST /api/plataforma/login {usuario, password}` y recibe un token `PLATAFORMA` (8 h, sin restaurante). Tras 5 contraseñas erróneas el login se bloquea 5 minutos (`423`). Ese token solo vale para `/api/plataforma/**`, y ningún token de restaurante entra ahí.

| Endpoint | Qué hace |
|---|---|
| `POST /restaurantes` | Alta (crea también la zona "Sala"). Con `demo: true` nace con carta, zonas y mesas de ejemplo |
| `GET /restaurantes` | Listado con estado, módulos, dispositivos y empleados activos y última comanda |
| `GET /restaurantes/{id}` | Lo mismo más sus dispositivos y contactos |
| `PATCH /restaurantes/{id}/suspension {motivo}` / `DELETE` | Suspender / reactivar |
| `POST /restaurantes/{id}/pin {pin?}` | Pone el PIN que se mande o, sin él, uno de 6 cifras al azar; lo devuelve una sola vez |
| `GET` / `POST /propietarios {nombre, codigo, pin}` | Dueños de varios restaurantes. Su código no puede ser el de un restaurante |
| `PATCH /propietarios/{id} {nombre?, activo?}` / `POST /propietarios/{id}/pin {pin}` | Renombrar, dar de baja o reactivar / ponerle otro PIN |
| `PATCH /restaurantes/{id}/propietario {propietarioId}` | Quién es su dueño; con `null`, ninguno. No se mezclan demos y reales |
| `POST /restaurantes/{id}/acceso` | Un código para entrar en su backoffice (abajo) |
| `POST` / `PUT` / `DELETE /restaurantes/{id}/contactos` | Con quién hablar: nombre, cargo, teléfono, correo y notas. El restaurante no los ve |
| `PATCH /restaurantes/{id}/modulos {inventario}` | Módulos contratados (el restaurante solo puede consultarlos en `GET /api/config/modules`) |
| `PATCH /restaurantes/{id}/dispositivos/{did}?activo=false` | Revocar o reactivar un dispositivo |
| `PATCH /restaurantes/{id}/fiscal {nif, razonSocial, domicilio}` | Datos fiscales del emisor (NIF validado: DNI, NIE o CIF). También se pueden dar en el alta. Si otro local ya numera con ese NIF, este lleva un prefijo en sus facturas (`L7TPV1-000001`); con equipos ya registrados responde 400 hasta darlos de baja |
| `GET /restaurantes/{id}/verifactu` | Registros pendientes, aceptados y rechazados por la AEAT, los que hay que corregir y los últimos con su error |
| `POST /restaurantes/{id}/verifactu/{registroId}/reenviar {noCensado}` | Corrige un registro rechazado o aceptado con errores |

**Entrar a ayudar**: el código de `/acceso` vale una vez y 60 segundos. El backoffice lo cambia en `POST /api/auth/soporte {codigo}` por una sesión de `ADMIN` de una hora. Cada entrada se apunta antes de dar la sesión, y el dueño las ve en `GET /api/config/accesos`.

**Demo**: no admite NIF, ni en el alta ni después, así que nunca registra facturas en Verifactu. No se convierte en real: se da de alta otro.

El dueño cambia su PIN con `PATCH /api/config/pin {actual, nuevo}`.

**Suspender y revocar cortan al momento**, también los tokens ya emitidos: cada petición comprueba que el restaurante y el dispositivo del token siguen activos (caché de 30 s que se invalida al cambiarlos).
- Restaurante suspendido → `403 {"codigo":"RESTAURANTE_SUSPENDIDO"}`, la carta pública responde 404 y el WebSocket rechaza conexiones, suscripciones y envíos.
- Dispositivo revocado → sus empleados reciben `401 {"codigo":"DISPOSITIVO_REVOCADO"}` y el TPV debe volver a registrarse.
- Las suscripciones WebSocket ya abiertas siguen recibiendo hasta que el cliente reconecta.

## Stack técnico

| Capa | Tecnología |
|---|---|
| Lenguaje / runtime | Java 21 |
| Framework | Spring Boot 4 (Web, Data JPA, Security, WebSocket, Validation, Actuator) |
| Persistencia | MySQL + Hibernate |
| Auth | JWT (jjwt) — restaurante, dispositivo y empleado con PIN (bcrypt); claims `rid` (tenant) y `typ` (tipo de token) |
| Multi-tenancy | Hibernate `@TenantId` (discriminador por columna) |
| Tiempo real | STOMP sobre SockJS |
| Contrato del API | OpenAPI 3 (springdoc) |
| Build | Maven |
| Frontend | En diseño: React + TypeScript; TPV instalable con Tauri (Android y Windows) y que funciona sin conexión |
| Despliegue | Local (MySQL 8); pendiente de nuevo hosting |

## Informes y compras

**Informes** (`/api/informes`, solo ADMIN). Cuentan **facturas por el día de su expedición**, que es lo que se declara; la caja cuenta cobros por la hora en que llegan, así que un día suelto puede no coincidir.
- `GET /resumen`: hoy y el mismo día de la semana pasada, los últimos 7 días, los 5 platos más vendidos, las mesas abiertas y el último Z con su descuadre.
- `GET /ventas?desde=&hasta=`: base, IVA, total y número de ventas del periodo y de cada día. Como mucho, 400 días.
- `GET /facturas.csv?desde=&hasta=`: todas las facturas para la gestoría, con «;» y coma decimal para abrirlo en Excel. Salen también las anuladas y las canjeadas; la última columna dice cuáles cuentan.
- Una simplificada canjeada por una completa (F3) es una sola venta: suma la simplificada. Una anulada no suma, y una rectificativa resta.

**Compras** (ADMIN, con el módulo de inventario):
- `/api/proveedores`: contactos. Cada ingrediente puede llevar su `proveedorId`; al borrar el proveedor, se queda sin él.
- `POST /api/inventario/entradas {lineas: [{id, cantidad}]}`: repone varios ingredientes en una operación. Si uno falla, no entra ninguno.

## Diseño destacado: módulo opcional por restaurante

- El flag `inventarioHabilitado` vive en cada restaurante. Un `@ModelAttribute` en los controllers de inventario consulta `ModuloInventarioGuard` antes de cada endpoint y responde **403** si el restaurante no lo tiene contratado.
- El único acoplamiento con el flujo de comandas (`ComandaServiceImpl` → descuento de stock) comprueba el mismo flag, así que apagarlo nunca rompe cocina ni barra.
- El backoffice consulta `GET /api/config/modules` al arrancar y oculta la sección de Inventario si está apagada.
- Los datos de recetas no se pierden al desactivar el módulo: al reactivarlo, todo sigue donde estaba.

## Testing

519 tests entre unitarios (Mockito), slices `@WebMvcTest` para la capa REST y tests `@SpringBootTest` contra MySQL local. `TenantIsolationTest` comprueba de extremo a extremo que un restaurante no puede leer ni pedir sobre datos de otro, `StompTenantInterceptorTest` el aislamiento del WebSocket y `SeguridadIntegracionTest` los permisos por tipo de token, el bloqueo del PIN, el arqueo ciego, la numeración de los Z por restaurante, la anulación de platos por rol, la cuenta a partes iguales, cuatro TPV sacando la cuenta a la vez (un solo ticket), el circuito de cocina (cursos, empezar, despachar, servir y marchar), la idempotencia y la numeración de tickets, el cobro sin conexión reenviado, el CORS en los 401 y 403, `PlataformaIntegracionTest` que suspender o revocar corta los tokens ya emitidos, los contactos de cada restaurante, la demo sin NIF y el acceso de soporte de un solo uso, `PropietarioIntegracionTest` que el dueño de varios locales no abre ni suma uno ajeno, que su sesión se corta al quitárselo y que el total es la suma exacta de lo que ve cada local (con devoluciones, anuladas y canjes), `CartaComunIntegracionTest` que la carta de un local llega a los que le siguen y que vender en uno no descuenta raciones ni inventario en otro, `PrimerCobroALaVezIntegracionTest` que varios restaurantes cobrando en el mismo instante no se estorban, tampoco al estrenar su serie y su cadena de Verifactu, `VentasALaVezIntegracionTest` que seis TPV pidiendo, anulando y despachando lo mismo a la vez no pierden raciones ni inventario, `CobroEnServicioIntegracionTest` cobrar antes de que cocina acabe (lo que sigue allí, el inventario una sola vez) y la mesa cobrada en dos TPV, `SinConexionIntegracionTest` lo hecho durante un corte (cursos en espera, avances repetidos y tardíos, anulaciones y venta rápida), `JornadaIntegracionTest` lo que cambia solo cada mañana, los platos solo de menú y quién puede tocar la carta y el inventario, `CambioMesaIntegracionTest` mover y juntar mesas (con cobros a medias, dos cambios cruzados a la vez y otro restaurante) y `VerifactuIntegracionTest` el cobro con su registro, las devoluciones parcial y total con sus rectificativas y la caja, los descuentos y la mesa invitada, dos cobros a la vez formando una sola cadena, la factura completa, el canje, la corrección, las anulaciones y el reenvío de un rechazado contra el simulador, y que en los informes y en el CSV cada venta suma una sola vez. La huella se prueba con los ejemplos oficiales de la AEAT y el XML de los envíos se valida con sus XSD (`src/test/resources/verifactu`), también en `SimuladorAeat`, el servicio SOAP de pruebas con el que se prueba el envío: recuerda qué facturas tiene y rechaza las combinaciones que la AEAT no admite. Cobertura deliberada de casos positivos y negativos.

Requiere un MySQL local con la base `restaurante_db` y las credenciales en `env.properties`.

```bash
./mvnw test
```

## Estructura del proyecto

```
src/main/java/com/costasruben/…/
├── controller/     19 controllers REST + endpoints STOMP (comandas, carta, mesas, cobro, caja, inventario...)
├── service/        Lógica de negocio, con interfaz + impl por dominio
├── entities/        27 entidades JPA (Plato, Comanda, LineaComanda, Mesa, Inventario, PlatoIngrediente...)
├── dto/             DTOs de entrada/salida, desacoplados de las entidades
├── repository/      Spring Data JPA, con queries JOIN FETCH donde importa el rendimiento
├── security/         JWT + filtro de autenticación
├── tenant/          Contexto de tenant, resolver de Hibernate, filtro HTTP, interceptor STOMP, guard de módulos, seeder
├── config/          CORS, WebSocket, subida de ficheros
└── exception/       Manejo centralizado de errores

src/test/java/...    40 clases de test (unit + @WebMvcTest + @SpringBootTest)
```

## Autor

Desarrollado por **Rubén Costas** ([@RubenCos](https://github.com/RubenCos)) como proyecto propio de gestión de restaurante, de diseño a despliegue.
