package com.mineglicht.citycore.cities.internal;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reglas de los nombres de ciudad y de su clave para comandos.
 *
 * Nombre: de 1 a 32 caracteres; letras (con tildes y ñ), números, espacios y guiones.
 * Clave: el nombre en minúsculas, sin tildes y con guiones ("La Rinconada" → "la-rinconada").
 */
public final class CityNames {

    /** Límite técnico de longitud (para que quepa en chat y menús), no un valor de juego. */
    static final int MAX_LENGTH = 32;

    private static final Pattern ALLOWED = Pattern.compile("[\\p{L}\\p{N} -]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private CityNames() {
    }

    /** Devuelve el nombre limpio (sin espacios repetidos ni en los extremos) o lanza CityException. */
    public static String cleanName(String raw) {
        String name = raw == null ? "" : SPACES.matcher(raw.trim()).replaceAll(" ");
        if (name.isEmpty() || name.length() > MAX_LENGTH) {
            throw new CityException("name.length", "max", MAX_LENGTH);
        }
        if (!ALLOWED.matcher(name).matches()) {
            throw new CityException("name.invalid-characters");
        }
        if (toKey(name).isEmpty()) {
            throw new CityException("name.no-letters");
        }
        return name;
    }

    /** Clave para comandos a partir del nombre. */
    public static String toKey(String name) {
        // NFD separa cada letra de su tilde ("á" → "a" + "´"); luego se quitan las tildes (\p{M}).
        String noAccents = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s-]+", "-")       // espacios y guiones seguidos → un guion
                .replaceAll("^-|-$", "");         // sin guiones en los extremos
    }

    /** Etiqueta libre (especialización): 1 a 32 caracteres, sin caracteres de control. */
    public static String cleanLabel(String raw) {
        String label = raw == null ? "" : SPACES.matcher(raw.trim()).replaceAll(" ");
        if (label.isEmpty() || label.length() > MAX_LENGTH) {
            throw new CityException("specialization.length", "max", MAX_LENGTH);
        }
        if (label.chars().anyMatch(Character::isISOControl)) {
            throw new CityException("specialization.invalid-characters");
        }
        return label;
    }
}
