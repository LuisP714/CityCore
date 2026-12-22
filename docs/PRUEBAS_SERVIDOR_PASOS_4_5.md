# CITYCORE — Prueba en el servidor: pasos 4 (Ciudadanía) y 5 (Seguridad)

Lista de comprobación para probar juntos en el servidor de pruebas. Cada línea es **acción → resultado esperado**. Marca `[x]` lo que funcione y apunta abajo, en "Fallos encontrados", lo que no.

## 0. Preparación

### Personas

| Quién | Cuenta | Papel |
| --- | --- | --- |
| **Victor** | OP | Administrador: crea ciudades, da JP, cambia estados, mira la consola. |
| **Luis** | **Sin OP**, cuenta que **nunca entró** con el plugin del paso 4 | Jugador nuevo en el paso 4; atacante en el paso 5. |

Por qué Luis hace de jugador y de atacante:
- Un OP tiene `residence.admin` y se salta la protección de Residence. Las pruebas de "puede o no puede construir" las tiene que hacer una cuenta sin OP.
- La fase inicial solo se ve en una cuenta que nunca tuvo ciudad. Si la de Luis ya entró antes en una ciudad, hay que usar otra cuenta (o, con el servidor apagado, borrar su fila de la tabla `citizenship_members` de `citycore.db`).

### Servidor

- [ ] `mvn -q package` en `develop` (con el PR unido) o en `feature/security`, y copiar `target/CityCore-*.jar` a `plugins/`.
- [ ] Residence 5.1.4.1 en `plugins/`.
- [ ] `pvp=true` en `server.properties` (para comparar el PvP bloqueado con el normal).
- [ ] En `plugins/CITYCORE/config.yml` del servidor, **solo para la prueba**, bajar los tiempos y la vida para no esperar una hora (luego se devuelven a sus valores):

```yaml
siege:
  attack-timer: 90               # normal 600
  vulnerability: 60              # normal 300
  cooldown-defenders-win: 60     # normal 3600
  cooldown-attackers-win: 90     # normal 7200
security:
  golems:
    main-health: 40              # normal 200
    secondary-health: 20         # normal 100
```

- [ ] Arrancar el servidor (reiniciar, no `/cc reload`, para que todo lea los valores nuevos).
- [ ] Consola: los módulos arrancan sin errores (`core`, `residence`, `economy`, `progression`, `cities`, `jp`, `citizenship`, `security`). No debe haber trazas de error en rojo.

### Ciudades de prueba (Victor)

Dos ciudades separadas por al menos 150 bloques (el territorio es de 50 × 50):

- [ ] En el punto A: `/cc create Lugo` → ciudad creada, se ve el borde con partículas.
- [ ] En el punto B: `/cc create Fresno` → igual.
- [ ] `/cc list` → Lugo y Fresno, las dos **Activa**.
- [ ] En cada spawn aparecen **3 Gólems** (el principal en el spawn y 2 secundarios en círculo a 6 bloques), con nombre.
- [ ] `/cc golems lugo` → 3 Gólems **vivos** con su vida (40 el principal, 20 los secundarios) y su posición.

---

## Parte A — Paso 4: Ciudadanía

### A1. Fase inicial (Luis recién conectado)

- [ ] Victor: `/cc citizen Luis` → **fase inicial** (nunca tuvo ciudad).
- [ ] Con 0 JP **no** se abre la GUI de selección.
- [ ] Luis entra en un portal del Nether → no viaja, aviso en la barra de acción.
- [ ] Victor: `/tp Luis` a un jugador o punto del Nether (o `/execute in minecraft:the_nether run tp Luis 0 80 0`) → se cancela.
- [ ] Luis cava un pozo: hasta unos 30 bloques bajo la superficie natural puede romper; más abajo, no (aviso en la barra de acción).
- [ ] Luis: `/res create prueba` (tras marcar la selección de Residence) → no tiene permiso.

### A2. Desbloquear la selección

- [ ] Victor: `/cc jp give Luis 50` → a Luis le llega el aviso de **selección desbloqueada** y se abre la GUI (cofre con Lugo y Fresno en verde, con habitantes/capacidad y estado).
- [ ] Luis no puede sacar ni meter objetos en la GUI.
- [ ] Luis la cierra con Esc → **se vuelve a abrir sola**.
- [ ] Mientras la GUI está abierta, Victor golpea a Luis → **no recibe daño**.
- [ ] Luis se desconecta y vuelve a entrar → la GUI se abre otra vez.
- [ ] Victor: `/cc jp take Luis 50` y Luis reconecta → la GUI **sigue abriéndose** (el desbloqueo es para siempre).

### A3. Elegir ciudad

- [ ] Luis hace clic en **Lugo** → la GUI se cierra, aviso, teletransporte al spawn de Lugo.
- [ ] `/cc info lugo` → 1 ciudadano.
- [ ] Luis construye y rompe dentro de Lugo → **puede** (es miembro de la región).
- [ ] Luis intenta construir dentro de Fresno → **no puede** (Residence lo protege).
- [ ] Luis ya puede ir al Nether y cavar sin límite (salió de la fase inicial).
- [ ] Luis reconecta → **no** se abre la GUI.

### A4. Administración de ciudadanía (Victor)

- [ ] `/cc citizen Luis` → ciudad Lugo.
- [ ] `/cc citizen set Luis fresno` → Luis recibe aviso y se teletransporta al spawn de Fresno. Ahora construye en Fresno y **no** en Lugo.
- [ ] `/cc setstate lugo inactiva` y luego `/cc citizen set Luis lugo` → **rechazado** (Lugo no acepta ciudadanos). Luis sigue en Fresno, no se queda sin ciudad.
- [ ] `/cc setstate lugo activa`.
- [ ] `/cc citizen remove Luis` → Luis queda **sin ciudad**, donde está. `/cc citizen Luis` dice que ya tuvo ciudad (no fase inicial).
- [ ] Luis sin ciudad: no puede construir en Lugo ni en Fresno, no puede `/res create`, al reconectar **no** se abre la GUI, y **sí** puede ir al Nether (no vuelve a la fase inicial).
- [ ] `/cc citizen set Luis lugo` → vuelve a Lugo con teletransporte. **Déjalo en Lugo para la parte B.**
- [ ] Consola: líneas `[Auditoría]` de `citizen.set` y `citizen.remove`.

### A5. Eliminar una ciudad con ciudadanos

- [ ] Victor, en un punto C lejos de las otras: `/cc create Prueba`.
- [ ] `/cc citizen set Luis prueba`.
- [ ] `/cc delete prueba` → solo muestra el resumen (1 ciudadano) y avisa de que no se deshace.
- [ ] `/cc delete prueba confirmar` → ciudad eliminada. Luis recibe el aviso de **ciudad eliminada**, se queda donde está y sin ciudad.
- [ ] Los 3 Gólems de Prueba **desaparecen**. Luis ya no está protegido allí (región borrada) y `/cc list` no muestra Prueba.
- [ ] `/cc citizen set Luis lugo` para seguir.

### A6. Reinicio

- [ ] Reiniciar el servidor → `/cc citizen Luis` sigue en Lugo y Luis sigue pudiendo construir allí.
- [ ] Cada ciudad sigue con 3 Gólems: **no** hay duplicados ni Gólems sueltos.

---

## Parte B — Paso 5: Seguridad

Situación de partida: Luis es ciudadano de **Lugo** y ataca a **Fresno**. Las dos ciudades están Activa.

### B1. Gólems fuera del asedio

- [ ] Victor aleja un Gólem de Fresno más de 16 bloques (con una correa, empujándolo o con `/tp @e[type=iron_golem,limit=1,sort=nearest] ~20 ~ ~`) → en un segundo vuelve a su sitio.
- [ ] Un zombi, lava o fuego no le quitan vida (solo los jugadores le hacen daño).
- [ ] Victor: `/kill` a un secundario de Fresno → **reaparece enseguida** (sin asedio no espera).
- [ ] Luis (sin OP): `/cc siege fresno` → "sin asedio" y el estado **Activa**. `/cc golems fresno` → sin permiso.

### B2. Golpes que no cuentan

- [ ] Luis golpea un Gólem de **Lugo** (su ciudad) → no le hace daño y aparece el aviso de "tu propia ciudad" en la barra de acción. No empieza ningún asedio.
- [ ] Victor: `/cc setstate fresno inactiva`. Luis golpea un Gólem de Fresno → aviso de **invulnerable**, sin daño ni asedio. Victor: `/cc setstate fresno activa`.

### B3. Asedio: ganan los defensores

- [ ] Luis golpea un Gólem de Fresno (cuerpo a cuerpo o con flecha) → **aviso a todo el servidor** de asedio iniciado (ciudad, atacante, minutos).
- [ ] `/cc info fresno` → **En guerra**. `/cc siege fresno` → fase asedio con la cuenta atrás (por ejemplo `1:28`).
- [ ] Luis mata un **secundario** → **no reaparece** mientras dure el asedio.
- [ ] Victor: `/cc golems fresno move` y `/cc golems fresno respawn` → **rechazados** ("ocupados" durante el asedio).
- [ ] Al acabar los 90 s con el principal vivo → aviso de **ganan los defensores**. Fresno pasa a **En recuperación**. El secundario muerto reaparece.
- [ ] `/cc siege fresno` → en recuperación, con el tiempo del cooldown (unos `1:00`).
- [ ] Durante la recuperación Luis golpea un Gólem de Fresno → invulnerable, no empieza otro asedio.
- [ ] **PvP**: dentro de Fresno, Luis golpea a Victor (Victor en supervivencia) → **cancelado**, aviso de PvP bloqueado. También con Victor fuera y Luis dentro, y al revés.
- [ ] Fuera de cualquier ciudad, el PvP funciona normal.
- [ ] Al acabar el cooldown → aviso de **fin de la recuperación** y Fresno vuelve a **Activa**.

### B4. Asedio: ganan los atacantes

- [ ] Luis ataca otra vez y **mata al Gólem principal** antes de 90 s → aviso de **ganan los atacantes** y aviso de **vulnerabilidad**.
- [ ] Fresno sigue **En guerra**. `/cc siege fresno` → fase vulnerable con su tiempo (unos `1:00`).
- [ ] Luis **puede construir y romper dentro de Fresno** (protección de Residence apagada).
- [ ] Los Gólems que quedan son invulnerables. El principal **no reaparece** durante la vulnerabilidad.
- [ ] `/cc golems fresno respawn` → rechazado.
- [ ] Al acabar la vulnerabilidad → aviso. Luis **ya no puede** construir en Fresno, el principal reaparece y Fresno pasa a **En recuperación** (unos `1:30`, el cooldown de "ganan atacantes").
- [ ] Al acabar → Fresno vuelve a **Activa**.

### B5. Cancelación por un administrador

- [ ] **Durante un asedio**: Luis ataca Fresno y luego Victor ejecuta `/cc setstate fresno inactiva` → aviso de **asedio cancelado**, sin ganador. `/cc siege fresno` → sin asedio, estado Inactiva. Los Gólems muertos reaparecen y los heridos se curan. Pasados los 90 s **no** llega ningún aviso de final.
- [ ] `/cc setstate fresno activa`.
- [ ] **Durante la vulnerabilidad**: Luis mata al principal y Victor ejecuta `/cc setstate fresno bloqueada` → aviso de cancelación. Luis **ya no puede** construir en Fresno.
- [ ] `/cc setstate fresno activa`.
- [ ] **Durante la recuperación**: Victor ejecuta `/cc setstate fresno inactiva` y después `/cc setstate fresno activa` → se queda Activa. Al pasar el tiempo que le quedaba **no** cambia nada.
- [ ] Victor intenta `/cc setstate fresno` con En guerra o En recuperación → no se ofrecen (solo activa, inactiva o bloqueada).

### B6. Reinicio en cada fase

- [ ] **En asedio**: Luis ataca Fresno, se reinicia el servidor → Fresno está **Activa**, hay un aviso en la consola y los Gólems están enteros.
- [ ] **En vulnerabilidad**: Luis mata al principal, se reinicia → Fresno **Activa**, protegida (Luis no construye) y con el principal de vuelta.
- [ ] **En recuperación**: se reinicia a mitad del cooldown → sigue **En recuperación**, y `/cc siege fresno` muestra el tiempo que le quedaba (no vuelve a empezar). Al terminar pasa a Activa.

### B7. Eliminar una ciudad durante un asedio

- [ ] Victor: `/cc create Prueba` en un punto lejano. Luis ataca un Gólem de Prueba (asedio iniciado).
- [ ] `/cc delete prueba confirmar` → se elimina sin errores en la consola. Los Gólems desaparecen y **no** llega ningún aviso de final de asedio después.

### B8. Comandos de Gólems (Victor)

- [ ] `/cc golems fresno` → lista: principal y secundarios con vivo, chunk sin cargar o muerto.
- [ ] `/kill` a un secundario lejos de todos y `/cc golems fresno` en el mismo instante → puede salir "muerto" un momento; enseguida reaparece.
- [ ] Victor, de pie en otro punto de Fresno: `/cc golems fresno move` → el principal va a su posición exacta y los secundarios en círculo alrededor, sobre el suelo. Se quedan vigilando allí: si se alejan, vuelven a ese sitio, no al spawn.
- [ ] Desde la consola, `cc golems fresno move` → rechazado (solo jugadores).
- [ ] `/cc golems fresno respawn` con todos vivos → los cura. Con uno muerto → lo hace aparecer.
- [ ] Reiniciar → los Gólems siguen en la posición nueva.
- [ ] Consola: `[Auditoría]` de `golems.move` y `golems.respawn`.

### B9. Interacción con Ciudadanía

- [ ] Con Fresno **En guerra**, una cuenta nueva con la selección desbloqueada ve Fresno en **rojo** en la GUI, y `/cc citizen set <jugador> fresno` se rechaza.
- [ ] Con Fresno **En recuperación**, sí acepta ciudadanos.

---

## Al terminar

- [ ] Devolver `config.yml` del servidor a los valores normales (o borrar las líneas cambiadas para que se usen los del plugin) y reiniciar.
- [ ] Revisar la consola entera: ninguna traza de error ni aviso raro de CITYCORE.

## Fallos encontrados

| # | Prueba | Qué pasó | Qué se esperaba |
| --- | --- | --- | --- |
| 1 | | | |

Cada fallo se arregla en una rama `fix/*` desde `develop`.
