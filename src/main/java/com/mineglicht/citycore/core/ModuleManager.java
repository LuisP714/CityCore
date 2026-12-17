package com.mineglicht.citycore.core;

import java.util.ArrayList;
import java.util.List;

public class ModuleManager {

    private final List<CoreModule> modules = new ArrayList<>();

    public void registerModule(CoreModule module){
        if(module==null){
            throw new IllegalArgumentException("El módulo no puede ser null.");
        }
        if (modules.contains(module)) {
            throw new IllegalStateException("El módulo ya está registrado.");
        }
        modules.add(module);
    }

    public void enableModules(){
        for(CoreModule module : modules){
            module.onEnable();
        }
    }

    public void disableModules(){
        for(int i= modules.size() -1; i>=0; i--){
            modules.get(i).onDisable();
        }
    }
}
