package com.fabrictpa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;

public final class FabricTpaMod implements ModInitializer {
    public static final String MOD_ID = "fabric_tpa";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static volatile HomeStorage homeStorage;

    @Override
    public void onInitialize() {
        TeleportRequests requests = new TeleportRequests();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            TpaCommands.register(dispatcher, requests)
        );

        ServerTickEvents.END_SERVER_TICK.register(server -> requests.expire());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> requests.disconnect(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> homeStorage = HomeStorage.load(server));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            requests.clear();
            homeStorage = null;
        });
    }

    public static HomeStorage getHomeStorage(MinecraftServer server) {
        HomeStorage storage = homeStorage;
        if (storage == null) {
            synchronized (FabricTpaMod.class) {
                storage = homeStorage;
                if (storage == null) {
                    storage = HomeStorage.load(server);
                    homeStorage = storage;
                }
            }
        }
        return storage;
    }
}
