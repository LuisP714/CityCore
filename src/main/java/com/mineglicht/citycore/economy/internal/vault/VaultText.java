package com.mineglicht.citycore.economy.internal.vault;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import com.mineglicht.citycore.core.message.MessageService;

/**
 * Textos que Vault pide como texto plano (nombre de la moneda, cantidades,
 * errores que otros plugins pueden enseñar al jugador). Salen de messages.yml.
 */
final class VaultText {

    private final MessageService messages;

    VaultText(MessageService messages) {
        this.messages = messages;
    }

    String singular() {
        return plain("currency.singular");
    }

    String plural() {
        return plain("currency.plural");
    }

    /** "1500 GC" (currency.format). */
    String format(long amount) {
        return plain("currency.format", "amount", amount);
    }

    /** Texto de un error (clave vault.*), o null si no hay error. */
    String error(String key) {
        return key == null ? null : plain(key);
    }

    private String plain(String key, Object... placeholders) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(key, placeholders));
    }
}
