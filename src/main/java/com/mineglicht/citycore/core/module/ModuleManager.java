package com.mineglicht.citycore.core.module;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Registra los módulos y los inicia en orden de dependencias.
 *
 * Antes de iniciar ninguno comprueba que todas las dependencias estén
 * registradas y que no haya ciclos; si algo falla, lanza una
 * IllegalStateException con un mensaje que dice qué módulo es el problema.
 */
public class ModuleManager {

    private final Logger logger;

    // LinkedHashMap conserva el orden de registro: se usa para desempatar
    // cuando dos módulos no dependen entre sí, así el orden siempre es el mismo.
    private final Map<String, CityModule> modules = new LinkedHashMap<>();

    // Módulos que llegaron a activarse, en el orden en que se activaron.
    // Solo estos se apagan en disableModules().
    private final List<CityModule> enabled = new ArrayList<>();

    public ModuleManager(Logger logger) {
        this.logger = logger;
    }

    public void registerModule(CityModule module){
        if(module==null){
            throw new IllegalArgumentException("El módulo no puede ser null.");
        }
        String id = module.getId();
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException(
                    "El módulo " + module.getClass().getSimpleName() + " no tiene id.");
        }
        if (modules.containsKey(id)) {
            throw new IllegalStateException("Ya hay un módulo registrado con el id '" + id + "'.");
        }
        modules.put(id, module);
    }

    public void enableModules(){
        // 1. Validar y ordenar. Si falla, ningún módulo se ha tocado todavía.
        List<CityModule> order = resolveLoadOrder();
        logger.info("Orden de carga de módulos: " + idsOf(order));

        // 2. onLoad de todos, en orden.
        for (CityModule module : order) {
            try {
                module.onLoad();
            } catch (RuntimeException e) {
                throw new IllegalStateException(
                        "El módulo '" + module.getId() + "' falló al cargarse (onLoad).", e);
            }
        }

        // 3. onEnable de todos, en orden. Si uno falla, se apagan los que ya
        //    estaban activos para no dejar el plugin a medias.
        for (CityModule module : order) {
            try {
                module.onEnable();
            } catch (RuntimeException e) {
                disableModules();
                throw new IllegalStateException(
                        "El módulo '" + module.getId() + "' falló al activarse (onEnable).", e);
            }
            enabled.add(module);
            logger.info("Módulo '" + module.getId() + "' activado.");
        }
    }

    public void disableModules(){
        // Orden inverso: un módulo se apaga antes que aquellos de los que depende.
        for(int i= enabled.size() -1; i>=0; i--){
            CityModule module = enabled.get(i);
            try {
                module.onDisable();
            } catch (RuntimeException e) {
                // Un fallo al apagar uno no debe impedir apagar los demás.
                logger.log(Level.SEVERE, "Error al desactivar el módulo '" + module.getId() + "'.", e);
            }
        }
        enabled.clear();
    }

    /**
     * Calcula el orden de carga: cada módulo aparece después de sus dependencias.
     * Visible en el paquete para las pruebas unitarias.
     */
    List<CityModule> resolveLoadOrder() {
        // Primero, todas las dependencias deben existir.
        for (CityModule module : modules.values()) {
            for (String dependency : dependenciesOf(module)) {
                if (!modules.containsKey(dependency)) {
                    throw new IllegalStateException("El módulo '" + module.getId() + "' depende de '"
                            + dependency + "', pero '" + dependency + "' no está registrado.");
                }
            }
        }

        List<CityModule> order = new ArrayList<>();
        Set<String> done = new HashSet<>();
        List<String> path = new ArrayList<>();
        for (String id : modules.keySet()) {
            visit(id, done, path, order);
        }
        return order;
    }

    /**
     * Recorrido en profundidad: antes de colocar un módulo en el orden,
     * coloca sus dependencias.
     *
     * "path" son los módulos que se están procesando ahora mismo (la cadena
     * desde el primero hasta el actual). Si volvemos a encontrar uno que está
     * en path, hemos dado una vuelta completa: es un ciclo.
     */
    private void visit(String id, Set<String> done, List<String> path, List<CityModule> order) {
        if (done.contains(id)) {
            return;
        }
        int start = path.indexOf(id);
        if (start >= 0) {
            List<String> cycle = new ArrayList<>(path.subList(start, path.size()));
            cycle.add(id);
            throw new IllegalStateException(
                    "Dependencia circular entre módulos: " + String.join(" -> ", cycle));
        }

        path.add(id);
        CityModule module = modules.get(id);
        Set<String> dependencies = dependenciesOf(module);
        // Recorremos las dependencias en orden de registro para que el resultado no cambie.
        for (String other : modules.keySet()) {
            if (dependencies.contains(other)) {
                visit(other, done, path, order);
            }
        }
        path.remove(path.size() - 1);

        done.add(id);
        order.add(module);
    }

    private static Set<String> dependenciesOf(CityModule module) {
        Set<String> dependencies = module.getDependencies();
        return dependencies == null ? Set.of() : dependencies;
    }

    private static List<String> idsOf(List<CityModule> list) {
        List<String> ids = new ArrayList<>();
        for (CityModule module : list) {
            ids.add(module.getId());
        }
        return ids;
    }
}
