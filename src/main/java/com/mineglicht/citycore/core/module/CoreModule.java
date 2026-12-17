package com.mineglicht.citycore.core.module;

/**
 * Interfaz original de los módulos. Ahora es un alias de CityModule, que
 * añade id, dependencias y onLoad. Se mantiene por compatibilidad; los
 * módulos nuevos deben implementar CityModule directamente.
 */
public interface CoreModule extends CityModule {

    void onEnable();

    void onDisable();

}
