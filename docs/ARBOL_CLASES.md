# Árbol de clases objetivo — CITYCORE

```
com.mineglicht.citycore
├── CityCore.java ✔                       clase principal
│
├── core/
│   ├── module/
│   │   ├── CityModule                    interfaz: id, dependencias, onLoad/onEnable/onDisable
│   │   ├── ModuleManager ✔               carga por dependencias, detecta faltantes y ciclos
│   │   └── CoreModule ✔                  se adapta a CityModule
│   ├── service/ServiceRegistry           registrar y obtener APIs entre módulos
│   ├── config/ConfigManager              un archivo YAML (config.yml, economy.yml): carga y recarga
│   ├── config/ReloadRegistry             archivos que recarga /cc reload (los módulos apuntan los suyos)
│   ├── message/MessageService            messages.yml (MiniMessage): textos para el jugador
│   ├── storage/
│   │   ├── DatabaseProvider              conexión SQLite
│   │   ├── Repository<T>                 interfaz base
│   │   ├── MigrationRunner               versionado del esquema
│   │   └── AsyncSaver                    guardado asíncrono desde memoria
│   ├── timer/PersistentTimerService      temporizadores que sobreviven a reinicios
│   ├── command/
│   │   ├── CcCommand                     raíz /cc
│   │   ├── SubCommand                    interfaz de subcomandos
│   │   ├── CommandRegistry               cada módulo registra los suyos
│   │   └── ReloadCommand                 /cc reload: recarga los archivos del ReloadRegistry
│   ├── admin/AdminPermission, AuditLog   permisos y registro de operaciones admin
│   └── deletion/
│       ├── CityDataParticipant           interfaz: deleteCityData(cityId), verify(cityId)
│       └── CityDataRegistry              cada módulo con datos de ciudad se apunta aquí
│
├── cities/                               SYS-01
│   ├── api/
│   │   ├── CityService, City, CityState
│   │   ├── CityLocation                  posición inmutable (spawn)
│   │   ├── StateChange                   causa (SYSTEM/ADMIN) y resultado de setState
│   │   ├── CitizenLookup                 consulta de ciudadanía que registra SYS-02
│   │   └── events/ CityCreated, CityStateChanged, CityDeleted
│   ├── internal/
│   │   ├── CitiesModule, CityServiceImpl, CityRepository
│   │   ├── CityStateMachine              transiciones válidas y prioridades
│   │   ├── CapacityManager
│   │   ├── CityNames                     nombre visible y clave para comandos
│   │   ├── CityException                 regla de juego incumplida (mensaje para el admin)
│   │   ├── CityDeletionCoordinator       ejecuta todos los CityDataParticipant
│   │   └── commands/                     create, delete, info, list, setstate, setspawn,
│   │                                     setspecialization, expand, border (+ CommandSupport)
│   ├── (especialización: texto libre en City, sin enum; depende del mapa)
│   └── territory/
│       ├── api/ Territory, Direction, TerritoryService (también distanceToNearestCity), events/ TerritoryExpanded
│       └── internal/
│           ├── TerritoryServiceImpl, TerritoryRepository
│           ├── OverlapValidator          intersección de rectángulos y distancia mínima
│           ├── DirectionResolver         yaw → norte/sur/este/oeste
│           ├── SizeLimits                tamaño máximo por nivel
│           ├── TerritoryRegions          territorio → región de la ciudad en WorldGuard (idénticos)
│           ├── TerritoryOutline          borde con partículas (solo para quien ejecuta el comando)
│           └── ExpansionService          validar → cobrar → aplicar → devolver si falla la región
│                                         (una a la vez por ciudad: todo ocurre seguido en el hilo principal, sin cola)
│
├── integration/region/                   región de cada ciudad (WorldGuard, solo administración)
│   ├── CityRegionAdapter                 interfaz propia (antes ResidenceAdapter); addMember/removeMember para los ciudadanos
│   ├── RegionBounds                      rectángulo de una región (contains, intersects)
│   ├── RegionModule                      registra el adaptador
│   ├── PendingRegionAdapter              si WorldGuard no está instalado: solo en memoria y consola
│   ├── WorldGuardRegionAdapter           WorldGuard real (región citycore-<id>, ciudadanos como miembros, flags del saqueo)
│   └── RegionDataParticipant             borra la región al eliminar ciudad
│
├── integration/residence/                regiones de Residence de los jugadores (casas, subzonas, alquileres)
│   ├── CityResidences                    interfaz: findCut (SYS-01), open/restore (saqueo, SYS-04); NONE sin Residence
│   ├── CityResidencesImpl                Residence 5.1.4.1: abre las casas de una ciudad y les devuelve sus flags;
│   │                                     borra las regiones citycore-* antiguas al arrancar
│   ├── ResidenceFlagBackup               tabla residence_flag_backups (flags de antes del saqueo)
│   ├── ResidenceClaimListener            solo regiones enteras dentro de la propia ciudad; alquilar solo ciudadanos
│   └── ResidenceModule                   registra CityResidences (onLoad) y el listener; depende de cities
│
├── economy/                              SYS-05
│   ├── api/ EconomyService, ChargeResult, EconomyCosts
│   └── internal/
│       ├── EconomyModule                 carga economy.yml y lo apunta en ReloadRegistry
│       ├── ConfigEconomyCosts            sección costs de economy.yml, comprobada y en memoria
│       ├── CoinLedger                    GLICHTCOINS de jugadores, fondos de ciudades y tesoro, en memoria (el dinero no se crea)
│       ├── CityFundService               EconomyService real: fondo de cada ciudad (cobros al tesoro)
│       ├── EconomyDataParticipant        al eliminar una ciudad, su fondo vuelve al tesoro
│       ├── CoinRepository                tablas economy_balances, economy_city_funds, economy_treasury y economy_premium
│       ├── AccountListener               abre la cuenta de cada jugador nuevo
│       ├── PremiumLedger                 GLICHTMINES (tienda web): aparte del tesoro, cada cambio se guarda al momento
│       ├── commands/ MoneyCommand, FundCommand, TreasuryCommand, PremiumCommand, EconomyCommands   /cc money, fund, treasury, gm
│       └── vault/                        proveedor de economía en VaultUnlocked (solo si Vault está)
│           ├── VaultHook                 registra las dos APIs con prioridad máxima
│           ├── VaultCoins                lógica común: cobros al tesoro, pagos del tesoro, redondeo, cuentas
│           ├── LegacyVaultEconomy        API antigua (Vault 1: Residence, tiendas)
│           ├── ModernVaultEconomy        API moderna (vault2)
│           └── VaultText                 nombre de la moneda y errores (messages.yml, texto plano)
│
├── progression/                          SYS-06
│   ├── api/ CityLevelService, events/ CityLevelChanged
│   └── internal/
│       ├── ProgressionModule             depende de economy y jp; pide CityService y CitizenshipService en cada uso
│       ├── CityLevelServiceImpl          nivel de cada ciudad en memoria (sin dato = 1), guardado con el AsyncSaver
│       ├── LevelRepository               tabla progression_levels
│       ├── LevelRequirements             cities.levels (requisito de JP y Gólem máximo por nivel) y cities.inactive-after-days
│       ├── LevelUpService                comprobaciones, requisito de JP de los activos, cobro al fondo y subida
│       ├── ProgressionDataParticipant    al eliminar una ciudad, olvida su nivel
│       └── commands/ LevelCommand       /cc level [ciudad] | up | set
│
├── ability/                              Sistema de habilidades (paso 9.2): las usan security/ (9.3) e infection/ (11.4)
│   ├── api/ AbilityService (también isAbilityEntity), AbilityContext (quien lanza, objetivo, causa, reglas de enemigos y aliados), CastResult
│   └── internal/
│       ├── AbilityModule                 solo depende de core; carga abilities.yml y lo apunta en ReloadRegistry
│       ├── AbilityServiceImpl            comprobar → enfriamiento → aviso previo → efecto (errores al log)
│       ├── AbilityCatalog                abilities.yml leído y comprobado; se cambia entero de una vez
│       ├── CatalogAbility                interfaz de cada habilidad: id, leer sus valores, efecto
│       ├── SettingsReader                lee valores de abilities.yml con errores claros (segundos → ticks)
│       ├── Cooldowns                     enfriamientos en memoria por lanzador y habilidad; prune cada minuto
│       ├── AbilityTools                  lo que recibe cada habilidad: bloques y entidades temporales, tareas
│       ├── TemporaryBlocks               bloques temporales: solo en aire/reemplazables, irrompibles, se devuelven solos
│       ├── TemporaryBlockRepository      tabla ability_temp_blocks (para devolverlos tras una caída)
│       ├── TemporaryEntities             entidades temporales: marca PDC, no se guardan, sin botín, solo persiguen enemigos
│       ├── catalog/                     una clase por habilidad: SlownessAbility (lentitud), KnockbackAbility (empuje),
│       │                                 SmokeAbility (humo), WallAbility (muro), SummonAbility (invocacion),
│       │                                 DeflectAbility (desviar; Listener, lo registra AbilityModule), DecoyAbility (senuelos),
│       │                                 FlashAbility (destello), SeismicWaveAbility (onda), RevealAbility (revelar),
│       │                                 FireZoneAbility (fuego), HealAbility (curacion), TurretAbility (torreta),
│       │                                 PullAbility (atraccion); Aim: dirección hacia el objetivo y enemigo a la vista
│       └── commands/ AbilityCommand     /cc ability [habilidad] (prueba, admin)
│
├── infection/                            Infección del mundo (paso 11)
│   ├── api/ InfectionService            tierOf(entidad): 0 normal, 1 a 3 infectado; isReinforcement(entidad) (lo usan jp/ y reward/)
│   └── internal/
│       ├── InfectionModule               depende de cities y jp; carga infection.yml y lo apunta en ReloadRegistry
│       ├── InfectionSettings             infection.yml leído y comprobado (inmutable; se cambia entero)
│       ├── ThreatCalculator              puntuación de amenaza por tramos (ciudad, JP ganados, grupo)
│       ├── TierRoller                    tier según la tabla de probabilidades
│       ├── TierApplier                   marcas PDC (tier, ya tiró, refuerzo), vida extra y efectos sin partículas; es el InfectionService
│       ├── InfectionCombatListener       primer combate con un jugador: una tirada de refuerzos por infectado
│       ├── ReinforcementPlanner          cuántos refuerzos (tabla y topes) y enfriamiento por jugador
│       ├── ReinforcementSpawner          sitios válidos, aparición, vigilancia y limpieza de los refuerzos
│       ├── InfectionSpawnListener        transforma apariciones NATURAL (comprobaciones de barata a cara)
│       └── commands/ InfectionCommand   /cc infection threat | spawn <tier> [mob] (admin)
│
├── reward/                               SYS-07 Recompensas: qué se gana por cada logro (por ahora, matar infectados)
│   └── internal/
│       ├── RewardModule                  depende de jp e infection; carga rewards.yml y lo apunta en ReloadRegistry
│       ├── RewardSettings                rewards.yml leído y comprobado (inmutable; se cambia entero)
│       └── InfectionRewardListener       al matar un infectado: JP (JpEarningService) y drops extra por tier (no los refuerzos)
│
├── items/                                SYS-08 (número provisional) Ítems personalizados (paso 8.1)
│   ├── api/ CustomItems                  crear un ítem por su id y reconocerlo (marca PDC)
│   └── internal/
│       ├── ItemsModule                   solo depende de core; carga items.yml, lo apunta en ReloadRegistry y registra CustomItems en onLoad
│       ├── ItemCatalog                   items.yml leído y comprobado (inmutable; se cambia entero)
│       ├── ItemFactory                   crea el ítem (material, item_model, nombre, lore, id en el PDC); es el CustomItems
│       └── commands/ GiveCommand        /cc give <ítem> [cantidad] [jugador] (admin)
│
├── citizenship/                          SYS-02
│   ├── api/ CitizenshipService (amplía CitizenLookup), events/ CitizenJoined, CitizenRemoved
│   └── internal/
│       ├── CitizenshipModule, CitizenshipServiceImpl   ciudadanía en memoria; se registra también como CitizenLookup
│       ├── CitizenshipRepository         tablas citizenship_members (una fila por jugador que tuvo ciudad)
│       │                                 y citizenship_unlocked (selección desbloqueada)
│       ├── JoinResult                    resultado de entrar: OK, CITY_NOT_FOUND, ALREADY_CITIZEN, CITY_FULL, CITY_NOT_ACCEPTING
│       ├── CitySelectionGui              cofre con las ciudades; clic = entrar y teletransporte; invulnerable mientras elige
│       ├── CitySelectionListener         cuándo se abre/reabre la GUI (al conectarse, al desbloquear, al cerrarla, al haber plaza)
│       ├── JoinRequirementValidator      puede elegir = nunca tuvo ciudad + selección desbloqueada (JP mínimos, no se gastan)
│       ├── commands/CitizenCommand       /cc citizen [jugador | set <jugador> <ciudad> | remove <jugador>]
│       ├── CitizenRegionSync             ciudadanos como miembros de la región de la ciudad (al entrar/salir y al arrancar)
│       ├── CitizenshipDataParticipant    al eliminar una ciudad, sus ciudadanos quedan sin ciudad
│       ├── InitialPhaseManager           quién está en fase inicial; quita residence.create a quien no tiene ciudad
│       ├── InitialPhaseListener          Nether/End, profundidad, permiso de regiones al conectarse y al cambiar de ciudad
│       └── NaturalTerrainHeight          altura natural apuntada una vez por chunk (PDC), no WORLD_SURFACE_WG
│
├── jp/                                   SYS-03
│   ├── api/ JpService, SpendResult, JpEarningService (JP fijos con el enfriamiento de una actividad, para reward/), events/ JpChanged
│   └── internal/
│       ├── JpModule, JpServiceImpl       saldos en memoria (se cargan al conectarse, sin sacarlos)
│       ├── JpRepository                  tabla jp_balances
│       ├── JpEarningEngine               obtención: probabilidad × tramo del saldo, enfriamiento (jp.earning); es el JpEarningService
│       ├── AntiExploitService            minerales colocados por jugadores (marcas en el chunk)
│       ├── commands/JpCommand            /cc jp [jugador | give|take|set]
│       ├── RequirementService            requisitos y costes (jp.mining y jp.items de config.yml)
│       ├── NoticeLimiter                 un aviso de "no tienes JP" cada pocos segundos
│       └── listeners/ JpLoadListener (carga al conectarse), MiningListener, CraftListener (crafteo y herrería),
│                      EquipListener (armaduras), UseListener (picar, golpear, disparar),
│                      EarningListener (minería, cosecha, mobs), DistanceTracker (distancia, cada segundo)
│
└── security/                             SYS-04
    ├── api/ SiegeService, GolemLevelService (nivel del Gólem, paso 9.1), GolemUpgrade (estado de la mejora y Blocker),
    │        events/ SiegeStarted, SiegeEnded (con el enum Result), SiegeCancelled
    └── internal/
        ├── SecurityModule                depende de cities, region, residence, economy y progression; comprueba las duraciones siege.*
        ├── golem/ GolemManager (crear los que faltan, correa, solo daño de jugadores, reaparecer, huérfanos),
        │          GolemFactory (entidad con PDC, tipo y vida de config, círculo de secundarios),
        │          GolemRepository (tabla security_golems; migraciones del módulo), GolemDataParticipant (al eliminar la ciudad),
        │          GolemLevels (security.golems.levels: vida y secundarios por nivel), GolemLevelRepository (tabla security_golem_levels),
        │          GolemLevelManager (nivel de cada ciudad, mejorar con el fondo; es el GolemLevelService)
        ├── siege/ SiegeManager (empieza y termina el asedio, temporizador, eventos y avisos),
        │          SiegeStateMachine (asedios en curso, un solo final), AttackListener (qué golpe de jugador cuenta: decide())
        ├── commands/ SiegeCommand (/cc siege [ciudad]: fase y tiempo restante),
        │          GolemCommand (/cc golems <ciudad> [move | respawn]: lista, recolocar y reaparecer),
        │          GolemLevelCommand (/cc golem [ciudad] | up | set: nivel del Gólem; temporal hasta el menú)
        ├── VulnerabilityService          región y casas abiertas tras ganar los atacantes (se restauran después); el principal espera
        ├── RecoveryService               cooldown según quién gane
        └── PvpBlockListener              PvP bloqueado si la víctima o el atacante están en una ciudad En recuperación
```
