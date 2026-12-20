# 🍽️ Sistema Integral de Gestión de Restaurante

**Backend SaaS multi-restaurante (REST + WebSocket) en Spring Boot que orquesta todo el ciclo de un restaurante:** carta digital para el cliente, comandas en tiempo real a cocina y barra, cobro, cierre de caja y backoffice de administración.

[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](#)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0-brightgreen?logo=springboot)](#)
[![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)](#)
[![WebSocket](https://img.shields.io/badge/WebSocket-STOMP%2FSockJS-blue)](#)
[![Tests](https://img.shields.io/badge/tests-137-success)](#testing)
[![Version](https://img.shields.io/badge/version-1.0.1-informational)](#)

---

## ¿Qué es esto?

Un sistema de gestión de restaurante de extremo a extremo, pensado para un servicio real: el cliente pide desde la mesa escaneando un QR, cocina y barra ven las comandas entrar en directo, el camarero sabe qué mesa está lista para cobrar, y al cerrar el turno la caja cuadra sola.

No es un CRUD de ejemplo: modela problemas reales de un servicio de sala — mesas que acumulan varias rondas de pedidos, medias raciones con su propio precio, raciones limitadas que se agotan a mitad de servicio, cobro parcial de una mesa compartida, descuadres de caja al cierre — y los resuelve con reglas de negocio explícitas en la capa de servicio, no en el frontend.

El repositorio contiene el **backend** (Spring Boot). El **frontend** —backoffice de administración y carta digital del cliente— es una SPA en JavaScript puro (sin build step, sin framework) que consume esta API vía REST y WebSocket.

## Funcionalidades

**📱 Carta digital (cliente, por mesa vía QR)**
- Navegación por categorías, alérgenos visibles por plato, ración entera o media con precio propio.
- Pedido directo desde el móvil, sin app ni registro — la mesa identifica la sesión.
- Seguimiento en vivo de "mis pedidos" (estado por línea: pendiente → en preparación → lista).

**🔥 Cocina y barra (tiempo real)**
- Tablero por responsable (cocina/barra): cada plato se enruta solo a quien lo prepara.
- Cambios de estado empujados por WebSocket (STOMP sobre SockJS) — sin polling.
- El estado de la comanda se deriva automáticamente del estado de sus líneas.

**🧑‍🍳 Camarero y mesas**
- Mapa de mesas con estado (libre / ocupada / esperando cobro) y posición editable.
- Entrega de líneas por responsable, independiente entre cocina y barra.

**💳 Cobro y caja**
- Generación de ticket por mesa, pago total o parcial por líneas, reimpresión de recibos.
- Informe de caja en vivo y cierre de turno con cálculo de descuadre; histórico de cierres.

**🍽️ Backoffice de administración**
- Gestión de carta: alta/edición de platos, disponibilidad, raciones disponibles hoy, alérgenos, fotos.
- Dashboard con pulso del servicio en vivo (mesas, comandas activas, cobros pendientes).
- **Módulo de inventariado contratable por restaurante**: control de stock de ingredientes, recetas (relación plato↔ingrediente) y descuento automático de stock al completar cada comanda. Cada restaurante lo activa o desactiva desde su configuración (`PATCH /api/config/modules`); si no lo tiene, sus endpoints responden 403 y no se descuenta stock.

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
| Personal (backoffice, cocina, barra) | Claim `rid` del JWT (login con código + PIN) | `/api/**` |
| Cliente en mesa (QR, sin login) | Slug en la URL | `/api/public/{slug}/carta`, `/mesas`, `/mesas/numero/{n}`, `/comandas`, `/comandas/mesa/{mesaId}` |
| Plataforma (alta de restaurantes) | Cabecera `X-Platform-Key` | `POST /api/plataforma/restaurantes` |

**WebSocket** (`/ws`, STOMP sobre SockJS): los tópicos llevan el id del restaurante.

| Tópico | Qué se publica | Quién puede suscribirse |
|---|---|---|
| `/topic/{rid}/cocina` | Cada alta o cambio de comanda | Solo personal (CONNECT con `Authorization: Bearer <jwt>`) |
| `/topic/{rid}/mesa/{mesaId}` | Estado de los pedidos de esa mesa | Personal y cliente (CONNECT con cabecera `restaurante: <slug>`) |
| `/topic/{rid}/carta` | `{platoId, disponible, racionesDisponibles}` al cambiar raciones o disponibilidad | Personal y cliente |

Un `ChannelInterceptor` rechaza suscripciones a otro restaurante, impide que una sesión pública escuche `/cocina` o envíe mensajes, y fija el tenant en el hilo que procesa cada mensaje.

**Configuración** (`env.properties` o variables de entorno):
- `plataforma_api_key`: clave para dar de alta restaurantes (vacía = alta deshabilitada).
- `restaurante_codigo` / `restaurante_pin_hash`: solo se usan en el primer arranque para crear el restaurante inicial (`ovella-negra`).

**Migrar una BD con datos de la 1.0.0**: arrancar la 1.0.1 una vez y ejecutar [`db/migracion-multitenant.sql`](src/main/resources/db/migracion-multitenant.sql), que asigna las filas existentes al restaurante inicial y elimina los índices únicos antiguos.

## Stack técnico

| Capa | Tecnología |
|---|---|
| Lenguaje / runtime | Java 21 |
| Framework | Spring Boot 4 (Web, Data JPA, Security, WebSocket, Validation, Actuator) |
| Persistencia | MySQL + Hibernate |
| Auth | JWT (jjwt) — login por restaurante con código + PIN (bcrypt); claim `rid` con el tenant |
| Multi-tenancy | Hibernate `@TenantId` (discriminador por columna) |
| Tiempo real | STOMP sobre SockJS |
| Build | Maven |
| Frontend | JavaScript ES modules nativo, sin framework ni build step — enrutador propio, WebSocket client, diseño responsive |
| Despliegue | Local (MySQL 8); pendiente de nuevo hosting |

## Diseño destacado: módulo opcional por restaurante

- El flag `inventarioHabilitado` vive en cada restaurante. Un `@ModelAttribute` en los controllers de inventario consulta `ModuloInventarioGuard` antes de cada endpoint y responde **403** si el restaurante no lo tiene contratado.
- El único acoplamiento con el flujo de comandas (`ComandaServiceImpl` → descuento de stock) comprueba el mismo flag, así que apagarlo nunca rompe cocina ni barra.
- El backoffice consulta `GET /api/config/modules` al arrancar y oculta la sección de Inventario si está apagada.
- Los datos de recetas no se pierden al desactivar el módulo: al reactivarlo, todo sigue donde estaba.

## Testing

137 tests entre unitarios (Mockito), slices `@WebMvcTest` para la capa REST y tests `@SpringBootTest` contra MySQL local. `TenantIsolationTest` comprueba de extremo a extremo que un restaurante no puede leer ni pedir sobre datos de otro, y `StompTenantInterceptorTest` el aislamiento del WebSocket. Cobertura deliberada de casos positivos y negativos.

Requiere un MySQL local con la base `restaurante_db` y las credenciales en `env.properties`.

```bash
./mvnw test
```

## Estructura del proyecto

```
src/main/java/com/costasruben/…/
├── controller/     10 controllers REST + endpoints STOMP (comandas, carta, mesas, cobro, caja, inventario...)
├── service/        Lógica de negocio, con interfaz + impl por dominio
├── entities/        10 entidades JPA (Plato, Comanda, LineaComanda, Mesa, Inventario, PlatoIngrediente...)
├── dto/             DTOs de entrada/salida, desacoplados de las entidades
├── repository/      Spring Data JPA, con queries JOIN FETCH donde importa el rendimiento
├── security/         JWT + filtro de autenticación
├── tenant/          Contexto de tenant, resolver de Hibernate, filtro HTTP, interceptor STOMP, guard de módulos, seeder
├── config/          CORS, WebSocket, subida de ficheros
└── exception/       Manejo centralizado de errores

src/test/java/...    18 clases de test (unit + @WebMvcTest + @SpringBootTest)
```

## Autor

Desarrollado por **Rubén Costas** ([@RubenCos](https://github.com/RubenCos)) como proyecto propio de gestión de restaurante, de diseño a despliegue.
