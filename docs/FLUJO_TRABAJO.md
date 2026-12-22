# CITYCORE — Flujo de trabajo (actualizado 21-12-2026)

Reemplaza al flujo anterior "SYS-01 a SYS-04" (16-12-2026). Lucho (LuisP714) adelantó el core, todo SYS-01 y SYS-03, así que el reparto cambia: **Mardaks hace lo que falta del Alpha: primero SYS-02 Ciudadanía (paso 4) y después SYS-04 Seguridad (paso 5)**. Fuente de verdad: `docs/ESPECIFICACION_TECNICA_ALPHA.md`, `docs/ARBOL_CLASES.md` y `CLAUDE.md` del repositorio.

## Estado actual (`develop`)

| Paso | Contenido | Autor | Estado |
| --- | --- | --- | --- |
| 1.1–1.7 Core | `CityModule` y carga por dependencias, `ServiceRegistry`, `ConfigManager`, SQLite (`DatabaseProvider`, `MigrationRunner`, `AsyncSaver`), `PersistentTimerService`, `/cc` + permisos + `AuditLog`, `CityDataParticipant` | Lucho | Hecho |
| 2.1 Stubs | `StubEconomyService`, `StubCityLevelService` | Lucho | Hecho |
| 2.2 Residence | `ResidenceAdapter`, `PendingResidenceAdapter`, `ResidenceAdapterImpl` (Residence 5.1.4.1) | Lucho | Hecho |
| 2.3–2.5 Ciudades | Modelo, `CityStateMachine`, `CityService`, territorio rectangular, `TerritoryService.getCityAt`, expansión con reversión, borde con partículas, `messages.yml` | Lucho | Hecho y probado en el servidor |
| 3 JP | Saldo, requisitos y costes, obtención, antiexploit | Lucho | Hecho |
| **4 Ciudadanía** | SYS-02 | **Mardaks** | Hecho (PR #5 y #6 unidos en `develop`; falta probar en el servidor) |
| **5 Seguridad** | SYS-04 | **Mardaks** | Hecho (rama `feature/security`; falta probar en el servidor) |

Nombres reales frente al flujo anterior: `CitizenshipLookup` → `CitizenLookup`; `CityDataOwner` → `CityDataParticipant`; `NoopResidenceAdapter` → `PendingResidenceAdapter`; el territorio está en `TerritoryService`, aparte de `CityService`.

## Reparto

| | Mardaks | Lucho |
| --- | --- | --- |
| Pasos | 4 — Ciudadanía (SYS-02), luego 5 — Seguridad (SYS-04) | Revisión de los PR de Mardaks; nuevas tareas por acordar |
| Paquetes propios | `citizenship/`, `security/` | `core/`, `cities/`, `jp/`, `integration/residence`, `economy/`, `progression/` |
| Ramas | `feature/citizenship` y después `feature/security`, desde `develop` | — |
| Config | claves de ciudadanía, `siege.*`, `security.*` | las existentes |

Mardaks no modifica los paquetes de Lucho sin avisar: si necesita un método nuevo en un `api/` existente (por ejemplo en `ResidenceAdapter`), lo propone en un PR pequeño aparte.

## Paso 4 — Ciudadanía (Mardaks)

Reglas en la especificación ("SYS-02 Ciudadanía") y en el análisis funcional. Árbol objetivo (`docs/ARBOL_CLASES.md`):

```
citizenship/
├── api/ CitizenshipService, events/ CitizenJoined, CitizenRemoved
└── internal/
    ├── CitizenshipRepository
    ├── CitySelectionGui              persistente tras desconexión
    ├── JoinRequirementValidator
    ├── InitialPhaseManager
    ├── InitialPhaseListener          Nether/End, reclamar territorio, profundidad
    └── NaturalTerrainHeight          altura de generación del mundo
```

Consume: `CityService` (`canAcceptCitizens`, `getCities`, spawn), `JpService` (requisito de ingreso), `ResidenceAdapter`, `CityDataParticipant`, `CommandRegistry`, `MessageService`.

- [x] **4.1 Módulo, datos y `CitizenLookup`.** *(Hecho: tabla `citizenship_members`; además `CitizenshipServiceImpl` y `JoinResult`.)* `CitizenshipModule` (depende de core, cities, jp), `CitizenshipRepository` + tabla `citizenship_*` con migración propia, datos en memoria y guardado con `AsyncSaver`. Implementar `CitizenLookup` (`getCityOf`, `countCitizens`) y registrarla en el `ServiceRegistry`: desde ese momento SYS-01 ya ve ciudadanos. `CitizenshipService` en `api/` y eventos `CitizenJoined`, `CitizenRemoved`.
- [x] **4.2 Fase inicial.** *(Hecho. `WORLD_SURFACE_WG` no da el terreno natural en chunks ya generados: la altura se apunta una vez por chunk en su PDC. Crear regiones se bloquea quitando `residence.create`, sin tocar `ResidenceAdapter`. Ver la especificación.)* `InitialPhaseManager`: quién está en fase inicial (nunca tuvo ciudad) y quién no; un jugador sin ciudad que ya tuvo una no vuelve a ella. `InitialPhaseListener`: sin Nether ni End, sin reclamar territorio, sin minar más de 30 bloques bajo el terreno natural (el 30 va en config). `NaturalTerrainHeight` con `HeightMap.WORLD_SURFACE_WG`, verificando que exista en Paper 26.3; solo se consulta al romper un bloque en fase inicial.
- [x] **4.3 Ingreso por GUI.** *(Hecho. JP mínimos sin gastar y desbloqueo permanente; la GUI se reabre sola al cerrarla salvo si no hay plazas; invulnerable mientras elige. Ver la especificación, "Ingreso por GUI".)* `JoinRequirementValidator` (requisito de JP con `JpService.meets` y plaza con `canAcceptCitizens`). `CitySelectionGui` con las ciudades disponibles; se reabre al reconectar mientras el jugador cumpla el requisito y no tenga ciudad. Al entrar: registrar ciudadanía, terminar la fase inicial, teletransportar al spawn de la ciudad y lanzar `CitizenJoined`. Sin plaza, sigue esperando.
- [x] **4.4 Administración.** *(Hecho: `/cc citizen <jugador> | set <jugador> <ciudad> | remove <jugador>` con `citycore.admin.citizen`. Asignar respeta capacidad y estado; un desconectado no se teletransporta al volver.)* Comandos de asignar y quitar ciudad a un jugador (proponer la sintaxis antes; la especificación dice que se definen en el paso 4), con permisos y `AuditLog`. Quitar: el jugador conserva sus datos, se queda donde está y queda sin ciudad. Reasignar: comprueba capacidad y teletransporta al nuevo spawn.
- [x] **4.5 Residence y eliminación.** *(Hecho. `ResidenceAdapter.addMember` / `removeMember` en la rama aparte `feature/residence-members` (PR para Luis), unida a `feature/citizenship`. `CitizenRegionSync` y `CitizenshipDataParticipant` en Ciudadanía.)* Añadir a los ciudadanos como miembros de la región de su ciudad, ampliando `ResidenceAdapter` (PR pequeño aparte, avisando a Lucho). `CityDataParticipant` de ciudadanía: al eliminar una ciudad, retirar la ciudadanía de todos sus integrantes y verificarlo.
- [x] **4.6 Limpieza y pruebas.** *(Hecho. `citycore.admin.expand` queda como permiso definitivo de administración (a confirmar con Lucho). La lógica tiene tests unitarios; GUI, listeners y comandos dependen de Bukkit y se prueban en el servidor.)* Quitar o restringir el permiso provisional `citycore.admin.expand` si ya no hace falta (consultarlo con Lucho). Tests unitarios en `src/test/java`; actualizar la sección "Estado" de `CLAUDE.md` y las decisiones en la especificación.

**Listo cuando:** en el servidor de pruebas un jugador nuevo está en fase inicial con sus restricciones, junta el JP requerido, elige ciudad en la GUI (que reaparece al reconectar), entra, aparece en `/cc info` de la ciudad, puede construir en su territorio, y un admin puede quitarle y reasignarle la ciudad; al eliminar la ciudad sus ciudadanos quedan sin ciudad.

### Decisiones abiertas de Ciudadanía

Pendientes en el análisis funcional; preguntarlas o dejarlas en config como `# PROVISIONAL`:

1. Sintaxis y permisos de los comandos de administración de ciudadanía. *(Resuelto en el paso 4.4: `/cc citizen`, permiso `citycore.admin.citizen`.)*
2. Cantidad de JP requerida para ingresar. *(Provisional: `citizenship.join-requirement: 50`. Decidido: no se gastan y quedan desbloqueados al llegar una vez.)*
3. Qué puede hacer en territorio ajeno un jugador sin ciudad que ya tuvo una (protección y dimensiones).
4. Jugadores sancionados, inactivos y casos de reingreso: fuera de Alpha.

## Paso 5 — Seguridad (Mardaks, después del paso 4)

Consume: `CityService` (`getCityByPlayer`, `getState`, `setState` con causa `SYSTEM`), `TerritoryService`, `ResidenceAdapter.setProtection`, `PersistentTimerService`, `CityDataParticipant`, evento `CityStateChanged`. Publica `SiegeService` y los eventos `SiegeStarted`, `SiegeEnded(result)`, `SiegeCancelled`. Para saber si un jugador es ciudadano usa solo `CityService.getCityByPlayer`, que ya funcionará con el paso 4 hecho.

Árbol objetivo (`docs/ARBOL_CLASES.md`):

```
security/
├── api/ SiegeService, events/ SiegeStarted, SiegeEnded, SiegeCancelled
└── internal/
    ├── golem/ GolemManager, GolemFactory, GolemRepository
    ├── siege/ SiegeManager, SiegeStateMachine, AttackListener
    ├── commands/ SiegeCommand, GolemCommand
    ├── VulnerabilityService
    ├── RecoveryService
    └── PvpBlockListener
```

Subpasos, uno por vez y cada uno compilando con `mvn -q package`:

- [x] **5.1 Módulo y API.** *(Hecho en la rama `feature/security`. Las claves `siege.*` ya estaban en `config.yml` con valores provisionales. `SiegeEnded.Result` es un enum dentro del evento. `SiegeManager` aún no tiene asedios.)* `SecurityModule` (depende de core, cities, residence), `SiegeService.isUnderSiege(cityId)` registrado en `ServiceRegistry`, eventos `SiegeStarted`, `SiegeEnded(result)`, `SiegeCancelled`. Claves nuevas en `config.yml` marcadas `# PROVISIONAL`: `siege.vulnerability`, `siege.cooldown-defenders-win`, `siege.cooldown-attackers-win`.
- [x] **5.2 Gólems.** *(Hecho. Decisiones 1 a 5 resueltas abajo; tipo de entidad configurable (`IRON_GOLEM` por defecto); clase nueva `GolemDataParticipant`. Ver la especificación, "Gólems (paso 5.2)".)* `GolemFactory` crea el Gólem principal y los secundarios de una ciudad, marcados con PDC (ciudad y tipo). `GolemRepository` + tabla `security_golems` con migración propia. `GolemManager` los genera al crear la ciudad (evento `CityCreated`) y para ciudades existentes sin Gólem al arrancar; los elimina con `CityDataParticipant` al borrar la ciudad.
- [x] **5.3 Detección del ataque.** *(Hecho. Golpe con asedio en curso también cuenta; durante la vulnerabilidad, invulnerables. SYS-04 permite el golpe aunque otro plugin lo cancele. Hasta el 5.4 un ataque solo se anota en la consola.)* `AttackListener`: daño de un jugador no ciudadano (cuerpo a cuerpo, proyectil o explosión que provocó) con la ciudad Activa. Sin jugador responsable no cuenta. Ciudadanos nunca dañan Gólems de su ciudad. Si la ciudad no está Activa, Gólems invulnerables a jugadores.
- [x] **5.4 Asedio.** *(Hecho. `SiegeStateMachine` garantiza un solo final; secundarios muertos esperan al final del asedio; avisos a todo el servidor. Provisional hasta el 5.5: al terminar, directamente En recuperación.)* `SiegeStateMachine` + `SiegeManager`: primer golpe → `setState(EN_GUERRA, SYSTEM)` + temporizador `siege.attack-timer` + `SiegeStarted`. Muere el principal antes de tiempo → ganan atacantes; vence el temporizador con el principal vivo → ganan defensores. `SiegeEnded(result)`.
- [x] **5.5 Vulnerabilidad y recuperación.** *(Hecho. La ciudad sigue En guerra durante la vulnerabilidad; recuperación persistente; no se pisa un cambio de estado del admin; PvP bloqueado si la víctima o el atacante están dentro. Ver la especificación, "Vulnerabilidad y recuperación (paso 5.5)".)* Ganan atacantes → `VulnerabilityService`: `setProtection(cityId, false)` durante `siege.vulnerability`; al terminar, reaparece el principal y `setProtection(true)`. Después (o directamente si ganan defensores) → En recuperación + `RecoveryService` con el cooldown según quién ganó → Activa. `PvpBlockListener`: PvP bloqueado dentro de una ciudad En recuperación.
- [x] **5.6 Cancelaciones.** *(Hecho. Al reiniciar, la ciudad En guerra vuelve a Activa: una línea nueva en `CityStateMachine` de Lucho (avisarle). Al arrancar, todas las ciudades recuperan la protección; En recuperación sin temporizador → Activa. También se cancela al eliminar la ciudad.)* Un admin pone Inactiva o Bloqueada (`CityStateChanged` con causa `ADMIN`) → cancelar asedio, detener temporizadores, restaurar protección y defensas, `SiegeCancelled`, sin vencedor. Reinicio del servidor durante un asedio → lo mismo al arrancar.
- [x] **5.7 Comandos y pruebas.** *(Hecho: `/cc siege [ciudad]` (todos) y `/cc golems <ciudad> [move | respawn]` (admin), rechazados durante el asedio y la vulnerabilidad. Tests de `SiegeStateMachine`, temporizadores, cancelaciones, estado por fase, colocación de Gólems y formato del tiempo. Ver la especificación, "Comandos (paso 5.7)".)* Subcomandos de consulta/administración de asedio si hacen falta (proponerlos antes); tests unitarios de `SiegeStateMachine` y de los temporizadores en `src/test/java`; actualizar la sección "Estado" de `CLAUDE.md` y las decisiones en la especificación.

**Listo cuando:** en el servidor de pruebas un jugador ataca un Gólem, la ciudad pasa a En guerra, se resuelven los dos finales (gana atacante / gana defensor) con sus temporizadores, la protección de Residence se apaga y se restaura, la ciudad vuelve a Activa, y poner Inactiva o reiniciar cancela el asedio sin vencedor.

### Decisiones abiertas de Seguridad

No están en la especificación; preguntarlas o dejarlas en config como `# PROVISIONAL` antes de programarlas:

1. Cuántos Gólems secundarios tiene cada ciudad y dónde aparecen (¿junto al spawn de la ciudad?). *(Resuelto en 5.2: `secondary-count` secundarios en círculo a `secondary-radius` bloques del spawn; el principal en el spawn.)*
2. Vida del Gólem principal y de los secundarios, y si los secundarios reaparecen al morir o al terminar el asedio. *(Resuelto en 5.2: vida en config; un secundario muerto en asedio reaparece al terminar o cancelarse el asedio; fuera de asedio, al momento.)*
3. Qué pasa si el Gólem principal sale del territorio o muere por causas no relacionadas con el asedio. *(Resuelto en 5.2: correa con `leash-radius` y solo reciben daño de jugadores; si muere fuera de asedio, reaparece al momento.)*
4. Qué cuenta como "fin del asedio" para jugadores que siguen atacando a los secundarios. *(Resuelto: al terminar, la ciudad ya no está Activa y sus Gólems son invulnerables a jugadores.)*
5. Si `SiegeEnded` debe incluir la lista de atacantes (útil para recompensas de JP, que están fuera de Alpha). *(Resuelto en 5.2: no, hasta que existan las recompensas.)*

Fuera de Alpha (no implementar): habilidades de los Gólems, saqueo, recompensas de asedio, efectos de la especialización.

## Puntos de contacto con el código de Lucho

- **`CitizenLookup`** (en `cities/api`): la implementa ciudadanía en el paso 4. No hace falta tocar `cities/`.
- **Ingreso durante un asedio:** ya resuelto en SYS-01 (`canAcceptCitizens` rechaza ciudades En guerra).
- **`ResidenceAdapter`:** ciudadanía necesita añadir y quitar miembros de la región; seguridad solo usa `setProtection`. El método nuevo va en un PR pequeño aparte revisado por Lucho.
- **Permiso `citycore.admin.expand`:** en el paso 4.6 se dejó como permiso definitivo de administración (expandir la ciudad en la que estás sin ser ciudadano, para no ocupar plaza). Falta que Lucho lo confirme.

## Git

- Ramas `feature/*` desde `develop`; commits `tipo: asunto` (`docs/git_workflow.md`, `docs/conventionals_commits.md`).
- Archivos compartidos con riesgo de conflicto: `config.yml`, `messages.yml`, `plugin.yml`, `CityCore.java` (registro de módulos), `CLAUDE.md` (sección Estado), `ESPECIFICACION_TECNICA_ALPHA.md`. Cada uno edita solo su sección y añade al final de su bloque.
- Migraciones: cada módulo con sus propias tablas (`citizenship_*`, `security_*`).
- Cambiar una firma de un `api/` existente exige avisar y PR aprobado por los dos; añadir métodos con `default` está permitido.
- Integrar en `develop` con PR revisado por el otro. Si Lucho integra algo mientras tanto, rebase de la rama de Mardaks sobre `develop` antes de abrir su PR.
