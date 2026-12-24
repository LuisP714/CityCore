# CITYCORE — instrucciones para Claude Code

Plugin modular para Paper 26.3 (Minecraft 26.3), Java 25, Maven. Paquete raíz: `com.mineglicht.citycore`.

## Fuente de verdad
- `docs/ESPECIFICACION_TECNICA_ALPHA.md` es la especificación técnica para programar: módulos, dependencias, contratos, claves de configuración y orden de implementación. Síguela y no inventes reglas que no estén ahí.
- `docs/ANALISIS_DISEÑO_SISTEMA_CITYWARS.md` es el análisis funcional: explica el porqué de cada regla. Si contradice a la especificación técnica, manda la especificación técnica (por ejemplo, el territorio es un rectángulo, no un círculo).
- Si algo no está definido en la especificación (aparece en "Puntos pendientes" o "Decisiones pendientes"), no lo implementes como regla definitiva: pregunta o déjalo configurable y marcado como provisional.
- El árbol de clases objetivo está en `docs/ARBOL_CLASES.md`. Créalo siguiendo ese árbol; si crees que hace falta una clase que no está, propónla antes de crearla.

## Forma de trabajar
- Un paso a la vez. Antes de escribir código, explica en pocas líneas qué archivos vas a crear o cambiar y espera mi confirmación.
- No reescribas `CityCore.java`, `CoreModule` ni `ModuleManager`: extiéndelos solo si hace falta y dime qué cambiaste.
- Al terminar cada paso: `mvn -q package` debe compilar sin errores, y dime cómo probarlo en el servidor de pruebas.
- Explícame las decisiones técnicas en lenguaje sencillo; estoy aprendiendo a desarrollar plugins.
- No hagas commits ni cambies de rama sin que te lo pida.
- Ramas y commits según `docs/git_workflow.md` y `docs/conventionals_commits.md`: se trabaja en `feature/*`, `fix/*` o `docs/*` creadas desde `develop`; los commits usan el formato `tipo: asunto` (tipo en inglés, asunto en español).

## Arquitectura
- Cada sistema es un módulo (`CityModule`) con `api/` (interfaces, eventos, datos públicos) e `internal/` (implementación).
- Ningún módulo importa el `internal/` de otro. Se comunican por las interfaces de `api/`, obtenidas del `ServiceRegistry`, y por eventos.
- Cada sistema administra solo sus propios datos; los demás consultan su API o le piden operaciones.
- `core/` es infraestructura compartida (módulos, servicios, config, storage, temporizadores, comandos, permisos).
- Sistemas futuros que aún no existen (SYS-05 economía, SYS-06 progresión) se representan con stubs detrás de su interfaz.

## Reglas técnicas
- Ningún valor numérico de juego en el código: todo sale de `config.yml`, con las claves de la tabla "Configuración" de la especificación técnica. Los valores [definir] se ponen como valores de prueba marcados `# PROVISIONAL`.
- Ningún texto para el jugador en el código: va en `messages.yml` (MiniMessage) y se envía con `MessageService`. Los servicios lanzan `CityException(clave, valores...)`, no frases. Los logs de consola sí van en el código.
- Todo acceso a la base de datos (SQLite) se hace fuera del hilo principal de Bukkit, en el hilo de `DatabaseProvider`.
- Los datos viven en memoria y se guardan de forma asíncrona cada pocos segundos y al desactivar el plugin.
- Las APIs de Bukkit (mundo, entidades, jugadores) solo se tocan desde el hilo principal.
- Código simple, comentado donde la lógica no sea obvia. Sin dependencias externas innecesarias.
- Las pruebas unitarias van en `src/test/java`.

## Estado
Actualiza esta sección al terminar cada paso.
- [x] CityCore.java, ModuleManager (registro e inicio de módulos), CoreModule
- [x] Paso 1 — CityModule y carga por dependencias (rama `feature/module-loading`; `CoreModule` y `ModuleManager` movidos a `core/module/`)
- [x] Paso 1.2 — ServiceRegistry (rama `feature/service-registry`; se pasa a los módulos por constructor)
- [x] Paso 1.3 — ConfigManager (rama `feature/config-manager`; se obtiene del ServiceRegistry; `/cc reload` llega en 1.6)
- [x] Paso 1.4 — Storage: DatabaseProvider, Repository, MigrationRunner, AsyncSaver (rama `feature/storage`; driver SQLite de Paper, verificado en el servidor)
- [x] Paso 1.5 — PersistentTimerService (rama `feature/persistent-timers`; reloj del plugin, temporizadores persistentes y no persistentes, comprobación cada segundo)
- [x] Paso 1.6 — Comandos (/cc) y administración (rama `feature/command-system`; `CommandRegistry` en el ServiceRegistry, `/cc reload`, nodos de permiso provisionales, `AuditLog` por lotes)
- [x] Paso 1.7 — CityDataParticipant (rama `feature/city-deletion`; `CityDataRegistry` en el ServiceRegistry, ids de ciudad `UUID`, métodos con `CompletableFuture`)
- [x] Paso 2.1 — Stubs de economy y progression (rama `feature/stubs`; módulos `economy` y `progression`, se registran en `onLoad`; módulo `Test` eliminado; claves `cities.max-cities` y `cities.capacity`)
- [x] Paso 2.2a — ResidenceAdapter: interfaz, `RegionBounds`, módulo `residence` y `PendingResidenceAdapter` provisional (rama `feature/residence-adapter`)
- [x] Paso 2.2b — `ResidenceAdapterImpl` real con Residence 5.1.4.1 (rama `feature/residence-impl`): dependencia `provided` instalada en el repositorio local, `softdepend`, región `citycore-<id>`, `residence.protection-flags`, regiones creadas al arrancar para ciudades sin región; si Residence no está, se usa el provisional
- [x] Paso 2.2c — Miembros de la región para SYS-02 (rama `feature/residence-members`, PR aparte para revisión de Luis): `ResidenceAdapter.addMember` / `removeMember` (métodos `default`), implementados en `ResidenceAdapterImpl` (`setPlayerFlag` / `removeAllPlayerFlags`) y `PendingResidenceAdapter`, clave `residence.member-flags`
- [x] Paso 2.3 — Ciudades (rama `feature/cities`): modelo, estados (`CityStateMachine`), `CityServiceImpl` + tabla `cities`, eventos, `CitizenLookup`, `CityDeletionCoordinator`, comandos `create/delete/info/list/setstate/setspawn/setspecialization`; decisiones definitivas en la especificación
- [x] Paso 2.4 — Territorio (rama `feature/cities`): `Territory`, `TerritoryService` (`getCityAt`), tabla `territories`, `SizeLimits`, `OverlapValidator`, territorio inicial y región de Residence al crear, `ResidenceDataParticipant` al eliminar, spawn dentro del territorio
- [x] Paso 2.5 — Expansión (rama `feature/cities`): `Direction`, `DirectionResolver`, `Territory.expand`, `ExpansionService` (validar → cobrar → Residence → devolver si falla; coste redondeado hacia arriba), evento `TerritoryExpanded`, `/cc expand` + permiso `citycore.admin.expand` (definitivo desde el paso 4.6); sin `ExpansionQueue` (no hace falta: todo ocurre en el hilo principal)
- [x] Extra — Borde con partículas (rama `feature/cities`): `TerritoryOutline`, al crear y expandir y con `/cc border [clave]`; claves `territory.outline.*`; `CitiesModule` recibe el plugin (cambio de una línea en `CityCore.java`)
- [x] Extra — Mensajes personalizables (rama `feature/cities`): `core/message/MessageService` + `messages.yml` (MiniMessage), `CityException` con clave y valores, fallos de eliminación como datos, `/cc reload` recarga también los mensajes
- [x] Paso 3 — JP (SYS-03), decisiones en la especificación ("SYS-03 JP")
  - [x] 3.1 Saldo (rama `feature/jp-balance`): `JpService` + `SpendResult` + `JpChanged`, tabla `jp_balances`, carga en `AsyncPlayerPreLoginEvent` sin sacar de memoria, `/cc jp [jugador | give|take|set]`
  - [x] 3.2 Minería (rama `feature/jp-balance`): `RequirementService` (`jp.mining`), `MiningListener` (cancelar en HIGH, cobrar en MONITOR, explosiones no rompen minerales), `NoticeLimiter`, permiso `citycore.admin.jp.bypass`
  - [x] 3.3 Fabricación, equipamiento y uso (rama `feature/jp-balance`): `jp.items` en `RequirementService`, `CraftListener` (crafteo, herrería, crafter bloqueado), `EquipListener`, `UseListener`
  - [x] 3.4 Obtención y antiexploit (rama `feature/jp-balance`): `JpEarningEngine` (`jp.earning`: probabilidad × tramo, enfriamiento), `AntiExploitService` (minerales colocados en el PDC del chunk), `EarningListener`, `DistanceTracker` (estadísticas de vanilla)
- [x] Paso 4 — Ciudadanía (SYS-02), decisiones en la especificación ("SYS-02 Ciudadanía")
  - [x] 4.1 Módulo, datos y `CitizenLookup` (rama `feature/citizenship`): `CitizenshipModule` (depende de cities y jp), `CitizenshipServiceImpl` registrado como `CitizenshipService` y `CitizenLookup`, tabla `citizenship_members` (una fila por jugador que tuvo ciudad; `city_id` NULL = sin ciudad), `JoinResult`, eventos `CitizenJoined` y `CitizenRemoved`; una línea nueva en `CityCore.java`
  - [x] 4.2 Fase inicial (rama `feature/citizenship`): `InitialPhaseManager` (fase inicial = nunca tuvo ciudad; sin ciudad = sin `residence.create` por `PermissionAttachment`), `InitialPhaseListener` (Nether/End por portal o teletransporte, profundidad en mundos normales), `NaturalTerrainHeight` (altura apuntada una vez por chunk en el PDC: `WORLD_SURFACE_WG` no sirve), clave `citizenship.initial-phase.max-depth`, mensajes `initial-phase.*`, permiso `citycore.admin.initialphase.bypass`; `CitizenshipModule` recibe el plugin (cambio en la línea de `CityCore.java`)
  - [x] 4.3 Ingreso por GUI (rama `feature/citizenship`): `JoinRequirementValidator` (JP mínimos sin gastar; desbloqueo permanente en la tabla `citizenship_unlocked`, migración 2), `CitySelectionGui` (cofre, clic = `join` + teletransporte al spawn, invulnerable mientras elige), `CitySelectionListener` (abre al conectarse, al desbloquear y al reaparecer; reabre al cerrar salvo sin plazas; abre a quien esperaba cuando hay plaza), clave `citizenship.join-requirement`, mensajes `selection.*`
  - [x] 4.4 Administración (rama `feature/citizenship`): `CitizenCommand` (`/cc citizen <jugador> | set <jugador> <ciudad> | remove <jugador>`, permiso `citycore.admin.citizen`, auditoría `citizen.set` / `citizen.remove`), `CitizenshipServiceImpl.reassign` (valida la ciudad nueva antes de quitar la anterior; misma regla que la GUI: capacidad y estado), teletransporte solo si está conectado
  - [x] 4.5 Región y eliminación (rama `feature/citizenship`, con `feature/residence-members` unida): `CitizenRegionSync` (miembros de la región con `addMember` / `removeMember` al entrar, salir y al arrancar), `CitizenshipDataParticipant` (al eliminar una ciudad sus ciudadanos quedan sin ciudad, aviso `citizen.city-deleted`); `citizenship` depende también de `region`
  - [x] 4.6 Limpieza (rama `feature/citizenship`): `citycore.admin.expand` pasa a permiso definitivo de administración (expandir la ciudad en la que estás sin ser ciudadano; a confirmar con Luis); GUI, listeners y comandos se prueban en el servidor
- [x] Paso 5 — Seguridad (SYS-04)
  - [x] 5.1 Módulo y API (rama `feature/security`): `SecurityModule` (depende de cities y residence, comprueba las duraciones `siege.*`), `SiegeService.isUnderSiege` implementado por `SiegeManager` (solo memoria), eventos `SiegeStarted`, `SiegeEnded` (enum `Result`), `SiegeCancelled`; una línea nueva en `CityCore.java`
  - [x] 5.2 Gólems (rama `feature/security`): `GolemFactory` (entidad con PDC ciudad + número, tipo y vida de `security.golems.*`, círculo de secundarios), `GolemRepository` + tabla `security_golems`, `GolemManager` (crear los que faltan al crear la ciudad y al arrancar, correa cada segundo, solo daño de jugadores, reaparecer al morir, borrar huérfanos al cargar el chunk), `GolemDataParticipant`; decisiones abiertas 1 a 5 resueltas
  - [x] 5.3 Detección del ataque (rama `feature/security`): `AttackListener` (`decide`: propia ciudad → cancelar; en eliminación → invulnerable; asedio en curso → cuenta; Activa → inicia ataque; resto → invulnerable), prioridad `HIGH` y permite el golpe aunque otro plugin lo cancele, avisos `golem.own-city` / `golem.invulnerable`; hasta el 5.4 un ataque solo se anota en la consola
  - [x] 5.4 Asedio (rama `feature/security`): `SiegeStateMachine` (asedios en memoria, un solo final), `SiegeManager` (primer golpe → En guerra + temporizador no persistente `siege-attack` + `SiegeStarted`; muere el principal → ganan atacantes; vence el temporizador → ganan defensores; `SiegeEnded`; avisos `siege.*` a todo el servidor), `GolemManager` avisa de muertes y retiene la reaparición durante el asedio; golpe de asedio solo si la ciudad sigue En guerra; provisional: al terminar, directamente En recuperación
  - [x] 5.5 Vulnerabilidad y recuperación (rama `feature/security`): `VulnerabilityService` (ganan atacantes → `setProtection(false)` durante `siege.vulnerability`, la ciudad sigue En guerra, el principal espera; al terminar protección restaurada y recuperación), `RecoveryService` (En recuperación con el cooldown según quién ganó, temporizador persistente, vuelve a Activa salvo que un admin cambiara el estado), `PvpBlockListener` (víctima o atacante dentro de una ciudad En recuperación), `SiegeManager.Broadcast`; quitado lo provisional del 5.4
  - [x] 5.6 Cancelaciones (rama `feature/security`): `SiegeManager` escucha `CityStateChanged` (admin → Inactiva/Bloqueada: cancela asedio con `SiegeCancelled`, vulnerabilidad con protección restaurada y recuperación; Gólems curados), `recoverAfterRestart` (protección de todas las ciudades, En guerra → Activa, En recuperación sin temporizador → Activa), cancelación al eliminar la ciudad, protección restaurada al apagar; cambio de una línea en `CityStateMachine` (SYSTEM En guerra → Activa) y su test
  - [x] 5.7 Comandos (rama `feature/security`): `SiegeCommand` (`/cc siege [ciudad]`, permiso `citycore.siege` para todos: fase y tiempo restante con `SiegeManager.status`), `GolemCommand` (`/cc golems <ciudad> [move | respawn]`, permiso `citycore.admin.golems`, auditoría `golems.move` / `golems.respawn`, rechazados en eliminación, asedio o vulnerabilidad), `GolemManager.describe` / `layout` / `move` / `respawnNow`, `remaining()` en `VulnerabilityService` y `RecoveryService`
- [x] Cambio — Región de la ciudad en WorldGuard (rama `feature/worldguard-regions`): Residence no dejaba a los jugadores crear regiones dentro de la ciudad. `integration/region/` (`CityRegionAdapter`, antes `ResidenceAdapter`; `WorldGuardRegionAdapter`, `PendingRegionAdapter`, `RegionDataParticipant`, `RegionModule`, clave `region.siege-open-flags`); `integration/residence/` queda para las casas de los jugadores: `ResidenceClaimListener` (solo regiones enteras dentro de la propia ciudad; alquilar solo ciudadanos; permiso `citycore.admin.residence`), `CityResidences` (`findCut` al crear/expandir ciudad → `territory.residence-cut`; `open`/`restore` en el saqueo con copia en la tabla `residence_flag_backups`), borrado de las regiones `citycore-*` antiguas; `ResidenceAdapterImpl` eliminado; `softdepend: [WorldGuard, Residence]`; registro de módulos en `CityCore.java` (región + residence); cambios en `CitizenshipModule`, `CitizenRegionSync`, `SecurityModule` y `VulnerabilityService` (código de Mardaks)
