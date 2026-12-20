package com.mineglicht.citycore.core.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Guía telefónica" de servicios entre módulos.
 *
 * Un módulo publica la implementación de una interfaz de su api/, por ejemplo
 * register(CityService.class, new CityServiceImpl(...)), y otro módulo la pide
 * con get(CityService.class) sin conocer la clase que hay detrás.
 * Así ningún módulo importa el internal/ de otro.
 */
public class ServiceRegistry {

    // La clave es la interfaz (CityService.class); el valor, su implementación.
    // ConcurrentHashMap: se puede leer con seguridad también desde hilos asíncronos.
    private final Map<Class<?>, Object> services = new ConcurrentHashMap<>();

    /** Publica un servicio. Cada interfaz solo puede tener una implementación. */
    public <T> void register(Class<T> type, T implementation) {
        if (type == null || implementation == null) {
            throw new IllegalArgumentException("El tipo y la implementación del servicio no pueden ser null.");
        }
        // putIfAbsent devuelve el valor que ya había, o null si estaba libre.
        Object previous = services.putIfAbsent(type, implementation);
        if (previous != null) {
            throw new IllegalStateException("Ya hay un servicio registrado para " + type.getSimpleName()
                    + " (" + previous.getClass().getSimpleName() + ").");
        }
    }

    /**
     * Devuelve un servicio obligatorio. Si no existe es un error de programación
     * (por ejemplo, falta declarar la dependencia del módulo), así que lanza una excepción.
     */
    public <T> T get(Class<T> type) {
        return find(type).orElseThrow(() -> new IllegalStateException(
                "No hay ningún servicio registrado para " + type.getSimpleName() + "."));
    }

    /** Devuelve un servicio opcional: vacío si nadie lo ha registrado. */
    public <T> Optional<T> find(Class<T> type) {
        // type.cast convierte el Object guardado al tipo pedido de forma segura.
        return Optional.ofNullable(services.get(type)).map(type::cast);
    }

    /** Vacía el registro. Se llama al apagar el plugin, después de desactivar los módulos. */
    public void clear() {
        services.clear();
    }
}
