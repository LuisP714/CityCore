# CITYCORE — Flujo de trabajo Fase 2 (24-12-2026)

Sigue a `docs/FLUJO_TRABAJO.md` (Fase 1, pasos 1 a 5). Qué se hace y por qué está en `docs/PROPUESTA_FASE_2.md` (aprobada el 23-12-2026). Este documento dice **quién lo hace, en qué orden y por qué rama**. Las reglas pasan a `docs/ESPECIFICACION_TECNICA_ALPHA.md` a medida que se implementa cada paso.

Cambios respecto a la propuesta:

- El **Faro de purificación** (y las obras del Estado) es solo una idea: no se programa en esta fase.
- El requisito de JP para subir de nivel se mide con el **JP total ganado** (historial), no con el saldo. Por eso SYS-03 empieza a guardarlo antes que nada (paso 6.0).
- `ConfigManager` solo lee `config.yml`; `messages.yml` lo lee `MessageService` y `/cc reload` recarga los dos a mano. `economy.yml` se carga con una segunda instancia de `ConfigManager` y `/cc reload` pasa a recargar también los archivos que registren los módulos (paso 6.1).
- **Gólems por nivel van antes que el menú de ciudad:** el botón de mejorar el Gólem necesita que el nivel exista.
- El **sistema de habilidades** lo usan los Gólems y la infección, así que no puede ir en `security/internal/` (ningún módulo importa el `internal/` de otro). Va en un módulo propio, `ability/`, que solo depende de core.
- **SYS-07 Recompensas** (añadido el 27-12-2026): se nos pasó incluirlo en la propuesta. Un solo módulo, `reward/`, decide qué se gana por cada logro (por ahora, matar infectados; después, asedios y misiones) y se lo pide al sistema que lo administra. Los demás sistemas solo dicen qué pasó. Se empieza en el 11.3.

## Reparto

| | Lucho (LuisP714) | Mardaks |
| --- | --- | --- |
| Pasos | 6 Economía, 7 Progresión, 9.2 Sistema de habilidades y catálogo, 11 Infección, SYS-07 Recompensas | 8 Ítems y resource pack, 9.1, 9.3 y 9.4 Gólems por nivel, 10 Menú de ciudad |
| Paquetes propios | `core/`, `cities/`, `jp/`, `integration/`, `economy/`, `progression/`, `infection/`, `ability/`, `reward/` | `citizenship/`, `security/`, `items/`, `citymenu/` |
| Archivos de configuración | `economy.yml`, claves `cities.levels.*`, `jp.*`, `infection.yml`, `abilities.yml`, `rewards.yml` | `items.yml`, claves `security.golems.levels.*` |

**Cambio de reparto (27-12-2026):** la infección pasa a Lucho, junto con el sistema de habilidades y las habilidades del catálogo (9.2: las usan los Gólems y los infectados), y los ítems, bloques personalizados, resource pack y menú de ciudad pasan a Mardaks. Así Mardaks tiene juntos los modelos del Gólem (9.4) y el resource pack (8.2), y el menú usa sobre todo su propia `security/api/`.

Mardaks empieza el paso 9 a la vez que Lucho hace el 6: la economía real todavía no existe, pero `EconomyService` y `CityLevelService` ya están en `api/` con sus stubs, así que el código de Mardaks funciona igual y pasa a usar los reales cuando lleguen.

```
Lucho:   0 ─ 6.0 … 6.7 ─ 7.1 ─ 7.2 ─ 9.2 ─ 11.1 ─ 11.2 ─ 11.3 ─ 11.4
Mardaks: 0 ─ 9.1 ─ 8.1 ─ 8.2 ─ 9.4 ─ (espera 9.2) ─ 9.3 ─ 8.3 ─ 10.1 ─ 10.2 ─ 10.3
```

## Paso 0 — Probar la Fase 1 en el servidor (los dos)

- [ ] Pasar `docs/PRUEBAS_SERVIDOR_PASOS_4_5.md`.
- [ ] Probar el cambio a WorldGuard: protección de la ciudad, regiones de Residence solo dentro de la propia ciudad, alquiler solo para ciudadanos, saqueo que abre y restaura casas, error al crear o expandir una ciudad que corte una región de Residence, borrado de las regiones `citycore-*` antiguas, que WorldGuard no impida golpear a los Gólems durante un asedio.

Los fallos que salgan se arreglan en ramas `fix/*` antes de empezar la Fase 2.

## Paso 6 — Economía, SYS-05 (Lucho)

Rama `feature/economy`. Reglas en la propuesta, §2.

- [x] **6.0 JP histórico.** *(Hecho: columna `total_earned`; cuenta `/cc jp give`, no `take` ni `set`.)* SYS-03 guarda el total de JP ganado por cada jugador (nunca baja al gastar) y lo ofrece en `JpService` con un método `default` nuevo. Va primero porque el historial solo empieza a contar desde que exista.
- [x] **6.1 `economy.yml`.** *(Hecho: `ReloadRegistry` en el core, `EconomyCosts` en `economy/api` con los tres costes por nivel; el del Gólem ya lo puede usar el 9.1.)* Archivo nuevo con su copia en el `.jar`, cargado con otra instancia de `ConfigManager`. `/cc reload` recarga los archivos que registren los módulos (cambio pequeño en `core/command/`). `expansion.price-per-block` se muda a `costs.expansion-price-per-block` por nivel. Se define cómo leen los costes otros módulos (por ejemplo, el coste de mejorar el Gólem) sin tocar el `internal/` de economía; se propone en este subpaso.
- [x] **6.2 Saldos y tesoro.** *(Hecho: todos los saldos en memoria desde el arranque (Vault paga a desconectados); `/cc money`, `/cc treasury [give|take]`; `/pay` lo pondrá otro plugin por Vault.)* Saldos de GLICHTCOINS en memoria con guardado asíncrono. Tesoro: base + suma por jugador nuevo; saldo inicial sacado del tesoro la primera vez que entra cada jugador. Comprobación de que el dinero total no cambia. Comando de consulta para administradores. Inyecciones desde el tesoro apuntadas en el `AuditLog`; no existe `/eco give`.
- [x] **6.3 Fondo de ciudad.** *(Hecho: fondos en el mismo `CoinLedger`; entradas por donación de ciudadanos (`/cc fund deposit`) y por el tesoro (`/cc treasury give-city`); `/cc info` muestra el fondo.)* `EconomyService` real en lugar de `StubEconomyService`, con el mismo contrato (`getBalance`, `charge`, `refund`). Lo que paga una ciudad va al tesoro. `CityDataParticipant`: al eliminar una ciudad su fondo vuelve al tesoro.
- [x] **6.4 Vault.** *(Hecho: se registran las dos APIs (VaultUnlocked no las traduce); el caso de cobro que no se puede pagar no ocurre en una venta (cobrar antes de pagar); decimales: cobro hacia arriba, pago hacia abajo; cuentas de otros plugins sin emitir dinero.)* CityCore se registra como proveedor de economía en VaultUnlocked (`softdepend`, dependencia `provided`). Cobros de otros plugins → tesoro; pagos → desde el tesoro. Decidir antes de programar: qué pasa si un plugin cobra a un jugador y luego no puede pagarle al otro porque el tesoro no alcanza (propuesta: lo cobrado por Vault queda disponible al momento para pagar).
- [ ] **6.5 Venta al Estado.** *(En prueba: primero se prueba ChestShop con los GLICHTCOINS por Vault (tiendas del servidor pagadas desde el tesoro). Si basta, este subpaso no se programa o se reduce a lo que falte, por ejemplo el impuesto al fondo de la ciudad escuchando la venta de ChestShop.)* Almacén con existencias reales, precio según existencias (fórmula a definir con valores provisionales), el Estado paga el 70 % de su precio de venta, tope diario por jugador y objeto, impuesto del 18 % al fondo de la ciudad del vendedor (al tesoro si no tiene ciudad). Cómo vende el jugador (comando o GUI): se propone en este subpaso.
- [ ] **6.6 Compra al Estado.** *(En prueba con ChestShop, igual que el 6.5.)* Solo vende lo que hay en el almacén, a su precio de venta.
- [x] **6.7 GLICHTMINES.** *(Hecho: `/cc gm`; give y take solo desde la consola o RCON, por UUID o nombre; cada cambio se guarda al momento; sin límite, fuera del tesoro.)* Segundo saldo, sin Vault y sin conversión a GLICHTCOINS. Comando para que la tienda web los entregue. Su uso se define en otra fase.

**Listo cuando:** en el servidor el dinero total no cambia tras ventas, compras, pagos entre jugadores y cobros de Residence; las ciudades pagan la expansión con su fondo; Residence cobra y paga con GLICHTCOINS.

## Paso 7 — Progresión, SYS-06 (Lucho)

Rama `feature/progression`. Reglas en la propuesta, §3.

- [x] **7.1 Subir de nivel.** *(Hecho: `/cc level [ciudad] | up | set`; requisito de JP solo con los ciudadanos activos y mínimo 1; JP de los desconectados leídos de una vez con `JpService.loadTotalsEarned`; un solo intento a la vez por ciudad.)* `CityLevelService` real en lugar de `StubCityLevelService`. Claves `cities.levels.*`. Comprueba el coste (fondo de la ciudad) y el requisito de JP histórico (porcentaje redondeado hacia arriba); no deja subir En guerra, En recuperación, Inactiva ni Bloqueada; lanza `CityLevelChanged`. Hasta que exista el menú (paso 10) se sube con un comando temporal.
- [x] **7.2 Desbloqueos.** *(Hecho: `max-golem-level` en `cities.levels` y `CityLevelService.getMaxGolemLevel(cityId)` para el 9.1; territorio y precio por bloque ya dependían del nivel.)* Tamaño máximo del territorio (ya existe), precio por bloque según el nivel y nivel máximo del Gólem, que se ofrece en `api/` para que lo lea `security/`.

**Listo cuando:** una ciudad que cumple los requisitos sube de nivel con el comando, paga con su fondo y ve más barata la expansión; una que no los cumple ve qué le falta.

## Paso 8 — Ítems y resource pack (Mardaks)

Rama `feature/items`. Reglas en la propuesta, §7.

- [x] **8.1 Ítems.** *(Hecho: `CustomItems` en `items/api/` (`create`, `idOf`, `ids`), `items.yml` recargable con un ítem `prueba` para el 8.2, `/cc give <ítem> [cantidad] [jugador]`; número SYS-08 provisional, decisión 7 pendiente.)* Módulo `items/`, `items.yml` (id, ítem base, `item_model`, nombre, lore), marca PDC para reconocerlos y `/cc give <ítem>`. Una `api/` para que otros módulos creen y reconozcan ítems.
- [ ] **8.2 Resource pack.** Carpeta `resourcepack/` versionada, `pack_format` de 26.3, pack obligatorio, un ítem de prueba de punta a punta. Desde aquí se puede hacer el paso 9.4.
- [ ] **8.3 Bloques personalizados.** Antes, cerrar la decisión 5 de la propuesta (bloque de nota o *item display* + barrera, y quién hace texturas y modelos).

## Paso 9 — Gólems por nivel, SYS-04 (Mardaks; el 9.2, Lucho)

Rama `feature/golem-levels`. Reglas en la propuesta, §5 y §8. Las claves por nivel ya están coordinadas.

- [x] **9.1 Nivel del Gólem.** *(Hecho: `GolemLevelService` y `GolemUpgrade` en `security/api/` para el menú; tabla `security_golem_levels`; solo con la ciudad Activa; al mejorar, los secundarios se recolocan alrededor del principal; `/cc golem [ciudad] | up | set`.)* Nivel propio de cada ciudad guardado por `security/`; claves `security.golems.levels.*` en lugar de las planas. Mejora pagando con `EconomyService.charge` (stub hasta el 6.3), nunca por encima del nivel máximo que da la ciudad (`CityLevelService`; con el stub, nivel 1), y no durante asedio, vulnerabilidad ni recuperación. La vida conserva su proporción. Se publica en `security/api/` lo que necesita el menú (paso 10): nivel actual, siguiente, coste y si se puede mejorar. Hasta el menú, un comando temporal.
- [x] **9.2 Sistema de habilidades (Lucho).** Módulo propio `ability/` (de Lucho; PR revisado por Mardaks), con el sistema y las habilidades del catálogo (qué hace cada una). Activadas por eventos, con enfriamiento y aviso previo, nunca revisando entidades en cada tick. Lo reutiliza la infección. **Cada habilidad recibe quién la lanza (`LivingEntity`) sin saber si es un Gólem o un jugador**, y lo que la dispara va aparte: así se reutilizan después en un modo de juego con habilidades (SkyWars competitivo). Las que ponen bloques los devuelven a su estado al terminar, también si el servidor se apaga a mitad.
  - [x] **9.2a Base y Lentitud.** `AbilityService` (enfriamiento, aviso previo, efecto), `abilities.yml`, bloques y entidades temporales con limpieza tras una caída, `/cc ability` para probar; Lentitud como primera habilidad. Detalle en la especificación, "Sistema de habilidades".
  - [x] **9.2b Primera tanda.** Empuje en área (`empuje`), Humo (`humo`), Muro (`muro`), Invocación (`invocacion`) y Desviar proyectiles (`desviar`, escudo temporal); `AbilityService.isAbilityEntity` para que el Gólem no ataque a sus invocaciones (9.3).
  - [x] **9.2c Resto del catálogo.** Señuelos (`senuelos`), Destello (`destello`), Onda sísmica (`onda`), Revelar (`revelar`), Zona de fuego (`fuego`, de partículas: no quema casas), Curación (`curacion`), Torreta (`torreta`, indestructible) y Atracción (`atraccion`); regla de aliados en `AbilityContext` (`withAllies`).
- [ ] **9.3 Habilidades del Gólem.** *(Cambio decidido por Lucho, a acordar con Mardaks; ver la especificación, "Habilidades del Gólem".)* Mardaks hace la parte del Gólem en `security/`: compra, espacios, guardado de las compradas y cuándo las lanza el Gólem en el asedio; las habilidades en sí vienen del 9.2. La ciudad **compra** las habilidades con el fondo (precio propio de cada una en `costs.golem-abilities.<habilidad>`; Lucho añade su lectura a `EconomyCosts`), cualquier ciudadano, fuera de asedio, vulnerabilidad y recuperación. Nivel 1 sin habilidades; desde el nivel 2, cada nivel desbloquea habilidades en el catálogo y da más espacios (provisional: 0, 2, 4). Compra permanente, sin cambios por ahora. Catálogo amplio (Lentitud, Empuje en área, Invocación, Señuelos, Desviar proyectiles, Muro, Humo, Destello, Onda sísmica, Revelar, Zona de fuego, Curación, Torreta, Atracción); primera tanda, nivel de desbloqueo y precios por decidir (decisión 8). Solo durante un asedio. Duraciones y enfriamientos provisionales (decisión 4). Hasta el menú, un comando temporal para comprar.
- [ ] **9.4 Modelos.** Después del paso 8.2. El Gólem se vuelve invisible y lleva un *item display* con el `item_model` de su nivel.

**Listo cuando:** una ciudad mejora su Gólem, el Gólem tiene más vida y secundarios, usa sus habilidades en un asedio y se ve con el modelo de su nivel.

## Paso 10 — Menú de ciudad (Mardaks)

Rama `feature/citymenu`. Reglas en la propuesta, §6. Módulo `citymenu/` (depende de cities, progression, security y economy; solo junta botones, la lógica sigue en cada sistema).

- [ ] **10.1 Bloque de menú.** Se coloca junto al spawn al crear la ciudad (y en las ciudades que no lo tengan al arrancar); no se rompe ni se mueve. Lo abre cualquier ciudadano de esa ciudad.
- [ ] **10.2 Subir de nivel la ciudad.** Requisitos con su estado («2 de 3 ciudadanos con 4000 JP»), coste y botón. Usa la `progression/api/` de subir de nivel que publica Lucho antes (hoy la subida está en `progression/internal/`, que `citymenu/` no puede importar). Quita el comando temporal del 7.1.
- [ ] **10.3 Mejorar la seguridad.** Usa la `api/` del 9.1. Incluye el catálogo de habilidades del Gólem: las desbloqueadas con su precio, las compradas, los espacios libres y el botón de comprar (usa la `api/` del 9.3). Quita el comando temporal del 9.1. En estados que no permiten mejorar, botones bloqueados con su motivo.

## Paso 11 — Infección (Lucho)

Rama `feature/infection`. Reglas en la especificación, "Infección (paso 11)" (decisión 6 cerrada: dentro de CityCore, tiers 1 a 3, refuerzos con como mucho 1 JP, drops configurables).

- [x] **11.1 Aparición.** *(Hecho: `infection.yml` propio, `/cc infection threat | spawn`.)* Módulo `infection/`. Se transforman las apariciones naturales de mobs hostiles según una puntuación de amenaza (fuerza de los jugadores cercanos guardada en memoria, cuántos van juntos, distancia a la ciudad más cercana con `TerritoryService`). El evento de aparición ocurre muchísimas veces: el cálculo tiene que ser barato (recorrer los jugadores del mundo, no buscar entidades alrededor).
- [x] **11.2 Dado y refuerzos.** *(Hecho: refuerzos de tier 1 configurable, enfriamiento por jugador.)* Una tirada por mob en su primer combate (marcada en el PDC); los refuerzos no tiran; topes de refuerzos, de infectados en un radio y enfriamientos; refuerzos temporales, nunca dentro de una ciudad.
- [x] **11.3 Recompensas.** *(Hecho, en el módulo `reward/` de SYS-07 con `rewards.yml`: la infección solo dice qué es cada mob; JP con `JpEarningService` (enfriamiento de matar mobs); drops `custom:` a la espera del 8.1.)* JP por infectado (como mucho 2) y por refuerzo (como mucho 1), sin sumar el JP normal por matar mobs; drops extra configurables por tier (ítems de Minecraft o personalizados del 8.1); los refuerzos no sueltan drops extra.
- [ ] **11.4 Habilidades de los infectados.** Después del 9.2: los tiers 2 y 3 usan habilidades del catálogo.

## Configuración del servidor (cualquiera, en cualquier momento)

- Subir moderadamente `spawn-limits` en `bukkit.yml` y `config/paper-world-defaults.yml`, con `per-player-mob-spawns: true`. Medir con spark antes y después.

## Puntos de contacto

| Quién da | Qué | Quién lo usa | Cuándo |
| --- | --- | --- | --- |
| Lucho | `EconomyService` real (hoy stub) | Mardaks, 9.1 | 6.3 |
| Lucho | Lectura de costes de `economy.yml` (coste del Gólem) | Mardaks, 9.1 | 6.1 |
| Lucho | Nivel máximo del Gólem según el nivel de la ciudad (`CityLevelService.getMaxGolemLevel`, hecho) | Mardaks, 9.1 | 7.2 |
| Lucho | Precio de cada habilidad (`costs.golem-abilities`, en `EconomyCosts`) | Mardaks, 9.3 | Al empezar el 9.3 |
| Lucho | `progression/api/` para subir de nivel desde el menú (requisitos con su estado y subir) | Mardaks, 10.2 | Antes del 10.2 |
| Lucho | Sistema de habilidades en el módulo `ability/` y habilidades del catálogo (PR revisado por Mardaks) | Mardaks, 9.3; Lucho, 11 | 9.2 |
| Lucho | `AbilityService.isAbilityEntity`: el Gólem debe ignorar las invocaciones (cancelar su objetivo hacia ellas) | Mardaks, 9.3 | 9.2b (hecho) |
| Lucho | Regla de aliados (`AbilityContext.withAllies`): el Gólem pasa "los Gólems de su ciudad" para que Curación los cure | Mardaks, 9.3 | 9.2c (hecho) |
| Mardaks | `items/api/` para crear un ítem personalizado por su id (drops `custom:<id>` de `rewards.yml`) | Lucho, SYS-07 | 8.1 |

## Decisiones pendientes (de la propuesta, §13)

| Decisión | Antes del paso |
| --- | --- |
| 1. Valores de `economy.yml` y fórmula del precio según existencias | 6.5 (se empieza con valores provisionales) |
| 2. Si cuentan los ciudadanos inactivos en el requisito de JP | **Decidido:** solo cuentan los activos (conectados en los últimos `cities.inactive-after-days` días, 14 provisional), con un mínimo de 1 que cumpla. Explicación en la especificación, "SYS-06 Progresión" |
| 3. Confirmar unos 3 000 GLICHTCOINS por hora | Después del 6.5, en pruebas |
| 4. Duración, enfriamiento y fuerza de las habilidades | 9.3 (valores provisionales) |
| 5. Técnica del bloque de menú y quién hace texturas y modelos | 8.3 |
| 6. Infección dentro de CityCore o con MythicMobs; tiers; JP de los refuerzos | **Decidido:** dentro de CityCore; tiers 1 a 3 y puntuación de amenaza en la especificación ("Infección"); JP como mucho 2 (refuerzos 1); drops configurables |
| 7. Números de sistema de los módulos nuevos | 8.1 (propuesta de Mardaks: SYS-08 Ítems, SYS-09 Menú de ciudad; pendiente de confirmar con Lucho. Se usa SYS-08 como provisional) |
| Nueva: cobro por Vault que no se puede pagar | 6.4 |
| 8. Habilidades del Gólem: primera tanda del catálogo, nivel en que se desbloquea cada una y precio de cada una | 9.3 |

## Git

Igual que en la Fase 1 (`docs/git_workflow.md`, `docs/conventionals_commits.md`):

- Una rama por paso desde `develop`; un commit por subpaso con el formato `tipo(ámbito): asunto`.
- Integrar en `develop` con PR revisado por el otro. Antes de abrir un PR, rebase sobre `develop`.
- Cambiar una firma de un `api/` existente exige el visto bueno de los dos; añadir métodos `default` está permitido avisando.
- Nadie modifica los paquetes del otro sin avisar: lo que se necesite se pide en un PR pequeño aparte.
- Archivos compartidos con riesgo de conflicto: `config.yml`, `messages.yml`, `plugin.yml`, `CityCore.java` (registro de módulos), `CLAUDE.md` (sección Estado), `ESPECIFICACION_TECNICA_ALPHA.md`, `ARBOL_CLASES.md`. Cada uno edita solo su sección y añade al final de su bloque.
- Cada módulo, sus propias tablas y migraciones (`economy_*`, `progression_*`, `security_*`, `infection_*`).
- Clases nuevas que no estén en `docs/ARBOL_CLASES.md`: proponerlas antes de crearlas.
