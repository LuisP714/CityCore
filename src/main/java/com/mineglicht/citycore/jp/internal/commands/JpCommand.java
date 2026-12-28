package com.mineglicht.citycore.jp.internal.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.mineglicht.citycore.core.admin.AdminPermission;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.SubCommand;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.jp.internal.JpRepository;
import com.mineglicht.citycore.jp.internal.JpServiceImpl;

/**
 * /cc jp: tu saldo de JP y los que ganaste en total.
 * Con citycore.admin.jp además:
 *   /cc jp &lt;jugador&gt;                        saldo de otro jugador
 *   /cc jp give|take|set &lt;jugador&gt; &lt;cantidad&gt; dar, quitar (sin bajar de 0) o fijar
 *
 * Funciona también con jugadores desconectados: si su saldo no está en memoria,
 * se lee de la base de datos en su hilo y la operación se hace al llegar.
 */
public class JpCommand implements SubCommand {

    static final String ADMIN_PERMISSION = AdminPermission.admin("jp");
    private static final List<String> OPERATIONS = List.of("give", "take", "set");

    private final JpServiceImpl jp;
    private final JpRepository repository;
    private final DatabaseProvider database;
    private final Server server;
    private final Executor mainThread;
    private final AuditLog audit;
    private final MessageService messages;
    private final Logger logger;

    public JpCommand(JpServiceImpl jp, JpRepository repository, DatabaseProvider database, Server server,
                     Executor mainThread, AuditLog audit, MessageService messages, Logger logger) {
        this.jp = jp;
        this.repository = repository;
        this.database = database;
        this.server = server;
        this.mainThread = mainThread;
        this.audit = audit;
        this.messages = messages;
        this.logger = logger;
    }

    @Override
    public String getName() {
        return "jp";
    }

    @Override
    public String getPermission() {
        return AdminPermission.player("jp");
    }

    @Override
    public String getUsage() {
        return "[jugador | give|take|set <jugador> <cantidad>]";
    }

    @Override
    public String getDescription() {
        return "Muestra tu saldo de JP";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                UUID id = player.getUniqueId();
                messages.send(sender, "jp.balance", "amount", jp.getBalance(id), "total", jp.getTotalEarned(id));
            } else {
                messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            }
            return;
        }
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            messages.send(sender, "command.no-permission", "command", getName() + " " + args[0]);
            return;
        }
        String operation = args[0].toLowerCase(Locale.ROOT);
        if (!OPERATIONS.contains(operation)) {
            // /cc jp <jugador>
            withPlayer(sender, args[0], (id, name) ->
                    messages.send(sender, "jp.balance-other", "player", name, "amount", jp.getBalance(id),
                            "total", jp.getTotalEarned(id)));
            return;
        }
        if (args.length < 3) {
            messages.send(sender, "command.usage", "command", getName(), "usage", getUsage());
            return;
        }
        long minimum = operation.equals("set") ? 0 : 1;
        Optional<Long> amount = parseAmount(args[2], minimum);
        if (amount.isEmpty()) {
            messages.send(sender, "jp.invalid-amount", "min", minimum);
            return;
        }
        long value = amount.get();
        withPlayer(sender, args[1], (id, name) -> {
            String reason = "admin (" + sender.getName() + ")";
            switch (operation) {
                case "give" -> {
                    jp.add(id, value, reason);
                    messages.send(sender, "jp.given", "player", name, "amount", value, "balance", jp.getBalance(id));
                }
                case "take" -> {
                    long removed = jp.take(id, value, reason);
                    messages.send(sender, "jp.taken", "player", name, "amount", removed, "balance", jp.getBalance(id));
                }
                default -> {
                    jp.set(id, value, reason);
                    messages.send(sender, "jp.set", "player", name, "balance", jp.getBalance(id));
                }
            }
            audit.record(sender, "jp." + operation, "jugador=" + name + " cantidad=" + value
                    + " saldo=" + jp.getBalance(id));
        });
    }

    /** Acción sobre un jugador: (uuid, nombre). */
    private interface PlayerAction {
        void run(UUID playerId, String name);
    }

    /**
     * Busca al jugador por nombre (conectado, o que haya entrado alguna vez: sin
     * consultas a internet) y ejecuta la acción en el hilo principal con su saldo
     * ya en memoria.
     */
    private void withPlayer(CommandSender sender, String name, PlayerAction action) {
        Optional<OfflinePlayer> found = findPlayer(name);
        if (found.isEmpty()) {
            messages.send(sender, "jp.unknown-player", "player", name);
            return;
        }
        UUID id = found.get().getUniqueId();
        String displayName = found.get().getName() == null ? name : found.get().getName();
        if (jp.isLoaded(id)) {
            action.run(id, displayName);
            return;
        }
        Consumer<Throwable> onError = error -> {
            logger.log(Level.SEVERE, "No se pudo leer el saldo de JP de " + displayName + ".", error);
            messages.send(sender, "jp.load-error", "player", displayName);
        };
        database.submit(c -> repository.load(c, id)).whenCompleteAsync((loaded, error) -> {
            if (error != null) {
                onError.accept(error);
                return;
            }
            jp.putLoaded(loaded); // si mientras tanto se conectó, manda lo que ya hay en memoria
            action.run(id, displayName);
        }, mainThread);
    }

    private Optional<OfflinePlayer> findPlayer(String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return Optional.of(online);
        }
        // getOfflinePlayerIfCached no consulta a Mojang (getOfflinePlayer(nombre) podría bloquear el servidor).
        OfflinePlayer cached = server.getOfflinePlayerIfCached(name);
        return cached != null && cached.hasPlayedBefore() ? Optional.of(cached) : Optional.empty();
    }

    private static Optional<Long> parseAmount(String text, long minimum) {
        try {
            long value = Long.parseLong(text);
            return value >= minimum ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    @Override
    public List<String> suggest(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN_PERMISSION)) {
            return List.of();
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(OPERATIONS);
            server.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        } else if (args.length == 2 && OPERATIONS.contains(args[0].toLowerCase(Locale.ROOT))) {
            server.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
