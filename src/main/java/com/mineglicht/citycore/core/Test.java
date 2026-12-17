package com.mineglicht.citycore.core;

public class Test implements CoreModule {

    public void onEnable(){
        System.out.println("[CITYCORE]>>>>TestModule iniciado<<<<");
    }

    public void onDisable(){
        System.out.println("[CITYCORE]>>>>TestModule se ha detenido<<<<");
    }
}
