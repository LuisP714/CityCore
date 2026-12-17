package com.mineglicht.citycore.core.module;

import java.util.Set;

/**
 * Contrato de todo sistema de CityCore (cities, jp, security...).
 *
 * El ModuleManager usa el id y las dependencias para decidir en qué orden
 * se inicia cada módulo: un módulo siempre arranca después de los módulos
 * de los que depende, y se apaga antes que ellos.
 */
public interface CityModule {

    /** Identificador único del módulo, por ejemplo "cities" o "jp". */
    String getId();

    /**
     * Ids de los módulos que deben estar activos antes que este.
     * Por defecto, ninguno.
     */
    default Set<String> getDependencies() {
        return Set.of();
    }

    /**
     * Primera fase: preparar lo propio del módulo (leer su configuración,
     * crear sus objetos). Aquí todavía no se debe usar a otros módulos.
     */
    default void onLoad() {
    }

    /** Segunda fase: el módulo empieza a funcionar. Sus dependencias ya están activas. */
    void onEnable();

    /** Apagar el módulo y guardar lo que haga falta. */
    void onDisable();
}
