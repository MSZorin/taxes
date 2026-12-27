package com.taxes;

import com.taxes.entity.IrsWither;
import com.taxes.entity.TaxesEntities;
import com.taxes.net.TaxesPayloads;
import com.taxes.tax.TaxesCommands;
import com.taxes.tax.TaxesEngine;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import net.minecraft.server.level.ServerPlayer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TaxesMod implements ModInitializer {
	public static final String MOD_ID = "taxes";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		TaxesEntities.register();
		TaxesPayloads.register();

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> TaxesCommands.register(dispatcher));

		ServerLifecycleEvents.SERVER_STARTED.register(TaxesEngine::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(TaxesEngine::onServerStopping);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register(
				(server, resourceManager, success) -> TaxesEngine.onDataPackReload(server, success));

		ServerTickEvents.END_SERVER_TICK.register(TaxesEngine::onServerTick);

		ServerPlayerEvents.JOIN.register(TaxesEngine::onPlayerJoin);
		ServerPlayerEvents.LEAVE.register(TaxesEngine::onPlayerLeave);
		EntitySleepEvents.STOP_SLEEPING.register((entity, bedPos) -> {
			if (entity instanceof ServerPlayer player) {
				TaxesEngine.onPlayerWake(player);
			}
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register(
				(entity, source, amount) -> !(entity instanceof IrsWither));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				TaxesEngine.onPlayerDeath(player);
			}
		});

		LOGGER.info("taxes loaded");
	}
}
