package com.mineglicht.citycore.core.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Archivos que /cc reload vuelve a leer. El core apunta messages.yml y config.yml;
 * cada módulo con un archivo propio (por ejemplo economy.yml) lo apunta en su onLoad.
 *
 * Se recargan en el orden en que se apuntaron. Solo se usa desde el hilo principal.
 */
public class ReloadRegistry {

    /**
     * Cómo recargar un archivo. Si el archivo nuevo tiene un error, lanza
     * IllegalStateException con un mensaje claro y se siguen usando los valores anteriores.
     */
    @FunctionalInterface
    public interface Reloader {
        void reload();
    }

    /** Un archivo apuntado. */
    public record Entry(String fileName, Reloader reloader) {
    }

    private final List<Entry> entries = new ArrayList<>();

    /** @param fileName nombre que se muestra al recargar, por ejemplo "economy.yml" */
    public void register(String fileName, Reloader reloader) {
        for (Entry entry : entries) {
            if (entry.fileName().equals(fileName)) {
                throw new IllegalStateException("El archivo '" + fileName + "' ya está apuntado para /cc reload.");
            }
        }
        entries.add(new Entry(fileName, reloader));
    }

    /** Copia de la lista, en orden. */
    public List<Entry> entries() {
        return List.copyOf(entries);
    }
}
