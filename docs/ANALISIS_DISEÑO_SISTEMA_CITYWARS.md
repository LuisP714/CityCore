# **SYS-01 — SISTEMA DE CIUDADES**

**Diseño actualizado · Revisión funcional · Preparación Alpha**

## **1\. OBJETIVO**

Administrar la creación, configuración, estado, identidad, territorio y eliminación de las ciudades del servidor.

Cada ciudad tendrá una identidad propia, ubicación, especialización fija, capacidad de ciudadanos, territorio y nivel de desarrollo.

SYS-01 será responsable de administrar la información general de las ciudades y coordinar las operaciones relacionadas con ellas. No administra directamente la ciudadanía, los JP, la economía ni la progresión de niveles, ya que estas responsabilidades pertenecen a otros sistemas.

## **2\. FUNCIONALIDADES PRINCIPALES**

| ID | Funcionalidad | Descripción |
| :---: | :---: | ----- |
| **F01** | Creación de ciudades | *Crear ciudades mediante operaciones administrativas autorizadas.* |
| **F02** | Administración | *Modificar información y configuración de las ciudades.* |
| **F03** | Capacidad de ciudadanos | *Definir y administrar la capacidad máxima de cada ciudad.* |
| **F04** | Estados | *Administrar los estados generales de cada ciudad.* |
| **F05** | Spawn | *Establecer y administrar el punto de aparición de cada ciudad.* |
| **F06** | Especialización | *Asignar una especialización fija a cada ciudad.* |
| **F07** | Territorio | *Administrar los límites territoriales de cada ciudad.* |
| **F08** | Expansión | *Permitir la ampliación territorial mediante GLICHTCOINS del fondo colectivo.* |
| **F09** | Niveles | *Consultar el nivel de ciudad y aplicar las capacidades desbloqueadas por SYS-06.* |
| **F10** | Eliminación | *Coordinar la eliminación completa de una ciudad y sus datos asociados.* |

## **3\. CREACIÓN Y CONFIGURACIÓN DE CIUDADES**

Solo los administradores autorizados podrán crear ciudades.

Cada ciudad tendrá los siguientes datos:

* Identificador único.  
* Nombre.  
* Fecha de creación.  
* Estado.  
* Spawn obligatorio.  
* Especialización fija.  
* Capacidad máxima de ciudadanos.  
* Nivel de ciudad.  
* Territorio y límites de expansión.

Inicialmente se contempla la creación de cuatro ciudades. Esta cantidad deberá poder modificarse mediante configuración.

### **3.1. Capacidad de ciudadanos**

SYS-01 será responsable de establecer y administrar la capacidad máxima de ciudadanos de cada ciudad.

La capacidad será configurable mediante archivos YAML y podrá modificarse sin recompilar el plugin.

SYS-02 administra las relaciones entre jugadores y ciudades, mientras SYS-01 proporcionará la información de capacidad necesaria para validar los ingresos.

### **3.2. Información pública**

Los jugadores podrán consultar la siguiente información:

* Nombre de la ciudad.  
* Cantidad de habitantes.  
* Nivel de ciudad.  
* Ubicación mediante las coordenadas del spawn.

SYS-01 proporcionará la información general y consultará a SYS-02 para obtener la cantidad de ciudadanos.

## **4\. ESTADOS DE CIUDAD**

Cada ciudad tendrá cinco estados oficiales:

| Estado | Descripción |
| :---: | ----- |
| **Activa** | Ciudad operativa y habilitada para funcionar normalmente. |
| **Inactiva** | Ciudad temporalmente inactiva por decisión administrativa. |
| **En guerra** | Ciudad involucrada en un conflicto activo administrado por SYS-04. |
| **En recuperación** | Ciudad que terminó un conflicto y se encuentra cumpliendo su periodo de recuperación. |
| **Bloqueada** | Ciudad restringida por decisión administrativa. |

### 

### 

### **4.1. Administración de estados**

SYS-01 será el único responsable de administrar y modificar el estado general de las ciudades.

SYS-04 administrará los temporizadores de los conflictos y notificará a SYS-01 cuando corresponda realizar una transición de estado.

Flujo normal de estados:

1. Activa → En guerra: SYS-04 notifica el inicio del asedio.  
2. En guerra → En recuperación: SYS-04 notifica el final del conflicto y la restauración de las defensas.  
3. En recuperación → Activa: SYS-04 notifica el final del periodo de recuperación.

### **4.2. Estados administrativos prioritarios**

Los estados Inactiva y Bloqueada tendrán prioridad sobre el ciclo de guerra.

Cuando un administrador establezca cualquiera de estos estados:

* Se cancelará inmediatamente cualquier conflicto activo.  
* Se detendrán los temporizadores de asedio, vulnerabilidad y recuperación.  
* Se cancelará cualquier fase de saqueo.  
* Se restaura la protección territorial correspondiente.  
* Se restaurará o generará nuevamente la defensa principal cuando corresponda.  
* SYS-04 notificará a SYS-01 que el conflicto fue cancelado administrativamente.

La cancelación administrativa no se considerará una victoria de atacantes ni defensores.

Una ciudad Inactiva o Bloqueada no podrá recibir ataques ni iniciar nuevos conflictos.

### **4.3. Reactivación administrativa**

Cuando una ciudad salga de los estados Inactiva o Bloqueada, pasará al estado que el administrador determine.

Si no se especifica otro estado, el estado predeterminado será Activa.

Los conflictos cancelados anteriormente no se reanudarán. Cualquier nuevo asedio deberá comenzar desde cero.

## **5\. ADMINISTRACIÓN TERRITORIAL**

SYS-01 será responsable de administrar los territorios pertenecientes a cada ciudad.

El territorio tendrá una representación geométrica circular, tomando como referencia el centro territorial de la ciudad.

El radio inicial y los límites territoriales máximos deberán ser configurables mediante archivos YAML.

El sistema deberá permitir:

* Establecer el territorio inicial de una ciudad.  
* Consultar sus límites actuales.  
* Consultar el radio máximo permitido según su nivel.  
* Administrar las ampliaciones territoriales.  
* Evitar conflictos o superposiciones con territorios de otras ciudades.  
* Modificar los parámetros territoriales mediante configuración.

El nivel de ciudad determinará el radio máximo que puede alcanzar, de acuerdo con las capacidades notificadas por SYS-06.

Los valores territoriales iniciales y máximos no serán constantes fijas del código.

## **6\. EXPANSIÓN TERRITORIAL**

### **6.1. Funcionamiento**

La expansión territorial se realizará mediante un comando ejecutado por los ciudadanos de la ciudad.

El comando será:

`/cc expand <cantidad de bloques>`

Funcionamiento:

1. El jugador debe pertenecer a la ciudad que desea expandir.  
2. Debe encontrarse dentro del territorio de su propia ciudad.  
3. Debe mirar hacia la dirección en la que desea realizar la expansión.  
4. Debe indicar la cantidad de bloques que desea ampliar mediante el comando.  
5. SYS-01 comprobará que la expansión no supere los límites territoriales permitidos.  
6. SYS-01 comprobará que no existan conflictos con otros territorios.  
7. SYS-01 solicitará a SYS-05 validar y descontar el costo correspondiente del fondo colectivo.  
8. Si las validaciones y el cobro se completan correctamente, SYS-01 registrará la nueva expansión.

### **6.2. Reglas de expansión**

* Cualquier ciudadano de la ciudad podrá solicitar una expansión.  
* No será necesario contar con un rango administrativo dentro de la ciudad.  
* La dirección de expansión será determinada por la orientación del jugador.  
* La cantidad de bloques será indicada mediante el comando.  
* El costo será lineal por bloque ampliado.  
* El pago se realizará exclusivamente con GLICHTCOINS del fondo colectivo de la ciudad.  
* No se utilizarán fondos personales del jugador.  
* La expansión será horizontal.  
* El cielo y el subsuelo no se contabilizarán como expansión territorial.  
* La expansión no podrá superar el radio máximo permitido por el nivel de ciudad.  
* No se permitirá invadir el territorio de otra ciudad.

### **6.3. Relación entre nivel y expansión**

SYS-06 será responsable de administrar el nivel de ciudad y determinar los requisitos y capacidades desbloqueadas.

SYS-01 consultará la información proporcionada por SYS-06 para establecer los límites territoriales permitidos.

Desbloquear una capacidad territorial superior no otorgará automáticamente el territorio correspondiente. La ciudad deberá financiar su expansión utilizando GLICHTCOINS de su fondo colectivo.

### **6.4. Configuración**

Los siguientes parámetros deberán ser configurables mediante archivos YAML:

* Radio territorial inicial.  
* Radio máximo permitido.  
* Límites territoriales por nivel.  
* Parámetros de expansión.

Los valores definitivos se determinarán durante las pruebas Alpha.

## **7\. NIVELES Y PROGRESIÓN DE CIUDAD**

SYS-01 no administrará los niveles, requisitos, misiones ni recompensas de las ciudades.

Esta responsabilidad pertenecerá exclusivamente a SYS-06 — Sistema de Misiones y Recompensas.

SYS-06 administrará:

* Nivel actual de cada ciudad.  
* Requisitos para subir de nivel.  
* Misiones y objetivos necesarios.  
* Seguimiento del progreso.  
* Validación de requisitos.  
* Progresión y recompensas correspondientes.

Cuando una ciudad suba de nivel, SYS-06 notificará a los sistemas correspondientes.

SYS-01 recibirá la notificación y actualizará las capacidades territoriales y límites que correspondan.

Otros sistemas, como SYS-04, podrán aplicar sus propias modificaciones según las capacidades desbloqueadas.

## **8\. ECONOMÍA TERRITORIAL**

SYS-01 no administra saldos, fondos ni transacciones de GLICHTCOINS.

La administración económica pertenece exclusivamente a SYS-05 — Sistema de Economía.

Reglas establecidas:

* La expansión se pagará con GLICHTCOINS.  
* El pago procederá del fondo colectivo de la ciudad.  
* El costo será calculado linealmente por bloque ampliado.  
* SYS-01 solicitará a SYS-05 la validación y ejecución del cobro.  
* Si no existen fondos suficientes, la expansión no se ejecutará.  
* SYS-01 no modificará directamente los saldos ni registros económicos.

## **9\. ELIMINACIÓN DE CIUDADES**

Solo los administradores autorizados podrán eliminar ciudades.

La eliminación deberá requerir una confirmación interactiva de tipo SÍ/NO y advertir sobre la cantidad de ciudadanos afectados.

La eliminación será permanente y deberá borrar absolutamente todos los datos asociados a la ciudad.

### **9.1. Datos que deben eliminarse**

Se eliminarán todos los datos exclusivos de la ciudad, incluyendo:

* Identidad y configuración.  
* Territorio y expansiones.  
* Nivel y progreso colectivo.  
* Misiones y objetivos de ciudad.  
* Fondos colectivos y registros económicos asociados.  
* Proyectos e infraestructura registrados por CITYCORE.  
* Spawn.  
* Especialización.  
* Configuraciones particulares.  
* Gólems y defensas.  
* Datos de guerras y conflictos.  
* Regiones y protecciones vinculadas en Residence.  
* Historial y registros asociados.  
* Cualquier otro dato perteneciente exclusivamente a esa ciudad.

No deberá permanecer información residual de la ciudad en CITYCORE ni en las integraciones externas utilizadas por el sistema.

### **9.2. Datos personales que se conservan**

La eliminación de una ciudad no deberá afectar los datos personales ni el progreso individual de sus jugadores.

Los ciudadanos perderán únicamente su título y relación de ciudadanía con esa ciudad.

Se conservarán:

* GLICHTCOINS personales.  
* JP personales.  
* Inventario.  
* Ender Chest.  
* Experiencia vanilla.  
* Estadísticas y avances vanilla.  
* Progreso individual.  
* Cualquier otro dato personal que no pertenezca a la ciudad.

Los jugadores permanecerán en su ubicación actual y quedarán sin ciudadanía, pendientes de una futura asignación.

### **9.3. Coordinación de eliminación**

SYS-01 iniciará y coordinará el proceso de eliminación.

Cada sistema será responsable de eliminar los datos de ciudad que le pertenezcan:

* SYS-02 eliminará las relaciones de ciudadanía.  
* SYS-03 eliminará los datos colectivos asociados a la ciudad, sin afectar los JP personales.  
* SYS-04 eliminará los datos de defensas y conflictos.  
* SYS-05 eliminará los fondos y registros económicos de la ciudad, sin afectar las cuentas personales.  
* SYS-06 eliminará el nivel, progreso, misiones y registros de la ciudad.  
* Residence deberá eliminar las regiones y protecciones asociadas.

La eliminación deberá verificarse antes de considerarse completada.

## **10\. REGLAS FUNCIONALES**

| ID | Regla |
| :---: | ----- |
| **R01** | *Solo los administradores autorizados pueden crear ciudades.* |
| **R02** | *Cada ciudad tendrá un identificador único.* |
| **R03** | *Cada ciudad tendrá un spawn obligatorio.* |
| **R04** | *SYS-01 administra la capacidad máxima; SYS-02 administra las relaciones de ciudadanía.* |
| **R05** | *Una ciudad vacía no se eliminará automáticamente.* |
| **R06** | *La eliminación requiere autorización y confirmación administrativa.* |
| **R07** | *Cada ciudad tendrá una especialización fija.* |
| **R08** | *Los territorios serán administrados por SYS-01.* |
| **R09** | *La capacidad territorial máxima dependerá del nivel de ciudad administrado por SYS-06.* |
| **R10** | *Los radios iniciales y máximos deberán ser configurables.* |
| **R11** | *Desbloquear capacidad territorial no otorgará territorio automáticamente.* |
| **R12** | *Las expansiones requerirán GLICHTCOINS del fondo colectivo.* |
| **R13** | *SYS-05 será responsable de validar y ejecutar los cobros.* |
| **R14** | *Los valores territoriales serán ajustables durante Alpha.* |
| **R15** | *Los estados oficiales serán Activa, Inactiva, En guerra, En recuperación y Bloqueada.* |
| **R16** | *SYS-01 será el único responsable de modificar el estado general de las ciudades.* |
| **R17** | *SYS-04 administrará los temporizadores de guerra y notificará a SYS-01 los cambios correspondientes.* |
| **R18** | *Inactiva y Bloqueada tendrán prioridad y cancelarán inmediatamente cualquier conflicto en curso.* |
| **R19** | *Las ciudades Inactivas o Bloqueadas no podrán recibir ataques.* |
| **R20** | *Cualquier ciudadano podrá solicitar una expansión desde dentro de su ciudad.* |
| **R21** | *La expansión utilizará la orientación del jugador y el comando `/cc expand <cantidad de bloques>`.* |
| **R22** | *La expansión será horizontal y no contabilizará cielo ni subsuelo.* |
| **R23** | *El costo de expansión será lineal por bloque y se descontará del fondo colectivo.* |
| **R24** | *SYS-06 será el único responsable de administrar los niveles y la progresión de ciudad.* |
| **R25** | *La eliminación de una ciudad deberá borrar todos sus datos asociados, sin afectar los datos personales ni vanilla de los jugadores.* |

## **11\. DEPENDENCIAS E INTEGRACIONES**

| Sistema | Relación con SYS-01 |
| :---: | ----- |
| **SYS-02 — Ciudadanía** | *Administra las relaciones jugador-ciudad. SYS-01 consulta la cantidad de habitantes, valida la capacidad y coordina la eliminación de ciudadanía.* |
| **SYS-03 — JP** | *Administra los saldos JP. SYS-01 no modifica los JP personales y coordina la eliminación de cualquier dato colectivo asociado a una ciudad.* |
| **SYS-04 — Seguridad de Ciudad** | *Administra defensas y conflictos. Notifica a SYS-01 los eventos que requieren modificar el estado general de la ciudad.* |
| **SYS-05 — Economía** | *Administra GLICHTCOINS y fondos colectivos. Valida y ejecuta los cobros de expansión y elimina los datos económicos asociados a ciudades eliminadas.* |
| **SYS-06 — Misiones y Recompensas** | *Administra niveles, requisitos, misiones y progresión de ciudad. Notifica a SYS-01 los cambios de nivel y capacidades desbloqueadas.* |
| **Residence — Plugin externo** | *Gestiona las regiones de protección. Su integración debe permitir coordinar la administración territorial y eliminar las regiones asociadas a una ciudad eliminada.* |

### 

### **11.1. Reglas de integración**

* Cada sistema será responsable de administrar sus propios datos.  
* Los sistemas se comunicarán mediante interfaces y eventos internos.  
* SYS-01 no modificará directamente los datos internos de otros sistemas.  
* Las operaciones solicitadas deberán validar su resultado.  
* Las funciones que dependan de SYS-05 o SYS-06 no deberán implementar sistemas económicos o de progresión paralelos.  
* La eliminación de una ciudad deberá coordinarse con todos los sistemas y verificarse antes de considerarse completada.

## **12\. PUNTOS PENDIENTES**

Los siguientes puntos corresponden a definiciones técnicas o valores que todavía deben establecerse:

1. Definir los valores iniciales de radio y los límites territoriales para Alpha.  
2. Determinar la implementación geométrica exacta del territorio circular en Minecraft.  
3. Definir el cálculo exacto de la expansión circular a partir de la orientación del jugador.  
4. Establecer el costo monetario por bloque junto con SYS-05.  
5. Definir los límites y validaciones para impedir superposiciones territoriales.  
6. Determinar el comportamiento de expansiones simultáneas.  
7. Definir los parámetros territoriales por nivel junto con SYS-06.  
8. Establecer los detalles técnicos de la eliminación coordinada y la integración con Residence.

Estos puntos no modifican las reglas funcionales ya aprobadas. Su resolución se realizará durante la preparación técnica y las pruebas Alpha.

# 

# 

# 

# **SYS-02 — SISTEMA DE CIUDADANÍA**

**Actualización de responsabilidades:** SYS-02 administra exclusivamente la relación jugador-ciudad y consulta a SYS-01 para capacidad, datos de ciudad y spawn. No se incorpora SYS-13 ni un sistema independiente de administración.

## **1\. OBJETIVO**

Administrar la pertenencia de los jugadores a las ciudades de CITYCORE, incluyendo su incorporación, selección, permanencia, retirada y reasignación.

La ciudadanía representa una condición administrativa del jugador. No es un sistema de almacenamiento ni de administración de sus pertenencias personales.

## **2\. FUNCIONALIDADES**

### **2.1. Incorporación de jugadores**

Todo jugador deberá incorporarse inicialmente a una ciudad. La incorporación inicial requiere alcanzar una cantidad determinada de JP, configurable mediante YAML.

El jugador podrá elegir libremente entre las ciudades que tengan plazas disponibles. Cada jugador podrá pertenecer a una sola ciudad. La asignación se registrará permanentemente hasta que un administrador intervenga.

### **2.2. Fase inicial de supervivencia**

Antes de incorporarse a una ciudad, el jugador tendrá una fase de supervivencia básica.

Actividades permitidas:

* Movimiento y exploración del Overworld.  
* Recolección de recursos básicos.  
* Construcción de refugios y estructuras.  
* Utilización de cofres y almacenamiento.  
* Fabricación y utilización de herramientas básicas de madera y piedra.  
* Agricultura básica.  
* Pesca, caza y combate contra criaturas.  
* Cocina y utilización de hornos.

La progresión avanzada estará vinculada a los JP y sus reglas serán administradas por SYS-03.

Al obtener la ciudadanía, la fase inicial finalizará definitivamente. El jugador pasará a estar sujeto a las reglas normales del servidor y de su ciudad.

### **2.3. Restricciones de la fase inicial**

Durante esta fase:

* No tendrá protección territorial mediante Residence.  
* No podrá reclamar territorios.  
* No podrá acceder al Nether ni al End.  
* La minería tendrá un límite de profundidad de 30 bloques por debajo del terreno natural de la zona.  
* La progresión de minerales, herramientas, armas y armaduras estará vinculada a los requisitos y costes de JP.

SYS-02 no administra dichos requisitos ni costes. Toda validación de saldo y autorización de actividades corresponderá a SYS-03.

El límite vertical se calculará utilizando la altura del terreno natural, no la altura de construcciones realizadas por jugadores.

### **2.4. Selección de ciudad**

Cuando el jugador alcance el requisito de JP, se habilitará la selección de ciudadanía y se mostrará una interfaz con las ciudades disponibles e información básica.

El jugador podrá seleccionar una ciudad con plazas disponibles. CITYCORE registrará la ciudadanía y lo teletransportará al spawn de la ciudad seleccionada.

La interfaz permanecerá disponible hasta completar la selección. Si el jugador se desconecta antes de elegir, al regresar deberá mostrarse nuevamente de forma inmediata.

No tendrá que volver a reunir los JP que ya había conseguido.

### **2.5. Capacidad de las ciudades**

SYS-02 consultará a SYS-01 la capacidad máxima de cada ciudad y los datos necesarios para determinar si existen plazas disponibles.

SYS-02 será responsable de validar la disponibilidad antes de registrar una ciudadanía y de impedir que un jugador sea asignado a una ciudad que ya alcanzó su capacidad.

La configuración y modificación de la capacidad máxima pertenece exclusivamente a SYS-01. SYS-02 no establecerá ni modificará ese límite.

Si todas las ciudades están llenas, el jugador deberá esperar hasta que exista una plaza disponible. Ninguna asignación, incluida una operación administrativa, podrá superar la capacidad configurada.

### **2.6. Permanencia y cambio de ciudadanía**

Los jugadores no podrán abandonar voluntariamente su ciudad ni cambiar libremente de ciudad. Únicamente los administradores podrán retirar la ciudadanía o reasignar jugadores mediante las operaciones administrativas disponibles.

Cuando un administrador retire la ciudadanía, el jugador:

* Conservará su inventario, Ender Chest, JP, economía personal, experiencia y progreso individual.  
* Permanecerá en su ubicación actual.  
* Perderá únicamente su condición de ciudadano.  
* No regresará a la fase inicial de supervivencia, ya que esta finalizó cuando obtuvo su primera ciudadanía.

Cuando un administrador lo reasigne a otra ciudad, se actualizará su ciudadanía y será teletransportado al spawn de la nueva ciudad, siempre que exista capacidad disponible.

La ciudadanía no representa un guardado ni un reinicio del progreso personal.

### **2.7. Eliminación de una ciudad**

SYS-02 no iniciará ni administrará la eliminación de ciudades. Cuando SYS-01 coordine la eliminación de una ciudad, SYS-02 será responsable únicamente de retirar las relaciones de ciudadanía de los jugadores que pertenecían a ella.

Los jugadores afectados:

* Conservarán sus pertenencias, inventario, Ender Chest, JP, economía personal, experiencia y progreso individual.  
* Mantendrán sus datos y estadísticas vanilla, incluidos avances y demás información personal.  
* Permanecerán en su ubicación actual.  
* Quedarán sin ciudad, pendientes de una nueva asignación.  
* No regresarán a la fase inicial de supervivencia.

SYS-02 no eliminará territorios, progreso colectivo, proyectos, infraestructura, fondos, spawn, configuraciones ni historial de la ciudad. Cada uno de esos datos será eliminado por el sistema responsable de administrarlo.

## **3\. REGLAS DE NEGOCIO**

| ID | REGLA |
| ----- | ----- |
| R01 | Todo jugador deberá pertenecer a una ciudad para completar su incorporación inicial. |
| R02 | Un jugador solamente puede pertenecer a una ciudad a la vez. |
| R03 | La incorporación inicial requiere una cantidad configurable de JP. |
| R04 | El jugador puede elegir cualquier ciudad que tenga plazas disponibles. |
| R05 | No se permite abandonar o cambiar voluntariamente de ciudad. |
| R06 | Solamente los administradores pueden retirar o reasignar ciudadanía. |
| R07 | La retirada de ciudadanía no elimina pertenencias ni progreso personal. |
| R08 | La reasignación administrativa teletransporta al jugador al nuevo spawn si hay capacidad. |
| R09 | SYS-01 administra la capacidad máxima; SYS-02 consulta y valida la disponibilidad antes de registrar ciudadanía. |
| R10 | La capacidad máxima de una ciudad nunca puede superarse, ni siquiera mediante operaciones administrativas. |
| R11 | Si no existen plazas disponibles, el jugador deberá esperar. |
| R12 | La selección de ciudad debe persistir después de una desconexión. |
| R13 | La fase inicial no dispone de protección territorial. |
| R14 | La fase inicial no permite acceder al Nether ni al End. |
| R15 | La minería inicial tiene un límite relativo al terreno natural. |
| R16 | Los requisitos y costes de progresión mediante JP son responsabilidad de SYS-03. |
| R17 | La eliminación de una ciudad retira la ciudadanía de sus integrantes, sin eliminar sus datos personales. |
| R18 | SYS-02 no elimina datos propios de otros sistemas cuando se elimina una ciudad. |
| R19 | Al obtener su primera ciudadanía, el jugador finaliza definitivamente la fase inicial de supervivencia y queda sujeto a las reglas normales. |
| R20 | La retirada o eliminación de ciudadanía no devuelve al jugador a la fase inicial de supervivencia. |

## **4\. DEPENDENCIAS E INTERACCIONES**

| SISTEMA | RELACIÓN SYS-02 |
| ----- | ----- |
| SYS-01 — Ciudades | Proporciona la lista de ciudades, estados, capacidad disponible y spawn. SYS-01 administra la capacidad máxima y coordina la eliminación de ciudades. |
| SYS-03 — JP | Valida el saldo y los requisitos de JP para la incorporación. |
| SYS-04 — Seguridad de ciudad | Interviene en las condiciones de protección y seguridad territorial que correspondan. SYS-02 no administra protecciones. |
| Administración común del plugin | Las operaciones administrativas de ciudadanía deberán comprobar los permisos correspondientes. No se crea un sistema independiente de administración. |

## **5\. FLUJOS PRINCIPALES**

### **5.1. Incorporación inicial**

Jugador sin ciudadanía → Fase inicial de supervivencia → Reúne JP → Cumple requisito → Se muestran ciudades disponibles → Consulta de plazas a SYS-01 → Selecciona ciudad → SYS-02 registra ciudadanía → Finaliza fase inicial → Teletransporte al spawn.

Si no existen plazas disponibles, permanece esperando hasta que exista una plaza disponible. La capacidad sólo podrá cambiarse desde SYS-01 mediante una operación autorizada.

### **5.2. Retirada administrativa**

Administrador autorizado solicita retirada → SYS-02 elimina la relación de ciudadanía → Conserva datos personales y progreso → Jugador permanece en su ubicación → Queda sin ciudad, sin regresar a la fase inicial.

### **5.3. Reasignación administrativa**

Administrador autorizado selecciona nueva ciudad → SYS-02 consulta y comprueba capacidad en SYS-01 → Registra nueva ciudadanía → Teletransporta al nuevo spawn.

Si la ciudad está llena, rechaza la operación.

### **5.4. Eliminación de ciudad**

SYS-01 solicita la coordinación de eliminación → SYS-02 recibe la operación correspondiente → Retira las relaciones de ciudadanía → Los jugadores conservan sus datos personales y permanecen en su ubicación → Quedan sin ciudad, sin regresar a la fase inicial.

SYS-01 y los demás sistemas eliminan sus propios datos de ciudad.

## **6\. DECISIONES PENDIENTES**

Los siguientes puntos quedan expresamente pendientes y no deben implementarse como reglas definitivas:

* **Comandos administrativos y permisos:** sintaxis, niveles de acceso y autorizaciones.  
* **Jugadores sancionados:** comportamiento de la ciudadanía durante sanciones.  
* **Inactividad:** tratamiento de jugadores que pasan largos periodos sin conectarse.  
* **Reingreso y casos especiales:** tratamiento de jugadores que regresan, desconexiones y otras situaciones excepcionales.  
* **Jugador sin ciudadanía:** reglas aplicables mientras un jugador que ya tuvo ciudadanía permanece sin ciudad, especialmente respecto a protección territorial y acceso a dimensiones.

## **7\. CRITERIO DE IMPLEMENTACIÓN**

SYS-02 será responsable de gestionar la relación entre jugadores y ciudades, pero no deberá duplicar la lógica de otros sistemas.

SYS-01 administra la información y la capacidad de las ciudades; SYS-02 consulta esa información y administra las relaciones de ciudadanía. SYS-03 valida los requisitos y el saldo de JP. SYS-04 administra las mecánicas de seguridad y protección que le correspondan.

Las operaciones administrativas deberán comprobar los permisos correspondientes mediante las capacidades administrativas comunes del plugin. No se incorpora SYS-13 ni un sistema independiente de administración.

Las decisiones pendientes deberán resolverse antes de implementar las funcionalidades afectadas.

# **SYS-03 — SISTEMA DE JP**

**Proyecto:** CITYCORE  
**Versión:** 0.1  
**Estado:** En definición funcional

## **1\. OBJETIVO**

Administrar el sistema de JP (Job Points), encargado de controlar la progresión individual de los jugadores mediante la obtención, acumulación y consumo de puntos.

Los JP representan un recurso de progresión independiente del inventario y de la experiencia vanilla de Minecraft.

El sistema permitirá regular el acceso a determinadas actividades, recursos, herramientas, armas y armaduras mediante requisitos y costes de JP.

## **2\. FUNCIONALIDADES**

### **2.1. Administración del saldo de JP**

* Cada jugador tendrá un saldo individual de JP.  
* El saldo será independiente del inventario y no podrá almacenarse como un objeto convencional.  
* SYS-03 será el único responsable de administrar los saldos.  
* Otros sistemas podrán solicitar operaciones para otorgar o descontar JP.  
* El saldo de JP nunca podrá ser negativo.  
* El jugador podrá consultar su cantidad actual de JP.

### **2.2. Obtención de JP**

Los jugadores podrán obtener JP mediante la realización de actividades dentro del servidor.

El sistema utilizará un modelo mixto compuesto por:

* Actividades naturales realizadas durante la supervivencia.  
* Objetivos y misiones.  
* Actividades especiales vinculadas a los sistemas de ciudades y conflictos.

La obtención de JP estará regulada mediante probabilidades y cantidades configurables por los administradores.

La probabilidad de obtención podrá variar según:

* La actividad realizada.  
* El saldo actual de JP del jugador.  
* Las condiciones particulares establecidas para cada actividad.

Los administradores podrán modificar estos valores mediante archivos YAML, sin necesidad de modificar el código del plugin.

La cantidad de JP otorgada dependerá de la actividad realizada y de los valores configurados.

El sistema permitirá continuar obteniendo JP incluso después de alcanzar los 100 puntos. No existirá un límite fijo de acumulación establecido por ese valor.

### **2.3. Categorías de actividades**

Las actividades que podrán generar JP se organizarán en las siguientes categorías:

* Movimiento.  
* Minería.  
* Recolección.  
* Fabricación.  
* Supervivencia.  
* Combate.  
* Exploración.  
* Objetivos y misiones.

Cada actividad podrá tener sus propias condiciones, probabilidades, cantidades otorgadas y restricciones.

Los administradores podrán configurar estos parámetros mediante archivos YAML.

### **2.4. Control de obtención y prevención de abuso**

El sistema deberá evitar que los jugadores obtengan JP mediante acciones repetitivas o métodos de explotación.

Se contempla implementar mecanismos como:

* Enfriamientos (cooldowns) por actividad.  
* Restricciones de repetición.  
* Validaciones de las condiciones de obtención.  
* Controles especiales para evitar la obtención abusiva de JP mediante eliminaciones repetidas de jugadores o saqueos de ciudades.

Los mecanismos y parámetros definitivos deberán poder ajustarse mediante configuración cuando corresponda.

### **2.5. Consumo de JP**

Los JP funcionarán como un recurso necesario para acceder a determinadas actividades y progresiones.

El sistema permitirá descontar JP cuando un jugador realice una acción que tenga un coste establecido.

Los requisitos mínimos y costes serán configurables por los administradores mediante archivos YAML.

Antes de autorizar una acción, SYS-03 deberá comprobar que el jugador cumple los requisitos y dispone de saldo suficiente cuando corresponda.

La validación de un requisito no implica necesariamente un descuento. El consumo dependerá del tipo de acción:

* **Minería:** se descontará el coste cuando la extracción se complete correctamente.  
* **Fabricación:** se descontará el coste al completar la fabricación del objeto.  
* **Equipamiento y utilización:** únicamente se comprobará que el jugador cumple el requisito mínimo de JP. No se descontarán puntos por estas acciones.

Si no cumple las condiciones necesarias, la acción deberá bloquearse.

El saldo nunca podrá quedar por debajo de cero.

### **2.6. Progresión de minería**

La minería estará vinculada a los JP mediante dos condiciones:

* **Requisito mínimo:** cantidad de JP que el jugador debe tener para poder extraer un determinado mineral.  
* **Coste de extracción:** cantidad de JP que se descontará por realizar la extracción.

Cada mineral tendrá sus propios requisitos mínimos y costes, configurables individualmente por los administradores mediante archivos YAML.

El carbón tendrá extracción gratuita y no requerirá JP.

Antes de permitir la extracción, el sistema comprobará que el jugador cumple el requisito mínimo y dispone de saldo suficiente para cubrir el coste.

Si no cumple alguna de estas condiciones, la extracción será bloqueada y no se descontarán JP.

El descuento se realizará únicamente cuando la rotura del bloque se complete correctamente. Si la extracción es cancelada o no llega a completarse, no se realizará ningún descuento.

### **2.7. Progresión de herramientas, armas y armaduras**

El acceso y utilización de herramientas, armas y armaduras estará vinculado a la progresión mediante JP.

La progresión seguirá los niveles de materiales correspondientes:

* **Madera y piedra:** progresión básica gratuita.  
* **Hierro y materiales superiores:** sujetos a los requisitos y costes de JP establecidos.

Los requisitos y costes de progresión serán configurables por los administradores mediante archivos YAML.

El sistema comprobará los requisitos del jugador en tres situaciones:

**Fabricación:**

* Antes de permitir la fabricación de un objeto, se comprobará si el jugador cumple los requisitos de JP correspondientes.  
* Si no cumple los requisitos, la fabricación será bloqueada, aunque disponga de todos los materiales necesarios.  
* Si la fabricación tiene un coste de JP configurado, este será descontado al completarse correctamente la fabricación.

**Equipamiento:**

* Antes de permitir que el jugador equipe una pieza de armadura u otro objeto de equipamiento, se comprobará si cumple los requisitos.  
* Si no los cumple, no podrá equiparlo.  
* Equipar un objeto no consume JP.

**Utilización:**

* Antes de permitir la utilización de herramientas, armas y otros objetos sujetos a progresión, se comprobará si el jugador cumple los requisitos.  
* Si no los cumple, la utilización será bloqueada.  
* Utilizar un objeto no consume JP.

Si el saldo de JP del jugador disminuye por debajo del requisito necesario para utilizar determinado equipamiento, los objetos no serán destruidos ni eliminados.

En ese caso, quedarán temporalmente inutilizables hasta que el jugador vuelva a cumplir los requisitos correspondientes.

### **2.8. Integración con otros sistemas**

SYS-03 permitirá que otros sistemas soliciten operaciones relacionadas con los JP.

Ejemplos:

* **SYS-01 — Sistema de Ciudades:** podrá consultar información de progresión cuando sea necesario.  
* **SYS-02 — Sistema de Ciudadanía:** consultará y validará el requisito de JP necesario para la incorporación de un jugador a una ciudad.  
* **SYS-04 — Sistema de Seguridad de Ciudad:** podrá solicitar operaciones de otorgamiento o descuento de JP relacionadas con sus mecánicas de seguridad y conflicto.

SYS-03 será responsable de validar las operaciones, comprobar los requisitos y actualizar los saldos. Los demás sistemas no deberán modificar directamente los saldos de JP.

## **3\. REGLAS DE NEGOCIO**

| ID | REGLA |
| :---: | ----- |
| **R01** | Cada jugador tendrá un saldo individual de JP. |
| **R02** | Los JP serán independientes del inventario. |
| **R03** | El saldo de JP nunca podrá ser negativo. |
| **R04** | La obtención de JP dependerá de las actividades y sus condiciones. |
| **R05** | La probabilidad de obtención podrá variar según el saldo actual. |
| **R06** | No existirá un límite de obtención fijado en 100 JP. |
| **R07** | Los JP podrán utilizarse como requisito de acceso y como coste de determinadas acciones de progresión.  |
| **R08** | La extracción de minerales estará condicionada por requisitos y costes de JP; el descuento se realizará únicamente tras una extracción completada.  |
| **R09** | El carbón tendrá extracción gratuita. |
| **R10** | Las herramientas, armas y armaduras estarán sujetas a requisitos de progresión y, cuando corresponda, costes de fabricación.  |
| **R11** | La pérdida de JP por debajo de un requisito no destruirá los objetos del jugador. |
| **R12** | Los objetos que no cumplan los requisitos de JP quedarán temporalmente inutilizables. |
| **R13** | SYS-03 será responsable de administrar los saldos y validar las operaciones de JP. |
| **R14** | El sistema deberá incorporar mecanismos para prevenir la obtención abusiva de JP. |
| **R15** | La validación de un requisito no implica un descuento. El consumo dependerá de la acción realizada.  |
| **R16** | Las misiones y objetivos serán administrados por SYS-06, que solicitará a SYS-03 la acreditación de JP.  |
| **R17** | SYS-04 solicitará a SYS-03 las operaciones de JP derivadas de guerras y conflictos. SYS-03 será responsable de validarlas y procesarlas.  |

## **4\. DEPENDENCIAS E INTERACCIONES**

* **SYS-01 — Sistema de Ciudades:** podrá consultar información de progresión cuando sea necesario.  
* **SYS-02 — Sistema de Ciudadanía:** consultará los requisitos de JP para la incorporación y solicitará su validación.  
* **SYS-04 — Sistema de Seguridad de Ciudad:** podrá solicitar operaciones de JP relacionadas con sus mecánicas de seguridad y conflicto.

Los demás sistemas no deberán modificar directamente los saldos. Las operaciones deberán procesarse mediante SYS-03.

## **5\. PUNTOS PENDIENTES**

Los siguientes aspectos todavía requieren definición y no deben considerarse valores definitivos:

1. Definir las probabilidades de obtención de JP por actividad.  
2. Establecer la fórmula que relaciona el saldo actual del jugador con la probabilidad de obtener JP.  
3. Determinar la cantidad de JP otorgada por cada actividad.  
4. Definir los cooldowns y mecanismos antiexploit para prevenir la obtención abusiva de JP.  
5. Precisar el momento exacto en que se realizará el descuento de JP durante una extracción.  
6. Definir el sistema de misiones y objetivos que otorgarán JP.  
7. Determinar las recompensas de JP por guerras, eliminación de jugadores y saqueos.  
8. Definir la estructura y organización definitiva de los archivos YAML y sus parámetros configurables.

## **6\. CRITERIO DE IMPLEMENTACIÓN**

SYS-03 será el responsable central de administrar los JP y controlar las reglas de progresión individual.

Los demás sistemas podrán consultar requisitos o solicitar operaciones, pero no deberán implementar ni duplicar la lógica interna de administración de JP.

Las reglas, probabilidades, costes y recompensas deberán poder ajustarse mediante configuración siempre que corresponda, evitando modificar el código fuente para realizar ajustes de balance.

# **SYS-04 — Sistema de Seguridad de Ciudad**

Propuesta consolidada · En definición funcional · No constituye todavía una versión final aprobada

## **1\. OBJETIVO**

Administrar las defensas de las ciudades de CITYCORE, incluyendo sus Gólems protectores, capacidades defensivas, mecánicas de ataque, vulnerabilidad territorial, recuperación y cooldown.

SYS-04 será responsable de gestionar el comportamiento de las defensas y los conflictos que afecten a una ciudad, coordinándose con SYS-01 para consultar información de ciudad y territorio, con SYS-02 para validar ciudadanía y con Residence para gestionar la protección territorial.

## **2\. FUNCIONALIDADES PRINCIPALES**

| ID | FUNCIONALIDAD | DESCRIPCIÓN |
| :---: | :---: | ----- |
| **F01** | Gólem protector principal | *Administrar el Gólem principal que representa las defensas de cada ciudad.* |
| **F02** | Gólems secundarios | *Administrar los guardianes adicionales vinculados al Gólem principal.* |
| **F03** | Habilidades defensivas | *Gestionar el catálogo de habilidades que cada ciudad compra para su Gólem según el nivel del Gólem.* |
| **F04** | Detección de ataques | *Detectar el primer ataque de un jugador no ciudadano contra cualquier Gólem protector.* |
| **F05** | Temporizador de ataque | *Controlar el tiempo disponible para que los atacantes destruyan al Gólem principal.* |
| **F06** | Vulnerabilidad | *Activar temporalmente la vulnerabilidad de la ciudad cuando muera su Gólem principal.* |
| **F07** | Integración con Residence | *Desactivar y restaurar la protección territorial de la ciudad afectada.* |
| **F08** | Recuperación de defensas | *Reaparecer al Gólem principal y restaurar las protecciones al finalizar la vulnerabilidad.* |
| **F09** | Cooldown | *Aplicar un periodo de recuperación después de cualquiera de los dos desenlaces del asedio.* |
| **F10** | Protección contra ataques propios | *Impedir que los ciudadanos ataquen los Gólems protectores de su ciudad.* |

## **3\. SISTEMA DE GOLEMS PROTECTORES**

### **3.1. Gólem principal**

Cada ciudad tendrá un Gólem protector principal.

Este será una entidad personalizada que representará las defensas de la ciudad y podrá contar con habilidades especiales.

Características:

* Tendrá un identificador interno único.  
* Deberá poder distinguirse técnicamente de cualquier otro Gólem.  
* Tendrá una relación directa con la ciudad a la que pertenece.  
* Su muerte será la única condición que permita declarar la derrota de las defensas y activar la vulnerabilidad territorial.

### **3.2. Gólems secundarios**

El Gólem principal podrá contar con guardianes secundarios.

Características:

* Cada uno tendrá su propio identificador.  
* Tendrán una clasificación que permita distinguirlos del Gólem principal.  
* Están vinculados a una ciudad y a su Gólem principal.  
* Su muerte no provocará la derrota de la ciudad.  
* Su muerte no desactiva Residence ni iniciará el temporizador de vulnerabilidad.

Los ciudadanos no podrán atacar a los Golems protectores de su propia ciudad, sean principales o secundarios.

## **4\. HABILIDADES DEFENSIVAS**

*(Actualizado en la Fase 2.)* Cada ciudad **personaliza** su Gólem: compra las habilidades que quiere de un catálogo que se va ampliando con el nivel del Gólem.

### **4.1. Cómo funcionan**

* **Nivel 1 del Gólem:** sin habilidades especiales. Solo tiene lo que trae el Gólem normal del juego.  
* **Desde el nivel 2**, cada nivel del Gólem hace dos cosas:  
  * **Desbloquea habilidades nuevas** en el catálogo, que se suman a las de los niveles anteriores.  
  * **Da más espacios** para habilidades: el número máximo que puede tener el Gólem a la vez.  
* Las habilidades se **compran** con el fondo colectivo de la ciudad. Cada habilidad tiene su propio precio.  
* **Cualquier ciudadano** puede comprarlas, igual que al subir de nivel la ciudad.  
* No se pueden comprar durante un asedio, la vulnerabilidad ni la recuperación.  
* **La compra es permanente:** cada habilidad comprada ocupa un espacio para siempre. Por ahora no se pueden cambiar; más adelante se verá si se permite.  
* Como hay más habilidades en el catálogo que espacios, cada ciudad elige cuáles quiere y su Gólem es distinto al de las demás.

### **4.2. Espacios por nivel del Gólem (valores provisionales)**

| Nivel del Gólem | Espacios para habilidades |
| ----- | ----- |
| 1 | 0 (solo lo normal del juego) |
| 2 | 2 |
| 3 | 4 |

Los espacios se ajustan en la configuración. Para niveles futuros se decidirá en pruebas si suben de 2 en 2 o se duplican.

### **4.3. Reglas de todas las habilidades**

* Solo se activan durante un asedio.  
* El Gólem las usa solo, según lo que pasa en el combate: cuando le golpean, cuando le queda poca vida o cada cierto tiempo.  
* Cada una tiene su tiempo de espera entre usos.  
* Avisan con un sonido o partículas un instante antes, para que el atacante pueda reaccionar.  
* Efectos breves: nada de muertes instantáneas ni de dejar a alguien inmóvil mucho tiempo.  
* Las que ponen bloques (como el muro) los quitan solas al terminar y no rompen nada.

### **4.4. Catálogo de habilidades (en definición)**

El catálogo es más amplio que lo que llegue a usarse: no todas acabarán en el juego. Las que funcionen bien en el Gólem servirán también para futuras modalidades de juego con habilidades, como un SkyWars competitivo; por eso se piensan para que puedan usarlas tanto el Gólem como un jugador.

| Habilidad | Qué hace |
| ----- | ----- |
| Lentitud | Ralentiza al atacante que lo golpea |
| Empuje en área | Aparta a los atacantes que lo rodean |
| Invocación | Llama ayudantes temporales |
| Señuelos | Copias frágiles y temporales del Gólem; matarlas no cuenta para el asedio |
| Desviar proyectiles | Evita que lo maten desde lejos sin riesgo |
| Muro | Levanta un muro temporal de bloques que corta el paso a los atacantes |
| Humo | Crea una nube que deja ciegos a quienes están dentro |
| Destello | Ciega un instante a los atacantes que lo están mirando |
| Onda sísmica | Una línea en el suelo que lanza o ralentiza a quien la pisa |
| Revelar | Marca a los atacantes cercanos para que se vean a través de las paredes |
| Zona de fuego | Una línea de fuego temporal en el suelo |
| Curación | Cura a los Gólems secundarios |
| Torreta | Una torreta temporal que dispara a los atacantes |
| Atracción | Tira de un atacante lejano hacia el Gólem |

Queda por decidir qué habilidades entran en la primera tanda, en qué nivel se desbloquea cada una y su precio. Se propone que el nivel 2 ya desbloquee 4 o 5 para elegir 2, para que la personalización empiece desde el primer nivel con habilidades.

## **5\. MECÁNICA DE ATAQUES Y ASEDIOS**

### **5.1. Inicio del ataque**

Un ataque comienza cuando un jugador que no pertenece a la ciudad golpea a cualquiera de sus Golems protectores.

Al producirse el primer golpe:

1. SYS-04 identifica al jugador atacante.  
2. Comprueba que no sea ciudadano de la ciudad atacada.  
3. Identifica al Gólem golpeado.  
4. Registra el inicio del ataque.  
5. Inicia el temporizador de ataque.

Golpear a un Gólem secundario también inicia el ataque.

### **5.2. Temporizador de ataque**

El temporizador determina cuánto tiempo tienen los atacantes para destruir al Gólem principal.

* Su duración será configurable mediante YAML.  
* Mientras permanezca activo, el asedio estará en curso.  
* La muerte de un Gólem secundario no detiene el temporizador.  
* Si muere el Gólem principal, el temporizador de ataque se detiene inmediatamente.  
* Si el tiempo termina y el Gólem principal sigue vivo, los defensores ganan.

### **5.3. Victoria de los defensores**

Cuando termina el temporizador de ataque y el Gólem principal sigue vivo:

* Se declara la victoria de los defensores.  
* No comienza el temporizador de vulnerabilidad.  
* Residence permanece activo.  
* La ciudad conserva sus protecciones.  
* Se aplica el cooldown correspondiente.

### **5.4. Victoria de los atacantes**

Cuando el Gólem principal muere durante el ataque:

* Se declara la victoria de los atacantes.  
* Se detiene el temporizador de ataque.  
* Comienza inmediatamente el temporizador independiente de vulnerabilidad.  
* Se desactiva temporalmente la protección de Residence para la ciudad afectada.

La muerte de un Gólem secundario nunca será suficiente para declarar esta victoria.

## **6\. VULNERABILIDAD TERRITORIAL**

Cuando muere el Gólem principal, la ciudad entra en estado vulnerable.

Durante este periodo:

* La protección de Residence de la ciudad atacada se desactiva temporalmente.  
* Los atacantes pueden saquear los recursos y espacios que encuentren dentro de las zonas afectadas.  
* Las demás ciudades mantienen sus protecciones.  
* La duración de la vulnerabilidad será configurable mediante YAML.

La vulnerabilidad no se activa cuando los defensores ganan por agotamiento del tiempo de ataque.

## **7\. INTEGRACIÓN CON RESIDENCE**

SYS-04 será responsable de solicitar las operaciones necesarias para modificar temporalmente la protección territorial de la ciudad.

La integración deberá cumplir lo siguiente:

1. Identificar las regiones de Residence que pertenecen a la ciudad atacada.  
2. Desactivar temporalmente la protección correspondiente a esas regiones.  
3. Conservar la configuración original de las regiones, incluyendo propietarios y permisos.  
4. No modificar las regiones de otras ciudades.  
5. Restaurar las protecciones originales cuando termine la vulnerabilidad.

SYS-04 no administrará el territorio geométrico de la ciudad ni sustituirá las funciones de Residence.

La implementación técnica se realizará mediante un componente de integración o adaptador, cuya compatibilidad deberá comprobarse durante el desarrollo.

## **8\. RECUPERACIÓN DE DEFENSAS**

Cuando termina el temporizador de vulnerabilidad:

1. Finaliza el periodo de saqueo.  
2. Se restablece el Gólem protector principal.  
3. Se restauran las protecciones originales de Residence.  
4. La ciudad sale del estado vulnerable.  
5. Comienza el cooldown.

La duración de la vulnerabilidad y la del cooldown serán configurables de manera independiente.

## **9\. SISTEMA DE COOLDOWN**

El cooldown se aplicará siempre que termine un asedio, independientemente del resultado.

| RESULTADO | APLICACIÓN |
| ----- | ----- |
| Victoria de los defensores | Sí |
| Victoria de los atacantes | Sí |

**Si ganan los defensores:**

* Se aplica el cooldown al finalizar el temporizador de ataque.  
* La ciudad permanece protegida.  
* Los atacantes reciben el efecto de bloqueo temporal de nuevos ataques y PvP dentro de esa ciudad.

**Si ganan los atacantes:**

* Se aplica el cooldown después de finalizar la vulnerabilidad y restaurar las defensas.  
* La ciudad dispone de un periodo de recuperación.  
* Se bloquean nuevos ataques y el PvP dentro de esa ciudad.

**Reglas generales:**

* La duración será configurable mediante YAML.  
* El cooldown afecta únicamente a la ciudad involucrada.  
* No modifica las condiciones de las demás ciudades.  
* Al finalizar, la ciudad vuelve a estar disponible para nuevos ataques.

## **10\. REGLAS FUNCIONALES**

| ID | REGLA |
| ----- | ----- |
| **R01** | *Cada ciudad tendrá un Gólem protector principal.* |
| **R02** | *Los Gólems secundarios tendrán identificadores propios y estarán vinculados al principal.* |
| **R03** | *La muerte de un Gólem secundario no provocará la derrota de la ciudad.* |
| **R04** | *El ataque comenzará cuando un no ciudadano golpee a cualquier Gólem protector.* |
| **R05** | *Los ciudadanos no podrán atacar los Golems protectores de su propia ciudad.* |
| **R06** | *El temporizador de ataque será configurable mediante YAML.* |
| **R07** | *Si el Gólem principal sobrevive hasta el final del temporizador de ataque, ganarán los defensores.* |
| **R08** | *Si muere el Gólem principal, se detendrá el temporizador de ataque y comenzará el de vulnerabilidad.* |
| **R09** | *La vulnerabilidad solo se activará por la muerte del Gólem principal.* |
| **R10** | *Residence se desactivará únicamente para las regiones de la ciudad afectada.* |
| **R11** | *Al finalizar la vulnerabilidad, se restaurarán las defensas y protecciones.* |
| **R12** | *El cooldown se aplicará después de cualquiera de los dos desenlaces.* |
| **R13** | *El cooldown bloqueará el PvP y nuevos ataques dentro de la ciudad afectada.* |
| **R14** | *Los temporizadores y el cooldown serán configurables independientemente mediante YAML.* |
| **R15** | *SYS-04 no administrará las recompensas del asedio.* |

## **11\. DEPENDENCIAS E INTERACCIONES CON OTROS SISTEMAS**

| SISTEMA | RELACIÓN CON SYS-04 |
| ----- | ----- |
| **SYS-01 — Ciudades** | *Proporciona información de la ciudad, territorio y nivel de desarrollo. SYS-04 consulta esos datos para administrar sus defensas.* |
| **SYS-02 — Ciudadanía** | *Permite comprobar si un jugador pertenece a la ciudad atacada. SYS-04 no administra relaciones de ciudadanía.* |
| **SYS-03 — JP** | *No administra JP ni sus requisitos. SYS-04 no debe duplicar sus validaciones o reglas.* |
| **Residence** | *Proporciona la protección territorial externa que SYS-04 debe desactivar y restaurar durante los asedios.* |
| **SYS-07 — Recompensas** | *Administra las recompensas correspondientes a victorias, derrotas y resultados del asedio.* |

## **12\. DECISIONES PENDIENTES**

Estos puntos todavía no deben considerarse definitivos ni implementarse como reglas cerradas:

1. Primera tanda del catálogo de habilidades, nivel del Gólem en que se desbloquea cada una y su precio (ver §4.4).  
2. Espacios para habilidades en niveles del Gólem por encima del 3.  
3. Duración definitiva del temporizador de ataque.  
4. Duración definitiva de vulnerabilidad.  
5. Duración definitiva del cooldown.  
6. Reglas específicas y límites del saqueo durante la vulnerabilidad.  
7. Comportamiento ante reinicios o interrupciones del servidor durante un asedio.  
8. Detalles técnicos de la integración con Residence.

Las recompensas quedan fuera del alcance de SYS-04 y son responsabilidad de SYS-07 — Recompensas.


# 

# **SYS-05 — ECONOMÍA**

**Proyecto:** CITYCORE  
**Versión:** 0.1  
**Estado:** Implementado en la Fase 2, salvo la venta y compra al Estado (en prueba). Los valores son provisionales y se ajustan en pruebas.

## **1\. OBJETIVO**

Dar al servidor una economía con dinero **limitado**, en la que el dinero no aparece de la nada: solo cambia de manos entre los jugadores, las ciudades y el Estado.

Así el dinero conserva su valor con el tiempo y lo que se compra con él (expansiones, niveles de ciudad, mejoras del Gólem) sigue costando esfuerzo.

## **2\. LAS DOS MONEDAS**

| Moneda | Para qué sirve | Cómo se consigue |
| ----- | ----- | ----- |
| **GLICHTCOINS (GC)** | La moneda del juego: comercio, tiendas, alquileres, expansiones y niveles de ciudad | Jugando: comerciando, vendiendo, trabajando para otros |
| **GLICHTMINES (GM)** | Moneda de la tienda web | Solo comprándola en la tienda web |

**Las dos monedas nunca se cambian entre sí.** Si se pudiera, el dinero real compraría ventajas dentro del juego, y las normas de Minecraft no lo permiten. El uso de los GLICHTMINES dentro del juego se definirá más adelante.

## **3\. EL TESORO DEL ESTADO**

* El Estado tiene un **tesoro** con el que empieza el servidor (1 000 000 GC).  
* **Solo entra dinero nuevo cuando llega un jugador nuevo:** la primera vez que alguien entra, el tesoro recibe 20 000 GC más y ese jugador recibe 500 GC del tesoro para empezar.  
* Todo lo que se paga "al servidor" va al tesoro (por ejemplo, lo que una ciudad paga por expandirse), y todo lo que el servidor paga sale del tesoro.  
* Si el tesoro se queda sin dinero, el Estado no puede pagar más hasta que vuelva a entrar dinero.  
* **El dinero siempre cuadra:** tesoro + dinero de los jugadores + fondos de las ciudades = todo el dinero que existe. Los administradores pueden comprobarlo en cualquier momento.

## **4\. EL DINERO DE LOS JUGADORES**

* Cada jugador tiene su saldo de GLICHTCOINS y puede consultarlo con un comando.  
* Los jugadores se pagan entre ellos y usan tiendas y alquileres de otros plugins del servidor (pagos entre jugadores, tiendas de cofres, alquiler de casas): todos usan los mismos GLICHTCOINS.  
* Los GLICHTCOINS no tienen decimales. Si otro plugin cobra con decimales, se redondea hacia arriba; si paga con decimales, hacia abajo. La diferencia queda en el tesoro.  
* Los administradores no pueden crear dinero: solo pueden dar premios **desde el tesoro** o quitar dinero como sanción **hacia el tesoro**. Todo queda registrado.

## **5\. EL FONDO COLECTIVO DE LA CIUDAD**

* Cada ciudad tiene un **fondo** con el dinero de todos. Empieza en 0.  
* **Cómo se llena:** los ciudadanos donan de su propio saldo (solo a su ciudad) y el Estado puede dar dinero a una ciudad desde el tesoro.  
* **Para qué sirve:** pagar lo que es de toda la ciudad, como expandir el territorio y subir de nivel (SYS-06) y, más adelante, mejorar el Gólem y comprar sus habilidades. Ese dinero va al tesoro.  
* El fondo de cualquier ciudad es público: se ve en la información de la ciudad.  
* **Si una ciudad se elimina, su fondo vuelve al tesoro:** el dinero no se pierde.

## **6\. QUÉ CUESTA CADA COSA (VALORES PROVISIONALES)**

| Qué | Coste | Lo paga |
| ----- | ----- | ----- |
| Expandir el territorio | Bloques que avanza × largo del lado × precio por bloque (8 GC en nivel 1, 7 en nivel 2, 6 en nivel 3) | El fondo de la ciudad |
| Subir la ciudad al nivel 2 / 3 | 27 000 / 80 000 GC | El fondo de la ciudad |
| Mejorar el Gólem al nivel 2 / 3 | 13 500 / 40 000 GC | El fondo de la ciudad |
| Cada habilidad del Gólem | Precio propio de cada habilidad (por definir) | El fondo de la ciudad |

**Ejemplo:** expandir 10 bloques un lado de 50 bloques en una ciudad de nivel 1 cuesta 10 × 50 × 8 = 4 000 GC.

## **7\. VENTA Y COMPRA AL ESTADO (EN PRUEBA)**

La idea es que los jugadores puedan vender al Estado lo que producen (cultivos, madera, lana, comida, pociones…) y comprarle lo que necesitan. Se está probando con **tiendas de cofres del servidor**: lo que el Estado paga sale del tesoro y lo que cobra entra en él, así que el dinero sigue cuadrando.

Queda por decidir si hace falta algo más, como un impuesto de cada venta para el fondo de la ciudad del vendedor o un límite diario de ventas.

## **8\. LOS GLICHTMINES**

* Solo se consiguen comprándolos en la tienda web. Nadie dentro del juego puede crearlos, ni siquiera un administrador.  
* Se entregan aunque el jugador no esté conectado, e incluso antes de que entre por primera vez.  
* Cada jugador puede ver su saldo con un comando.  
* No forman parte del tesoro ni del dinero del juego.

## **9\. DEPENDENCIAS E INTERACCIONES**

| SISTEMA | RELACIÓN CON SYS-05 |
| ----- | ----- |
| **SYS-01 — Ciudades** | *Pide a la economía que cobre la expansión del fondo de la ciudad. Si no alcanza, la expansión no se hace.* |
| **SYS-02 — Ciudadanía** | *Solo los ciudadanos pueden donar al fondo de su ciudad.* |
| **SYS-06 — Progresión** | *Pide a la economía que cobre el coste de cada nivel del fondo de la ciudad.* |
| **SYS-04 — Seguridad** | *Pedirá a la economía que cobre las mejoras del Gólem.* |
| **Otros plugins** | *Tiendas, pagos entre jugadores y alquileres de casas usan los GLICHTCOINS.* |

## **10\. DECISIONES PENDIENTES**

1. Valores definitivos del tesoro, el saldo inicial y los costes (se ajustan en pruebas).  
2. Si la venta y compra al Estado se hacen con tiendas de cofres o con un sistema propio, y si llevan impuesto para la ciudad o límite diario.  
3. Confirmar que un jugador gana unos 3 000 GC por hora jugando normal.  
4. Uso de los GLICHTMINES dentro del juego.

# 

# **SYS-06 — PROGRESIÓN DE CIUDAD**

**Proyecto:** CITYCORE  
**Versión:** 0.1  
**Estado:** Reglas decididas para la Fase 2 (los valores son provisionales y se ajustan en pruebas)

## **1\. OBJETIVO**

Permitir que las ciudades crezcan de nivel gracias al esfuerzo de sus ciudadanos, de forma que cada nivel desbloquee mejoras para toda la ciudad.

Subir de nivel debe reflejar dos cosas a la vez: que la ciudad ha reunido riqueza en su fondo colectivo y que sus ciudadanos activos han progresado de verdad (han ganado JP).

Esta sección sustituye lo descrito en SYS-01 §7: la ciudad no sube de nivel sola ni por misiones; la suben sus propios ciudadanos cuando cumplen los requisitos.

## **2\. CÓMO SE SUBE DE NIVEL**

* Todas las ciudades empiezan en el nivel 1.  
* Cualquier ciudadano puede subir de nivel **su propia** ciudad cuando cumple los requisitos. Más adelante se hará desde el bloque de menú de la ciudad; mientras tanto, con un comando.  
* El sistema comprueba los requisitos, cobra el coste del fondo colectivo y sube el nivel. Los ciudadanos conectados reciben un aviso.  
* Si falta algo, el jugador ve qué requisito no se cumple y cuánto le falta.

## **3\. REQUISITOS PARA SUBIR**

### **3.1. Estado de la ciudad**

La ciudad debe estar **Activa**. No se puede subir de nivel mientras está En guerra, En recuperación, Inactiva o Bloqueada, ni mientras se está eliminando.

### **3.2. Coste**

Cada nivel tiene un coste en GLICHTCOINS que se paga con el **fondo colectivo** de la ciudad (SYS-05), no con el dinero de un solo jugador. Los ciudadanos llenan el fondo donando.

### **3.3. Requisito de JP**

Un porcentaje mínimo de los ciudadanos debe tener al menos cierta cantidad de JP. Por ejemplo: para subir a un nivel, el 25 % de los ciudadanos con 500 JP o más.

* **Se miden los JP ganados en total**, no los que el jugador tiene ahora. Gastar JP en minar o fabricar no frena a la ciudad, así que nadie tiene que dejar de usarlos para ayudar a subir.  
* **Solo cuentan los ciudadanos activos:** los que se han conectado en los últimos días (14 días, valor provisional). Quien está conectado siempre cuenta como activo.  
* **El número necesario se redondea hacia arriba:** el 35 % de 3 ciudadanos son 2.  
* **Siempre hace falta al menos 1 ciudadano** que cumpla, aunque el porcentaje redondeado diera 0.

**Por qué solo los activos:** si contaran todos, los jugadores que dejaron de jugar frenarían a la ciudad para siempre: seguirían contando en el total, pero nunca ganarían JP, y un jugador no puede echar a otro de la ciudad.

**Ejemplo:** una ciudad tiene 20 ciudadanos y 8 de ellos dejaron de jugar hace semanas. El nivel siguiente pide el 35 % de los ciudadanos con 4000 JP.

| Si se contaran | Total | 35 % | Ciudadanos con 4000 JP necesarios |
| ----- | ----- | ----- | ----- |
| Todos | 20 | 7 | 7 |
| **Solo los activos (la regla)** | **12** | **4,2 → 5** | **5** |

**Por qué el mínimo de 1:** si en una ciudad casi nadie se conecta, el porcentaje redondeado podría dar 0, y la ciudad subiría sin que nadie cumpliera nada.

## **4\. QUÉ DESBLOQUEA CADA NIVEL**

* **Territorio más grande:** sube el tamaño máximo al que se puede expandir la ciudad.  
* **Expansión más barata:** baja el precio por bloque de la expansión.  
* **Gólem más fuerte:** sube el nivel máximo al que se puede mejorar el Gólem de la ciudad (SYS-04). El Gólem se mejora aparte, pagando con el fondo, y nunca supera el nivel de la ciudad.

## **5\. VALORES PROVISIONALES (FASE 2)**

| Nivel | Coste (fondo) | Requisito de JP | Territorio máximo | Precio por bloque | Gólem máximo |
| ----- | ----- | ----- | ----- | ----- | ----- |
| 1 | — (inicial) | — | 100 × 100 | 8 | 1 |
| 2 | 27 000 | 25 % con 500 JP | 150 × 150 | 7 | 2 |
| 3 | 80 000 | 30 % con 1500 JP | 200 × 200 | 6 | 3 |

## **6\. DEPENDENCIAS E INTERACCIONES**

| SISTEMA | RELACIÓN CON SYS-06 |
| ----- | ----- |
| **SYS-01 — Ciudades** | *Proporciona el estado de la ciudad. Aplica los desbloqueos de territorio y precio por bloque según el nivel.* |
| **SYS-02 — Ciudadanía** | *Indica quiénes son los ciudadanos de cada ciudad.* |
| **SYS-03 — JP** | *Proporciona los JP ganados en total de cada jugador.* |
| **SYS-04 — Seguridad** | *Limita el nivel del Gólem al nivel de la ciudad.* |
| **SYS-05 — Economía** | *Cobra el coste de cada nivel del fondo colectivo.* |

## **7\. DECISIONES PENDIENTES**

1. Valores definitivos de costes, requisitos de JP, días de inactividad y desbloqueos (se ajustan en pruebas).  
2. Número de niveles más allá del 3.  
3. Misiones o recompensas por nivel: corresponden a SYS-07 — Recompensas; fuera de esta fase.

# 

# **SYS-07 — RECOMPENSAS**

**Proyecto:** CITYCORE  
**Versión:** 0.1  
**Estado:** Reglas decididas para la Fase 2 (los valores son provisionales y se ajustan en pruebas)

## **1\. OBJETIVO**

Tener un solo lugar que decida qué se gana por cada logro del juego, para que las recompensas se puedan revisar y equilibrar juntas, sin buscarlas repartidas por cada sistema.

Este es el "sistema de recompensas" que se mencionaba como futuro en SYS-04 §11 y §12. Las misiones y recompensas que SYS-01 §7 y la regla R16 de SYS-03 atribuían a SYS-06 pasan también a SYS-07 (SYS-06 quedó solo para la progresión de ciudad).

## **2\. CÓMO FUNCIONA**

* Los demás sistemas solo dicen **qué pasó** (por ejemplo, "este monstruo era un infectado de tier 3"). No deciden qué se gana.  
* SYS-07 decide la recompensa y se la pide al sistema que la administra: los JP a SYS-03 (que aplica su antiexploit) y, más adelante, el dinero a SYS-05.  
* Todos los valores están en un mismo archivo de configuración y se pueden cambiar sin reiniciar el servidor.

## **3\. QUÉ CUBRE EN LA FASE 2: MATAR INFECTADOS**

| Qué se mata | JP | Objetos extra |
| ----- | ----- | ----- |
| Infectado (tier 1) | 1 | A veces pepitas de hierro |
| Corrompido (tier 2) | 1 o 2 | A veces lingotes de hierro u oro |
| Plaga (tier 3) | 2 | A veces lingotes de oro o un diamante |
| Refuerzo | 0 o 1 | Nunca |

* Solo cuenta si lo mata un jugador, y nunca en modo creativo.  
* Estos JP **sustituyen** a los JP normales por matar un monstruo (nunca se ganan los dos) y respetan su mismo tiempo de espera, para que no se pueda abusar.  
* Los objetos extra se sueltan además de lo normal. Cuando existan los objetos personalizados del servidor, también podrán darse como recompensa.  
* Los refuerzos no sueltan objetos extra, para que no se aprovechen en granjas.

## **4\. DEPENDENCIAS E INTERACCIONES**

| SISTEMA | RELACIÓN CON SYS-07 |
| ----- | ----- |
| **SYS-03 — JP** | *Suma los JP que pide SYS-07, con su antiexploit. Deja de dar el JP normal por los infectados.* |
| **Infección del mundo** | *Indica si un monstruo es infectado (y de qué tier) o refuerzo. No reparte recompensas.* |
| **SYS-04 — Seguridad** | *Más adelante: avisará de las victorias y derrotas de asedio para que SYS-07 dé sus recompensas.* |
| **SYS-05 — Economía** | *Más adelante: pagará las recompensas en GLICHTCOINS desde el tesoro.* |

## **5\. DECISIONES PENDIENTES**

1. Valores definitivos de JP y objetos por infectado (se ajustan en pruebas).  
2. Recompensas por victorias, derrotas y saqueos de asedio (SYS-04).  
3. Misiones y objetivos que otorgan JP (R16).  
4. Recompensas por nivel de ciudad.  
5. Recompensas con objetos personalizados del servidor (cuando existan).

# 

# **INFECCIÓN DEL MUNDO**

**Proyecto:** CITYCORE  
**Versión:** 0.1  
**Estado:** Reglas decididas para la Fase 2 (los valores son provisionales y se ajustan en pruebas)

## **1\. OBJETIVO**

Que explorar lejos de las ciudades sea peligroso y emocionante, sin que el servidor vaya más lento.

## **2\. CÓMO APARECEN LOS INFECTADOS**

* No aparecen monstruos de más: algunos de los monstruos que aparecen de forma normal salen **infectados**. Nunca hay más monstruos que en un servidor normal.  
* Se ven igual que los normales, pero son más fuertes.  
* Dentro de las ciudades nunca aparecen infectados.  
* La probabilidad de que un monstruo salga infectado, y de qué tan fuerte, depende de tres cosas:  
  * **Qué tan lejos estás de una ciudad:** cuanto más lejos de la civilización, más peligro.  
  * **Qué tan fuerte eres:** según los JP que has ganado en total.  
  * **Cuántos vais juntos:** un grupo atrae infectados más fuertes.

## **3\. TIERS DE INFECTADOS**

| Tier | Nombre | Qué cambia |
| ----- | ----- | ----- |
| 1 | Infectado | Un poco más de vida y más rápido |
| 2 | Corrompido | Más vida, más rápido y golpea más fuerte |
| 3 | Plaga | El doble de vida, más rápido, golpea más fuerte y resiste más |

## **4\. REFUERZOS**

* La primera vez que un infectado entra en combate con un jugador, puede **llamar refuerzos**. Cuanto más alto su tier, más probable y más refuerzos.  
* Solo lo intenta una vez, y los refuerzos no llaman a más refuerzos.  
* Hay límites para que no se acumulen demasiados en una zona.  
* Los refuerzos nunca aparecen dentro de una ciudad y desaparecen si se quedan sin nadie a quien atacar.

## **5\. RECOMPENSAS**

Las decide SYS-07 — Recompensas (SYS-07 §3); la infección solo indica qué monstruo era.

* Matar un infectado da algunos JP (como mucho 2); un refuerzo, como mucho 1.  
* Los infectados pueden soltar **objetos especiales** además de lo normal, según su tier. Los refuerzos no sueltan objetos especiales, para que no se puedan aprovechar en granjas.

## **6\. HABILIDADES**

Más adelante, los infectados más fuertes podrán usar algunas de las habilidades del catálogo de los Gólems (SYS-04 §4.4).

## **7\. DECISIONES PENDIENTES**

1. Valores definitivos de tiers, probabilidades, refuerzos, JP y objetos especiales (se ajustan en pruebas).  
2. Qué habilidades usa cada tier.  
3. Si la armadura del jugador cuenta para su fuerza.
