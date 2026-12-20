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
│   ├── config/ConfigManager              config.yml: carga y recarga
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
│   │   └── ReloadCommand                 /cc reload: recarga config.yml
│   ├── admin/AdminPermission, AuditLog   permisos y registro de operaciones admin
│   └── deletion/
│       ├── CityDataParticipant           interfaz: deleteCityData(cityId), verify(cityId)
│       └── CityDataRegistry              cada módulo con datos de ciudad se apunta aquí
│
├── cities/                               SYS-01
│   ├── api/
│   │   ├── CityService, City, CityState
│   │   └── events/ CityCreated, CityStateChanged, CityDeleted
│   ├── internal/
│   │   ├── CitiesModule, CityServiceImpl, CityRepository
│   │   ├── CityStateMachine              transiciones válidas y prioridades
│   │   ├── CapacityManager
│   │   ├── CityDeletionCoordinator       ejecuta todos los CityDataParticipant
│   │   └── commands/                     create, delete, info, setstate, setspawn
│   ├── specialization/Specialization     enum, solo etiqueta en Alpha
│   └── territory/
│       ├── api/ Territory, Direction, TerritoryService, events/ TerritoryExpanded
│       └── internal/
│           ├── TerritoryServiceImpl, TerritoryRepository
│           ├── OverlapValidator          intersección de rectángulos y distancia mínima
│           ├── DirectionResolver         yaw → norte/sur/este/oeste
│           ├── SizeLimits                tamaño máximo por nivel
│           ├── ExpansionService          validar → cobrar → aplicar → revertir si falla
│           └── ExpansionQueue            una expansión a la vez por ciudad
│
├── integration/residence/
│   ├── ResidenceAdapter                  interfaz propia
│   ├── ResidenceAdapterImpl
│   └── ResidenceDataParticipant          borra regiones al eliminar ciudad
│
├── economy/                              SYS-05 (stub)
│   ├── api/ EconomyService, ChargeResult
│   └── internal/StubEconomyService
│
├── progression/                          SYS-06 (stub)
│   ├── api/ CityLevelService, events/ CityLevelChanged
│   └── internal/StubCityLevelService
│
├── citizenship/                          SYS-02
│   ├── api/ CitizenshipService, events/ CitizenJoined, CitizenRemoved
│   └── internal/
│       ├── CitizenshipRepository
│       ├── CitySelectionGui              persistente tras desconexión
│       ├── JoinRequirementValidator
│       ├── InitialPhaseManager
│       ├── InitialPhaseListener          Nether/End, reclamar territorio, profundidad
│       └── NaturalTerrainHeight          altura de generación del mundo
│
├── jp/                                   SYS-03
│   ├── api/ JpService, events/ JpChanged
│   └── internal/
│       ├── JpRepository, JpEarningEngine, AntiExploitService
│       ├── RequirementService            requisitos y costes
│       └── listeners/ Mining, Craft, Equip, Use
│
└── security/                             SYS-04
    ├── api/ SiegeService, events/ SiegeStarted, SiegeEnded, SiegeCancelled
    └── internal/
        ├── golem/ GolemManager, GolemFactory, GolemRepository
        ├── siege/ SiegeManager, SiegeStateMachine, AttackListener
        ├── VulnerabilityService
        ├── RecoveryService               cooldown según quién gane
        └── PvpBlockListener
```
