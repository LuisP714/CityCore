package com.mineglicht.citycore;

import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import com.mineglicht.citycore.ability.internal.AbilityModule;
import com.mineglicht.citycore.cities.internal.CitiesModule;
import com.mineglicht.citycore.citizenship.internal.CitizenshipModule;
import com.mineglicht.citycore.core.admin.AuditLog;
import com.mineglicht.citycore.core.command.CcCommand;
import com.mineglicht.citycore.core.command.CommandRegistry;
import com.mineglicht.citycore.core.command.ReloadCommand;
import com.mineglicht.citycore.core.config.ConfigManager;
import com.mineglicht.citycore.core.config.ReloadRegistry;
import com.mineglicht.citycore.core.deletion.CityDataRegistry;
import com.mineglicht.citycore.core.message.MessageService;
import com.mineglicht.citycore.core.module.ModuleManager;
import com.mineglicht.citycore.core.service.ServiceRegistry;
import com.mineglicht.citycore.core.storage.AsyncSaver;
import com.mineglicht.citycore.core.storage.DatabaseProvider;
import com.mineglicht.citycore.core.storage.MigrationRunner;
import com.mineglicht.citycore.core.timer.PersistentTimerService;
import com.mineglicht.citycore.economy.internal.EconomyModule;
import com.mineglicht.citycore.infection.internal.InfectionModule;
import com.mineglicht.citycore.items.internal.ItemsModule;
import com.mineglicht.citycore.integration.region.RegionModule;
import com.mineglicht.citycore.integration.residence.ResidenceModule;
import com.mineglicht.citycore.jp.internal.JpModule;
import com.mineglicht.citycore.progression.internal.ProgressionModule;
import com.mineglicht.citycore.reward.internal.RewardModule;
import com.mineglicht.citycore.security.internal.SecurityModule;

public final class CityCore extends JavaPlugin {
    private ModuleManager moduleManager;
    private ServiceRegistry services;
    private DatabaseProvider database;
    private AsyncSaver saver;

    @Override
    public void onEnable() {
        getLogger().info("Iniciando CityCore...");

        services = new ServiceRegistry(); //REGISTRO DE SERVICIOS: se pasa a los módulos que lo necesiten
        moduleManager=new ModuleManager(getLogger()); //CREAR EL ADMINISTRADOR DE MODULOS

        try {
            // Configuración antes que los módulos: los módulos leen sus valores en onLoad/onEnable.
            // Se usa ConfigManager y no getConfig() de Bukkit, para tener errores claros.
            ConfigManager config = new ConfigManager(
                    getDataFolder().toPath().resolve("config.yml"),
                    () -> getResource("config.yml"));
            config.load();
            services.register(ConfigManager.class, config);
            getLogger().info("Configuración cargada (config.yml).");

            // Mensajes para el jugador (messages.yml, formato MiniMessage).
            MessageService messages = new MessageService(
                    getDataFolder().toPath().resolve("messages.yml"),
                    () -> getResource("messages.yml"), getLogger());
            messages.load();
            services.register(MessageService.class, messages);

            // Base de datos: un hilo propio; los módulos la usan desde sus repositorios.
            database = new DatabaseProvider(
                    getDataFolder().toPath().resolve(config.getString("storage.file")), getLogger());
            database.open();
            services.register(DatabaseProvider.class, database);
            MigrationRunner migrations = new MigrationRunner(database);
            services.register(MigrationRunner.class, migrations);
            // Si un guardado falla, el aviso a los módulos se ejecuta en el hilo principal.
            saver = new AsyncSaver(database, getLogger(), task -> getServer().getScheduler().runTask(this, task));
            services.register(AsyncSaver.class, saver);

            // Temporizadores: se cargan antes de los módulos para que estos puedan consultarlos.
            PersistentTimerService timers =
                    new PersistentTimerService(database, migrations, getLogger(), System::nanoTime);
            timers.load();
            services.register(PersistentTimerService.class, timers);
            saver.register("core.timers", timers);

            // Auditoría de operaciones de administración (se guarda por lotes con el AsyncSaver).
            AuditLog audit = new AuditLog(migrations, getLogger(), System::currentTimeMillis);
            audit.load();
            services.register(AuditLog.class, audit);
            saver.register("core.audit", audit);

            // Comandos: /cc consulta el registro en cada uso; los módulos añaden sus
            // subcomandos en su onEnable con services.get(CommandRegistry.class).register(...).
            CommandRegistry commands = new CommandRegistry();
            services.register(CommandRegistry.class, commands);
            // Archivos de /cc reload: primero los mensajes (el resultado sale ya con los textos
            // nuevos). Los módulos con archivo propio (economy.yml) se apuntan en su onLoad.
            ReloadRegistry reloadable = new ReloadRegistry();
            reloadable.register("messages.yml", messages::reload);
            reloadable.register("config.yml", config::reload);
            services.register(ReloadRegistry.class, reloadable);
            commands.register(new ReloadCommand(reloadable, audit, messages));
            registerCommand(CcCommand.LABEL, "Comandos de CityCore", new CcCommand(commands, getLogger(), messages));

            // Eliminación de ciudades: cada módulo con datos de ciudad se apunta aquí en su onEnable.
            services.register(CityDataRegistry.class, new CityDataRegistry());

            //>>>> REGISTRA LOS MODULOS <<<<
            // Economía (SYS-05) y progresión (SYS-06, depende de economy y jp).
            moduleManager.registerModule(new EconomyModule(services, getLogger(), this));
            moduleManager.registerModule(new ProgressionModule(services, getLogger(), this));
            // Sistema de habilidades (paso 9.2): las lanzan el Gólem y los infectados. Solo depende de core.
            moduleManager.registerModule(new AbilityModule(services, getLogger(), this));
            // Región de cada ciudad con WorldGuard (si no está instalado, un adaptador de respaldo).
            moduleManager.registerModule(new RegionModule(services, getLogger(), getServer()));
            // Ciudades (SYS-01). Recibe el plugin (tareas repetidas: bordes con partículas),
            // cómo ejecutar en el hilo principal y cómo lanzar eventos.
            moduleManager.registerModule(new CitiesModule(services, getLogger(), this,
                    task -> getServer().getScheduler().runTask(this, task),
                    getServer().getPluginManager()::callEvent));
            // JP (SYS-03). Solo depende de core.
            moduleManager.registerModule(new JpModule(services, getLogger(), this,
                    getServer().getPluginManager()::callEvent));
            // Ciudadanía (SYS-02). Depende de cities y jp; registra CitizenLookup para SYS-01.
            // Recibe el plugin para registrar sus listeners (fase inicial).
            moduleManager.registerModule(new CitizenshipModule(services, getLogger(), this,
                    getServer().getPluginManager()::callEvent));
            // Integración con Residence: casas de los jugadores dentro de su ciudad. Depende de cities.
            moduleManager.registerModule(new ResidenceModule(services, getLogger(), this));
            // Seguridad (SYS-04). Depende de cities, region y residence; registra SiegeService.
            moduleManager.registerModule(new SecurityModule(services, getLogger(), this,
                    getServer().getPluginManager()::callEvent));
            // Infección del mundo (paso 11). Depende de cities y jp.
            moduleManager.registerModule(new InfectionModule(services, getLogger(), this));
            moduleManager.registerModule(new RewardModule(services, getLogger(), this));
            // Ítems personalizados (SYS-08 provisional, paso 8.1): items.yml y /cc give. Solo depende de core.
            moduleManager.registerModule(new ItemsModule(services, getLogger(), this));
            //         >>>>><<<<

            moduleManager.enableModules(); //INICIALIZAR LOS MODULOS REGISTRADOS

            // Guardado automático cada storage.save-interval segundos (1 segundo = 20 ticks).
            int saveInterval = config.getInt("storage.save-interval");
            if (saveInterval < 1) {
                throw new IllegalStateException("La clave 'storage.save-interval' de config.yml debe ser al menos 1.");
            }
            long ticks = saveInterval * 20L;
            getServer().getScheduler().runTaskTimer(this, saver::saveNow, ticks, ticks);

            // Comprobación de temporizadores una vez por segundo (después de activar los
            // módulos: ya registraron qué hacer cuando vence cada tipo).
            getServer().getScheduler().runTaskTimer(this, timers::tick, 20L, 20L);
        } catch (RuntimeException e) {
            // Falta una dependencia, hay un ciclo o un módulo falló al iniciar:
            // mostramos el motivo y desactivamos el plugin en vez de dejarlo a medias.
            getLogger().log(Level.SEVERE, "No se pudo iniciar CityCore: " + e.getMessage(), e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("CityCore se ha inicializado correctamente.");
    }

    @Override
    public void onDisable() {
        getLogger().info("Deteniendo CityCore...");

        if(moduleManager != null){
            moduleManager.disableModules();
        }
        if (saver != null) {
            // Último guardado: el servidor espera a que termine para no perder datos.
            saver.shutdown();
        }
        if (database != null) {
            database.close();
        }
        if (services != null) {
            // Después de apagar los módulos: mientras se apagan aún pueden usar servicios.
            services.clear();
        }

        getLogger().info("CITYCORE se ha detenido.");
    }

    public ModuleManager getModuleManager(){
        return moduleManager;
    }
}
