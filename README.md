# 🍽️ Sistema Integral de Gestión de Restaurante

**Backend REST + WebSocket en Spring Boot que orquesta todo el ciclo de un restaurante:** carta digital para el cliente, comandas en tiempo real a cocina y barra, cobro, cierre de caja y backoffice de administración.

[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](#)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0-brightgreen?logo=springboot)](#)
[![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)](#)
[![WebSocket](https://img.shields.io/badge/WebSocket-STOMP%2FSockJS-blue)](#)
[![Tests](https://img.shields.io/badge/tests-18%20clases-success)](#-testing)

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
- **Módulo de inventariado activable/desactivable**: control de stock de ingredientes, recetas (relación plato↔ingrediente) y descuento automático de stock al completar cada comanda. Un restaurante que no quiere llevar inventario lo apaga con una variable de entorno — cero coste operativo si no lo usa, cero código muerto en producción si lo desactiva (los endpoints ni se registran).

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

## Stack técnico

| Capa | Tecnología |
|---|---|
| Lenguaje / runtime | Java 21 |
| Framework | Spring Boot 4 (Web, Data JPA, Security, WebSocket, Validation, Actuator) |
| Persistencia | MySQL + Hibernate |
| Auth | JWT (jjwt) — login único por código de restaurante + PIN (bcrypt) |
| Tiempo real | STOMP sobre SockJS |
| Build | Maven |
| Frontend | JavaScript ES modules nativo, sin framework ni build step — enrutador propio, WebSocket client, diseño responsive |
| Despliegue | Railway (backend + MySQL gestionado) |

## Diseño destacado: módulo opcional en caliente

El módulo de inventariado es un ejemplo de diseño pensado para producto real, no solo para que "funcione":

- Una única propiedad (`app.modulo-inventario.enabled`, vía variable de entorno) gatea con `@ConditionalOnProperty` los controllers y servicios del módulo — si está desactivado, Spring **ni siquiera registra esos beans**, y las rutas devuelven 404 en lugar de simular que no existen.
- El único punto de acoplamiento entre el flujo de comandas y el inventario (`ComandaServiceImpl` → descuento de stock) se resuelve con `Optional<InventarioService>`, así que apagar el módulo no puede romper el flujo de cocina/barra.
- En el frontend, el backoffice consulta un endpoint de configuración al arrancar y construye su navegación dinámicamente — la sección de Inventario desaparece del todo cuando el módulo está apagado, en vez de mostrarse rota.
- Los datos de recetas no se pierden al desactivar el módulo: al reactivarlo, todo sigue donde estaba.

## Testing

18 clases de test entre unitarios (Mockito), slices `@WebMvcTest` para la capa REST y un test de contexto completo (`@SpringBootTest`) que levanta la aplicación contra la base de datos real. Cobertura deliberada de casos positivos y negativos (p. ej. comportamiento del sistema con el módulo de inventario activado y desactivado, no solo el camino feliz).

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
├── config/          CORS, WebSocket, subida de ficheros
└── exception/       Manejo centralizado de errores

src/test/java/...    18 clases de test (unit + @WebMvcTest + @SpringBootTest)
```

## Autor

Desarrollado por **Rubén Costas** ([@RubenCos](https://github.com/RubenCos)) como proyecto propio de gestión de restaurante, de diseño a despliegue.
