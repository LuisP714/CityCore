# CITYCORE — Especificación técnica Alpha

Plugin Paper modular de ciudades, ciudadanía, JP y asedios. Este documento es la fuente única para programarlo: todo valor numérico va en `config.yml` y se ajusta en pruebas, nunca en el código. Lo marcado **[definir]** aún no tiene valor.

## Arquitectura

- Plataforma: Minecraft 26.3 con Paper 26.3 (dependencia `paper-api` 26.3), Java 25. Residence 6.0.4.2.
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
  - El procedimiento completo (confirmación, marca "en eliminación", fallos y reintentos) está en "SYS-01 Ciudades → Eliminación".
- Comandos bajo `/cc`; cada módulo registra sus subcomandos. Permisos por nodo y registro de auditoría de operaciones administrativas.
- Comandos (`core/command`):
  - `/cc` es un `BasicCommand` de Paper registrado desde el código (no va en `plugin.yml`). Busca el subcomando en `CommandRegistry`, comprueba su permiso y lo ejecuta; un error dentro de un subcomando se registra en la consola y el jugador recibe un aviso.
  - Cada módulo registra sus `SubCommand` en su `onEnable` (nombre en minúsculas y sin espacios, único; `help` está reservado). `/cc` y `/cc help` listan solo los subcomandos que el jugador puede usar; el autocompletado también los filtra.
  - `/cc reload` (`citycore.admin.reload`) recarga `config.yml` y `messages.yml`, cada uno por separado; si un archivo tiene un error, se mantiene su versión anterior. Por eso los módulos leen los valores de `ConfigManager` cuando los usan, sin copiarlos al arrancar.
- Mensajes (`core/message/MessageService`, en el `ServiceRegistry`):
  - Ningún texto que ve el jugador está en el código: todos están en `messages.yml`, en formato MiniMessage (incluido en Paper: colores con nombre o hexadecimales, estilos, degradados, texto al pasar el ratón). Los mensajes de la consola (logs y auditoría) sí van en el código: son para el administrador del servidor.
  - Cada mensaje tiene una clave (`expand.success`) y valores con nombre (`<city>`, `<cost>`). Los valores se insertan sin interpretar: un nombre de ciudad con etiquetas no puede colar formato. `<prefix>` se sustituye por la clave `prefix` en cualquier mensaje.
  - Si a `messages.yml` le falta una clave, se usa la del `.jar` (así una versión nueva del plugin no rompe un archivo personalizado); si no existe en ninguno, se muestra la clave y se avisa una vez en la consola. Un mensaje vacío no se envía.
  - Los servicios no escriben frases: lanzan `CityException` con la clave y sus valores, y el comando la traduce. Los estados y direcciones se pasan como enum y se traducen con `state.*` y `direction.*`; los fallos de eliminación son datos (módulo, motivo, detalle) que se traducen con `delete.failure.*`. La descripción de cada comando en `/cc help` sale de `help.commands.<nombre>` (si falta, la del código).
  - Una prueba comprueba que toda clave que usa el código existe en el `messages.yml` del plugin.
- Administración (`core/admin`):
  - Dos niveles de acceso en Alpha, declarados en `plugin.yml`: jugador, `citycore.<comando>` (permitido a todos por defecto), y administración, `citycore.admin.<comando>` (solo OP por defecto; `citycore.admin.*` los da todos).
  - Comandos de administración de ciudadanía (asignar o quitar ciudad a un jugador): se definen en el paso 4.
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
| Inactiva / Bloqueada | Cualquier estado, por un administrador | Activa (por defecto), Inactiva o Bloqueada, según elija el administrador. Tienen prioridad y cancelan el asedio activo |

En recuperación: la ciudad no puede ser atacada y el PvP dentro de ella queda bloqueado. Es protección para los defensores y castigo para los atacantes derrotados; no hay sanciones por jugador.

Reglas de los cambios de estado:
- Un administrador puede poner Inactiva o Bloqueada desde cualquier estado. Si hay asedio, SYS-04 lo cancela al recibir `CityStateChanged`: sin vencedor y con los temporizadores detenidos.
- Desde Inactiva o Bloqueada, un administrador solo puede pasar a Activa, Inactiva o Bloqueada.
- En guerra y En recuperación solo las pone SYS-04 (Activa → En guerra → En recuperación → Activa); un administrador nunca, porque no habría asedio ni temporizador detrás.
- Para detener un asedio a mano se pone la ciudad Inactiva y después Activa.
- En Alpha, Inactiva y Bloqueada se comportan igual (no pueden ser atacadas, expandirse ni recibir ciudadanos nuevos); solo cambia el significado: Inactiva es una pausa temporal y Bloqueada una restricción o sanción.
- Poner el estado que la ciudad ya tiene no cambia nada.
- `CityStateChanged` indica el estado anterior, el nuevo y la causa (`SYSTEM` si lo pide SYS-04, `ADMIN` si lo pide un administrador).

## SYS-01 Ciudades

- Territorio: rectángulo alineado con X y Z (`minX`, `maxX`, `minZ`, `maxZ`), toda la altura del mundo, idéntico a la región de Residence de la ciudad (una región por ciudad).
- Territorio inicial: centrado en el centro de la ciudad, con ancho y largo de config.
- Geometría del territorio:
  - Límites en coordenadas de bloque inclusivas: `minX = 0` y `maxX = 49` son 50 bloques. Ancho es el eje X (oeste-este) y largo el eje Z (norte-sur).
  - Centrado en el bloque del centro: `minX = centroX − ancho / 2` (división entera) y `maxX = minX + ancho − 1`; igual en Z. Con 50 de ancho y centro 0 va de −25 a 24.
  - `territory.min-distance` es el número de bloques libres que debe haber entre dos territorios. Con 0 pueden quedar pegados lado con lado, pero nunca solaparse. Territorios de mundos distintos no chocan.
  - En `territory.max-size-per-level`, si un nivel no tiene fila se usa la del nivel más alto definido por debajo.
- Crear una ciudad: se valida el territorio inicial (no supera el máximo del nivel 1 ni choca con otro territorio), después se crea la región de Residence y, solo si todo fue bien, se guarda la ciudad. Si algo falla, no queda nada creado y el administrador ve el motivo (por ejemplo, con qué ciudad choca).
- Al eliminar una ciudad, su territorio se borra con ella y su región la borra el participante de Residence (`ResidenceDataParticipant`).
- Una ciudad sin territorio (creada en pruebas antes del paso 2.4) se avisa en la consola al arrancar: hay que eliminarla y volver a crearla.
- `/cc expand <n>`: solo un ciudadano dentro de su territorio y con la ciudad Activa. La dirección es la cardinal más cercana al yaw del jugador (se ignora el pitch); ese lado avanza `n` bloques. Yaw 0 = sur, 90 = oeste, 180 = norte, 270 = este; cada dirección cubre 45° a cada lado y en el límite exacto gana la siguiente en sentido horario (45° → oeste).
- Validaciones, en orden: `n` entero entre 1 y `expansion.max-per-command`; ancho y largo no superan el máximo del nivel; sin intersección con otro territorio (más `territory.min-distance`); cobro a economy; actualizar Residence. Si Residence falla, se revierte el territorio y se devuelve el cobro. El territorio nuevo solo se guarda cuando Residence confirma, así que "revertir" es no aplicarlo. Si falla una validación o el cobro, no se cobra nada ni cambia nada. Antes de validar se comprueba que la ciudad existe, está Activa, no está en eliminación y tiene territorio.
- Coste: se cobra la superficie plana nueva, `n × largo del lado que avanza × expansion.price-per-block`. Ejemplo: avanzar 10 bloques un lado de 1000 bloques son 10 000 bloques nuevos; a 8 GLICHTCOINS por bloque, 80 000 GLICHTCOINS. La economía usa enteros: si `price-per-block` tiene decimales, el total se redondea hacia arriba (nunca se cobra de menos). Se cobra del fondo colectivo de la ciudad, no del jugador.
- Las expansiones de una misma ciudad se procesan de una en una. No hace falta una cola: todo el proceso (validar, cobrar, Residence) ocurre seguido en el hilo principal, así que dos expansiones nunca se mezclan. Si el cobro pasara a ser asíncrono, habría que añadir una cola por ciudad.
- Al terminar una expansión se lanza el evento `TerritoryExpanded` (ciudad, territorio anterior y nuevo, dirección, bloques) y queda en el registro de auditoría (`city.expand`).
- Nivel inicial 1. La tabla de tamaño máximo por nivel vive en la config de SYS-01.
- La especialización es solo una etiqueta, sin efecto, en Alpha. Depende de la ubicación de la ciudad en el mapa, así que no hay una lista cerrada: es un texto libre opcional que pone un administrador.
- Ciudades iniciales de Alpha: Vandellos, Lugo, La Rinconada y Fresno. No van en el código: se crean en el juego con `/cc create <nombre>`, que toma la posición del administrador como centro del territorio y spawn. Empiezan Activas y en nivel 1.
- Cada ciudad tiene un nombre visible (tal como se escribe, puede llevar espacios) y una clave para comandos generada a partir de él: minúsculas, sin tildes y con guiones (`La Rinconada` → `la-rinconada`). El nombre tiene de 1 a 32 caracteres: letras (con tildes y ñ), números, espacios y guiones. La clave es única, así que tampoco puede haber dos nombres que solo se diferencien en mayúsculas o tildes ("Lugo" y "LUGO").
- Spawn obligatorio: al crear la ciudad es la posición del administrador; `/cc setspawn` lo cambia y debe quedar dentro del territorio de la ciudad (comprobación del paso 2.4).
- `cities.max-cities` limita cuántas ciudades se pueden crear; bajarlo por debajo de las existentes no borra ninguna, solo impide crear más.
- `cities.capacity` es la capacidad de ciudadanos de todas las ciudades y se lee en cada uso (cambia con `/cc reload`). Bajarla por debajo de los ciudadanos actuales no expulsa a nadie, solo impide nuevos ingresos.
- Ingreso de ciudadanos: una ciudad acepta ciudadanos nuevos si está Activa o En recuperación, no está en eliminación y tiene plaza libre (ciudadanos por debajo de `cities.capacity`). En guerra no se acepta (nadie entra a mitad de un asedio para defender), ni Inactiva ni Bloqueada.
- SYS-01 no guarda la ciudadanía: la consulta a la interfaz `CitizenLookup` (en `cities/api`), que registra SYS-02 en el `ServiceRegistry`. Mientras no exista (antes del paso 4), ninguna ciudad tiene ciudadanos.
- Comandos de SYS-01: jugador, `info`, `list`, `expand` (`citycore.expand`) y `border` (`citycore.border`); administración, `create`, `delete`, `setstate`, `setspawn` y `setspecialization`. Todas las operaciones de administración quedan en el registro de auditoría.
- Borde con partículas (ayuda visual, no es una regla de juego): al crear una ciudad y al expandir (si `territory.outline.show-on-change` es true), y con `/cc border [clave]` (sin clave, la ciudad en la que estás), se dibuja el perímetro del territorio durante `territory.outline.duration` segundos, una partícula cada `territory.outline.spacing` bloques; al expandir, el lado nuevo va en otro color. Para que sea barato: solo lo ve quien ejecuta el comando, la altura de cada punto se calcula una vez al empezar con el mapa de alturas, los chunks sin cargar se saltan (nunca se cargan para dibujar), cada jugador tiene un solo borde a la vez y la tarea se cancela si se desconecta o cambia de mundo.
- Saber en qué ciudad está una posición recorre los territorios uno a uno: con pocas ciudades son unas pocas comparaciones, más barato que mantener un mapa de chunks.
- **Provisional:** el permiso `citycore.admin.expand` permite a un administrador expandir la ciudad en la que está, para probar la expansión antes de que exista la ciudadanía (paso 4). No forma parte del diseño funcional.

### Eliminación

1. Confirmación: `/cc delete <clave>` solo muestra un resumen (nombre, ciudadanos) y avisa de que no se puede deshacer; `/cc delete <clave> confirmar` borra.
2. La ciudad se marca "en eliminación" (una marca, no un estado): mientras tanto no se puede atacar, expandir, recibir ciudadanos ni cambiar su estado, spawn o especialización. La marca se guarda y sobrevive a un reinicio.
3. Se ejecutan los `deleteCityData` de todos los `CityDataParticipant` en orden de registro y, cuando terminan, todos los `verify`.
4. Si todos verifican: se borra la ciudad, se lanza `CityDeleted`, queda auditado y el nombre y la clave quedan libres.
5. Si alguno falla, no verifica o no responde en `cities.deletion-timeout` segundos: la ciudad queda como "eliminación incompleta" (visible en `/cc info` y `/cc list`), se informa al administrador de qué módulos fallaron y queda auditado. Repetir `/cc delete <clave> confirmar` reintenta; es seguro porque cada módulo borra solo lo que le queda.
6. Se conservan el registro de auditoría (es el historial) y los datos personales de los jugadores, que se quedan donde están y sin ciudad, sin volver a la fase inicial.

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

- `CityService`: `getCity(id)`, `getCityByKey(key)`, `getCityByPlayer(uuid)`, `getCities()`, `getState(id)`, `setState(id, state, cause)`, `getCapacity()`, `countCitizens(id)`, `canAcceptCitizens(id)`. La expansión no está en la API: solo la usa `/cc expand`, dentro del propio módulo (`ExpansionService`).
- `TerritoryService` (parte de SYS-01): `getTerritory(cityId)` y `getCityAt(world, x, z)`.
- `EconomyService` (stub): `getBalance(cityId)`, `charge(cityId, amount, reason)` → `OK | INSUFFICIENT_FUNDS | ERROR`, `refund(cityId, amount)`. En Alpha todo cobro da `OK` y se anota en la consola; el saldo es 0. Los montos son enteros (`long`) de GLICHTCOINS.
- `CityLevelService` (stub): `getLevel(cityId)`; evento `CityLevelChanged`. En Alpha todas las ciudades están en nivel 1 y el evento no se lanza.
- `JpService`: `getBalance(uuid)`, `add`, `spend`, `meets(uuid, requirement)`.
- `SiegeService`: `isUnderSiege(cityId)`; eventos `SiegeStarted`, `SiegeEnded(result)`, `SiegeCancelled`.
- `ResidenceAdapter`: `createRegion(cityId, bounds)`, `resizeRegion(cityId, bounds)`, `deleteRegion(cityId)`, `setProtection(cityId, enabled)` y `hasRegion(cityId)` (para verificar la eliminación). Se llaman en el hilo principal y devuelven `true` si la operación se hizo. `RegionBounds` (mundo, `minX`, `maxX`, `minZ`, `maxZ`) es propio de la integración, que solo depende de core.
  - **Provisional:** mientras no se integre el `.jar` de Residence 6.0.4.2, `PendingResidenceAdapter` guarda las regiones solo en memoria y anota cada operación en la consola; los territorios no protegen nada en el mundo.

## Configuración

| Clave | Significado | Valor |
| --- | --- | --- |
| `storage.file` | Archivo SQLite dentro de la carpeta del plugin | citycore.db |
| `storage.save-interval` | Segundos entre guardados automáticos | 5 (provisional) |
| `cities.max-cities` | Número máximo de ciudades | 4 (provisional) |
| `cities.capacity` | Capacidad máxima de ciudadanos de cada ciudad (la misma para todas) | 20 (provisional) |
| `cities.deletion-timeout` | Segundos que se espera a cada módulo al eliminar una ciudad | 30 (provisional) |
| `territory.initial-width` / `initial-length` | Tamaño inicial del territorio | [definir] |
| `territory.max-size-per-level` | Ancho y largo máximos por nivel | [definir] |
| `territory.min-distance` | Distancia mínima entre territorios | 0 |
| `territory.outline.show-on-change` | Mostrar el borde con partículas al crear y expandir | true |
| `territory.outline.duration` | Segundos que se ve el borde | 10 (provisional) |
| `territory.outline.spacing` | Bloques entre partículas del borde | 2 (provisional) |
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
