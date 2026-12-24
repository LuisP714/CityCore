# CITYCORE — Propuesta Fase 2

**Estado:** **aprobada** el 23-12-2026 por Luis. Los valores siguen siendo provisionales hasta probarlos. Las reglas se pasan a la especificación técnica a medida que se implementa cada paso.
**Fecha:** 22-12-2026 · **Autor de las decisiones:** Luis (LuisP714) · Para revisar con Mardaks.
**Punto de partida:** el código de la Fase 1 (pasos 1 a 5) está en `develop`; falta pasar `docs/PRUEBAS_SERVIDOR_PASOS_4_5.md`.

Todo valor numérico va en archivos YAML y se ajusta en pruebas. **Todo lo que sea dinero (precios, costes, tesoro, impuesto) va en `economy.yml`**; el resto sigue en `config.yml`. Lo marcado **[definir]** aún no tiene valor; los ejemplos de configuración son provisionales.

## 1. Resumen y reparto por módulo

| Apartado | Dónde va | Paquete hoy |
| --- | --- | --- |
| Monedas (GLICHTCOINS y GLICHTMINES), tesoro del Estado, almacén, impuesto y fondo colectivo | SYS-05 Economía, real | `economy/` (stub) |
| Subir de nivel la ciudad y sus desbloqueos | SYS-06 Progresión, real | `progression/` (stub) |
| Precio por bloque de expansión según nivel | SYS-01 Ciudades | `cities/` |
| Nivel del Gólem: stats, habilidades, skin | SYS-04 Seguridad | `security/` |
| Bloque de menú de ciudad y su GUI | Módulo nuevo `citymenu/` | — |
| Ítems y bloques personalizados | Módulo nuevo `items/` | — |
| Resource pack obligatorio | Carpeta `resourcepack/` del repo + `server.properties` | — |
| Infección del mundo | Módulo nuevo `infection/` | — |
| JP por mobs infectados y refuerzos | SYS-03 JP (configuración) | `jp/` |
| Más apariciones de mobs vanilla | Configuración del servidor | — |

Los números de sistema de los módulos nuevos están por asignar.

## 2. SYS-05 Economía

SYS-05 gestiona toda la economía: las dos monedas, el tesoro del Estado, el almacén, los precios, el impuesto y los fondos de las ciudades. Objetivo: una economía con fin y **no infinita**.

### 2.1 Monedas

| Moneda | Uso | Gestión |
| --- | --- | --- |
| **GLICHTCOINS** | Moneda de juego: comercio, ciudades, Estado | SYS-05 guarda los saldos. CityCore se registra como **proveedor de economía de Vault** (o VaultUnlocked), así que los plugins que usan Vault (Residence, tiendas, subastas…) la usan sin cambios |
| **GLICHTMINES (GM)** | Moneda de pago, comprada con dinero real | SYS-05, como segunda moneda sencilla. Su uso se definirá en una fase posterior. No se registra en Vault |

- **GLICHTMINES y GLICHTCOINS nunca se convierten entre sí.** Si se pudiera, el dinero real compraría ventajas de juego (normas de Mojang).
- No se usa GemsEconomy: su última versión es de 2020 (Minecraft 1.9–1.16) y no está mantenido.
- Los GM se entregan por comando desde la tienda web cuando un jugador paga. Nadie más puede crearlos.

### 2.2 Dinero limitado: el tesoro del Estado

- El **tesoro del Estado** crece con la población: arranca con una cantidad base y suma una cantidad fija la primera vez que entra cada jugador nuevo (`treasury.base` y `treasury.per-new-player` en `economy.yml`). Cada jugador nuevo recibe un saldo inicial sacado del tesoro. Es la única forma en que entra dinero nuevo al juego.
- El dinero total siempre es el mismo: **tesoro + saldos de los jugadores + fondos de las ciudades**. Solo cambia de manos. SYS-05 puede comprobarlo en cualquier momento.
- No existe un `/eco give` para administradores. Las inyecciones de dinero (eventos, recompensas) salen del tesoro y quedan registradas en el `AuditLog`.
- **Plugins externos por Vault:** cuando otro plugin cobra a un jugador (por ejemplo, Residence al crear una región), ese dinero va al tesoro; cuando otro plugin le paga a un jugador, sale del tesoro, y si el tesoro no alcanza, el pago falla. Así ningún plugin crea ni destruye dinero por su cuenta.
- Lo que pagan las ciudades (expansión, subir de nivel, mejorar el Gólem) va del fondo colectivo al tesoro del Estado.

### 2.3 El Estado compra y vende: almacén y precios

- Los jugadores venden al Estado (los minerales y objetos que permitan sus JP). Todo lo comprado se guarda en un **almacén** con existencias reales.
- El Estado **solo vende lo que tiene** en el almacén: los objetos no se crean, pasan de unos jugadores a otros.
- **Precios según existencias:** con mucho de un objeto, el Estado paga poco por él; si escasea, paga más. El Estado siempre compra por debajo de su precio de venta (por ejemplo, al 70 %), para que comprar y vender en bucle no genere dinero.
- Si el tesoro baja, el Estado paga menos. La economía se regula sola.
- El Estado compra minerales, madera, comida, lana y pociones (lista de precios en §2.7). Compra al **70 % de su precio de venta** (decidido). Sumado al impuesto, quien vende al Estado se queda con el 57 % de lo que el Estado cobra: a los jugadores les conviene más venderse entre ellos, y el Estado queda como comprador y vendedor de último recurso.
- **Defensa contra las granjas automáticas** (hierro, trigo, lana…): el precio baja según crecen las existencias y hay un **tope diario de venta por jugador y por objeto**. Sin esto, una granja sería una fuente de dinero infinito.
- Meta de los precios: un jugador activo que vende al Estado gana unos 3 000 GLICHTCOINS por hora; su ciudad recibe unos 540 por hora por el impuesto.

### 2.4 Impuesto del 18 % y fondo colectivo

- **Impuesto en el origen (decidido):** al vender al Estado, el vendedor paga el **18 %** al fondo colectivo de su ciudad. Recibe el 82 %.
- El comercio entre jugadores y `/pay` no pagan impuesto. Como el dinero solo entra al juego vendiendo al Estado, el impuesto no se puede esquivar.
- Vendedor sin ciudad: el 18 % vuelve al tesoro del Estado.
- Todo lo que tenga que ver con la ciudad se paga con **GLICHTCOINS del fondo colectivo**: expansión, subir de nivel la ciudad y mejorar el Gólem.
- Se mantiene el contrato actual de `EconomyService`: `getBalance(cityId)`, `charge(cityId, amount, reason)` → `OK | INSUFFICIENT_FUNDS | ERROR`, `refund(cityId, amount)`. Se añaden los métodos de saldos personales, ventas al Estado y tesoro.
- Arbitrios (cuota fija por ciudadano): opcional, más adelante. Autovalúo: necesita un sistema de parcelas que no existe; fuera de esta fase.

### 2.5 Para qué sirve lo que compra el Estado

1. **Revenderlo** a quien lo necesite (por ejemplo, a quien aún no tiene JP para minar diamante, a un precio alto).
2. **Obras del Estado:** proyectos globales que consumen objetos y cambian el mundo. Es el principal sumidero de objetos. Primera obra (decidida): **Faro de purificación**. Consume piedra, hierro, oro y diamante; al completarse reduce la infección alrededor de las ciudades durante la temporada (une economía e infección). Quien entrega materiales recibe GLICHTCOINS del tesoro y hay un ranking de aportes por ciudad. Otras ideas para después: red de caminos y raíles entre ciudades, portal central entre spawns.
3. Más adelante: **encargos** a las ciudades y un **desgaste** pequeño del almacén cada semana.

| Entra dinero a los jugadores | Sale dinero de los jugadores |
| --- | --- |
| Vender al Estado | Comprar al Estado |
| Encargos y obras del Estado | 18 % de impuesto → fondo de su ciudad |
| Recompensas de eventos (desde el tesoro) | Ciudad: expansión, niveles, Gólem → tesoro |
| Pagos de plugins por Vault (desde el tesoro) | Cobros de plugins por Vault → tesoro |

### 2.6 Rendimiento y Vault

- SYS-05 solo trabaja cuando hay una compra, venta o pago: unas pocas operaciones en memoria, con el guardado en el hilo de la base de datos. Su carga es casi nula.
- **Vault sigue haciendo falta, solo como enchufe** (decidido): no guarda dinero; es el intermediario que usan Residence y los plugins de tiendas para cobrar y pagar. SYS-05 se registra en él. Se usa **VaultUnlocked** (mantenido, compatible con los plugins del Vault clásico y preparado para varias monedas).

### 2.7 Archivo `economy.yml`

Todo lo que sea dinero va en un archivo propio, `economy.yml`, para encontrarlo y balancearlo fácilmente. Se recarga con `/cc reload` (requiere que `ConfigManager` cargue varios archivos, como ya hace con `messages.yml`). La clave actual `expansion.price-per-block` de `config.yml` pasa a este archivo.

```yaml
# economy.yml — todos los valores son PROVISIONALES
currency:
  coins:   { name: "GLICHTCOINS", symbol: "GC" }
  premium: { name: "GLICHTMINES", symbol: "GM" }

treasury:
  base: 1000000            # con lo que arranca el Estado
  per-new-player: 20000    # se suma al tesoro la primera vez que entra un jugador
starting-balance: 500      # saldo inicial de cada jugador nuevo, sacado del tesoro

tax:
  sale-to-state: 0.18      # impuesto al vender al Estado → fondo de la ciudad del vendedor

state-market:
  buy-ratio: 0.70          # el Estado paga el 70 % de su precio de venta
  daily-sell-limit-default: 512   # tope diario de venta por jugador y objeto
  items:                   # sell = lo que cobra el Estado; per = unidades
    coal:            { sell: 3,   per: 1 }
    copper_ingot:    { sell: 4,   per: 1 }
    redstone:        { sell: 4,   per: 1 }
    lapis_lazuli:    { sell: 6,   per: 1 }
    iron_ingot:      { sell: 11,  per: 1 }
    quartz:          { sell: 9,   per: 1 }
    gold_ingot:      { sell: 21,  per: 1 }
    emerald:         { sell: 85,  per: 1 }
    diamond:         { sell: 115, per: 1 }
    ancient_debris:  { sell: 185, per: 1 }
    netherite_ingot: { sell: 860, per: 1 }
    logs:            { sell: 57,  per: 64 }
    crops:           { sell: 23,  per: 64 }    # trigo, zanahoria, papa
    cooked_food:     { sell: 4,   per: 1 }
    wool:            { sell: 43,  per: 64 }
    potion-basic:    { sell: 29,  per: 1 }
    potion-improved: { sell: 50,  per: 1 }

costs:
  city-level:   { 2: 27000, 3: 80000 }
  golem-level:  { 2: 13500, 3: 40000 }
  expansion-price-per-block: { 1: 8, 2: 7, 3: 6 }

state-works:
  purificacion: { requires: { stone: 50000, iron_ingot: 5000, gold_ingot: 1000, diamond: 200 } }
```

Precios propuestos (el Estado paga = 70 % de lo que vende):

| Objeto | Unidad | El Estado paga | El Estado vende |
| --- | --- | --- | --- |
| Carbón | 1 | 2 | 3 |
| Lingote de cobre | 1 | 3 | 4 |
| Redstone | 1 | 3 | 4 |
| Lapislázuli | 1 | 4 | 6 |
| Lingote de hierro | 1 | 8 | 11 |
| Cuarzo | 1 | 6 | 9 |
| Lingote de oro | 1 | 15 | 21 |
| Esmeralda | 1 | 60 | 85 |
| Diamante | 1 | 80 | 115 |
| Escombro ancestral | 1 | 130 | 185 |
| Lingote de netherita | 1 | 600 | 860 |
| Troncos (cualquier madera) | 64 | 40 | 57 |
| Trigo, zanahoria, papa | 64 | 16 | 23 |
| Carne o pescado cocinado | 1 | 3 | 4 |
| Lana (cualquier color) | 64 | 30 | 43 |
| Poción básica (nivel I) | 1 | 20 | 29 |
| Poción mejorada (II o extendida) | 1 | 35 | 50 |

## 3. SYS-06 Progresión — nivel de ciudad

- **La ciudad no sube de nivel sola.** Cualquier ciudadano de esa ciudad la sube desde el bloque de menú (§6) cuando cumple los requisitos. SYS-06 valida, cobra al fondo (SYS-05) y aplica.
- Esto cambia la especificación actual, que suponía que SYS-06 notificaba la subida por su cuenta. El evento `CityLevelChanged` se mantiene.
- Requisitos para subir (decidido):
  1. **Coste** en GLICHTCOINS del fondo colectivo.
  2. **Requisito de JP de la ciudad:** un porcentaje mínimo de sus ciudadanos debe tener al menos una cantidad de JP. Ejemplo: para subir a nivel 4, el 35 % de los ciudadanos con al menos 4000 JP.
- Recomendación (a confirmar): medir el **JP total ganado** por cada jugador (su historial), no el saldo actual. El saldo baja al minar y fabricar, y si contara el saldo los jugadores dejarían de gastar JP para no frenar a su ciudad. Requiere que SYS-03 guarde el total ganado de cada jugador.
- El número de ciudadanos que deben cumplir se redondea hacia arriba (35 % de 3 ciudadanos = 2).
- El menú muestra cada requisito con su estado (por ejemplo, «2 de 3 ciudadanos con 4000 JP»).
- No se puede subir mientras la ciudad está En guerra, En recuperación, Inactiva o Bloqueada.
- Desbloqueos por nivel:
  - Tamaño máximo del territorio (`territory.max-size-per-level`, ya existe).
  - Precio por bloque de expansión más bajo (§4).
  - Nivel máximo del Gólem (§5).

```yaml
# config.yml (los costes y el precio por bloque están en economy.yml)
cities:
  levels:                       # PROVISIONAL
    1: { jp-requirement: { min-jp: 0,    percent: 0 },  max-golem-level: 1 }
    2: { jp-requirement: { min-jp: 500,  percent: 25 }, max-golem-level: 2 }
    3: { jp-requirement: { min-jp: 1500, percent: 30 }, max-golem-level: 3 }
```

**Valores (aceptados como base, provisionales).** Para el Alpha, 3 niveles. Costes calculados con los precios de §2.7: nivel 2 de ciudad ≈ 27 000 (una ciudad de 5 jugadores activos en una semana normal), nivel 3 ≈ 80 000. Mejorar el Gólem cuesta la mitad que el nivel de ciudad equivalente. El precio por bloque baja un 10–15 % por nivel. Una expansión de 10 bloques en un lado de 50 cuesta 4 000 (≈ hora y media de un jugador).

| Nivel | Territorio máx. | Precio/bloque | Gólem: vida del principal | Secundarios (vida) |
| --- | --- | --- | --- | --- |
| 1 | 100 × 100 | 8 | 200 | 2 (80) |
| 2 | 150 × 150 | 7 | 300 | 3 (100) |
| 3 | 200 × 200 | 6 | 420 | 4 (120) |

## 4. SYS-01 Ciudades — cambios

- `expansion.price-per-block` deja de ser un solo valor, pasa a depender del nivel de la ciudad y se muda a `economy.yml` (`costs.expansion-price-per-block`). La fórmula no cambia: `n × largo del lado que avanza × precio`.

## 5. SYS-04 Seguridad — Gólems por nivel

- **Dos progresiones separadas.** El nivel del Gólem es un dato propio de cada ciudad, guardado por `security/`. Se sube desde el bloque de menú, pagando con el fondo, y **nunca supera el nivel de la ciudad**.
- Subir el Gólem da mejores stats de defensa: vida del principal, número y vida de los secundarios, y habilidades.
- Habilidades por nivel: el código implementa las habilidades y la configuración asigna cuáles tiene cada nivel (como ya preveía el análisis funcional, SYS-04 §4). Pasan a estar dentro del alcance de esta fase. Catálogo (aceptado):

| Habilidad | Qué hace | Nivel del Gólem |
| --- | --- | --- |
| Lentitud | Ralentiza al atacante que lo golpea | 1 |
| Empuje en área | Aparta a los atacantes que lo rodean | 2 |
| Invocación | Llama ayudantes temporales | 2 |
| Señuelos | Copias frágiles y temporales del Gólem; matarlas no cuenta para el asedio | 3 |
| Desviar proyectiles | Evita que lo maten desde lejos sin riesgo | 3 |

- Náuseas descartada: la opción de accesibilidad «Efectos de distorsión» de Minecraft la anula para unos y marea a otros. Alternativas si hace falta otra: ceguera breve o debilidad.
- Reglas para todas: solo se activan durante un asedio; cada una con su enfriamiento; avisan con sonido o partículas un instante antes; efectos breves; nada de muertes instantáneas ni aturdimientos largos; activadas por eventos, nunca revisando entidades en cada tick.
- El mismo sistema de habilidades lo reutiliza la infección (§9).
- Skin por nivel (§8).
- No se puede subir de nivel durante un asedio, la vulnerabilidad ni la recuperación.
- Al subir de nivel, la vida conserva su proporción: un Gólem al 50 % queda al 50 % de su nueva vida máxima.
- Cambio en el código existente: las claves planas `security.golems.*` pasan a ser por nivel. Es código de Mardaks; acordarlo antes.

```yaml
# config.yml (el coste de cada mejora está en economy.yml)
security:
  golems:
    levels:                     # PROVISIONAL
      1: { model: citycore:golem_nivel_1, main-health: 200, secondary-count: 2, secondary-health: 80,  abilities: [lentitud] }
      2: { model: citycore:golem_nivel_2, main-health: 300, secondary-count: 3, secondary-health: 100, abilities: [lentitud, empuje, invocacion] }
      3: { model: citycore:golem_nivel_3, main-health: 420, secondary-count: 4, secondary-health: 120, abilities: [lentitud, empuje, invocacion, senuelos, desviar-proyectiles] }
```

## 6. Bloque de menú de ciudad (`citymenu/`)

- Un bloque personalizado por ciudad (§7), colocado al crearla, junto al spawn. Protegido: no se rompe ni se mueve.
- Lo usa **cualquier ciudadano de esa ciudad**. Un clic abre una GUI (cofre o diálogo de Paper) con las opciones:
  - **Subir de nivel la ciudad:** requisitos, coste y si ya se cumplen.
  - **Mejorar la seguridad:** nivel actual del Gólem, siguiente nivel, coste.
  - Futuras: expandir sin comando, ver el fondo colectivo.
- En los estados que no permiten mejorar, las opciones aparecen bloqueadas con su motivo.
- Es un módulo aparte porque depende de `cities`, `progression`, `security` y `economy`. Si estuviera dentro de `cities/` crearía un ciclo con `security/` (que ya depende de `cities/`). El menú solo junta botones: la lógica sigue en cada sistema.

## 7. Ítems, bloques personalizados y resource pack

**Resource pack obligatorio**
- `require-resource-pack=true` en `server.properties` (o envío desde el plugin). Quien lo rechaza no entra.
- Carpeta `resourcepack/` en el repo, versionada con Git. Más adelante, una acción de `.github/` que genere el `.zip` y su SHA-1 en cada versión.
- `pack_format` de Minecraft 26.3; se actualiza con cada versión del juego. Si se usa BetterModel, su pack se fusiona con el nuestro.

**Ítems (`items/`)**
- `items.yml` define cada ítem: id, ítem base, `item_model`, nombre, lore. Se entregan con `/cc give <ítem>`.
- Cada ítem lleva `item_model` (aspecto, desde el pack) y una marca PDC (para que el plugin lo reconozca; no se usa el nombre).
- Qué hace cada ítem y cómo se consigue lo programa el sistema que lo usa.
- Un editor de ítems sirve para probar texturas, no para los ítems del juego.

**Bloques personalizados**
- Bloques sólidos normales: estados del bloque de nota (los bloques de nota vanilla dejan de funcionar).
- Bloques con forma especial (como el bloque de menú): *item display* + barrera.
- Técnica para el bloque de menú: **[definir]**.

## 8. Modelos de los Gólems

- **Modelo fijo (decidido):** el Gólem actual se vuelve invisible y lleva encima un *item display* con el modelo de su nivel (`item_model`). Sin plugins extra; la lógica de `security/` no cambia.
- Limitación: sin animaciones, el Gólem se desliza al moverse. Pasa casi todo el tiempo en su posición de guardia.
- Animaciones (opcional, más adelante): **BetterModel** (gratuito, MIT, compatible con Paper 26.3) desde `security/` por su API. Limitaciones: su integración con MythicMobs es básica, genera un pack propio que hay que fusionar, cada modelo usa varias entidades de display y tiene menos comunidad que ModelEngine.

## 9. Infección del mundo (`infection/`)

Objetivo: que explorar no sea sencillo, sin coste de rendimiento.

**Aparición**
- No se crean mobs: se **transforman** las apariciones naturales de vanilla, uno por uno. Nunca hay más mobs que en un servidor normal.
- Al aparecer un mob hostil se calcula una **puntuación de amenaza** y, con una tabla de `config.yml`, se decide si sale normal o infectado, y de qué tier:
  - Nivel del jugador cercano: su saldo de JP o el tier de su equipo.
  - Acompañamiento: cuántos jugadores hay juntos en un radio.
  - Distancia a la ciudad más cercana (`TerritoryService`): lejos de la civilización, más peligro.
- La fuerza de cada jugador se guarda en memoria y se actualiza solo cuando cambia; nada se recalcula en cada tick.
- Los mobs infectados se ven como los vanilla (sin modelo propio).

**Dado en el primer combate**
- Cada infectado tira un dado una sola vez, en su primer combate con un jugador, y puede llamar refuerzos según su tier. La puntuación de amenaza se calcula en ese momento, con quienes están peleando.
- Reglas:
  1. Una sola tirada por mob (marcada en su PDC).
  2. Los refuerzos no tiran dado (evita reacciones en cadena).
  3. Topes en config: refuerzos por tirada, infectados en un radio, enfriamiento por zona o jugador.
  4. Los refuerzos son temporales: desaparecen si se quedan sin objetivo.
  5. Aparecen en un sitio válido y no dentro del territorio de una ciudad.
  6. JP: decidir si los refuerzos dan JP (ninguno, menos o con enfriamiento propio) para evitar granjas.

**Implementación:** dentro de CityCore o con MythicMobs: **[definir]**. Recomendación: dentro de CityCore, con un sistema de habilidades compartido con los Gólems (§5), y dejar MythicMobs como opción si la variedad de mobs crece.

## 10. Configuración del servidor

- La dificultad del mundo sigue en Difícil.
- Aumento moderado de las apariciones de monstruos (`spawn-limits` en `bukkit.yml` y `config/paper-world-defaults.yml`), con `per-player-mob-spawns: true`.
- Medir con spark (`/spark tps`, `/spark profiler`) antes y después de cada cambio. La dificultad real la pone la infección, no la cantidad.

## 11. Fuera de esta fase

- Efectos de la especialización, saqueo y recompensas de asedio, salvo que se decida otra cosa.

## 12. Orden de implementación

1. SYS-05 y SYS-06 reales: monedas y proveedor de Vault, tesoro, almacén con precios, impuesto, fondo colectivo y nivel de ciudad.
2. `items/` y resource pack (con un ítem de prueba de punta a punta).
3. `citymenu/`: subir de nivel la ciudad y el Gólem.
4. Gólems por nivel en `security/`: stats, habilidades, skins.
5. `infection/`.

## 13. Decisiones pendientes

1. Economía: ajustar en pruebas los valores de `economy.yml` (tesoro, precios, topes diarios) y la fórmula exacta del precio según existencias; materiales y recompensas del Faro de purificación.
2. Requisito de JP: confirmar que se mide el JP total ganado (historial) y no el saldo; si cuentan los ciudadanos inactivos.
3. Confirmar en el servidor que un jugador activo gana unos 3 000 GLICHTCOINS por hora; si no, recalcular los costes.
4. Ajuste fino de las habilidades: duración, enfriamiento y fuerza de cada una.
5. Técnica del bloque de menú (bloque de nota o display + barrera) y quién hace texturas y modelos.
6. Infección: dentro de CityCore o con MythicMobs; tabla de tiers; si los refuerzos dan JP.
7. Números de sistema de los módulos nuevos.
8. Reparto del trabajo entre Luis y Mardaks.
