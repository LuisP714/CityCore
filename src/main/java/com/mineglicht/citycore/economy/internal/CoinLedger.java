package com.mineglicht.citycore.economy.internal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider.SqlAction;

/**
 * GLICHTCOINS de los jugadores, fondos colectivos de las ciudades y tesoro del
 * Estado, en memoria.
 *
 * Regla de oro: el dinero no se crea ni se destruye, solo cambia de manos.
 * Siempre se cumple tesoro + saldos + fondos = total emitido. El único sitio
 * donde el total emitido sube es openAccount (cada jugador nuevo suma dinero al juego).
 *
 * - Todo está en memoria desde el arranque (un HashMap de unos 100 bytes por
 *   jugador o ciudad): así se puede consultar y pagar a jugadores desconectados
 *   (Vault, paso 6.4) sin leer la base de datos en el hilo principal.
 * - Una ciudad sin fondo guardado tiene 0: el fondo se crea con el primer ingreso.
 * - Hilos: casi todo ocurre en el hilo principal, pero algunos plugins llaman a
 *   Vault desde otros hilos. Por eso los métodos públicos son synchronized: si
 *   dos hilos llegan a la vez, uno espera al otro (sin competencia cuesta nanosegundos).
 * - Se guarda con el AsyncSaver: solo lo que cambió, en una misma transacción.
 */
public class CoinLedger implements AsyncSaver.SaveParticipant {

    /** Resultado de comprobar el total: tesoro + saldos + fondos debe ser igual al emitido. */
    public record Audit(long treasury, long balances, long funds, long totalIssued) {

        public boolean balanced() {
            return treasury + balances + funds == totalIssued;
        }

        /** Lo que sobra (positivo) o falta (negativo) respecto al total emitido. */
        public long difference() {
            return treasury + balances + funds - totalIssued;
        }
    }

    private final CoinRepository repository;

    private final Map<UUID, Long> balances = new HashMap<>();
    private final Map<UUID, Long> funds = new HashMap<>();
    private long treasury;
    private long totalIssued;
    private boolean loaded;

    // Pendiente de guardar.
    private final Set<UUID> dirtyBalances = new LinkedHashSet<>();
    private final Set<UUID> dirtyFunds = new LinkedHashSet<>();
    private final Set<UUID> deletedFunds = new LinkedHashSet<>();
    private boolean treasuryDirty;
    // Lo que llevaba la última copia, por si falla su escritura.
    private List<UUID> lastBalances = List.of();
    private List<UUID> lastFunds = List.of();
    private List<UUID> lastDeleted = List.of();
    private boolean lastTreasury;

    public CoinLedger(CoinRepository repository) {
        this.repository = repository;
    }

    /**
     * Pone en memoria lo leído de la base de datos. Si el tesoro aún no existe
     * (primer arranque), se crea con base: ese dinero es el primero del juego.
     */
    public synchronized void load(Map<UUID, Long> storedBalances, Map<UUID, Long> storedFunds,
                     Optional<CoinRepository.Treasury> storedTreasury, long base) {
        requireNonNegative(base);
        balances.clear();
        balances.putAll(storedBalances);
        funds.clear();
        funds.putAll(storedFunds);
        if (storedTreasury.isPresent()) {
            treasury = storedTreasury.get().balance();
            totalIssued = storedTreasury.get().totalIssued();
        } else {
            treasury = base;
            totalIssued = base;
            treasuryDirty = true;
        }
        loaded = true;
    }

    // ---------- Consultas ----------

    /** true si el jugador ya tiene cuenta (entró alguna vez desde que existe la economía). */
    public synchronized boolean hasAccount(UUID playerId) {
        requireLoaded();
        return balances.containsKey(playerId);
    }

    /** Saldo del jugador (0 si no tiene cuenta). */
    public synchronized long balance(UUID playerId) {
        requireLoaded();
        return balances.getOrDefault(playerId, 0L);
    }

    /** Fondo colectivo de la ciudad (0 si nunca tuvo). */
    public synchronized long fund(UUID cityId) {
        requireLoaded();
        return funds.getOrDefault(cityId, 0L);
    }

    /** true si queda un fondo guardado de la ciudad (aunque sea 0). */
    public synchronized boolean hasFund(UUID cityId) {
        requireLoaded();
        return funds.containsKey(cityId);
    }

    /** Ids de todas las cuentas (copia). */
    public synchronized List<UUID> accountIds() {
        requireLoaded();
        return List.copyOf(balances.keySet());
    }

    public synchronized long treasury() {
        requireLoaded();
        return treasury;
    }

    public synchronized long totalIssued() {
        requireLoaded();
        return totalIssued;
    }

    /** Comprueba el total. Recorre todos los saldos: solo al arrancar y por comando, nunca durante el juego. */
    public synchronized Audit audit() {
        requireLoaded();
        return new Audit(treasury, sum(balances), sum(funds), totalIssued);
    }

    private static long sum(Map<UUID, Long> amounts) {
        long total = 0;
        for (long amount : amounts.values()) {
            total = Math.addExact(total, amount);
        }
        return total;
    }

    // ---------- Jugadores ----------

    /**
     * Abre la cuenta de un jugador nuevo: el tesoro y el total emitido suben
     * perNewPlayer, y el jugador recibe startingBalance del tesoro (o lo que
     * quede, si el tesoro no llega: nunca queda negativo).
     *
     * @return lo que recibió el jugador, o vacío si ya tenía cuenta
     */
    public synchronized Optional<Long> openAccount(UUID playerId, long perNewPlayer, long startingBalance) {
        requireNonNegative(perNewPlayer);
        requireNonNegative(startingBalance);
        if (hasAccount(playerId)) {
            return Optional.empty();
        }
        totalIssued = Math.addExact(totalIssued, perNewPlayer);
        setTreasury(Math.addExact(treasury, perNewPlayer));
        long given = Math.min(startingBalance, treasury);
        setTreasury(treasury - given);
        setBalance(playerId, given);
        return Optional.of(given);
    }

    /**
     * Paga del tesoro al jugador (premios, y en el 6.4 los pagos de otros
     * plugins). Todo o nada: si el tesoro no llega, no cambia nada.
     *
     * @return true si se pagó
     */
    public synchronized boolean payFromTreasury(UUID playerId, long amount) {
        requireNonNegative(amount);
        requireAccount(playerId);
        if (treasury < amount) {
            return false;
        }
        setTreasury(treasury - amount);
        setBalance(playerId, balance(playerId) + amount);
        return true;
    }

    /**
     * Cobra al jugador para el tesoro (sanciones, y en el 6.4 los cobros de otros
     * plugins). Todo o nada: si el saldo no llega, no cambia nada.
     *
     * @return true si se cobró
     */
    public synchronized boolean payToTreasury(UUID playerId, long amount) {
        requireNonNegative(amount);
        requireAccount(playerId);
        long balance = balance(playerId);
        if (balance < amount) {
            return false;
        }
        // Nada pasa del total emitido, así que las sumas no se desbordan.
        setTreasury(treasury + amount);
        setBalance(playerId, balance - amount);
        return true;
    }

    /**
     * Crea una cuenta vacía SIN emitir dinero: para cuentas que otros plugins crean
     * por Vault y que no son de un jugador real (bancos, jugadores que nunca entraron).
     *
     * @return true si se creó (false si ya existía)
     */
    public synchronized boolean createEmptyAccount(UUID accountId) {
        if (hasAccount(accountId)) {
            return false;
        }
        setBalance(accountId, 0);
        return true;
    }

    /** Sanción: quita hasta amount (sin bajar de 0) para el tesoro, en un solo paso. @return lo que se quitó */
    public synchronized long takeToTreasury(UUID playerId, long amount) {
        long taken = Math.min(amount, balance(playerId));
        payToTreasury(playerId, taken);
        return taken;
    }

    // ---------- Fondos de las ciudades ----------

    /**
     * Cobra del fondo de la ciudad para el tesoro (expansión, y más adelante
     * subir de nivel y mejorar el Gólem). Todo o nada.
     *
     * @return true si se cobró
     */
    public synchronized boolean fundToTreasury(UUID cityId, long amount) {
        requireNonNegative(amount);
        long fund = fund(cityId);
        if (fund < amount) {
            return false;
        }
        setTreasury(treasury + amount);
        setFund(cityId, fund - amount);
        return true;
    }

    /** Quita hasta amount (sin bajar de 0) del fondo para el tesoro, en un solo paso. @return lo que se quitó */
    public synchronized long takeFundToTreasury(UUID cityId, long amount) {
        long taken = Math.min(amount, fund(cityId));
        fundToTreasury(cityId, taken);
        return taken;
    }

    /**
     * Paga del tesoro al fondo de la ciudad (devolución de un cobro, premios).
     * Todo o nada: si el tesoro no llega, no cambia nada.
     *
     * @return true si se pagó
     */
    public synchronized boolean treasuryToFund(UUID cityId, long amount) {
        requireNonNegative(amount);
        requireLoaded();
        if (treasury < amount) {
            return false;
        }
        setTreasury(treasury - amount);
        setFund(cityId, fund(cityId) + amount);
        return true;
    }

    /**
     * Un jugador pasa dinero suyo al fondo de una ciudad (donación). Todo o nada.
     *
     * @return true si se pasó
     */
    public synchronized boolean donate(UUID playerId, UUID cityId, long amount) {
        requireNonNegative(amount);
        requireAccount(playerId);
        long balance = balance(playerId);
        if (balance < amount) {
            return false;
        }
        setBalance(playerId, balance - amount);
        setFund(cityId, fund(cityId) + amount);
        return true;
    }

    /**
     * Cierra el fondo de una ciudad eliminada: lo que tenga vuelve al tesoro y
     * el fondo se borra (también de la base de datos, en el próximo guardado).
     *
     * @return lo que volvió al tesoro
     */
    public synchronized long closeFund(UUID cityId) {
        Long fund = funds.remove(cityId);
        if (fund == null) {
            return 0;
        }
        setTreasury(treasury + fund);
        dirtyFunds.remove(cityId);
        deletedFunds.add(cityId);
        return fund;
    }

    // ---------- Cambios ----------

    private void setTreasury(long amount) {
        treasury = amount;
        treasuryDirty = true;
    }

    private void setBalance(UUID playerId, long amount) {
        balances.put(playerId, amount);
        dirtyBalances.add(playerId);
    }

    private void setFund(UUID cityId, long amount) {
        funds.put(cityId, amount);
        dirtyFunds.add(cityId);
        deletedFunds.remove(cityId);
    }

    private void requireAccount(UUID playerId) {
        if (!hasAccount(playerId)) {
            throw new IllegalStateException("El jugador " + playerId + " no tiene cuenta de GLICHTCOINS.");
        }
    }

    private void requireLoaded() {
        if (!loaded) {
            throw new IllegalStateException("Los saldos de GLICHTCOINS aún no se han cargado.");
        }
    }

    private static void requireNonNegative(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("La cantidad no puede ser negativa: " + amount);
        }
    }

    // ---------- Guardado (AsyncSaver) ----------

    @Override
    public synchronized SqlAction snapshot() {
        if (dirtyBalances.isEmpty() && dirtyFunds.isEmpty() && deletedFunds.isEmpty() && !treasuryDirty) {
            return null;
        }
        List<CoinRepository.Balance> balanceRows = rows(dirtyBalances, balances);
        List<CoinRepository.Balance> fundRows = rows(dirtyFunds, funds);
        List<UUID> deleted = new ArrayList<>(deletedFunds);
        CoinRepository.Treasury treasuryRow = treasuryDirty ? new CoinRepository.Treasury(treasury, totalIssued) : null;

        lastBalances = new ArrayList<>(dirtyBalances);
        lastFunds = new ArrayList<>(dirtyFunds);
        lastDeleted = deleted;
        lastTreasury = treasuryDirty;
        dirtyBalances.clear();
        dirtyFunds.clear();
        deletedFunds.clear();
        treasuryDirty = false;

        return connection -> {
            repository.saveBalances(connection, balanceRows);
            repository.saveFunds(connection, fundRows);
            repository.deleteFunds(connection, deleted);
            if (treasuryRow != null) {
                repository.saveTreasury(connection, treasuryRow);
            }
        };
    }

    private static List<CoinRepository.Balance> rows(Set<UUID> ids, Map<UUID, Long> amounts) {
        List<CoinRepository.Balance> rows = new ArrayList<>();
        for (UUID id : ids) {
            rows.add(new CoinRepository.Balance(id, amounts.get(id)));
        }
        return rows;
    }

    @Override
    public synchronized void onSaveFailed() {
        dirtyBalances.addAll(lastBalances);
        for (UUID id : lastFunds) {
            if (funds.containsKey(id)) { // si se cerró después, ya está apuntado para borrar
                dirtyFunds.add(id);
            }
        }
        for (UUID id : lastDeleted) {
            if (!funds.containsKey(id)) { // si se volvió a crear después, manda el fondo nuevo
                deletedFunds.add(id);
            }
        }
        treasuryDirty |= lastTreasury;
    }
}
