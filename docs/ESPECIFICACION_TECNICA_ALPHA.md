# CITYCORE — Especificación técnica Alpha

Plugin Paper modular de ciudades, ciudadanía, JP y asedios. Este documento es la fuente única para programarlo: todo valor numérico va en `config.yml` y se ajusta en pruebas, nunca en el código. Lo marcado **[definir]** aún no tiene valor.

## Arquitectura

- Plataforma: Minecraft 26.3 con Paper 26.3 (dependencia `paper-api` 26.3), Java 25. Residence: versión compatible con 26.3 por confirmar.
- Un paquete por módulo, con `api` (interfaces, modelos de solo lectura y eventos) e `internal`. Ningún módulo importa el `internal` de otro.
- Los módulos se comunican por `ServiceRegistry` y eventos propios. `ModuleManager` los carga según sus dependencias.
- Carga de módulos (`core/module`):
  - Todo módulo implementa `CityModule`: `getId()` (id único), `getDependencies()` (ids de los módulos que necesita), `onLoad()`, `onEnable()`, `onDisable()`. `CoreModule` extiende `CityModule` solo por compatibilidad.
  - Antes de iniciar ningún módulo, `ModuleManager` comprueba que no haya ids vacíos o repetidos, que todas las dependencias estén registradas y que no haya ciclos. Si algo falla, lanza `IllegalStateException` con un mensaje que nombra el módulo y la dependencia que falta, o el ciclo completo (`a -> b -> a`).
  - Orden: primero `onLoad` de todos y después `onEnable` de todos, siempre cada módulo después de sus dependencias; entre módulos independientes se respeta el orden de registro. Se apagan en orden inverso, y solo los que llegaron a activarse.
  - Si un módulo falla al activarse, se apagan los ya activados y el plugin se desactiva mostrando el motivo en la consola.
- Pruebas unitarias con JUnit 5 en `src/test/java` (dependencia solo de pruebas; no entra en el `.jar`).
- Persistencia: SQLite (archivo local, sin servidor aparte). Los datos viven en memoria y se guardan en un hilo asíncrono cada pocos segundos y al cerrar el servidor, nunca en el hilo principal. Todo va detrás de interfaces `Repository`. YAML solo para configuración.
- Almacenamiento (`core/storage`):
  - `DatabaseProvider`: una sola conexión SQLite (modo WAL, `synchronous=NORMAL`) y un único hilo propio; todas las operaciones se ejecutan en ese hilo, en orden. El driver de SQLite lo aporta Paper.
  - `MigrationRunner`: versión del esquema por módulo (tabla `schema_version`). Cada módulo migra en su `onEnable`; cada migración va en una transacción y una migración publicada no se modifica.
  - `Repository<T>`: `loadAll` y `saveAll`; solo se llaman desde el hilo de la base de datos.
  - `AsyncSaver`: cada `storage.save-interval` segundos cada módulo entrega, en el hilo principal, una copia solo de lo que cambió, y todo se escribe en una única transacción. Si no hay cambios no se accede a la base de datos; si el guardado anterior no terminó, el ciclo se salta; si falla, los datos vuelven a quedar pendientes.
  - El hilo principal solo espera a la base de datos al arrancar (abrir, migrar, cargar) y al apagar (último guardado).
- Los temporizadores guardan su tiempo restante para sobrevivir a reinicios.
- Temporizadores (`core/timer/PersistentTimerService`):
  - Un reloj del plugin que solo avanza con el servidor encendido y mide tiempo real (no ticks). Cada temporizador guarda en qué momento de ese reloj vence; así conserva su tiempo restante tras un reinicio.
  - Una única comprobación por segundo (precisión de 1 s) mira el siguiente en vencer; no hay una tarea por temporizador.
  - Los módulos registran en su `onEnable` qué hacer al vencer cada tipo (`registerHandler`); la acción se ejecuta en el hilo principal. Si un tipo no tiene acción, se avisa en la consola y el temporizador se descarta.
  - Persistentes (p. ej. recuperación tras un asedio): sus filas se escriben solo al crear, cancelar o vencer, y el reloj (una fila) en cada ciclo de guardado solo si hay alguno activo. No persistentes (temporizadores de asedio, que se cancelan al reiniciar): solo en memoria, sin acceso a la base de datos.
  - Tablas del módulo `core`: `core_timers` y `core_state`. Si el servidor se cae sin apagarse, se pierden como mucho `storage.save-interval` segundos del reloj (el temporizador dura ese tiempo de más).
- Eliminar una ciudad: cada módulo implementa `deleteCityData(cityId)` y `verify(cityId)`. SYS-01 las ejecuta todas y solo da la eliminación por completada si todas verifican.
  - Contrato en `core/deletion/CityDataParticipant`: `getName()`, `deleteCityData(UUID cityId)` → `CompletableFuture<Void>` y `verify(UUID cityId)` → `CompletableFuture<Boolean>`. Se llaman en el hilo principal; un módulo con los datos en memoria responde al momento (las filas las borra el `AsyncSaver`), y uno que necesite la base de datos lo hace en su hilo sin congelar el servidor.
  - El id de ciudad es un `UUID` en todo el plugin: no cambia aunque la ciudad cambie de nombre.
  - Cada módulo con datos de ciudad se apunta en `CityDataRegistry` (en el `ServiceRegistry`) durante su `onEnable`, con nombre único. El coordinador de SYS-01 recorre la lista en orden de registro.
  - **[definir]** Qué hacer si un participante no verifica o falla: reintentar, dejar la ciudad marcada o avisar al administrador. Se resuelve al programar el coordinador (paso 2).
- Comandos bajo `/cc`; cada módulo registra sus subcomandos. Permisos por nodo y registro de auditoría de operaciones administrativas.
- Comandos (`core/command`):
  - `/cc` es un `BasicCommand` de Paper registrado desde el código (no va en `plugin.yml`). Busca el subcomando en `CommandRegistry`, comprueba su permiso y lo ejecuta; un error dentro de un subcomando se registra en la consola y el jugador recibe un aviso.
  - Cada módulo registra sus `SubCommand` en su `onEnable` (nombre en minúsculas y sin espacios, único; `help` está reservado). `/cc` y `/cc help` listan solo los subcomandos que el jugador puede usar; el autocompletado también los filtra.
  - `/cc reload` (`citycore.admin.reload`) recarga `config.yml`; si el archivo tiene un error, se mantiene la configuración anterior. Por eso los módulos leen los valores de `ConfigManager` cuando los usan, sin copiarlos al arrancar.
- Administración (`core/admin`):
  - Nodos **provisionales** (la sintaxis y los niveles de acceso están pendientes): `citycore.<subcomando>` para jugadores y `citycore.admin.<operación>` para administración, declarados en `plugin.yml` con `default: op`.
  - `AuditLog`: cada operación administrativa se registra con fecha, autor (nombre y UUID, o `CONSOLA`), acción y detalles. Se muestra en la consola con el prefijo `[Auditoría]` y se guarda en la tabla `core_audit` por lotes, con el ciclo del `AsyncSaver`; sin entradas nuevas no se accede a la base de datos. La retención (borrar entradas antiguas) está pendiente: en Alpha no se borra nada.

## Módulos

| Módulo | Responsabilidad | Depende de |
| --- | --- | --- |
| core | ModuleManager, ServiceRegistry, config, storage, comandos, temporizadores | — |
| jp (SYS-03) | Saldo, obtención, requisitos y costes de JP | core |
| cities (SYS-01) | Ciudades, estados, capacidad, territorio, expansión | core, economy, progression, residence |
| citizenship (SYS-02) | Ciudadanía, GUI de selección, fase inicial | core, cities, jp |
| security (SYS-04) | Gólems, asedios, vulnerabilidad, recuperación | core, cities, residence |
| economy (SYS-05) | Fondo colectivo | stub en Alpha |
| progression (SYS-06) | Nivel de ciudad | stub en Alpha |
| integration/residence | ResidenceAdapter | core |

## Estados de ciudad

| Estado | Entra desde | Sale a |
| --- | --- | --- |
| Activa | Creación, En recuperación | En guerra, Inactiva, Bloqueada |
| En guerra | Activa (SYS-04 notifica el ataque) | En recuperación, al terminar el asedio gane quien gane |
| En recuperación | En guerra | Activa, al terminar el cooldown |
| Inactiva / Bloqueada | Reglas administrativas | El estado que elija el administrador; si no indica ninguno, Activa. Tienen prioridad y cancelan el asedio activo |

En recuperación: la ciudad no puede ser atacada y el PvP dentro de ella queda bloqueado. Es protección para los defensores y castigo para los atacantes derrotados; no hay sanciones por jugador.

## SYS-01 Ciudades

- Territorio: rectángulo alineado con X y Z (`minX`, `maxX`, `minZ`, `maxZ`), toda la altura del mundo, idéntico a la región de Residence de la ciudad (una región por ciudad).
- Territorio inicial: centrado en el centro de la ciudad, con ancho y largo de config.
- `/cc expand <n>`: solo un ciudadano dentro de su territorio y con la ciudad Activa. La dirección es la cardinal más cercana al yaw del jugador (se ignora el pitch); ese lado avanza `n` bloques.
- Validaciones, en orden: `n` entero entre 1 y `expansion.max-per-command`; ancho y largo no superan el máximo del nivel; sin intersección con otro territorio (más `territory.min-distance`); cobro a economy; actualizar Residence. Si Residence falla, se revierte el territorio y se devuelve el cobro.
- Coste: se cobra la superficie plana nueva, `n × largo del lado que avanza × expansion.price-per-block`. Ejemplo: avanzar 10 bloques un lado de 1000 bloques son 10 000 bloques nuevos; a 8 GLICHTCOINS por bloque, 80 000 GLICHTCOINS.
- Las expansiones de una misma ciudad se procesan en cola, de una en una.
- Nivel inicial 1. La tabla de tamaño máximo por nivel vive en la config de SYS-01.
- La especialización es solo una etiqueta, sin efecto, en Alpha.

## SYS-02 Ciudadanía

- Un jugador pertenece a una sola ciudad. El ingreso es por GUI de selección que se reabre al reconectar, y valida capacidad y requisitos de JP.
- SYS-02 aplica las restricciones de la fase inicial: sin protección de Residence, sin reclamar territorio, sin Nether ni End, sin minar a más de 30 bloques bajo el terreno natural.
- Terreno natural: altura de generación del mundo (`HeightMap.WORLD_SURFACE_WG`, verificar en la versión de Paper usada), nunca las construcciones. Solo se consulta cuando un jugador en fase inicial rompe un bloque.
- Jugador sin ciudad (Alpha): no vuelve a la fase inicial, no puede crear regiones y solo un administrador le asigna ciudad.

## SYS-03 JP

- Saldo por jugador con operaciones atómicas. La obtención por actividad usa probabilidades y cantidades de config, con antiexploit.
- SYS-03 valida solo requisitos basados en JP (minerales, herramientas, armas, armaduras). No aplica restricciones de fase inicial.
- El requisito se comprueba antes de la acción y la bloquea si no se cumple. Al minar, el descuento ocurre solo tras confirmar que la rotura no fue cancelada (`BlockBreakEvent` en `MONITOR` con `ignoreCancelled`).
- Equipar armadura se bloquea por clic en inventario (incluido shift-click), clic derecho y dispensador. `PlayerArmorChangeEvent` es la red de seguridad: devuelve la pieza al inventario.
- Si el saldo baja de un requisito, el ítem queda inutilizable; nunca se destruye.

## SYS-04 Seguridad

- Cada ciudad tiene un Gólem principal y Gólems secundarios (entidades marcadas con PDC).
- Un ataque empieza cuando un jugador no ciudadano daña un Gólem (cuerpo a cuerpo, proyectil o explosión que provocó) y la ciudad está Activa. El daño sin jugador responsable no cuenta. Si la ciudad no está Activa, sus Gólems son invulnerables a jugadores.
- Los atacantes ganan si matan al Gólem principal antes de que termine el temporizador de ataque (10 minutos por defecto, configurable). Los defensores ganan si el temporizador termina con el Gólem principal vivo.
- Flujo: primer golpe → En guerra + temporizador de ataque → si ganan los defensores, En recuperación; si ganan los atacantes, muere el Gólem principal, empieza el cronómetro de vulnerabilidad (configurable) y al terminar se restauran las defensas → En recuperación → Activa.
- Reinicio del servidor durante un asedio (Alpha): se cancela, se restauran defensas y no hay vencedor.

## Contratos entre módulos

- `CityService`: `getCity(id)`, `getCityByPlayer(uuid)`, `getState(id)`, `setState(id, state)`, `getTerritory(id)`, `expand(id, direction, n)`.
- `EconomyService` (stub): `getBalance(cityId)`, `charge(cityId, amount, reason)` → `OK | INSUFFICIENT_FUNDS | ERROR`, `refund(cityId, amount)`.
- `CityLevelService` (stub): `getLevel(cityId)`; evento `CityLevelChanged`.
- `JpService`: `getBalance(uuid)`, `add`, `spend`, `meets(uuid, requirement)`.
- `SiegeService`: `isUnderSiege(cityId)`; eventos `SiegeStarted`, `SiegeEnded(result)`, `SiegeCancelled`.
- `ResidenceAdapter`: `createRegion`, `resizeRegion`, `deleteRegion`, `setProtection(cityId, enabled)`.

## Configuración

| Clave | Significado | Valor |
| --- | --- | --- |
| `storage.file` | Archivo SQLite dentro de la carpeta del plugin | citycore.db |
| `storage.save-interval` | Segundos entre guardados automáticos | 5 (provisional) |
| `territory.initial-width` / `initial-length` | Tamaño inicial del territorio | [definir] |
| `territory.max-size-per-level` | Ancho y largo máximos por nivel | [definir] |
| `territory.min-distance` | Distancia mínima entre territorios | 0 |
| `expansion.max-per-command` | Máximo de bloques por `/cc expand` | [definir] |
| `expansion.price-per-block` | Precio por bloque de superficie nueva | 8 (provisional) |
| `jp.*` | Probabilidades, cantidades, requisitos y costes | [definir] |
| `siege.attack-timer` | Duración del temporizador de ataque | 600 s |
| `siege.vulnerability` | Duración de la vulnerabilidad | [definir] |
| `siege.cooldown-defenders-win` | Recuperación si ganan los defensores | [definir] |
| `siege.cooldown-attackers-win` | Recuperación si ganan los atacantes | [definir] |

## Fuera de alcance en Alpha

Efectos de la especialización, habilidades de los Gólems, saqueo, recompensas de asedio, inactividad y sanciones.

## Orden de implementación

1. core: módulos, config, storage, comandos, temporizadores.
2. cities, territorio y `ResidenceAdapter`, con economy y progression como stubs.
3. jp.
4. citizenship (depende de jp).
5. security.

La Fase 1 está lista cuando los módulos cargan en orden, una ciudad se crea y se elimina por completo, los estados válidos se aceptan y los inválidos se rechazan, y la expansión valida límites y revierte si falla un paso.
