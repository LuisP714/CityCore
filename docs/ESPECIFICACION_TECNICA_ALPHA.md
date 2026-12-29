# CITYCORE — Especificación técnica Alpha

Plugin Paper modular de ciudades, ciudadanía, JP y asedios. Este documento es la fuente única para programarlo: todo valor numérico va en `config.yml` y se ajusta en pruebas, nunca en el código. Lo marcado **[definir]** aún no tiene valor.

## Arquitectura

- Plataforma: Minecraft 26.3 con Paper 26.3 (dependencia `paper-api` 26.3), Java 25. Opcionales: WorldGuard 7.0.20 o posterior (con WorldEdit) y Residence 5.1.4.1 (con CMILib).
  - WorldGuard protege el territorio de cada ciudad (una región por ciudad, solo para administración: los jugadores no la tocan). Residence queda libre para los jugadores: sus casas, subzonas y alquileres, siempre dentro de su ciudad. Las regiones de los dos plugins no chocan entre sí.
  - WorldGuard está en el repositorio público de EngineHub (`https://maven.enginehub.org/repo/`): Maven lo descarga solo. En el `pom.xml` va como `provided`.
  - El `.jar` de Residence no está en ningún repositorio público ni se sube a Git (`/*.jar` en `.gitignore`). Cada desarrollador lo deja en la raíz del proyecto y lo instala una vez en su repositorio local de Maven: `mvn install:install-file -Dfile=Residence5.1.4.1.jar -DgroupId=com.bekvon.bukkit -DartifactId=residence -Dversion=5.1.4.1 -Dpackaging=jar -DgeneratePom=true`. En el `pom.xml` va como `provided`: en el servidor lo aporta el plugin.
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
  - `/cc reload` (`citycore.admin.reload`) recarga los archivos apuntados en `ReloadRegistry` (en el `ServiceRegistry`), cada uno por separado y en orden: `messages.yml`, `config.yml` y los de los módulos (`economy.yml`, desde el paso 6.1, que el módulo apunta en su `onLoad`). Si un archivo tiene un error, se mantiene su versión anterior. Por eso los módulos leen los valores cuando los usan (o los vuelven a leer al recargar), sin copiarlos una sola vez al arrancar. `ConfigManager` sirve para cualquier archivo YAML: una instancia por archivo, y sus errores dicen el nombre del archivo.
- Mensajes (`core/message/MessageService`, en el `ServiceRegistry`):
  - Ningún texto que ve el jugador está en el código: todos están en `messages.yml`, en formato MiniMessage (incluido en Paper: colores con nombre o hexadecimales, estilos, degradados, texto al pasar el ratón). Los mensajes de la consola (logs y auditoría) sí van en el código: son para el administrador del servidor.
  - Cada mensaje tiene una clave (`expand.success`) y valores con nombre (`<city>`, `<cost>`). Los valores se insertan sin interpretar: un nombre de ciudad con etiquetas no puede colar formato. `<prefix>` se sustituye por la clave `prefix` en cualquier mensaje.
  - Si a `messages.yml` le falta una clave, se usa la del `.jar` (así una versión nueva del plugin no rompe un archivo personalizado); si no existe en ninguno, se muestra la clave y se avisa una vez en la consola. Un mensaje vacío no se envía.
  - Los servicios no escriben frases: lanzan `CityException` con la clave y sus valores, y el comando la traduce. Los estados y direcciones se pasan como enum y se traducen con `state.*` y `direction.*`; los fallos de eliminación son datos (módulo, motivo, detalle) que se traducen con `delete.failure.*`. La descripción de cada comando en `/cc help` sale de `help.commands.<nombre>` (si falta, la del código).
  - Una prueba comprueba que toda clave que usa el código existe en el `messages.yml` del plugin.
- Administración (`core/admin`):
  - Dos niveles de acceso en Alpha, declarados en `plugin.yml`: jugador, `citycore.<comando>` (permitido a todos por defecto), y administración, `citycore.admin.<comando>` (solo OP por defecto; `citycore.admin.*` los da todos).
  - Comandos de administración de ciudadanía (asignar o quitar ciudad a un jugador): definidos en el paso 4.4, `/cc citizen` con `citycore.admin.citizen` (ver "SYS-02 Ciudadanía", "Administración").
  - `AuditLog`: cada operación administrativa se registra con fecha, autor (nombre y UUID, o `CONSOLA`), acción y detalles. Se muestra en la consola con el prefijo `[Auditoría]` y se guarda en la tabla `core_audit` por lotes, con el ciclo del `AsyncSaver`; sin entradas nuevas no se accede a la base de datos. La retención (borrar entradas antiguas) está pendiente: en Alpha no se borra nada.

## Módulos

| Módulo | Responsabilidad | Depende de |
| --- | --- | --- |
| core | ModuleManager, ServiceRegistry, config, storage, comandos, temporizadores | — |
| jp (SYS-03) | Saldo, obtención, requisitos y costes de JP | core |
| cities (SYS-01) | Ciudades, estados, capacidad, territorio, expansión | core, economy, progression, region |
| citizenship (SYS-02) | Ciudadanía, GUI de selección, fase inicial | core, cities, jp, region (miembros de la región, paso 4.5) |
| security (SYS-04) | Gólems, asedios, vulnerabilidad, recuperación | core, cities, region, residence |
| economy (SYS-05) | Costes (`economy.yml`), saldos de los jugadores, tesoro y fondo colectivo de las ciudades | core |
| progression (SYS-06) | Nivel de ciudad y subida de nivel (paso 7.1) | core, economy, jp |
| ability | Sistema de habilidades (paso 9.2): enfriamiento, aviso previo, efecto, bloques y entidades temporales | core |
| infection | Infección del mundo (paso 11): apariciones naturales infectadas según la amenaza | core, cities, jp |
| reward (SYS-07) | Recompensas (`rewards.yml`): qué se gana por cada logro; por ahora, matar infectados | core, jp, infection |
| items (SYS-08, número pendiente de confirmar: decisión 7) | Ítems personalizados (`items.yml`): crearlos y reconocerlos, `/cc give` (paso 8.1) | core |
| integration/region | CityRegionAdapter: región de cada ciudad (WorldGuard) | core |
| integration/residence | CityResidences: regiones de Residence de los jugadores dentro de las ciudades | core, cities |

## Estados de ciudad

| Estado | Entra desde | Sale a |
| --- | --- | --- |
| Activa | Creación, En recuperación, En guerra (asedio cancelado al reiniciar) | En guerra, Inactiva, Bloqueada |
| En guerra | Activa (SYS-04 notifica el ataque) | En recuperación, al terminar el asedio gane quien gane; Activa si el asedio se cancela sin vencedor por un reinicio (paso 5.6) |
| En recuperación | En guerra | Activa, al terminar el cooldown |
| Inactiva / Bloqueada | Cualquier estado, por un administrador | Activa (por defecto), Inactiva o Bloqueada, según elija el administrador. Tienen prioridad y cancelan el asedio activo |

En recuperación: la ciudad no puede ser atacada y el PvP dentro de ella queda bloqueado. Es protección para los defensores y castigo para los atacantes derrotados; no hay sanciones por jugador.

Reglas de los cambios de estado:
- Un administrador puede poner Inactiva o Bloqueada desde cualquier estado. Si hay asedio, SYS-04 lo cancela al recibir `CityStateChanged`: sin vencedor y con los temporizadores detenidos.
- Desde Inactiva o Bloqueada, un administrador solo puede pasar a Activa, Inactiva o Bloqueada.
- En guerra y En recuperación solo las pone SYS-04 (Activa → En guerra → En recuperación → Activa); un administrador nunca, porque no habría asedio ni temporizador detrás. SYS-04 también puede pasar de En guerra a Activa cuando un reinicio cancela el asedio sin vencedor (paso 5.6; cambio de una línea en `CityStateMachine`).
- Para detener un asedio a mano se pone la ciudad Inactiva y después Activa.
- En Alpha, Inactiva y Bloqueada se comportan igual (no pueden ser atacadas, expandirse ni recibir ciudadanos nuevos); solo cambia el significado: Inactiva es una pausa temporal y Bloqueada una restricción o sanción.
- Poner el estado que la ciudad ya tiene no cambia nada.
- `CityStateChanged` indica el estado anterior, el nuevo y la causa (`SYSTEM` si lo pide SYS-04, `ADMIN` si lo pide un administrador).

## SYS-01 Ciudades

- Territorio: rectángulo alineado con X y Z (`minX`, `maxX`, `minZ`, `maxZ`), toda la altura del mundo, idéntico a la región de WorldGuard de la ciudad (una región por ciudad).
- Regiones de Residence de los jugadores: deben quedar enteras dentro de una ciudad. Por eso crear o expandir una ciudad falla (`territory.residence-cut`, con el nombre de la región) si el territorio nuevo dejaría una región de Residence a medias, con una parte dentro y otra fuera. Una región que queda entera dentro se permite. El módulo `residence` lo comprueba con `CityResidences.findCut`; cities lo busca en el `ServiceRegistry` en cada uso (no lo declara como dependencia porque `residence` depende de `cities`).
- Territorio inicial: centrado en el centro de la ciudad, con ancho y largo de config.
- Geometría del territorio:
  - Límites en coordenadas de bloque inclusivas: `minX = 0` y `maxX = 49` son 50 bloques. Ancho es el eje X (oeste-este) y largo el eje Z (norte-sur).
  - Centrado en el bloque del centro: `minX = centroX − ancho / 2` (división entera) y `maxX = minX + ancho − 1`; igual en Z. Con 50 de ancho y centro 0 va de −25 a 24.
  - `territory.min-distance` es el número de bloques libres que debe haber entre dos territorios. Con 0 pueden quedar pegados lado con lado, pero nunca solaparse. Territorios de mundos distintos no chocan.
  - En `territory.max-size-per-level`, si un nivel no tiene fila se usa la del nivel más alto definido por debajo.
- Crear una ciudad: se valida el territorio inicial (no supera el máximo del nivel 1 ni choca con otro territorio ni corta una región de Residence), después se crea la región de WorldGuard y, solo si todo fue bien, se guarda la ciudad. Si algo falla, no queda nada creado y el administrador ve el motivo (por ejemplo, con qué ciudad choca).
- Al eliminar una ciudad, su territorio se borra con ella y su región la borra el participante de la región (`RegionDataParticipant`). Las regiones de Residence de los jugadores no se borran: son suyas.
- Una ciudad sin territorio (creada en pruebas antes del paso 2.4) se avisa en la consola al arrancar: hay que eliminarla y volver a crearla.
- `/cc expand <n>`: solo un ciudadano dentro de su territorio y con la ciudad Activa. La dirección es la cardinal más cercana al yaw del jugador (se ignora el pitch); ese lado avanza `n` bloques. Yaw 0 = sur, 90 = oeste, 180 = norte, 270 = este; cada dirección cubre 45° a cada lado y en el límite exacto gana la siguiente en sentido horario (45° → oeste).
- Validaciones, en orden: `n` entero entre 1 y `expansion.max-per-command`; ancho y largo no superan el máximo del nivel; sin intersección con otro territorio (más `territory.min-distance`); sin cortar una región de Residence; cobro a economy; ampliar la región de WorldGuard. Si la región falla, se revierte el territorio y se devuelve el cobro. El territorio nuevo solo se guarda cuando la región confirma, así que "revertir" es no aplicarlo. Si falla una validación o el cobro, no se cobra nada ni cambia nada. Antes de validar se comprueba que la ciudad existe, está Activa, no está en eliminación y tiene territorio.
- Coste: se cobra la superficie plana nueva, `n × largo del lado que avanza × precio por bloque`. El precio depende del nivel de la ciudad: `costs.expansion-price-per-block` de `economy.yml`, que se pide a `EconomyCosts` (desde el paso 6.1; antes era la clave única `expansion.price-per-block` de `config.yml`). Ejemplo: avanzar 10 bloques un lado de 1000 bloques son 10 000 bloques nuevos; a 8 GLICHTCOINS por bloque, 80 000 GLICHTCOINS. La economía usa enteros: si el precio tiene decimales, el total se redondea hacia arriba (nunca se cobra de menos). Se cobra del fondo colectivo de la ciudad, no del jugador.
- Las expansiones de una misma ciudad se procesan de una en una. No hace falta una cola: todo el proceso (validar, cobrar, región) ocurre seguido en el hilo principal, así que dos expansiones nunca se mezclan. Si el cobro pasara a ser asíncrono, habría que añadir una cola por ciudad.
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
- Comandos de SYS-01: jugador, `info`, `list`, `expand` (`citycore.expand`; con `citycore.admin.expand`, también la ciudad en la que está un admin) y `border` (`citycore.border`); administración, `create`, `delete`, `setstate`, `setspawn` y `setspecialization`. Todas las operaciones de administración quedan en el registro de auditoría.
- Borde con partículas (ayuda visual, no es una regla de juego): al crear una ciudad y al expandir (si `territory.outline.show-on-change` es true), y con `/cc border [clave]` (sin clave, la ciudad en la que estás), se dibuja el perímetro del territorio durante `territory.outline.duration` segundos, una partícula cada `territory.outline.spacing` bloques; al expandir, el lado nuevo va en otro color. Para que sea barato: solo lo ve quien ejecuta el comando, la altura de cada punto se calcula una vez al empezar con el mapa de alturas, los chunks sin cargar se saltan (nunca se cargan para dibujar), cada jugador tiene un solo borde a la vez y la tarea se cancela si se desconecta o cambia de mundo.
- Saber en qué ciudad está una posición recorre los territorios uno a uno: con pocas ciudades son unas pocas comparaciones, más barato que mantener un mapa de chunks.
- Expansión por un administrador: con `citycore.admin.expand` se expande la ciudad en la que está sin ser ciudadano, para arreglar territorios sin ocupar una plaza ni quedar marcado como "ya tuvo ciudad". Las validaciones y el cobro son los mismos y se audita como `city.expand`. (Nació provisional en el paso 2.5; se dejó definitivo en el paso 4.6, a confirmar con Lucho.)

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
- Terreno natural: altura de generación del mundo, nunca las construcciones. **Verificado (paso 4.2): `HeightMap.WORLD_SURFACE_WG` no sirve.** Existe en Paper 26.3, pero Minecraft solo conserva los mapas "WG" mientras genera el chunk; en un chunk ya generado se recalculan con los bloques actuales (construcciones y pozos incluidos), y la API de Paper no da la altura generada. Con la superficie actual, cavar un pozo bajaría la superficie con el jugador y no habría límite. Solución aprobada:
  - La superficie se apunta una vez por chunk y ya no cambia: 256 alturas (una por columna) en el `PersistentDataContainer` del chunk (`citycore:natural-height`), guardadas con el mundo.
  - Chunk nuevo: se apunta al generarse (`ChunkLoadEvent` con `isNewChunk`, solo mundos normales), antes de que nadie construya. Es exacto.
  - Chunk que ya existía: se apunta la primera vez que un jugador en fase inicial rompe un bloque en él. Si ya había construcciones o pozos, el valor queda desviado (aceptado en Alpha).
  - Mapa de altura: `MOTION_BLOCKING_NO_LEAVES` (sin hojas; el agua cuenta como superficie, como en `WORLD_SURFACE_WG`).
- Profundidad (paso 4.2): un jugador en fase inicial no puede romper un bloque si `altura natural − Y del bloque > citizenship.initial-phase.max-depth` (con 30 y superficie en Y 64 se mina hasta Y 34). Solo en mundos normales (en el Nether la superficie sería el techo de bedrock).
- Nether y End (paso 4.2): a un jugador en fase inicial se le cancela cualquier viaje a esas dimensiones desde otro mundo, por portal o por teletransporte (así `/tpa` o `/tp` no se lo saltan). Los teletransportes dentro del mismo mundo (perlas de ender) no se tocan. Quien ya estaba allí (por ejemplo, antes de instalar el plugin) no se expulsa: solo no puede volver a entrar.
- Crear regiones (paso 4.2): a todo jugador sin ciudad (en fase inicial o que la perdió) se le quita el permiso de Residence `residence.create` con un `PermissionAttachment` de Bukkit, y se le devuelve al entrar en una ciudad. No hace falta tocar la API de Residence. Al ciudadano que lo recupera, `ResidenceClaimListener` (módulo `residence`) solo le deja crear regiones enteras dentro de su propia ciudad (ver "Regiones de Residence de los jugadores"). Se recalcula al conectarse y con `CitizenJoined` / `CitizenRemoved`.
- Los avisos de la fase inicial van a la barra de acción (`initial-phase.*` en `messages.yml`): un portal puede reintentar el viaje muchas veces seguidas.
- `citycore.admin.initialphase.bypass` libra de las restricciones de la fase inicial y de no tener ciudad. Nadie lo tiene por defecto (tampoco los OP), como `citycore.admin.jp.bypass`, para poder probar con una cuenta OP. Se comprueba en cada acción; para el permiso de crear regiones, al conectarse o al cambiar de ciudad.
- Jugador sin ciudad (Alpha): no vuelve a la fase inicial, no puede crear regiones y solo un administrador le asigna ciudad.

### Ingreso por GUI (paso 4.3)

- Puede elegir ciudad quien nunca ha tenido ciudad y tiene la selección desbloqueada. Quien perdió su ciudad no elige: solo un administrador se la asigna (paso 4.4).
- Requisito de JP (`citizenship.join-requirement`): es un mínimo, se comprueba con `JpService.meets` y **no se gasta**. La primera vez que el saldo llega al requisito, la selección queda **desbloqueada para siempre** (tabla `citizenship_unlocked`, migración 2 del módulo): si luego gasta JP y baja del requisito, puede seguir eligiendo ("no tendrá que volver a reunir los JP"). Se comprueba al conectarse y con `JpChanged` cuando el saldo sube; al desbloquearse se avisa (`selection.unlocked`).
- La GUI es un inventario de cofre con un objeto por ciudad (nombre, habitantes/capacidad, estado): verde si acepta ciudadanos (`canAcceptCitizens`) y rojo si no. Al hacer clic se llama a `join`: con `OK` se cierra, se avisa y se teletransporta al spawn de la ciudad; con `CITY_FULL` o `CITY_NOT_ACCEPTING` se avisa y se redibuja. Nadie puede sacar ni meter objetos en ella.
- Cuándo se abre: al conectarse (así, si se desconecta antes de elegir, por salir, Alt+F4 o una caída, al volver se abre otra vez), al desbloquearse la selección estando conectado y al reaparecer tras morir.
- **Si la cierra, se reabre sola** un tick después (Bukkit no deja abrir un inventario dentro del evento de cierre). Excepción, para que nadie quede atrapado (R11, "deberá esperar"): si ninguna ciudad acepta ciudadanos, se le deja cerrarla con un aviso (`selection.waiting`), y se le vuelve a abrir sola cuando puede haber plaza (`CitizenRemoved`, `CityStateChanged`, `CityCreated`). A quien la tiene abierta se le redibuja con cualquier cambio de ciudades o ciudadanos.
- **Mientras elige, el jugador es invulnerable** (se cancela todo daño), también durante el tick en que la GUI se reabre. Deja de serlo al elegir, al cerrarla sin reapertura, al morir o al desconectarse. (Decisión del equipo, paso 4.3: no figura en el análisis funcional.)
- Quien tiene `citycore.admin.initialphase.bypass` no recibe la GUI automáticamente.
- Al apagar el plugin se cierra la GUI a quien la tenga abierta (si no, nadie cancelaría los clics).

### Administración (paso 4.4)

- Un solo subcomando con el permiso `citycore.admin.citizen` (solo OP por defecto, incluido en `citycore.admin.*`):
  - `/cc citizen <jugador>`: muestra su ciudad, o si no tiene (ya tuvo una) o está en fase inicial.
  - `/cc citizen set <jugador> <ciudad>`: asigna la ciudad (por su clave de comando); si ya tenía otra, la reasigna.
  - `/cc citizen remove <jugador>`: le quita la ciudad.
- Asignar usa la misma regla que la GUI: la ciudad debe aceptar ciudadanos (`canAcceptCitizens`: capacidad, estado y eliminación). La capacidad nunca se supera, ni por un administrador (R10). Tampoco se puede asignar a una ciudad En guerra, Inactiva, Bloqueada o en eliminación (decisión del paso 4.4: si no, sería una forma de meter defensores durante un asedio).
- Reasignar (`CitizenshipServiceImpl.reassign`): primero se comprueba que la ciudad nueva lo acepta y solo entonces se quita la anterior; si la nueva lo rechaza no cambia nada y el jugador no se queda sin ciudad. Se lanzan `CitizenRemoved` y `CitizenJoined`. Asignar la ciudad que ya tiene no hace nada. Asignar a un jugador en fase inicial la termina (y se le cierra la GUI si la tenía abierta).
- Quitar: el jugador conserva sus datos, se queda donde está y queda sin ciudad; no vuelve a la fase inicial.
- Funciona con jugadores desconectados (la ciudadanía está en memoria; se buscan por nombre sin consultar a internet, como `/cc jp`, y deben haber entrado alguna vez). Si está conectado se le avisa y, al asignarle ciudad, se le teletransporta al spawn. Un desconectado no se teletransporta al volver (decisión del paso 4.4: haría falta guardar un teletransporte pendiente).
- Auditoría: `citizen.set` (jugador, ciudad, anterior) y `citizen.remove` (jugador, ciudad).

### Región de la ciudad y eliminación (paso 4.5)

- Cada ciudadano es miembro de la región de WorldGuard de su ciudad (`CityRegionAdapter.addMember`), así puede construir en ella. `CitizenRegionSync` lo mantiene: con `CitizenJoined` lo añade, con `CitizenRemoved` lo quita de la región de la ciudad que deja (también al reasignar y al eliminar la ciudad), y al arrancar añade a todos los ciudadanos actuales (cubre a los que entraron antes del paso 4.5 y las regiones que SYS-01 recrea al arrancar; añadir a quien ya es miembro no cambia nada). Si la región falla solo se avisa en la consola: la ciudadanía no se deshace.
- Por eso `citizenship` depende también del módulo `region`.
- Eliminación de una ciudad: el `CityDataParticipant` de SYS-02 (`CitizenshipDataParticipant`) quita la ciudad a todos sus ciudadanos con el motivo "ciudad eliminada" (cada uno lanza `CitizenRemoved`) y avisa a los conectados (`citizen.city-deleted`). Quedan sin ciudad, donde estén, sin volver a la fase inicial, y conservan sus datos personales. `verify` comprueba que la ciudad ya no tiene ciudadanos. Los datos están en memoria: se borran al momento y el `AsyncSaver` guarda las filas después.
- El participante de la región se registra antes, así que la región ya está borrada cuando se retiran los ciudadanos: `removeMember` sobre una región que no existe cuenta como hecho.

### Datos y servicio (paso 4.1)

- Tabla `citizenship_members` (`player_id` clave, `city_id`), con migración propia del módulo `citizenship`. Una fila por jugador que ha pertenecido alguna vez a una ciudad: con `city_id` es ciudadano de esa ciudad; con `city_id` NULL tuvo ciudad y ya no tiene. Sin fila, nunca tuvo ciudad (fase inicial). Las filas no se borran: quitar la ciudad pone `city_id` a NULL, así se sabe que no vuelve a la fase inicial.
- `city_id` no es clave foránea a `cities` (es una tabla de otro módulo): al eliminar una ciudad, la ciudadanía la retira el `CityDataParticipant` de SYS-02 (paso 4.5).
- Los datos se cargan enteros al arrancar (solo hay filas de quien tuvo ciudad) y viven en memoria, con un índice ciudad → ciudadanos para contar sin recorrer todo. Se guardan con el `AsyncSaver` (solo lo que cambió). Todo en el hilo principal.
- `CitizenshipServiceImpl` se registra en el `ServiceRegistry` como `CitizenshipService` y como `CitizenLookup`: desde el paso 4.1, SYS-01 ve los ciudadanos (`countCitizens`, `getCityByPlayer`, `canAcceptCitizens`).
- Entrar en una ciudad (solo dentro del módulo: GUI y comandos de administración) devuelve `JoinResult`, por este orden: `CITY_NOT_FOUND` (no existe), `ALREADY_CITIZEN` (ya tiene ciudad, esta u otra; para cambiar hay que quitarla antes), `CITY_FULL` o `CITY_NOT_ACCEPTING` (no pasa `canAcceptCitizens`: llena, o por estado o eliminación), `OK`. Si entra, se lanza `CitizenJoined`. Quitar la ciudad lanza `CitizenRemoved` y no hace nada si el jugador no tenía.
- Al arrancar se avisa en la consola si hay ciudadanos de una ciudad que ya no existe; no se cambia nada automáticamente.

## SYS-03 JP

- Saldo por jugador con operaciones atómicas. La obtención por actividad usa probabilidades y cantidades de config, con antiexploit.
- SYS-03 valida solo requisitos basados en JP (minerales, herramientas, armas, armaduras). No aplica restricciones de fase inicial.
- El requisito se comprueba antes de la acción y la bloquea si no se cumple. Al minar, el descuento ocurre solo tras confirmar que la rotura no fue cancelada (`BlockBreakEvent` en `MONITOR` con `ignoreCancelled`).
- Equipar armadura se bloquea por clic en inventario (incluido shift-click, tecla numérica, F y arrastrar), clic derecho y dispensador. Sin red de seguridad con `PlayerArmorChangeEvent` (paso 3.3): ese evento también salta al entrar al servidor y le quitaría la armadura a quien ya la llevaba puesta.
- Si el saldo baja de un requisito, el ítem queda inutilizable; nunca se destruye.

### Saldo (paso 3.1)
- Saldo entero (`long`) por jugador, nunca negativo. Un jugador sin fila en la tabla `jp_balances` tiene 0 JP; no se escribe nada hasta que cambia.
- `spend` comprueba y descuenta en un único paso, en el hilo principal: devuelve `OK` o `INSUFFICIENT` y, si no alcanza, no cambia nada. `add` es una suma saturada (no puede dar la vuelta a negativo). Todo cambio lanza `JpChanged` (jugador, saldo anterior y nuevo, motivo); cargar un saldo no es un cambio.
- Carga por jugador: el saldo se lee en `AsyncPlayerPreLoginEvent` (Paper lo lanza fuera del hilo principal, así que puede esperar a la base de datos), antes de que el jugador entre al mundo. Si la base de datos no responde, se rechaza la conexión con un mensaje (`jp.load-failed`) en vez de dejar entrar a alguien sin saldo. Los jugadores ya conectados al activar el plugin se cargan en el arranque.
- Un saldo cargado no se saca de memoria hasta el reinicio (~100 bytes por jugador; 10 000 jugadores ≈ 1 MB). Así lo que hay en memoria siempre es correcto y la base de datos solo se escribe desde ahí: no hay carreras al salir y volver a entrar antes de un guardado, ni entre un admin y una conexión simultánea.
- La API (`JpService`) es para jugadores con el saldo cargado (todo jugador conectado lo está); con uno no cargado lanza `IllegalStateException`.
- Comandos: `/cc jp` muestra tu saldo (`citycore.jp`, todos). Con `citycore.admin.jp`: `/cc jp <jugador>` y `/cc jp give|take|set <jugador> <cantidad>` (`take` no baja de 0), quedan en la auditoría. Funcionan con jugadores desconectados que hayan entrado alguna vez: su saldo se lee en el hilo de la base de datos y la operación se hace al llegar (los nombres se buscan sin consultar a Mojang).
- Los JP son personales: no se borran al eliminar una ciudad. En Alpha no hay JP colectivos, así que SYS-03 no es participante de la eliminación de ciudades.

### JP ganados en total (paso 6.0)
- Además del saldo, cada jugador tiene sus **JP ganados en total** (historial), en la columna `total_earned` de `jp_balances` (migración 2 del módulo; los jugadores ya guardados empiezan en 0). Se cargan, se guardan y se quedan en memoria junto con el saldo.
- Suben con `add` (la obtención y `/cc jp give`, que sirve para premios); nunca bajan. `spend` no los toca, ni las correcciones de un admin (`take` y `set`). Cambiar solo el total (saldo ya en el máximo) no lanza `JpChanged`.
- Son lo que mide el requisito de JP para subir de nivel la ciudad (SYS-06, paso 7.1): medir el saldo haría que los jugadores dejaran de gastar JP para no frenar a su ciudad. Como el saldo, solo están en memoria para jugadores cargados; los de ciudadanos activos que no han entrado desde el arranque se leerán de la base de datos en el paso 7.1 (solo cuentan los activos: ver "SYS-06 Progresión").
- `/cc jp` y `/cc jp <jugador>` muestran el saldo y el total ganado.

### Requisitos, costes y obtención (pasos 3.2–3.4; decisiones confirmadas)
- Admins: el modo creativo y el permiso `citycore.admin.jp.bypass` ignoran requisitos y costes. El permiso no se da por defecto, tampoco a los OP: si no, al probar en supervivencia nunca se cobraría.
- `config.yml` agrupa materiales para no repetir: `jp.mining.<grupo>: { blocks: [...], require, cost }` y `jp.items.<grupo>: { items: [...], require, craft-cost }`. Lo que no aparece es libre (carbón, madera, piedra). Valores `# PROVISIONAL`.
- Minería: requisito y saldo se comprueban al romper; el coste se descuenta en `MONITOR` solo si la rotura no se canceló.
  - Paso 3.2: hace falta llegar al requisito (`require`) y tener saldo para el coste (`cost`); si no, la rotura se cancela y se avisa con `jp.mining.requirement` o `jp.mining.cost`. El cobro se muestra en la barra de acción (`jp.mining.charged`), no en el chat.
  - Los bloques con regla no se rompen con explosiones (TNT, creepers, camas...): la explosión ocurre, pero esos bloques quedan intactos. Si no, se extraerían minerales sin JP (antiexploit, R14).
  - La tabla se arma una vez y se rehace solo si `config.yml` cambia (`/cc reload`); si la nueva tiene un error, se avisa y se mantiene la anterior. Al arrancar, un error en `jp.mining` impide activar el módulo con un mensaje claro.
  - Valores de prueba (`# PROVISIONAL`, se balancean en Alpha; mandan los de `config.yml`):

    | Grupo | Bloques | Requisito | Coste |
    | --- | --- | --- | --- |
    | cobre | `COPPER_ORE`, `DEEPSLATE_COPPER_ORE` | 5 | 1 |
    | hierro | `IRON_ORE`, `DEEPSLATE_IRON_ORE` | 10 | 1 |
    | redstone | `REDSTONE_ORE`, `DEEPSLATE_REDSTONE_ORE` | 20 | 1 |
    | oro | `GOLD_ORE`, `DEEPSLATE_GOLD_ORE`, `NETHER_GOLD_ORE` | 20 | 2 |
    | lapislazuli | `LAPIS_ORE`, `DEEPSLATE_LAPIS_ORE` | 25 | 2 |
    | cuarzo | `NETHER_QUARTZ_ORE` | 30 | 2 |
    | diamante | `DIAMOND_ORE`, `DEEPSLATE_DIAMOND_ORE` | 50 | 5 |
    | esmeralda | `EMERALD_ORE`, `DEEPSLATE_EMERALD_ORE` | 60 | 5 |
    | escombros-ancestrales | `ANCIENT_DEBRIS` | 80 | 10 |
- Fabricación incluye la mesa de herrería (mejora a netherita), para que no sea una forma de saltarse los requisitos. Shift-click: se cobra por unidad fabricada si el saldo alcanza para todas; si no, se bloquea.
  - Paso 3.3: se exige el requisito y se cobra `craft-cost` por unidad al sacar el resultado (mesa de crafteo y de herrería); el cobro sale en la barra de acción (`jp.craft.charged`). Un clic cuyo número de unidades no se puede saber (por ejemplo, Ctrl+Q) se cancela con un objeto con regla.
  - Reparar (juntar dos herramientas gastadas) o adornar en la herrería no es fabricar: si el mismo objeto ya está entre los materiales, no se cobra.
  - El crafter (crafteo automático) no fabrica objetos con regla: no hay jugador a quien cobrar.
- Equipar (paso 3.3): sin el requisito no se puede poner la pieza por ningún camino de vanilla (casilla de armadura con clic, tecla numérica, F o arrastrando; shift-click; clic derecho; dispensador). Equipar no cuesta JP; se cancela la acción y la pieza se queda donde estaba. Si el saldo baja después, lo ya equipado no se quita.
- "Usar" un objeto sin cumplir el requisito: romper bloques con la herramienta, golpear con el arma y disparar arco, ballesta o tridente. Lo demás queda libre.
  - Paso 3.3: el arco se frena al disparar (la flecha no se gasta), la ballesta al cargarla y el tridente al empezar a cargarlo (cancelarlo ya lanzado podría dejarlo fuera del inventario; también frena su impulso). Usar no cuesta JP.
- Valores de prueba de `jp.items` (`# PROVISIONAL`; mandan los de `config.yml`). Cada grupo de metal incluye espada, pico, hacha, pala, azada, lanza y las cuatro piezas de armadura:

  | Grupo | Objetos | Requisito | Coste de fabricar |
  | --- | --- | --- | --- |
  | cobre | herramientas, armas y armadura de cobre | 5 | 1 |
  | hierro | las de hierro y la cota de mallas (solo para equipar) | 10 | 2 |
  | ballesta | `CROSSBOW` | 15 | 2 |
  | oro | las de oro | 20 | 3 |
  | tridente | `TRIDENT` (no se fabrica) | 40 | 0 |
  | diamante | las de diamante | 50 | 8 |
  | mazo | `MACE` | 60 | 5 |
  | netherita | las de netherita (se cobra al mejorar en la herrería) | 80 | 15 |
- El aviso de requisito no cumplido sale como mucho una vez cada `jp.notice-cooldown` segundos por jugador, sin llenar el chat.
- Obtención en Alpha: minería de minerales (no cuentan los bloques colocados por jugadores), cosechar cultivos maduros, matar mobs y distancia recorrida; con probabilidad, cantidad y enfriamiento por actividad, todo `# PROVISIONAL`. La probabilidad según el saldo (R05) es una tabla de tramos configurable (por ejemplo, 0–99 JP ×1.0 y desde 100 ×0.5).
  - Paso 3.4: cada actividad tiene `chance` (0 a 1), `amount` y `cooldown` (segundos sin ganar de esa actividad tras ganar). Probabilidad final = `chance` × multiplicador del tramo del saldo (`jp.earning.balance-tiers`, el último tramo cuyo `from` no supera el saldo; debe haber uno con `from: 0`). En creativo no se gana JP. Al ganar se avisa en la barra de acción (`jp.earned.<actividad>`).
  - Minerales colocados por jugadores: su posición se apunta en los datos del chunk (PersistentDataContainer, `citycore:placed-ores`), no en la base de datos; al romperlos no dan JP y se borra la marca. Si un pistón los mueve, la marca se mueve con ellos.
  - Cosecha: solo cultivos maduros (`Ageable` con la edad máxima).
  - Mobs: solo hostiles (`Enemy`) que mató un jugador; no cuentan los de los orígenes en `jp.earning.mob-kill.excluded-spawn-reasons` (spawner, huevo, comandos).
  - Distancia: no se usa `PlayerMoveEvent`. Una vez por segundo se leen las estadísticas de vanilla caminar, correr y agacharse (que no cuentan botes, carritos, caballos, élitros, nadar ni teletransportes), con un tope por segundo (`max-per-second`). Cada `every` bloques se tira el dado. Lo acumulado no se guarda al reiniciar.
  - Valores de prueba (`# PROVISIONAL`; mandan los de `config.yml`):

    | Actividad | Detalle | Probabilidad | JP | Enfriamiento |
    | --- | --- | --- | --- | --- |
    | Minería comunes | carbón, cobre, hierro | 10 % | 1 | 0 |
    | Minería valiosos | oro, redstone, lapislázuli, cuarzo | 15 % | 1 | 0 |
    | Minería raros | diamante, esmeralda, escombros ancestrales | 50 % | 2 | 0 |
    | Cosecha | trigo, zanahoria, papa, remolacha, verruga, cacao | 3 % | 1 | 1 s |
    | Mobs hostiles | excluye spawner, huevo y comandos | 20 % | 1 | 3 s |
    | Distancia | cada 250 bloques, tope 20 bloques/s | 100 % | 1 | 0 |
    | Tramos | 0–99 JP ×1.0; desde 100 JP ×0.5 | | | |
- Fuera de Alpha por ahora (pendientes): exploración, matar jugadores, saqueos y misiones (requieren el antiexploit de combate y SYS-06).

## SYS-04 Seguridad

- Cada ciudad tiene un Gólem principal y Gólems secundarios (entidades marcadas con PDC).
- Un ataque empieza cuando un jugador no ciudadano daña un Gólem (cuerpo a cuerpo, proyectil o explosión que provocó) y la ciudad está Activa. El daño sin jugador responsable no cuenta. Si la ciudad no está Activa, sus Gólems son invulnerables a jugadores.
- Los atacantes ganan si matan al Gólem principal antes de que termine el temporizador de ataque (10 minutos por defecto, configurable). Los defensores ganan si el temporizador termina con el Gólem principal vivo.
- Flujo: primer golpe → En guerra + temporizador de ataque → si ganan los defensores, En recuperación; si ganan los atacantes, muere el Gólem principal, empieza el cronómetro de vulnerabilidad (configurable) y al terminar se restauran las defensas → En recuperación → Activa.
- Reinicio del servidor durante un asedio (Alpha): se cancela, se restauran defensas y no hay vencedor.

### Módulo y API (paso 5.1)

- Módulo `security`, depende de `cities`, `region` y `residence`. Al arrancar comprueba que `siege.attack-timer`, `siege.vulnerability`, `siege.cooldown-defenders-win` y `siege.cooldown-attackers-win` son mayores que 0 (en segundos) y registra `SiegeService` en el `ServiceRegistry`.
- Los asedios en curso viven solo en memoria (`SiegeManager`): se cancelan al reiniciar, así que no hay tabla de asedios.
- Eventos (hilo principal): `SiegeStarted` (ciudad y jugador que dio el primer golpe), `SiegeEnded` (ciudad y resultado `ATTACKERS_WIN` o `DEFENDERS_WIN`, enum `SiegeEnded.Result`), `SiegeCancelled` (ciudad y motivo, sin vencedor). La lista de atacantes no va en `SiegeEnded` (decisión del paso 5.2: hasta que existan las recompensas, fuera de Alpha).

### Gólems (paso 5.2)

- Cada ciudad tiene un Gólem principal (número 0) y los secundarios (números 1 en adelante) que dé el nivel de su Gólem (`security.golems.levels.<nivel>.secondary-count`, desde el paso 9.1). Cada uno lleva en su PDC su ciudad y su número: así se reconoce aunque el servidor se reinicie, sin depender del nombre ni del tipo.
- Tipo de entidad configurable (`security.golems.main-entity` y `secondary-entity`, por defecto `IRON_GOLEM`): cualquier criatura viva que se pueda crear. Otros tipos traen su comportamiento de vanilla (el Warden se entierra solo si no detecta nada y ataca a todo el mundo, ciudadanos incluidos), así que hay que probarlos antes. Una entidad personalizada de otro plugin (MythicMobs, ModelEngine...) necesitaría un adaptador aparte, como el de WorldGuard o el de Residence.
- Posición: el principal en el spawn de la ciudad; los secundarios repartidos en círculo a `security.golems.secondary-radius` bloques del spawn, sobre el suelo. Cada Gólem guarda su sitio: si después cambia el spawn, no se mueve.
- Se crean los que falten al crear la ciudad (`CityCreated`) y al arrancar (ciudades ya existentes, o si se sube `secondary-count`). Bajar la cantidad en `config.yml` no borra los que ya existen (solo bajar el nivel con `/cc golem set`, paso 9.1).
- Vida máxima: `main-health` y `secondary-health` del nivel del Gólem de la ciudad (paso 9.1). Al morir no sueltan objetos ni experiencia.
- Se mueven con la IA de su tipo (el Gólem de hierro se defiende y persigue), con correa: cada segundo, el que esté a más de `security.golems.leash-radius` bloques de su sitio vuelve a él teletransportado. Solo se revisan los chunks cargados; nunca se carga uno para esto.
- Solo reciben daño de jugadores (también proyectiles y explosiones que provocaron, según el `DamageSource`). Mobs, lava, caídas, ahogarse, etc. se cancelan. `/kill` y caer al vacío sí cuentan, para no dejarlos atascados. Qué daño de jugador inicia un asedio y la invulnerabilidad cuando la ciudad no está Activa son del paso 5.3.
- Reaparición (decisión 2): el principal reaparece al terminar la vulnerabilidad; un secundario que muere durante un asedio reaparece cuando el asedio termina o se cancela (pasos 5.4 a 5.6). Fuera de un asedio, cualquier Gólem que muera reaparece en su sitio al momento (en el paso 5.2, sin asedios, siempre).
- Si un Gólem falta aunque su chunk ya cargó sus entidades, se repone. Un Gólem marcado que no es el que apunta su fila (de una ciudad eliminada o un duplicado) se borra cuando se carga su chunk.
- Fin del asedio para quien sigue golpeando secundarios (decisión 4): al terminar el asedio la ciudad ya no está Activa y sus Gólems son invulnerables a jugadores, así que no tiene efecto.
- Datos: tabla `security_golems` (`city_id`, `slot`, `entity_id` o NULL si está muerto, `world`, `x`, `y`, `z`; clave `city_id` + `slot`), migración propia del módulo `security`. En memoria; el `AsyncSaver` guarda las filas que cambian.
- Eliminación de una ciudad: `GolemDataParticipant` quita del mundo sus Gólems cargados y borra sus filas; los de chunks sin cargar se borran al cargarse. `verify` comprueba que la ciudad ya no tiene Gólems.

### Detección del ataque (paso 5.3)

- `AttackListener` decide qué hacer con el daño de un jugador a un Gólem (golpe, proyectil o explosión que provocó; el responsable sale del `DamageSource` de Paper: el tirador de una flecha, quien encendió la TNT; un lobo domesticado o un creeper no cuentan como el jugador):
  - Ciudadano de la ciudad del Gólem (`CityService.getCityByPlayer`): se cancela y se avisa en la action bar (`golem.own-city`). Vale para el principal y los secundarios, en cualquier estado.
  - Ciudad en eliminación: invulnerable.
  - Asedio en curso en esa ciudad (`SiegeService.isUnderSiege`, mientras corre el temporizador de ataque): el golpe cuenta para el asedio.
  - Ciudad Activa: el golpe inicia un ataque (golpear un secundario también).
  - Cualquier otro caso (En recuperación, Inactiva, Bloqueada, o En guerra con el asedio ya resuelto, es decir, durante la vulnerabilidad): invulnerable, con aviso `golem.invulnerable` (ciudad y estado).
- SYS-04 tiene la última palabra sobre el daño de jugadores a sus Gólems: el listener actúa en prioridad `HIGH` y, si el golpe cuenta, lo permite aunque otro plugin (por ejemplo WorldGuard) lo hubiera cancelado. No toca ningún otro daño.
- No hay excepción para administradores: un OP sin ciudad que golpee un Gólem de una ciudad Activa también inicia un ataque.
- Un golpe solo cuenta como golpe de asedio si hay asedio y la ciudad sigue En guerra (si un administrador la pone Inactiva o Bloqueada en mitad del asedio, sus Gólems ya son invulnerables).

### Asedio (paso 5.4)

- `SiegeStateMachine` (lógica pura) guarda qué ciudades están en asedio y quién dio el primer golpe. Transiciones: empezar, ganan los atacantes, ganan los defensores, cancelar. Cada final solo vale si el asedio seguía en curso, así que solo hay un final: si el Gólem principal muere justo cuando vence el temporizador, gana el primero que llegue.
- Primer golpe a un Gólem de una ciudad Activa: `setState(AT_WAR, SYSTEM)`; si no cambia (por ejemplo, la ciudad entró en eliminación), no empieza nada. Después, temporizador de ataque `siege.attack-timer` (no persistente, id `siege:<ciudad>`, tipo `siege-attack`), `SiegeStarted` y aviso a todo el servidor (`siege.started`: ciudad, atacante, minutos redondeados hacia arriba). Un segundo "primer golpe" no reinicia nada.
- Muere el Gólem principal con el asedio en curso: se detiene el temporizador y ganan los atacantes (`SiegeEnded(ATTACKERS_WIN)`, aviso `siege.ended.attackers-win`). La muerte de un secundario no termina nada.
- Vence el temporizador con el principal vivo: ganan los defensores (`SiegeEnded(DEFENDERS_WIN)`, aviso `siege.ended.defenders-win`).
- Mientras dura el asedio, los Gólems muertos (secundarios) no reaparecen; reaparecen cuando el asedio termina.
- Al terminar: si ganan los atacantes, vulnerabilidad; si ganan los defensores, recuperación (paso 5.5).
- Cambio de estado por un administrador o reinicio durante un asedio o una vulnerabilidad: paso 5.6.

### Vulnerabilidad y recuperación (paso 5.5)

- Ganan los atacantes → `VulnerabilityService`: la protección de esa ciudad se apaga (solo esa ciudad) durante `siege.vulnerability`: su región de WorldGuard (`setProtection(cityId, false)`) y las casas de los jugadores dentro de ella (`CityResidences.open`), con aviso a todo el servidor (`siege.vulnerability.started`: ciudad, minutos). La ciudad sigue En guerra con el asedio ya resuelto: sus Gólems son invulnerables y el principal no reaparece; los secundarios sí (el asedio terminó). Los atacantes pueden saquear porque no hay protección.
- Al terminar la vulnerabilidad: `setProtection(cityId, true)` y `CityResidences.restore` (cada casa recupera exactamente los flags que tenía), el principal vuelve a reaparecer en su sitio, aviso `siege.vulnerability.ended` y empieza la recuperación con `siege.cooldown-attackers-win`. Si WorldGuard o Residence fallan al apagar o restaurar, se avisa en la consola y el ciclo sigue.
- Casas de los jugadores durante el saqueo (análisis funcional, apartado 7): se abren todas las regiones de Residence que tocan el territorio de la ciudad, con sus subzonas. Antes se guarda cómo estaba cada flag de `residence.protection-flags` (TRUE, FALSE o sin poner) en memoria y en la tabla `residence_flag_backups` (migración propia del módulo `residence`), y se ponen en TRUE. Al restaurar se devuelve cada flag tal cual y se borran las filas; dueños, miembros y el resto de flags nunca se tocan. Una casa que su dueño borre durante el saqueo se ignora. Si el servidor se apaga en pleno saqueo, la copia sigue en la base de datos y se restaura al arrancar (`ensureProtected`, ver el paso 5.6).
- Ganan los defensores → `RecoveryService` directamente, con `siege.cooldown-defenders-win`. La protección no se toca.
- Recuperación: `setState(RECOVERING, SYSTEM)` y temporizador persistente (`recovery:<ciudad>`, tipo `siege-recovery`): sobrevive a un reinicio con el tiempo que le quedaba. Al vencer, si la ciudad sigue En recuperación pasa a Activa (aviso `siege.recovery.ended`) y se puede atacar de nuevo; si un administrador cambió el estado mientras tanto, no se fuerza Activa.
- El temporizador de vulnerabilidad no es persistente (es parte del asedio, que se cancela al reiniciar; ver el paso 5.6).

### Cancelaciones (paso 5.6)

- Un administrador pone la ciudad Inactiva o Bloqueada (`CityStateChanged` con causa `ADMIN`), que tienen prioridad:
  - Asedio en curso: se cancela sin vencedor, se detiene el temporizador de ataque, `SiegeCancelled(ciudad, "admin")` y aviso a todo el servidor (`siege.cancelled`).
  - Vulnerabilidad: se detiene y se restaura la protección (región y casas), con el mismo aviso. Sin `SiegeCancelled`: ese asedio ya terminó con vencedor (`SiegeEnded`).
  - Recuperación: se detiene su temporizador, sin aviso; el estado lo decide el administrador.
  - Defensas restauradas: los Gólems muertos reaparecen (ya nada los retiene) y los vivos se curan del todo.
- Eliminación de una ciudad: `GolemDataParticipant` cancela primero el asedio, la vulnerabilidad o la recuperación (`SiegeCancelled(ciudad, "ciudad eliminada")` si había asedio), sin aviso y sin restaurar la región (ya la borró su participante). Las casas de los jugadores sí se restauran: siguen existiendo.
- Reinicio del servidor: ningún asedio ni vulnerabilidad sobrevive. Al arrancar:
  - Todas las ciudades (salvo las que están en eliminación) recuperan la protección: `setProtection(true)` en su región y `CityResidences.restore` para las casas que quedaron abiertas. Ojo: esto quita en cada arranque los flags de `region.siege-open-flags` que un administrador hubiera puesto a mano en una región de ciudad.
  - Una ciudad En guerra pasa a Activa (`setState(ACTIVE, SYSTEM)`), sin vencedor: `SiegeCancelled(ciudad, "reinicio")`, aviso en la consola y Gólems curados.
  - Una ciudad En recuperación sin temporizador pasa a Activa (no se sabe cuánto le quedaba). Con temporizador, sigue con el tiempo que le quedaba.
- Al apagar el plugin también se restaura la protección de las ciudades vulnerables (primera red de seguridad; si el servidor se cae, lo arregla el arranque).
- PvP (`PvpBlockListener`, R13): se cancela el daño entre jugadores (golpe, flecha, poción...; el responsable sale del `DamageSource`) si la víctima o el atacante están dentro del territorio de una ciudad En recuperación, con aviso `pvp.recovering` en la action bar del atacante. Hacerse daño a uno mismo no cuenta. Fuera de la recuperación no se toca el PvP (reglas del servidor, de WorldGuard y de Residence).

### Comandos (paso 5.7)

- `/cc siege [ciudad]` (permiso `citycore.siege`, todos por defecto): fase de seguridad de la ciudad indicada por su clave o, sin argumento, de la ciudad en la que está el jugador. Fases: asedio, vulnerable, en recuperación (cada una con su tiempo restante, `m:ss` o `h:mm:ss`, redondeado hacia arriba al segundo) o ninguna (con el estado de la ciudad). Mensajes `siege.status.*`.
- `/cc golems <ciudad>` (permiso `citycore.admin.golems`, op): lista los Gólems de la ciudad con su estado (vivo con su vida, chunk sin cargar, muerto) y su posición de guardia. Mensajes `golems.*`.
- `/cc golems <ciudad> move` (solo jugadores): recoloca la posición de guardia en el punto del jugador: el principal en el punto exacto, los secundarios en círculo a `security.golems.secondary-radius`, sobre el suelo. Los vivos con el chunk cargado se teletransportan, los de chunks sin cargar solo cambian su posición guardada, los muertos aparecen. Auditoría `golems.move`.
- `/cc golems <ciudad> respawn`: hace aparecer los Gólems que faltan y cura a todos. Auditoría `golems.respawn`.
- `move` y `respawn` se rechazan con la ciudad en eliminación (`city.being-deleted`) o durante un asedio o la vulnerabilidad (`golems.busy`): no deben cambiar el resultado de un asedio.

### Nivel del Gólem (Fase 2, paso 9.1)

- **Dos progresiones separadas:** el nivel del Gólem es un dato propio de cada ciudad, guardado por `security/` (tabla `security_golem_levels`: `city_id`, `level`; migración 2 del módulo `security`). Una ciudad sin fila tiene el Gólem en el nivel 1. En memoria; el `AsyncSaver` guarda los cambios. Al eliminar la ciudad, `GolemDataParticipant` borra también su nivel.
- **Valores por nivel** en `security.golems.levels.<nivel>`: `main-health`, `secondary-count`, `secondary-health`. El nivel 1 es obligatorio y los niveles van seguidos (como `cities.levels`); se comprueban al arrancar y se leen en cada uso. Un nivel guardado por encima del máximo de la tabla usa el del máximo. Las claves de habilidades (`unlocks`, `ability-slots`) son del 9.3 y la del modelo, del 9.4.
- **Mejorar** (`GolemLevelService.upgrade`), comprobaciones en este orden: la ciudad existe y no está en eliminación → hay nivel siguiente en la tabla (`MAX_LEVEL`) → no supera `CityLevelService.getMaxGolemLevel` (`CITY_LEVEL_TOO_LOW`) → tiene coste en `costs.golem-level` (`NO_COST`; al arrancar se avisa en la consola de los niveles sin coste) → la ciudad está **Activa** (`NOT_ACTIVE`: así no se mejora durante un asedio, la vulnerabilidad ni la recuperación, ni Inactiva o Bloqueada, igual que al subir la ciudad) → el fondo alcanza. Después cobra del fondo (`EconomyService.charge`, va al tesoro) y aplica el nivel. Todo en el hilo principal de una vez.
- **Aplicar un nivel** (`GolemManager.applyLevel`): los secundarios que sobren (solo si un admin baja el nivel) se quitan; los secundarios se recolocan en círculo alrededor del principal con los nuevos (como `/cc golems move` en la posición del principal); los vivos y cargados ajustan su vida máxima **conservando la proporción** (al 50 % de 200 → al 50 % de 300). Los de chunks sin cargar se ajustan cuando se cargan (también si `/cc reload` cambió la vida).
- **Si un admin baja el nivel de la ciudad** por debajo del Gólem actual: el Gólem se queda como está (no baja ni se devuelve el dinero), pero no puede mejorar más.
- **API para el menú (10.3):** `GolemLevelService` (`getLevel`, `check`, `upgrade`) y el record `GolemUpgrade` (nivel actual, siguiente, coste, máximo permitido y `Blocker`).
- **Comando temporal** (hasta el 10.3): `/cc golem [ciudad]` (permiso `citycore.golem`, todos: nivel, valores, lo que da el siguiente y qué falta), `/cc golem up` (cualquier ciudadano, su ciudad; aviso `golem-level.upgraded` a los ciudadanos conectados), `/cc golem set <ciudad> <nivel>` (permiso `citycore.admin.golem`, op: sin coste, entre 1 y lo que permite la ciudad; rechazado En guerra (`golem-level.busy`); auditoría `golem.set`). Mensajes `golem-level.*`.
- `security` depende también de `economy` y `progression` (ninguno de los dos depende de `security`).

### Habilidades del Gólem (Fase 2, pasos 9.2 y 9.3): decidido, detalles a acordar con Mardaks
Cambio respecto a la propuesta de la Fase 2: las habilidades ya no vienen fijas con cada nivel, sino que **cada ciudad las compra** de un catálogo. Explicación para los jugadores en el análisis funcional (SYS-04 §4).
- **Nivel 1 del Gólem:** sin habilidades especiales (solo el comportamiento de vanilla). La Lentitud deja de venir de serie.
- **Desde el nivel 2**, cada nivel del Gólem desbloquea habilidades nuevas en el catálogo (se suman a las anteriores) y da más **espacios** (máximo de habilidades a la vez). Espacios provisionales: nivel 1 → 0, nivel 2 → 2, nivel 3 → 4. Para niveles por encima del 3 se decidirá en pruebas si suben de 2 en 2 o se duplican. Propuesta de claves (de Mardaks): `security.golems.levels.<nivel>.ability-slots` y `security.golems.levels.<nivel>.unlocks: [habilidades]`.
- **Compra:** con el fondo colectivo de la ciudad (`EconomyService.charge`), cualquier ciudadano (como al subir de nivel), nunca durante un asedio, la vulnerabilidad ni la recuperación. Comprueba que la habilidad esté desbloqueada por el nivel del Gólem, que no esté ya comprada y que quede un espacio libre.
- **Permanente:** cada habilidad comprada ocupa un espacio para siempre; por ahora no se pueden cambiar. `security/` guarda las habilidades compradas de cada ciudad y las borra al eliminarla (su `CityDataParticipant`).
- **Precio propio de cada habilidad** en `economy.yml`: `costs.golem-abilities.<habilidad>`. Lucho lo añade a `EconomyCosts` (por ejemplo, `golemAbilityCost(habilidad)` → `OptionalLong`; vacío = no se puede comprar) al empezar el 9.3.
- **Sistema de habilidades reutilizable (9.2):** cada habilidad recibe quién la lanza (`LivingEntity`) y no sabe si es un Gólem o un jugador; lo que la dispara va aparte (el Gólem, por eventos del asedio: al recibir un golpe, con poca vida o cada cierto tiempo; un jugador, en el futuro, con un ítem). Así las habilidades probadas en el Gólem sirven después para un modo de juego con habilidades (SkyWars competitivo) y para la infección.
- **Reglas de todas:** solo durante un asedio; enfriamiento propio; aviso con sonido o partículas un instante antes; efectos breves, sin muertes instantáneas ni aturdimientos largos; activadas por eventos, nunca revisando entidades en cada tick (las zonas buscan entidades una vez al activarse, o cada cierto tiempo configurable si duran, como el Humo). Las que ponen bloques (muro, fuego) los apuntan y los devuelven a su estado al terminar, también si el servidor se apaga a mitad; no rompen bloques ni regiones protegidas.
- **Catálogo** (amplio a propósito; no todas se usarán): Lentitud, Empuje en área, Invocación, Señuelos (matarlos no cuenta para el asedio), Desviar proyectiles, Muro (muro temporal de bloques que corta el paso), Humo (nube con ceguera dentro), Destello (ceguera breve a quien mira al Gólem), Onda sísmica (línea en el suelo que lanza o ralentiza), Revelar (los atacantes cercanos brillan a través de las paredes), Zona de fuego (línea de fuego temporal), Curación (de los Gólems secundarios), Torreta (temporal, dispara a los atacantes) y Atracción (tira de un atacante lejano hacia el Gólem).
- **Pendiente:** qué habilidades entran en la primera tanda, en qué nivel se desbloquea cada una (propuesta: que el nivel 2 ya desbloquee 4 o 5 para elegir 2) y su precio; duración, enfriamiento y fuerza (decisión 4 del flujo).

### Sistema de habilidades (paso 9.2, módulo `ability`)
Módulo propio (no `core/`), que solo depende de core. Lo usan `security/` (9.3) y `infection/` (11.4) a través de `ability/api/`.
- **API:** `AbilityService.cast(habilidad, AbilityContext)` → `CastResult` (`CAST`, `ON_COOLDOWN`, `UNKNOWN`, `INVALID_CASTER`); `isReady`, `remainingCooldownMillis`, `clearCooldowns`, `abilityIds`. `AbilityContext`: quien la lanza (`LivingEntity`), objetivo y causa opcionales, la regla de quién es enemigo y la de quién es aliado (por defecto nadie; `withAllies`), que decide quien la dispara. Quien la dispara decide **cuándo**; el sistema pone lo común.
- **Lanzar:** existe y está configurada → quien la lanza sigue vivo → no está en enfriamiento → empieza el enfriamiento → aviso previo (si `warning` > 0: sonido y partículas sobre quien la lanza, iguales para todas) → efecto tras `warning` (si quien la lanza murió mientras tanto, no pasa nada). Un error en una habilidad se anota en la consola y no afecta a quien la lanzó.
- **Enfriamientos:** solo en memoria, por lanzador y habilidad (un reinicio los borra). Los terminados se borran cada minuto.
- **Bloques temporales:** solo en aire o bloques reemplazables (no rompen nada ni entran en regiones de otros por la fuerza); mientras están puestos no se pueden romper, quemar, mover con pistones ni volar con explosiones, y no sueltan objetos. Al terminar vuelven a lo que había (si nadie los cambió). Se apuntan en la tabla `ability_temp_blocks` y se devuelven al arrancar si el servidor se cayó; al apagar se devuelven todos.
- **Entidades temporales:** marca en su PDC y no se guardan con el chunk; las marcadas que aparezcan sin estar vivas en memoria se borran al cargarse. No sueltan botín ni experiencia y solo persiguen a los enemigos de quien las creó. Su origen es `CUSTOM`, que está en `jp.earning.mob-kill.excluded-spawn-reasons` (no dan JP).
- **`abilities.yml`** (se recarga con `/cc reload`; con un error se mantienen los valores anteriores): `warning.sound` (clave de sonido), `warning.particle` (partícula simple), `warning.particle-count`, `test-command.target-range`, y en `abilities.<habilidad>`: `cooldown` y `warning` (segundos) más los valores propios. Una habilidad programada que no está en el archivo queda desactivada; una del archivo aún no programada se ignora (las dos se avisan en la consola). Todos los valores son provisionales.
- **`/cc ability [habilidad]`** (permiso `citycore.admin.ability`): prueba una habilidad sin Gólem; quien lo usa la lanza, el objetivo es la criatura a la que mira y enemigo es cualquier otra criatura viva; no espera el enfriamiento. Sin argumento, lista las disponibles.
- **Subpasos:** 9.2a base + Lentitud; 9.2b Empuje en área, Humo, Muro, Invocación y Desviar proyectiles; 9.2c el resto del catálogo.
- **Habilidades programadas** (id en `abilities.yml`: valores propios, además de `cooldown` y `warning`):
  - Lentitud (`lentitud`: `duration`, `level`): Lentitud al objetivo, si es enemigo.
  - Empuje en área (`empuje`: `radius`, `strength`, `lift`): aleja a los enemigos cercanos y los levanta un poco; busca entidades una vez.
  - Humo (`humo`: `radius`, `duration`, `blindness`, `check-every`, `particle`, `puffs`, `puff-particles`, `puff-spread`): semiesfera de humo tan alta como su radio, fija donde se lanzó. No usa la nube de vanilla (es plana). Cada `check-every` pone bocanadas de partículas al azar dentro (el mismo número en cada altura, para que se vea hasta arriba; cada bocanada es un solo paquete con varias partículas que reparte el juego del jugador) y busca una vez a quién hay dentro: ceguera solo a los enemigos, renovada en cada revisión.
  - Muro (`muro`: `distance`, `width`, `height`, `block`, `duration`): muro temporal entre quien la lanza y su objetivo (o hacia donde mira), ajustado al eje más cercano para que no tenga huecos; nunca en bloques ocupados por una criatura (no encierra a nadie).
  - Invocación (`invocacion`: `entity`, `count`, `radius`, `duration`): criaturas temporales alrededor que van a por el objetivo; no les hace daño el fuego ni se ven ardiendo (resistencia al fuego invisible mientras duran y `setVisualFire(FALSE)`; en esta versión ni `setShouldBurnInDay` ni cancelar `EntityCombustEvent` evitan el fuego del sol); no desaparecen por distancia (las quita la habilidad).
  - Desviar proyectiles (`desviar`: `duration`, `speed-multiplier`): escudo temporal; los proyectiles que alcanzan a quien la lanza se cancelan y rebotan hacia atrás con él como tirador (el daño que hagan es suyo).
  - Señuelos (`senuelos`: `count`, `radius`, `health`, `duration`, `invisibility`): copias quietas (sin IA) del mismo tipo que quien la lanza, con poca vida; quien la lanza se vuelve invisible (`invisibility` 0 = no). Si su tipo no se puede crear (un jugador), no hace nada. Matarlas no debe contar para el asedio: `isAbilityEntity`.
  - Destello (`destello`: `radius`, `angle`, `duration`, `particle`, `particle-count`): ceguera breve a los enemigos cercanos que miran a quien la lanza (dentro del cono de `angle` grados) y lo tienen a la vista.
  - Onda sísmica (`onda`: `length`, `width`, `step-every`, `lift`, `slowness`, `slowness-level`, `height`, `particle`, `particles`): avanza por el suelo un bloque cada `step-every` hacia el objetivo (o hacia donde mira); cada paso busca solo alrededor de ese punto; lanza hacia arriba y ralentiza a cada enemigo una sola vez.
  - Revelar (`revelar`: `radius`, `duration`): efecto Brillo de vanilla a los enemigos cercanos (lo ven todos los jugadores).
  - Zona de fuego (`fuego`: `length`, `width`, `duration`, `check-every`, `fire`, `height`, `particle`, `puffs`, `puff-particles`, `puff-spread`): línea de llamas de partículas, no bloques de fuego (el fuego de verdad se propaga y quema casas, y `doFireTick` no se puede impedir bloque a bloque); cada `check-every` prende `fire` segundos a los enemigos sobre la línea (una búsqueda por revisión).
  - Curación (`curacion`: `radius`, `amount`, `include-caster`, `particle`, `particle-count`): cura a los aliados cercanos (regla `isAlly` de `AbilityContext`) y, si `include-caster`, a quien la lanza; nunca por encima de la vida máxima.
  - Torreta (`torreta`: `duration`, `distance`, `range`, `fire-every`, `arrow-speed`, `damage`): dispensador decorativo (`BlockDisplay`: sin cuerpo, indestructible) al lado de quien la lanza; cada `fire-every` dispara una flecha al enemigo más cercano a la vista (sin bloques en medio). Las flechas son de quien la lanzó, no se pueden recoger y son temporales.
  - Atracción (`atraccion`: `range`, `strength`, `lift`): tira del objetivo (o del enemigo más cercano a la vista) hacia quien la lanza; la fuerza es `strength` por bloque de distancia, para que caiga cerca venga de donde venga.
- **Para el 9.3 (Mardaks):** al lanzar, pasar la regla de aliados con `AbilityContext.withAllies(...)` (los Gólems de la misma ciudad), para Curación. `AbilityService.isAbilityEntity(entidad)` dice si una entidad la creó una habilidad. El Gólem de hierro de vanilla ataca solo a los mobs hostiles: debe ignorar las invocaciones de su ciudad (por ejemplo, cancelando su `EntityTargetEvent` hacia ellas).

## SYS-05 Economía

Plan de la Fase 2 en `docs/FLUJO_TRABAJO_FASE2.md` (paso 6). Todo lo que es dinero va en `economy.yml`, que administra el módulo `economy` (los demás piden los precios a `EconomyCosts`).

### Saldos de los jugadores y tesoro (paso 6.2)
- **El dinero no se crea ni se destruye:** siempre se cumple tesoro + saldos de los jugadores = total emitido (en el 6.3 se suman los fondos de las ciudades). El total emitido solo sube al abrir la cuenta de un jugador nuevo. No existe un comando que fije saldos.
- Tesoro: una fila en `economy_treasury` (saldo y total emitido). El primer arranque de la economía lo crea con `treasury.base`; después ese valor ya no se usa.
- Jugador nuevo: la primera vez que entra (o al arrancar, si ya estaba conectado) se abre su cuenta: el tesoro y el total emitido suben `treasury.per-new-player` y el jugador recibe `starting-balance` del tesoro (si no alcanza, lo que quede; el tesoro nunca queda negativo). Aviso `money.welcome`.
- Saldos (GLICHTCOINS, `long`, nunca negativos) en `economy_balances`. **Todos se cargan en memoria al arrancar** (una consulta; ~100 bytes por jugador): Vault (paso 6.4) consulta y paga a jugadores desconectados desde el hilo principal, y no se puede leer la base de datos ahí. Se guardan con el `AsyncSaver` (solo los que cambian) en la misma transacción que el tesoro.
- Comprobación del total: recorre todos los saldos, así que solo se hace al arrancar (error en la consola si no cuadra) y con `/cc treasury`.
- Comandos: `/cc money` (`citycore.money`, todos) muestra tu saldo. Con `citycore.admin.treasury`: `/cc money <jugador>`; `/cc treasury` (tesoro, suma de los jugadores, total emitido y si cuadra); `/cc treasury give <jugador> <cantidad> [motivo]` (premio, del tesoro; falla si no alcanza) y `take` (sanción, al tesoro, sin bajar de 0). Funcionan con jugadores desconectados que tengan cuenta y quedan en la auditoría (`treasury.give` / `treasury.take`).
- `/pay` entre jugadores: no hay comando propio; desde el paso 6.4 sirve el de cualquier plugin que use Vault (por ejemplo, EssentialsX).
- `economy.yml` se comprueba entero al arrancar y en cada `/cc reload`; un error al recargar deja los valores anteriores.

### Fondo colectivo de las ciudades (paso 6.3)
- Los fondos están en el mismo `CoinLedger` que los saldos y el tesoro (tabla `economy_city_funds`, migración 3 del módulo): la regla pasa a ser tesoro + saldos + fondos = total emitido. Una ciudad sin fila tiene 0; el fondo se crea con el primer ingreso.
- Lo que paga una ciudad (`EconomyService.charge`: expansión, y más adelante subir de nivel y mejorar el Gólem) va del fondo al tesoro, todo o nada (`INSUFFICIENT_FUNDS` si no alcanza). `refund` devuelve del tesoro al fondo.
- Entradas al fondo: donaciones de sus ciudadanos (`/cc fund deposit <cantidad>`, `citycore.fund`, todos; solo a su propia ciudad), el tesoro con `/cc treasury give-city <ciudad> <cantidad> [motivo]` (admin, auditoría) y, desde el paso 6.5, el impuesto. `/cc treasury take-city` devuelve al tesoro (sin bajar de 0). No se mueve dinero a una ciudad en eliminación.
- `/cc fund` muestra el fondo de tu ciudad; `/cc info` muestra el fondo de cualquier ciudad; `/cc treasury` suma los fondos en su comprobación.
- Al eliminar una ciudad, `EconomyDataParticipant` devuelve su fondo al tesoro y borra la fila (el dinero no se destruye).
- La economía no depende del módulo de ciudades (las ciudades dependen de ella): los comandos piden `CityService` al `ServiceRegistry` en cada uso.

### Vault (paso 6.4)
- CityCore se registra como proveedor de economía en VaultUnlocked (`net.milkbowl.vault:VaultUnlockedAPI` 2.21, `provided`, repositorio CodeMC; el plugin se llama `Vault`, en `softdepend`). VaultUnlocked no traduce entre su API moderna (`vault2`) y la antigua (Vault 1, la de Residence y muchas tiendas), así que se registran **las dos**, con prioridad máxima (gana a la economía propia de EssentialsX). Si Vault no está, se avisa en la consola y la economía de CityCore funciona igual.
- Cobros de otros plugins (`withdraw`): del jugador al tesoro, todo o nada. Pagos (`deposit`): del tesoro al jugador; si el tesoro no alcanza, el pago falla. Una venta entre jugadores (cobrar y luego pagar) siempre alcanza: el cobro mete el dinero en el tesoro justo antes. Así ningún plugin crea ni destruye dinero.
- GLICHTCOINS sin decimales (`fractionalDigits` 0): un cobro con decimales se redondea hacia arriba y un pago hacia abajo; la diferencia queda en el tesoro.
- Cuentas que crean otros plugins: un jugador que ha entrado alguna vez recibe su cuenta normal (suma al tesoro y saldo inicial, como al entrar); cualquier otra cuenta (bancos de otros plugins, nombres que no son jugadores, que se traducen a un id propio) se crea vacía, sin emitir dinero. No se borran ni renombran cuentas.
- Una sola moneda (`GLICHTCOINS`); sin bancos ni cuentas compartidas. Nombre y formato de la moneda y errores para otros plugins en `messages.yml` (`currency.*`, `vault.*`, texto plano).
- Hilos: algunos plugins llaman a Vault fuera del hilo principal; los métodos del `CoinLedger` son `synchronized`. Las sanciones del admin (`take`, `take-city`) comprueban y quitan en un solo paso.

### Venta y compra al Estado (pasos 6.5 y 6.6): en prueba
- Antes de programar un mercado propio se prueba **ChestShop** con los GLICHTCOINS por Vault: las tiendas del servidor (`Admin Shop`, con la cuenta del servidor de ChestShop vacía) pagan desde el tesoro y cobran para el tesoro, así que el dinero sigue cuadrando. Si basta, estos pasos no se programan o se reducen a lo que falte (por ejemplo, el impuesto al fondo de la ciudad escuchando la venta de ChestShop). Ver `docs/FLUJO_TRABAJO_FASE2.md`.

### GLICHTMINES (paso 6.7)
- Moneda que se compra con dinero real en la tienda web. Va **aparte** de los GLICHTCOINS: no sale del tesoro, no entra en la comprobación del total, no está en Vault y no se cambia por GLICHTCOINS (normas de Mojang). Pueden crearse sin límite: no intervienen en la economía del servidor. Su uso se define en otra fase; por eso aún no tienen interfaz en `api/`.
- `PremiumLedger`: saldos (`long`, nunca negativos) en `economy_premium` (migración 4 del módulo), todos en memoria desde el arranque. **Cada cambio se escribe al momento** en el hilo de la base de datos (no por lotes con el `AsyncSaver`): es dinero real y un apagón no debe hacer perder una compra. Si un guardado falla, la consola dice el saldo correcto.
- `/cc gm` (`citycore.gm`, todos) muestra tu saldo; `/cc gm <jugador>` (`citycore.admin.gm`) el de otro. `/cc gm give <jugador|uuid> <cantidad> [referencia]` (entrega de la tienda web) y `take` (devoluciones y contracargos, sin bajar de 0) **solo desde la consola o RCON**: ni un admin dentro del juego ni un bloque de comandos puede crear GLICHTMINES. Con el UUID se entregan también a quien aún no ha entrado al servidor; con el nombre, solo a jugadores que el servidor ya conoce. Quedan en la auditoría (`gm.give` / `gm.take`, con la referencia, por ejemplo el número de pedido). Si el jugador está conectado recibe el aviso `gm.received`.

## SYS-06 Progresión

Plan en `docs/FLUJO_TRABAJO_FASE2.md` (paso 7). Explicación para los jugadores en el análisis funcional ("SYS-06 — Progresión de ciudad").

### Requisito de JP para subir de nivel: solo cuentan los ciudadanos activos (decidido antes del paso 7.1)
- Para subir de nivel, además del coste, un porcentaje de los ciudadanos debe tener al menos cierta cantidad de **JP ganados en total** (paso 6.0). Por ejemplo, para el nivel 4, el 35 % de los ciudadanos con 4000 JP o más.
- **Ese porcentaje se calcula solo sobre los ciudadanos activos:** los que se conectaron en los últimos `cities.inactive-after-days` días (14, `# PROVISIONAL`). La última conexión la guarda Paper (`OfflinePlayer.getLastSeen`); un ciudadano conectado ahora siempre es activo. No hace falta otra tabla.
- **Por qué:** si contaran todos, los jugadores que dejaron de jugar frenarían a la ciudad para siempre: cuentan en el total pero nunca ganarán JP, y un jugador no puede echar a otro (solo un admin, con `/cc citizen remove`). Ejemplo: 20 ciudadanos, 8 se fueron hace semanas.
  - Contando a todos: el 35 % de 20 = 7 ciudadanos con 4000 JP.
  - Contando solo a los activos: el 35 % de 12 = 4,2, redondeado hacia arriba = 5.
- **Mínimo de 1:** si el nivel pide algún requisito de JP (porcentaje mayor que 0), hace falta siempre **al menos 1 ciudadano activo** que lo cumpla. Así, una ciudad con casi nadie activo no sube sin cumplir nada porque el porcentaje redondeado dé 0.
- **Rendimiento:** el JP de cada jugador solo está en memoria si se ha conectado desde el arranque. Los activos casi siempre lo están; los JP totales de los que no lo estén se leen de la base de datos en su hilo, solo al comprobar el requisito (al intentar subir o al abrir el menú), no en cada tick.

### Subir de nivel (paso 7.1)
- Módulo `progression`, que depende de `economy` y `jp`. El módulo `cities` depende de él (nivel para el territorio y la expansión), así que `CityService` y `CitizenshipService` se piden al `ServiceRegistry` en cada uso, como en la economía.
- `CityLevelServiceImpl` sustituye al stub: niveles en memoria (todos cargados al arrancar), tabla `progression_levels` (una fila por ciudad que cambió de nivel; sin fila = nivel 1), guardado con el `AsyncSaver`. `ProgressionDataParticipant` borra el nivel al eliminar la ciudad.
- `cities.levels` (`config.yml`): `<nivel>: { jp-requirement: { min-jp, percent }, max-golem-level }` (el Gólem, desde el paso 7.2). El nivel 1 es obligatorio, los niveles van seguidos y el más alto es el máximo. Se lee en cada uso (cambia con `/cc reload`) y se comprueba al arrancar. El coste de cada nivel está en `costs.city-level` de `economy.yml`; un nivel sin coste avisa en la consola al arrancar y no se puede alcanzar.
- `LevelUpService.levelUp`, en este orden:
  1. La ciudad existe, no está en eliminación y está Activa.
  2. Hay nivel siguiente y tiene coste.
  3. Requisito de JP (sin requisito, no se lee nada). Los ciudadanos activos se calculan en el hilo principal; sus JP ganados en total se piden con `JpService.loadTotalsEarned`, que lee de la base de datos, de una vez y en su hilo, solo los que no están en memoria.
  4. De vuelta en el hilo principal se repite el paso 1 y se comprueba que el nivel no cambió (`CHANGED`); si se cumple el requisito, se cobra del fondo con `EconomyService.charge` (todo o nada), sube el nivel y se lanza `CityLevelChanged`.
  - Mientras una ciudad está subiendo se rechaza otro intento, y también `/cc level set` (`IN_PROGRESS`): no se cobra dos veces. Si la lectura de JP falla, es un error y se puede reintentar.
- Comando temporal hasta el menú (paso 10), `/cc level` (`citycore.level`, todos):
  - `/cc level [ciudad]`: nivel actual y requisitos del siguiente con su estado (estado de la ciudad, coste y fondo, "N de M ciudadanos activos con X JP"). Sin ciudad, la tuya.
  - `/cc level up`: sube tu ciudad (solo ciudadanos, solo la suya). Avisa a los ciudadanos conectados (`level.leveled-up`).
  - `/cc level set <ciudad> <nivel>` (`citycore.admin.level`): fija el nivel sin requisitos ni cobro, entre 1 y el máximo; lanza `CityLevelChanged` y queda en la auditoría (`level.set`). Rechazado si la ciudad está en eliminación.
  - `up` y `set` no sirven como clave de ciudad en este comando.

### Desbloqueos por nivel (paso 7.2)
- Tamaño máximo del territorio: `territory.max-size-per-level` con el nivel real (SYS-01, sin cambios).
- Precio por bloque de la expansión: `costs.expansion-price-per-block` de `economy.yml` (paso 6.1).
- Nivel máximo del Gólem: `cities.levels.<nivel>.max-golem-level`, entre 1 y el nivel de la ciudad, y no puede bajar al subir de nivel (se comprueba al arrancar). SYS-04 lo lee con `CityLevelService.getMaxGolemLevel(cityId)` (paso 9.1). `/cc level` lo muestra, y también qué nivel del Gólem desbloquea el nivel siguiente.

## Infección (paso 11)

Decidido (decisión 6 del flujo). Dentro de CityCore, módulo `infection/` (de Lucho). Explicación para los jugadores en el análisis funcional ("Infección del mundo"). Todos los números son provisionales y van en `infection.yml` (archivo propio del módulo).

### Aparición (11.1)
- No se crean mobs: se **transforman** apariciones naturales de vanilla (`CreatureSpawnEvent` con origen `NATURAL`), solo de los mobs y mundos configurados y nunca dentro del territorio de una ciudad. Nunca hay más mobs que en un servidor normal.
- **Puntuación de amenaza** al aparecer, suma de tres partes por tramos (cada tramo configurable):
  - Distancia a la ciudad más cercana (rectángulos de `TerritoryService`; pocas ciudades): menos de 300 bloques → 0; 300–1500 → 1; 1500–4000 → 2; más → 3.
  - Fuerza del jugador más cercano = sus JP ganados en total (ya en memoria para los conectados): menos de 500 → 0; 500–2000 → 1; 2000–5000 → 2; más → 3. La armadura no cuenta por ahora (habría que vigilar cada cambio de equipo).
  - Jugadores juntos en 32 bloques alrededor del más cercano: 1 → 0; 2 → 1; 3 o más → 2.
  - Se recorre la lista de jugadores del mundo; nunca se buscan entidades alrededor. Sin jugador en el radio configurado, el mob sale normal.
- **Tier** según la puntuación, con una tabla de probabilidades:

| Puntos | Normal | Tier 1 | Tier 2 | Tier 3 |
| --- | --- | --- | --- | --- |
| 0–1 | 95 % | 5 % | — | — |
| 2–3 | 70 % | 25 % | 5 % | — |
| 4–5 | 50 % | 30 % | 15 % | 5 % |
| 6–8 | 35 % | 30 % | 25 % | 10 % |

- **Tiers** (se ven como los mobs normales; el tier se guarda en el PDC del mob):

| Tier | Nombre | Vida | Efectos | Refuerzos |
| --- | --- | --- | --- | --- |
| 1 | Infectado | +25 % | Velocidad I | 20 % de llamar 1 |
| 2 | Corrompido | +50 % | Velocidad I, Fuerza I | 35 % de llamar 1 o 2 |
| 3 | Plaga | +100 % | Velocidad I, Fuerza I, Resistencia I | 50 % de llamar 2 o 3 |

- **Implementación (11.1):**
  - Valores en su propio archivo, `infection.yml` (no en `config.yml`): el evento de aparición es muy frecuente, así que se leen y comprueban de una vez en memoria y `/cc reload` los cambia enteros (con un error, se mantienen los anteriores). Claves: `worlds`, `mobs`, `player-radius`, `threat.city-distance`, `threat.jp-earned`, `threat.group-radius`, `threat.group-size` (listas de límites crecientes: cada límite alcanzado suma 1 punto), `chances.<puntuación mínima>: [tier1, tier2, tier3]` (%, suma 100 como mucho; debe empezar en 0) y `tiers.<1-3>.health-bonus` (%) / `tiers.<1-3>.effects.<efecto>: <nivel>`.
  - Orden de las comprobaciones, de la más barata a la más cara: origen `NATURAL` → tipo de mob → mundo → jugador más cercano en `player-radius` (lista de jugadores del mundo, sin espectadores ni NPC de otros plugins, marcados con el metadato `NPC`) → fuera de una ciudad → puntuación → tirada.
  - Distancia a la ciudad: `TerritoryService.distanceToNearestCity(mundo, x, z)` (borde del rectángulo más cercano; vacío si el mundo no tiene ciudades = lo más lejos posible).
  - Infectado: tier en el PDC (`infection-tier`), vida máxima × (1 + `health-bonus`/100) y llena, efectos infinitos sin partículas. `InfectionService.tierOf(entidad)` (0 = normal) lo usan `jp/` y `reward/` (11.3).
  - `/cc infection threat | spawn <tier> [mob]` (permiso `citycore.admin.infection`): tu puntuación donde estás, por partes, con sus probabilidades; e infectados de prueba delante de ti.
### Dado y refuerzos (11.2)
- Una sola tirada por mob, en su primer combate con un jugador (marcada en el PDC). Los refuerzos no tiran (sin reacciones en cadena).
- Topes configurables: refuerzos por tirada, infectados en un radio y enfriamiento por zona o jugador.
- Los refuerzos aparecen en un sitio válido, nunca dentro de una ciudad, y desaparecen si se quedan sin objetivo.

- **Implementación (11.2):**
  - El primer combate se detecta con `EntityDamageByEntityEvent` (en `MONITOR`) en los dos sentidos; quien causa el daño es el de `DamageSource.getCausingEntity` (con una flecha, quien la disparó). La tirada queda marcada en el PDC (`infection-rolled`); los refuerzos llevan `infection-reinforcement` y nunca tiran. `InfectionService.isReinforcement(entidad)` para el 11.3.
  - Orden: enfriamiento del jugador → tirada (`reinforcements.calls.<tier>`: `chance`, `min`, `max`; tope `max-per-roll`) → única búsqueda de entidades, los infectados en `nearby-radius` (tope `max-infected-nearby`) → sitios.
  - Los refuerzos son del mismo tipo que quien llama, del tier `reinforcements.tier` (decidido: 1, configurable; 0 = mobs normales), van a por el jugador y aparecen con origen `CUSTOM` (sin JP normal por matarlos). Sitio: al azar entre `min-distance` y `max-distance`, suelo sólido y dos bloques libres en `height-range` hacia arriba y abajo, chunk cargado y fuera de las ciudades; `spawn-attempts` intentos por refuerzo. Al llegar suena `sound`.
  - Enfriamiento por jugador (decidido: no por zona), `player-cooldown`, en memoria.
  - No se guardan con el chunk (`setPersistent(false)`); los que queden marcados se borran al cargarse. Cada `check-every` (leído al arrancar) se revisan y desaparecen los que llevan `lost-target-time` sin objetivo; al apagar se quitan todos.

### Recompensas (11.3)
- JP al matar un infectado, como mucho 2 (tier 1 → 1, tier 2 → 1–2, tier 3 → 2); los refuerzos, como mucho 1. Configurable, con el enfriamiento de JP que ya existe. Los infectados y los refuerzos no dan además el JP normal de `jp.earning.mob-kill` (cambio en `jp/`).
- Drops extra configurables por tier: cada línea con ítem, probabilidad y cantidad. El ítem puede ser de Minecraft o un ítem personalizado de `items.yml` (paso 8.1, de Mardaks; hasta entonces esas líneas se saltan con un aviso en la consola). Los refuerzos no sueltan drops extra.

- **Implementación (11.3):** las recompensas no son de la infección sino de SYS-07 (ver "Recompensas (SYS-07)"). La infección solo dice qué es cada mob (`InfectionService.tierOf` / `isReinforcement`); `jp/` no da el JP normal de `jp.earning.mob-kill` a los infectados ni a los refuerzos (pregunta a `InfectionService` en cada uso con `services.find`, porque `infection` depende de `jp`).

### Habilidades de los infectados (11.4)
- Después del 9.2: los tiers 2 y 3 pueden usar habilidades del catálogo (por ejemplo, Destello o Atracción). Sirve también para probar las habilidades.

## Recompensas (SYS-07)

Decidido. Módulo `reward/` (de Lucho), de la Fase 2. Explicación para los jugadores en el análisis funcional ("SYS-07 — Recompensas"). Es el "sistema de recompensas" que SYS-04 dejaba para el futuro; también recibe las misiones y recompensas que SYS-01 §7 y la regla R16 atribuían a SYS-06.

- Regla: los demás sistemas solo dicen qué pasó (con su API o sus eventos); SYS-07 decide la recompensa y se la pide a quien la administra (los JP a SYS-03 con `JpEarningService`, el dinero a SYS-05 más adelante). Ningún otro módulo reparte recompensas.
- Valores en su propio archivo, `rewards.yml` (recargable con `/cc reload`; con un error se mantienen los anteriores). Todos provisionales.
- Depende de core, jp e infection. Sin tablas: los JP los guarda SYS-03.
- **Infección (sección `infection`):**
  - JP: `infection.jp.<1-3>` e `infection.jp.reinforcement` (`min`, `max`), sorteados al matar. Se suman con `JpEarningService.earnFixed(jugador, "mob-kill", cantidad, motivo)`: sin dado ni tramo y con el enfriamiento de `jp.earning.mob-kill.cooldown` (compartido con el JP normal). Aviso en la barra de acción `reward.infection-jp`.
  - Drops: `infection.drops.<1-3>` (líneas `item`, `chance` en %, `min`, `max`), en `HIGH`; nunca a los refuerzos. Las líneas `custom:<id>` se saltan, con un aviso en la consola al cargar, hasta que existan los ítems de `items.yml` (paso 8.1).
  - Solo si mató un jugador que no está en creativo (`InfectionRewardListener`; el JP en `MONITOR`).
- `JpEarningService` (nuevo en `jp/api/`, lo registra `jp` al activarse, implementado por `JpEarningEngine`): JP fijos con el enfriamiento de una actividad de `jp.earning`, para que ningún módulo sume JP saltándose el antiexploit.
- Pendiente (no implementar aún): recompensas de asedio (victoria, derrota, saqueo), misiones, recompensas por nivel de ciudad.

## Ítems personalizados (SYS-08; paso 8.1)

Módulo `items/` (de Mardaks), de la Fase 2. **Número de sistema provisional:** SYS-08 es la propuesta de Mardaks (y SYS-09 para el menú de ciudad); pendiente de confirmar con Lucho (decisión 7 del flujo). Reglas en la propuesta de la Fase 2, §7.
- Solo depende de core. Sin tablas: los ítems viven en los inventarios.
- **`items.yml`** (archivo propio, recargable con `/cc reload`; con un error se mantienen los ítems anteriores), sección `items.<id>`: `material` (ítem base de Minecraft: comportamiento y tamaño de pila), `model` (opcional, `item_model` del resource pack, `namespace:ruta`; sin él se ve como el ítem base), `name` y `lore` (opcional) en MiniMessage, sin cursiva salvo que el texto la pida. Los ids solo llevan minúsculas sin tildes, números, `_` y `-`, para servir tal cual en `custom:<id>`. Incluye un ítem `prueba` (`citycore:prueba`) para probar el resource pack de punta a punta (8.2).
- **Reconocimiento:** cada ítem lleva su id en el PDC (`citycore:item-id`), nunca se reconoce por el nombre (se puede renombrar en el yunque). Un ítem ya entregado conserva su nombre y aspecto aunque cambie `items.yml`.
- **Qué hace cada ítem y cómo se consigue** lo programa el sistema que lo usa; este módulo solo los crea y los reconoce.
- **`/cc give <ítem> [cantidad] [jugador]`** (permiso `citycore.admin.give`, op): sin jugador, a quien lo escribe (desde la consola es obligatorio); cantidad de 1 a un inventario lleno de ese ítem; lo que no cabe cae a los pies. Auditoría `give`. Mensajes `give.*`.
- Pendiente: que `reward/` use `CustomItems` para las líneas `custom:<id>` de `rewards.yml` (código de Lucho; se le avisa o se propone en un PR aparte).

## Contratos entre módulos

- `CityService`: `getCity(id)`, `getCityByKey(key)`, `getCityByPlayer(uuid)`, `getCities()`, `getState(id)`, `setState(id, state, cause)`, `getCapacity()`, `countCitizens(id)`, `canAcceptCitizens(id)`. La expansión no está en la API: solo la usa `/cc expand`, dentro del propio módulo (`ExpansionService`).
- `TerritoryService` (parte de SYS-01): `getTerritory(cityId)` y `getCityAt(world, x, z)`.
- `EconomyService` (fondo colectivo de las ciudades; real desde el paso 6.3, `CityFundService`): `getBalance(cityId)`, `charge(cityId, amount, reason)` → `OK | INSUFFICIENT_FUNDS | ERROR` (del fondo al tesoro, todo o nada), `refund(cityId, amount)` (del tesoro al fondo). Los montos son enteros (`long`) de GLICHTCOINS.
- `EconomyCosts` (paso 6.1): `expansionPricePerBlock(cityLevel)` (si el nivel no está en la tabla, el más alto definido por debajo; el nivel 1 es obligatorio), `cityLevelCost(targetLevel)` y `golemLevelCost(targetLevel)` → `OptionalLong` (vacío = ese nivel no existe, no se puede subir). Lee la sección `costs` de `economy.yml` una vez al arrancar y en cada `/cc reload`, comprobada y en memoria: cada consulta es buscar en un mapa. Un error al recargar deja los costes anteriores.
- `CityLevelService` (real desde el paso 7.1, `CityLevelServiceImpl`): `getLevel(cityId)` (1 si nunca subió); `getMaxGolemLevel(cityId)` (desde el paso 7.2, método `default`: hasta qué nivel se puede mejorar el Gólem según el nivel de la ciudad); evento `CityLevelChanged` (ciudad, nivel anterior y nuevo), lanzado al subir de nivel y cuando un admin lo fija. Subir de nivel no está en la API: solo lo usa `/cc level`, dentro del propio módulo.
- `CustomItems` (módulo `items`, paso 8.1; registrado en `onLoad`): `create(id, cantidad)` → `Optional<ItemStack>` (vacío si el id no está en `items.yml`; cantidad de 1 al tamaño de pila del ítem base), `idOf(ItemStack)` → `Optional<String>` (vacío si es un ítem normal), `ids()` (orden alfabético).
- `JpService`: `isLoaded(uuid)`, `getBalance(uuid)`, `getTotalEarned(uuid)` (desde el paso 6.0), `loadTotalsEarned(uuids)` → `CompletableFuture<Map<UUID, Long>>` (desde el paso 7.1: también de jugadores no cargados, leídos de la base de datos en su hilo), `meets(uuid, requirement)`, `add(uuid, amount, reason)`, `spend(uuid, amount, reason)` → `OK | INSUFFICIENT`; evento `JpChanged`.
- `CitizenshipService` (amplía `CitizenLookup`): `getCityOf(uuid)`, `countCitizens(cityId)`, `getCitizens(cityId)`, `hasHadCity(uuid)`; eventos `CitizenJoined` y `CitizenRemoved` (jugador, ciudad y motivo). Asignar y quitar ciudad no está en la API.
- `GolemLevelService` (paso 9.1): `getLevel(cityId)` (1 si nunca mejoró), `check(cityId)` y `upgrade(cityId)` → `GolemUpgrade` (`level`, `nextLevel`, `cost`, `maxAllowed`, `blocker`: `CITY_NOT_FOUND | BEING_DELETED | MAX_LEVEL | CITY_LEVEL_TOO_LOW | NO_COST | NOT_ACTIVE | INSUFFICIENT_FUNDS | ERROR`, null si se puede o si se mejoró).
- `SiegeService`: `isUnderSiege(cityId)`; eventos `SiegeStarted` (ciudad, primer atacante), `SiegeEnded` (ciudad, `Result`: `ATTACKERS_WIN | DEFENDERS_WIN`) y `SiegeCancelled` (ciudad, motivo).
- `CityRegionAdapter` (módulo `region`; antes `ResidenceAdapter`): `createRegion(cityId, bounds)`, `resizeRegion(cityId, bounds)`, `deleteRegion(cityId)`, `setProtection(cityId, enabled)`, `hasRegion(cityId)` (para verificar la eliminación), `addMember(cityId, playerId)` y `removeMember(cityId, playerId)` (paso 4.5, métodos `default`). Se llaman en el hilo principal y devuelven `true` si la operación se hizo. `RegionBounds` (mundo, `minX`, `maxX`, `minZ`, `maxZ`, con `contains` e `intersects`) es propio de las integraciones, que no dependen de cities.
  - **Por qué WorldGuard y no Residence (decisión del equipo):** con la región de la ciudad en Residence, los jugadores no podían crear sus propias regiones dentro (Residence no deja que dos regiones se pisen), y las subzonas se quieren dejar libres para que los jugadores las alquilen. WorldGuard queda solo para la administración de las ciudades; Residence, para los jugadores.
  - `WorldGuardRegionAdapter` es la única clase que importa la API de WorldGuard. La región de cada ciudad se llama `citycore-<id de la ciudad>` (el id no cambia; el nombre de la ciudad sí podría) y ocupa toda la altura del mundo. En WorldGuard, dentro de una región solo sus miembros pueden construir y usar cosas; los ciudadanos son sus miembros (`getMembers().addPlayer(uuid)`). Ampliar crea una región nueva con el mismo nombre, le copia miembros y flags (`copyFrom`) y la sustituye. `setProtection(false)` pone en `ALLOW` los flags de `region.siege-open-flags` (cualquiera construye y abre cofres) y `setProtection(true)` los quita (vuelve a "solo miembros"). Si WorldGuard lanza un error, se escribe completo en la consola y se devuelve `false`.
  - `plugin.yml` declara `softdepend: [WorldGuard, Residence]`. Si WorldGuard no está instalado se usa `PendingRegionAdapter` (regiones solo en memoria y consola; los territorios no protegen nada) y se avisa al arrancar.
  - Al arrancar, a cada ciudad con territorio y sin región en WorldGuard se le crea la región con su territorio (por ejemplo, las creadas antes de usar WorldGuard). El territorio es la fuente de verdad.
- `CityResidences` (módulo `residence`): `findCut(bounds)` (nombre de una región de Residence que el rectángulo dejaría a medias, para SYS-01), `open(cityId)` y `restore(cityId)` (saqueo, SYS-04; ver el paso 5.5). Sin Residence instalado se registra `CityResidences.NONE`, que no hace nada. Se registra en `onLoad` para que SYS-01 lo encuentre aunque se active antes.
  - `CityResidencesImpl` y `ResidenceClaimListener` son las únicas clases que importan la API de Residence.
  - Al arrancar se borran las regiones de Residence llamadas `citycore-*` que CityCore creaba antes para las ciudades (ahora van en WorldGuard).

### Regiones de Residence de los jugadores

- Las crean los jugadores con los comandos de Residence. `ResidenceClaimListener` cancela, con un mensaje, crear una región, ampliarla (`ResidenceSizeChangeEvent`) o añadirle un área (`ResidenceAreaAddEvent`) si no queda **entera dentro de una ciudad** (`residence.outside-city`) o si esa ciudad **no es la del jugador** (`residence.not-citizen`). Fuera de las ciudades no se pueden crear.
- Comprobación: las cuatro esquinas del rectángulo deben estar en la misma ciudad (`TerritoryService.getCityAt`); como los territorios son rectángulos que no se solapan, eso basta.
- Las subzonas no se comprueban: van siempre dentro de su región, que ya está dentro de la ciudad.
- Alquilar una región o subzona (`ResidenceRentEvent` con `RENT`): solo los ciudadanos de la ciudad donde está (`residence.rent-not-citizen`). Decisión del equipo, por ahora: WorldGuard no dejaría construir a alguien de fuera aunque pagara el alquiler.
- Sin restricciones: el permiso `citycore.admin.residence` (OP por defecto), el modo admin de Residence y la consola.
- Al eliminar una ciudad, las regiones de Residence de sus jugadores no se borran: son suyas.

## Configuración

| Clave | Significado | Valor |
| --- | --- | --- |
| `storage.file` | Archivo SQLite dentro de la carpeta del plugin | citycore.db |
| `storage.save-interval` | Segundos entre guardados automáticos | 5 (provisional) |
| `cities.max-cities` | Número máximo de ciudades | 4 (provisional) |
| `cities.capacity` | Capacidad máxima de ciudadanos de cada ciudad (la misma para todas) | 20 (provisional) |
| `cities.deletion-timeout` | Segundos que se espera a cada módulo al eliminar una ciudad | 30 (provisional) |
| `cities.inactive-after-days` | Días sin conectarse a partir de los cuales un ciudadano no cuenta para el requisito de JP de nivel | 14 (provisional) |
| `cities.levels` | Niveles de ciudad: `<nivel>: { jp-requirement: { min-jp, percent }, max-golem-level }`; nivel 1 obligatorio, seguidos; Gólem entre 1 y el nivel, sin bajar | 1: sin requisito, Gólem 1; 2: 25 % con 500, Gólem 2; 3: 30 % con 1500, Gólem 3 (provisional) |
| `territory.initial-width` / `initial-length` | Tamaño inicial del territorio | [definir] |
| `territory.max-size-per-level` | Ancho y largo máximos por nivel | [definir] |
| `territory.min-distance` | Distancia mínima entre territorios | 0 |
| `territory.outline.show-on-change` | Mostrar el borde con partículas al crear y expandir | true |
| `territory.outline.duration` | Segundos que se ve el borde | 10 (provisional) |
| `territory.outline.spacing` | Bloques entre partículas del borde | 2 (provisional) |
| `region.siege-open-flags` | Flags de WorldGuard que se ponen en `allow` para todos en la región de la ciudad durante el saqueo | build, interact, chest-access, use (provisional) |
| `residence.protection-flags` | Flags de Residence que se abren (TRUE) en las casas de los jugadores de la ciudad durante el saqueo; al terminar recuperan su valor original | build, destroy, use, container (provisional) |
| `expansion.max-per-command` | Máximo de bloques por `/cc expand` | [definir] |
| `jp.notice-cooldown` | Segundos entre avisos de "no tienes JP" a un mismo jugador | 3 (provisional) |
| `jp.mining.<grupo>` | Bloques (`blocks`), requisito mínimo (`require`) y coste por bloque (`cost`) de cada grupo de minerales | valores provisionales |
| `jp.items.<grupo>` | Objetos (`items`), requisito para fabricar, equipar y usar (`require`) y coste por unidad fabricada (`craft-cost`) | valores provisionales |
| `jp.earning.balance-tiers` | Tramos de saldo (`from`) y multiplicador de la probabilidad de obtención (`multiplier`) | valores provisionales |
| `jp.earning.mining` | `cooldown` y grupos (`groups.<grupo>`: `blocks`, `chance`, `amount`) de minerales que dan JP | valores provisionales |
| `jp.earning.harvest` | Cultivos (`crops`), `chance`, `amount`, `cooldown` | valores provisionales |
| `jp.earning.mob-kill` | `chance`, `amount`, `cooldown` y orígenes de aparición excluidos (`excluded-spawn-reasons`) | valores provisionales |
| `jp.earning.distance` | Cada cuántos bloques (`every`), tope por segundo (`max-per-second`), `chance`, `amount`, `cooldown` | valores provisionales |
| `citizenship.join-requirement` | JP mínimos para poder elegir ciudad (no se gastan; al llegar una vez queda desbloqueado) | 50 (provisional) |
| `citizenship.initial-phase.max-depth` | Máximo de bloques bajo el terreno natural a los que puede minar un jugador en fase inicial | 30 |
| `siege.attack-timer` | Duración del temporizador de ataque | 600 s |
| `siege.vulnerability` | Duración de la vulnerabilidad | [definir] |
| `siege.cooldown-defenders-win` | Recuperación si ganan los defensores | [definir] |
| `siege.cooldown-attackers-win` | Recuperación si ganan los atacantes | [definir] |
| `security.golems.main-entity` / `secondary-entity` | Tipo de entidad del Gólem principal y de los secundarios | IRON_GOLEM |
| `security.golems.levels` | Valores de cada nivel del Gólem: `<nivel>: { main-health, secondary-count, secondary-health }`; nivel 1 obligatorio, seguidos (paso 9.1) | 1: 200, 2 con 80; 2: 300, 3 con 100; 3: 420, 4 con 120 (provisional) |
| `security.golems.secondary-radius` | Distancia de los secundarios al spawn de la ciudad (o al principal) | 6 (provisional) |
| `security.golems.leash-radius` | Distancia a su sitio a partir de la cual un Gólem vuelve teletransportado | 16 (provisional) |

Claves de `economy.yml` (todo lo que es dinero, desde el paso 6.1):

| Clave | Significado | Valor |
| --- | --- | --- |
| `costs.expansion-price-per-block` | Precio por bloque de superficie nueva, por nivel de ciudad (nivel 1 obligatorio; admite decimales) | 1: 8, 2: 7, 3: 6 (provisional) |
| `costs.city-level` | Coste de subir la ciudad a cada nivel (entero) | 2: 27 000, 3: 80 000 (provisional) |
| `costs.golem-level` | Coste de mejorar el Gólem a cada nivel (entero) | 2: 13 500, 3: 40 000 (provisional) |
| `treasury.base` | Dinero con el que arranca el tesoro (solo el primer arranque de la economía) | 1 000 000 (provisional) |
| `treasury.per-new-player` | Se suma al tesoro y al dinero total la primera vez que entra cada jugador | 20 000 (provisional) |
| `starting-balance` | Saldo inicial de cada jugador nuevo, sacado del tesoro | 500 (provisional) |

## Fuera de alcance en Alpha

Efectos de la especialización, habilidades de los Gólems, saqueo, recompensas de asedio, inactividad y sanciones.

## Orden de implementación

1. core: módulos, config, storage, comandos, temporizadores.
2. cities, territorio y la región de la ciudad (`CityRegionAdapter`, antes `ResidenceAdapter`), con economy y progression como stubs.
3. jp.
4. citizenship (depende de jp).
5. security.

La Fase 1 está lista cuando los módulos cargan en orden, una ciudad se crea y se elimina por completo, los estados válidos se aceptan y los inválidos se rechazan, y la expansión valida límites y revierte si falla un paso.
