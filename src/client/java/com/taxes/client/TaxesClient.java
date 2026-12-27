package com.taxes.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.taxes.TaxesMod;
import com.taxes.data.TaxNotice;
import com.taxes.entity.IrsWither;
import com.taxes.entity.TaxesEntities;
import com.taxes.net.TaxesPayloads;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.WitherBossRenderer;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

public final class TaxesClient implements ClientModInitializer {
	private static KeyMapping configKey;

	@Override
	public void onInitializeClient() {
		registerRenderer();
		configKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.taxes.config", InputConstants.KEY_K, KeyMapping.Category.MISC));

		ClientPlayNetworking.registerGlobalReceiver(TaxesPayloads.OpenNotice.TYPE, (payload, context) -> {
			TaxNotice notice = TaxNotice.fromJson(payload.json());
			if (notice != null) {
				NoticeGuard.onNoticeReceived(notice);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TaxesPayloads.CloseNotice.TYPE,
				(payload, context) -> NoticeGuard.onServerClosedNotice(context.client()));
		ClientPlayNetworking.registerGlobalReceiver(TaxesPayloads.OpenConfig.TYPE, (payload, context) ->
				context.client().setScreenAndShow(new TaxConfigScreen(payload.json(), payload.editable())));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (configKey.consumeClick()) {
				if (client.player != null) {
					ClientPlayNetworking.send(new TaxesPayloads.RequestConfig());
				}
			}
			NoticeGuard.tick(client);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> NoticeGuard.reset());
	}

	// irs wither uses vanilla wither model.
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static void registerRenderer() {
		EntityRendererProvider<IrsWither> provider = new EntityRendererProvider<IrsWither>() {
			@Override
			public EntityRenderer<IrsWither, ?> create(EntityRendererProvider.Context context) {
				return castRenderer(new WitherBossRenderer(context));
			}
		};
		Identifier id = TaxesEntities.IRS_WITHER_KEY.identifier();
		ResourceKey<Registry<EntityRendererProvider<?>>> registryKey = ClientRegistries.ENTITY_RENDERER;
		ResourceKey<EntityRendererProvider<?>> key = ResourceKey.create(registryKey, id);
		WritableRegistry<EntityRendererProvider<?>> registry = (WritableRegistry) BuiltInClientRegistries.ENTITY_RENDERER;
		Registry.register(registry, key, (EntityRendererProvider) provider);
		TaxesMod.LOGGER.info("registered renderer for {}", id);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static EntityRenderer<IrsWither, ?> castRenderer(EntityRenderer<?, ?> renderer) {
		return (EntityRenderer) renderer;
	}
}
