# Git Workflow – CityCore

Guía de comandos y flujo de trabajo para colaborar en el desarrollo del plugin **CityCore**.

**Equipo:** 2 desarrolladores  
**Repositorio:** [CityCore](https://github.com/LuisP714/CityCore)  
**Control de versiones:** Git + GitHub

---

## 1. Estructura de ramas

Utilizaremos una estrategia de ramas para mantener organizado el desarrollo y evitar que código sin revisar llegue a la versión estable.

| Rama | Propósito |
|---|---|
| `main` | Versión estable del proyecto. |
| `develop` | Integración de funcionalidades terminadas. |
| `feature/*` | Desarrollo de nuevas funcionalidades. |
| `fix/*` | Corrección de errores. |
| `docs/*` | Cambios en documentación. |

### Ejemplo de organización

```text
main
 └── develop
      ├── feature/command-system
      ├── feature/player-manager
      ├── feature/economy
      ├── fix/inventory-bug
      └── docs/git-workflow
```

**Importante:**

- `main` y `develop` son ramas permanentes.
- `feature/`, `fix/` y `docs/` son convenciones para nombrar ramas de trabajo.
- Cada funcionalidad tendrá su propia rama independiente.
- Las ramas de trabajo se crean a partir de `develop`.
- Al finalizar una tarea, su rama se integra mediante un Pull Request y posteriormente se elimina.

Los nombres con `/` son nombres válidos de ramas en Git. No representan subramas especiales.

---

## 2. Clonar el repositorio

Solo es necesario realizarlo la primera vez que descargamos el proyecto.

```bash
git clone https://github.com/LuisP714/CityCore.git
```

Ingresar a la carpeta:

```bash
cd CityCore
```

---

## 3. Comandos básicos

| Comando | Descripción |
|---|---|
| `git status` | Muestra los cambios pendientes. |
| `git branch` | Muestra las ramas locales. |
| `git branch -a` | Muestra las ramas locales y remotas. |
| `git switch nombre-rama` | Cambia de rama. |
| `git switch -c nombre-rama` | Crea y cambia a una nueva rama local. |
| `git fetch origin` | Actualiza la información de las ramas remotas. |
| `git pull origin nombre-rama` | Descarga e integra los cambios de una rama remota. |
| `git add .` | Prepara los cambios para el commit. |
| `git commit -m "mensaje"` | Guarda los cambios en un commit local. |
| `git push` | Sube los commits a GitHub. |
| `git log --oneline` | Muestra el historial de commits. |
| `git diff` | Muestra los cambios realizados. |

---

## 4. Flujo de trabajo de un desarrollador

Este será el procedimiento habitual que deberá seguir cada integrante para desarrollar una funcionalidad en CityCore.

Para el ejemplo, Mardaks desarrollará el sistema de comandos.

### Paso 1. Actualizar la rama develop

Primero, obtener la información más reciente del repositorio remoto:

```bash
git fetch origin
```

Cambiar a `develop`:

```bash
git switch develop
```

Actualizar la rama local con los últimos cambios de GitHub:

```bash
git pull origin develop
```

De esta manera, comenzamos a trabajar con la versión más reciente de `develop`.

### Paso 2. Crear una rama para la funcionalidad

Crear una nueva rama local a partir de `develop`:

```bash
git switch -c feature/command-system
```

En este momento, la rama existe únicamente en nuestro equipo.

### Paso 3. Publicar la rama en GitHub

Para que nuestro compañero también pueda visualizar la rama, debemos publicarla en el repositorio remoto mediante `push`.

```bash
git push -u origin feature/command-system
```

**¿Qué hace este comando?**

- Publica la rama local en GitHub.
- Crea la rama remota `feature/command-system`.
- Establece una conexión entre la rama local y la remota mediante upstream.

A partir de este momento, ambos desarrolladores podrán visualizar la rama desde GitHub.

**Importante:** El comando `-u` solo es necesario en la primera subida de la rama.

### Paso 4. Desarrollar la funcionalidad

Ahora podemos trabajar normalmente en nuestro código.

Por ejemplo:

```text
src/
└── main/
    └── java/
        └── commands/
            ├── CommandManager.java
            ├── SpawnCommand.java
            └── HelpCommand.java
```

Podemos agregar archivos, modificar clases y realizar diferentes commits conforme avancemos.

Ejemplo:

```bash
git add .
git commit -m "feat: add command manager"
```

Continuar con otra funcionalidad:

```bash
git add .
git commit -m "feat: add spawn command"
```

Y posteriormente:

```bash
git add .
git commit -m "feat: add help command"
```

### Paso 5. Subir nuestros avances

Después de realizar nuestros commits, podemos subirlos a GitHub:

```bash
git push
```

Esto actualizará nuestra rama remota con los últimos commits.

Podemos repetir este procedimiento durante todo el desarrollo.

**Nota:** No es necesario esperar a terminar la funcionalidad para subir los avances. Es recomendable publicar los cambios frecuentemente.

### Paso 6. Crear un Pull Request

Cuando terminemos la funcionalidad y hayamos comprobado que funciona correctamente:

1. Ingresar al repositorio en GitHub.
2. Ir a la sección Pull Requests.
3. Seleccionar New Pull Request.
4. Elegir las siguientes ramas:

| Campo | Rama |
|---|---|
| Base | `develop` |
| Compare | `feature/command-system` |

5. Escribir un título y una descripción de los cambios.
6. Solicitar la revisión del compañero.
7. Aprobar y completar el Merge.

**Importante:** El Pull Request debe dirigirse a `develop`, no directamente a `main`.

### Paso 7. Actualizar develop y eliminar la rama finalizada

Una vez que el Pull Request haya sido integrado correctamente, debemos actualizar nuestra rama local:

```bash
git switch develop
git pull origin develop
```

Eliminar la rama local:

```bash
git branch -d feature/command-system
```

Si GitHub no eliminó automáticamente la rama remota, podemos hacerlo mediante:

```bash
git push origin --delete feature/command-system
```

También podemos eliminar la rama remota desde GitHub después de completar el Pull Request.

Si utilizamos la opción de Squash and Merge, Git podría indicar que la rama local no está completamente integrada. En ese caso, verificar primero que el Pull Request esté integrado y que no existan cambios pendientes antes de eliminarla forzosamente con `git branch -D`.

**Resultado:** La funcionalidad ya forma parte de `develop` y podemos comenzar una nueva tarea creando otra rama.

---

## 5. Actualizar nuestra rama si develop recibe cambios

Si nuestro compañero integra nuevas funcionalidades mientras nosotros seguimos trabajando, debemos actualizar nuestra rama para incorporar esos cambios.

Primero, obtener la información remota:

```bash
git fetch origin
```

Cambiar a nuestra rama de trabajo:

```bash
git switch feature/command-system
```

Integrar los cambios de `develop`:

```bash
git merge origin/develop
```

Si aparecen conflictos, debemos resolverlos antes de continuar.

Finalmente, subir los cambios actualizados:

```bash
git push
```

**Importante:** Antes de realizar un merge, debemos guardar o confirmar nuestros cambios locales. No conviene mezclar cambios sin terminar de organizar.

---

## 6. Integración de funcionalidades en develop

Cuando un desarrollador termina una funcionalidad, crea un Pull Request hacia `develop`.

Ejemplo:

```text
develop
   |
   ├── feature/command-system
   |       └── Pull Request
   |               └── Merge
   |
   └── feature/player-manager
           └── Pull Request
                   └── Merge
```

De esta manera, `develop` irá acumulando las funcionalidades terminadas de ambos desarrolladores.

Antes de integrar cada Pull Request, se recomienda revisar:

- Que el código compile correctamente.
- Que la funcionalidad esté probada.
- Que no se hayan introducido errores.
- Que los cambios no interfieran con otras funcionalidades.

Cuando `develop` esté suficientemente probado y estable, se podrá crear un Pull Request hacia `main`.

**Flujo de integración:**

```text
feature/* ──┐
            |
feature/* ──┼──> develop ───> main
            |
fix/* ──────┘
```

---

## 7. Comandos para eliminar ramas

Eliminar una rama local:

```bash
git branch -d nombre-rama
```

Eliminar una rama remota:

```bash
git push origin --delete nombre-rama
```

Ejemplo:

```bash
git branch -d feature/command-system
git push origin --delete feature/command-system
```

Para actualizar la información de las ramas remotas eliminadas:

```bash
git fetch --prune
```

---

## 8. Comandos de emergencia

| Comando | Descripción |
|---|---|
| `git restore archivo` | Descarta cambios locales no preparados de un archivo. |
| `git restore --staged archivo` | Quita un archivo del área de preparación sin eliminar sus cambios. |
| `git merge --abort` | Cancela un merge en curso. |
| `git stash` | Guarda temporalmente cambios locales. |
| `git stash pop` | Recupera los cambios guardados temporalmente. |
| `git stash list` | Muestra los cambios guardados. |

**Precaución:** Algunos comandos pueden descartar trabajo. Antes de ejecutarlos, verificar siempre el estado del repositorio.

---

## 9. Resumen del flujo de trabajo

Este es el procedimiento completo que deberá seguir cada desarrollador para cada nueva funcionalidad:

```text
1. Obtener información del repositorio remoto
       |
       v
   git fetch origin
       |
       v
2. Cambiar a develop
       |
       v
   git switch develop
       |
       v
3. Actualizar develop
       |
       v
   git pull origin develop
       |
       v
4. Crear una rama local de funcionalidad
       |
       v
   git switch -c feature/nombre-funcionalidad
       |
       v
5. Publicar la rama en GitHub
       |
       v
   git push -u origin feature/nombre-funcionalidad
       |
       v
6. Desarrollar la funcionalidad
       |
       v
   git add .
   git commit -m "feat: descripcion"
       |
       v
7. Subir los avances a GitHub
       |
       v
   git push
       |
       v
8. Repetir los pasos 6 y 7 hasta terminar
       |
       v
9. Crear Pull Request hacia develop
       |
       v
10. Revisión y aprobación del compañero
       |
       v
11. Merge hacia develop
       |
       v
12. Cambiar a develop y actualizar
       |
       v
   git switch develop
   git pull origin develop
       |
       v
13. Eliminar la rama finalizada
       |
       v
   git branch -d feature/nombre-funcionalidad
   git push origin --delete feature/nombre-funcionalidad
       |
       v
14. Comenzar una nueva funcionalidad
```

---

## 10. Reglas del equipo

- No trabajar directamente sobre `main` ni `develop`.
- Utilizar una rama independiente por funcionalidad, corrección o documentación.
- Crear las ramas de trabajo siempre desde `develop` actualizado.
- Publicar la rama en GitHub mediante `git push -u` después de crearla localmente.
- Realizar commits frecuentes utilizando Conventional Commits.
- Subir los avances periódicamente a GitHub.
- Integrar las funcionalidades mediante Pull Requests hacia `develop`.
- Revisar y probar los cambios antes de aprobar un Merge.
- Mantener `main` reservado para versiones estables.
- Eliminar las ramas de trabajo después de integrarlas.
- No utilizar `git push --force` en ramas compartidas.
- No subir archivos generados como `target/`, archivos `.class` o configuraciones personales.

---

**Documentación relacionada:** `CONVENTIONAL_COMMITS.md`

**CityCore – Development Team**  
*Git Workflow Documentation*