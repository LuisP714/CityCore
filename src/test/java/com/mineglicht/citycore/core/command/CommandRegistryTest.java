package com.mineglicht.citycore.core.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

class CommandRegistryTest {

    /** Subcomando mínimo para las pruebas. */
    record FakeCommand(String getName, String getPermission) implements SubCommand {
        @Override
        public String getDescription() {
            return "prueba";
        }

        @Override
        public void execute(CommandSender sender, String[] args) {
        }
    }

    private static Predicate<String> permissions(String... nodes) {
        return Set.of(nodes)::contains;
    }

    private static List<String> names(List<SubCommand> commands) {
        return commands.stream().map(SubCommand::getName).toList();
    }

    @Test
    void buscaSinDistinguirMayusculas() {
        CommandRegistry registry = new CommandRegistry();
        FakeCommand info = new FakeCommand("info", null);
        registry.register(info);

        assertSame(info, registry.find("INFO").orElseThrow());
        assertTrue(registry.find("otro").isEmpty());
    }

    @Test
    void soloMuestraLosPermitidos() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(new FakeCommand("reload", "citycore.admin.reload"));
        registry.register(new FakeCommand("info", null));
        registry.register(new FakeCommand("expand", "citycore.expand"));

        assertEquals(List.of("info"), names(registry.available(permissions())));
        assertEquals(List.of("expand", "info", "reload"),
                names(registry.available(permissions("citycore.expand", "citycore.admin.reload"))),
                "Por orden alfabético");
    }

    @Test
    void autocompletaPorPrefijoYPermiso() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(new FakeCommand("reload", "citycore.admin.reload"));
        registry.register(new FakeCommand("info", null));

        assertEquals(List.of("help", "info"), registry.suggestNames("", permissions()));
        assertEquals(List.of("reload"), registry.suggestNames("RE", permissions("citycore.admin.reload")));
        assertEquals(List.of(), registry.suggestNames("re", permissions()));
    }

    @Test
    void nombreRepetidoSeRechaza() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(new FakeCommand("info", null));

        assertThrows(IllegalStateException.class, () -> registry.register(new FakeCommand("info", null)));
    }

    @Test
    void nombresNoValidosSeRechazan() {
        CommandRegistry registry = new CommandRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.register(new FakeCommand("help", null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(new FakeCommand("Info", null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(new FakeCommand("set spawn", null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(new FakeCommand(" ", null)));
    }
}
