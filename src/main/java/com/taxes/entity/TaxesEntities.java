package com.taxes.entity;

import com.taxes.TaxesMod;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

// registers irs wither type and attributes.
public final class TaxesEntities {
	public static final ResourceKey<EntityType<?>> IRS_WITHER_KEY = ResourceKey.create(Registries.ENTITY_TYPE,
			Identifier.fromNamespaceAndPath(TaxesMod.MOD_ID, "irs_wither"));

	public static final EntityType<IrsWither> IRS_WITHER = Registry.register(BuiltInRegistries.ENTITY_TYPE, IRS_WITHER_KEY,
			EntityType.Builder.of(IrsWither::new, MobCategory.MONSTER)
					.sized(0.9f, 3.5f)
					.fireImmune()
					.clientTrackingRange(10)
					.updateInterval(2)
					.build(IRS_WITHER_KEY));

	private TaxesEntities() {
	}

	public static void register() {
		FabricDefaultAttributeRegistry.register(IRS_WITHER, IrsWither.createAttributes());
	}
}
