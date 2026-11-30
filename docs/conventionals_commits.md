# Conventional Commits

## 1. ¿Qué son los Conventional Commits?

Conventional Commits es una convención para escribir mensajes de commits de manera organizada y estandarizada.

Su objetivo es que ambos desarrolladores puedan identificar fácilmente qué cambios se realizaron en el proyecto, qué funcionalidad se agregó o qué problema se corrigió.

Para nuestro proyecto del plugin de Minecraft, utilizaremos los tipos de commit en inglés, mientras que el asunto y la descripción se escribirán en español.

## 2. Estructura de un commit

La estructura que utilizaremos será la siguiente:

```text
tipo(alcance): asunto

Descripción de los cambios realizados.
```

**Partes del commit:**

- **Tipo:** indica la naturaleza del cambio realizado.
- **Alcance (opcional):** indica el módulo, clase o funcionalidad afectada.
- **Asunto:** resumen breve y claro del cambio realizado.
- **Descripción:** explica con mayor detalle qué se modificó o implementó.

## 3. Tipos de commits

Utilizaremos los siguientes tipos:

| Tipo | Descripción | Ejemplo |
|---|---|---|
| `feat` | Agrega una nueva funcionalidad al plugin. | `feat: agregar sistema de misiones` |
| `fix` | Corrige un error o comportamiento inesperado. | `fix: corregir error al guardar jugadores` |
| `refactor` | Reorganiza o mejora el código sin cambiar su comportamiento. | `refactor: optimizar gestión de inventario` |
| `docs` | Agrega o modifica documentación. | `docs: actualizar guía de instalación` |
| `style` | Realiza cambios de formato que no afectan la lógica del código. | `style: ordenar imports de las clases` |
| `test` | Agrega o modifica pruebas. | `test: agregar pruebas al sistema de misiones` |
| `perf` | Mejora el rendimiento del plugin. | `perf: optimizar carga de datos` |
| `build` | Modifica dependencias o configuración de compilación. | `build: actualizar configuración de Maven` |
| `chore` | Realiza tareas de mantenimiento que no afectan directamente las funcionalidades. | `chore: actualizar versión del proyecto` |
| `revert` | Revierte un commit anterior. | `revert: revertir sistema de misiones` |

## 4. Reglas para escribir nuestros commits

Para mantener una buena organización, seguiremos estas reglas:

1. **Utilizar siempre los tipos en inglés:** `feat`, `fix`, `refactor`, etc.
2. **Escribir el asunto en español:** debe resumir el cambio realizado.
3. **Escribir la descripción en español:** debe explicar los cambios cuando sea necesario.
4. **Usar verbos en infinitivo:** agregar, corregir, implementar, actualizar, eliminar, optimizar, etc.
5. **Mantener el asunto breve:** intentar que sea claro y directo.
6. **Utilizar minúsculas:** tanto en el tipo como en el asunto, salvo nombres propios o técnicos.
7. **No terminar el asunto con un punto.**
8. **No realizar commits demasiado grandes:** procurar que cada commit represente un cambio lógico y relacionado.
9. **No utilizar un tipo incorrecto:** por ejemplo, no usar `feat` para corregir un error.

### Uso del alcance (scope)

El alcance es opcional y sirve para identificar qué parte del plugin fue modificada.

Ejemplos:

```text
feat(misiones): agregar sistema de misiones
fix(inventario): corregir duplicación de objetos
refactor(comandos): reorganizar comandos del plugin
docs(instalacion): actualizar instrucciones de instalación
```

Podemos utilizar nombres de módulos, sistemas, comandos o clases para identificar el alcance.

## 5. Ejemplos prácticos

### Ejemplo 1: Agregar una funcionalidad

```text
feat(jugadores): agregar sistema de estadísticas

- Registrar el tiempo de juego de cada jugador.
- Guardar las estadísticas en la base de datos.
- Crear un comando para consultar las estadísticas.
```

### Ejemplo 2: Corregir un error

```text
fix(inventario): corregir duplicación de objetos

- Evitar que los objetos se dupliquen al cerrar el inventario.
- Validar correctamente los espacios disponibles.
```

### Ejemplo 3: Refactorizar código

```text
refactor(comandos): reorganizar estructura de comandos

- Separar la lógica de ejecución de los comandos.
- Centralizar las validaciones de permisos.
- Mejorar la legibilidad del código.
```

### Ejemplo 4: Actualizar documentación

```text
docs: actualizar README del proyecto

- Agregar requisitos de instalación.
- Documentar los comandos disponibles.
- Actualizar las instrucciones de compilación.
```

### Ejemplo 5: Modificar configuración del proyecto

```text
build: actualizar configuración de Maven

- Actualizar la configuración de compilación.
- Configurar Java 25 como versión de desarrollo.
- Revisar las dependencias del proyecto.
```

## 6. ¿Cómo realizar un commit desde la terminal?

### Commit sencillo

Para cambios pequeños, podemos utilizar:

```bash
git add .
git commit -m "feat: agregar sistema de misiones"
```

### Commit con descripción

Cuando necesitemos explicar varios cambios:

```bash
git add .
git commit -m "feat(misiones): agregar sistema de misiones" -m "Implementar registro de misiones y seguimiento del progreso de los jugadores."
```

### Commit con descripción de varios puntos

Si necesitamos incluir una lista de cambios, podemos utilizar el editor de texto configurado en Git:

```bash
git add .
git commit
```

Se abrirá el editor de texto para escribir el mensaje:

```text
feat(misiones): agregar sistema de misiones

- Implementar registro de misiones.
- Agregar seguimiento del progreso.
- Guardar información de las misiones.
```

Una vez terminado, guardamos y cerramos el editor para confirmar el commit.

**Importante:** El primer bloque es el asunto y, después de una línea en blanco, escribimos la descripción.

## 7. Flujo de trabajo entre los dos desarrolladores

Para mantener el repositorio organizado, seguiremos este flujo:

1. Actualizar nuestra rama con los últimos cambios del repositorio.
2. Realizar las modificaciones correspondientes al proyecto.
3. Revisar los archivos modificados.
4. Preparar los cambios con `git add`.
5. Crear el commit utilizando la convención establecida.
6. Enviar los cambios al repositorio remoto.

Comandos básicos:

```bash
git pull
git status
git add .
git commit -m "tipo: asunto"
git push
```

**Recomendación:** Antes de comenzar a trabajar, actualizar los cambios del repositorio. De esta manera evitaremos trabajar sobre versiones desactualizadas.

## 8. Ejemplos de mensajes que debemos evitar

| Incorrecto | Correcto |
|---|---|
| `update: cambios` | `feat: agregar sistema de tiendas` |
| `fix: arreglado` | `fix: corregir error al cargar jugadores` |
| `feat: cosas nuevas` | `feat: agregar comando de teletransporte` |
| `cambios en el plugin` | `refactor: reorganizar estructura del plugin` |
| `feat: Agregar Tienda.` | `feat: agregar sistema de tiendas` |

## 9. Consideraciones finales

- No es obligatorio agregar una descripción en todos los commits. Se recomienda utilizarla cuando el cambio necesite mayor explicación.
- Un commit debe representar un conjunto de cambios relacionados.
- Si trabajamos en funcionalidades diferentes, es preferible separarlas en commits independientes.
- Debemos mantener la misma convención para que ambos podamos entender el historial del proyecto.

**Nuestro objetivo:** mantener un historial de Git limpio, organizado y fácil de entender para los dos desarrolladores.