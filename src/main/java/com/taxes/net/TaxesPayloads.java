package com.taxes.net;

import com.taxes.TaxesMod;
import com.taxes.tax.TaxesEngine;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

// custom payloads; json inside for versioning.
public final class TaxesPayloads {
	private static final int MAX_JSON_LENGTH = 262144;

	private TaxesPayloads() {
	}

	// registers codecs and receivers.
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(OpenNotice.TYPE, OpenNotice.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CloseNotice.TYPE, CloseNotice.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenConfig.TYPE, OpenConfig.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TaxChoice.TYPE, TaxChoice.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RequestConfig.TYPE, RequestConfig.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SaveConfig.TYPE, SaveConfig.STREAM_CODEC);
		// handle on server thread to avoid races.
		ServerPlayNetworking.registerGlobalReceiver(TaxChoice.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> TaxesEngine.handleChoice(player, payload.noticeId(), payload.choice()));
		});
		ServerPlayNetworking.registerGlobalReceiver(RequestConfig.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> TaxesEngine.handleConfigRequest(player));
		});
		ServerPlayNetworking.registerGlobalReceiver(SaveConfig.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> TaxesEngine.handleConfigSave(player, payload.json()));
		});
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(TaxesMod.MOD_ID, path);
	}

	public record OpenNotice(String json) implements CustomPacketPayload {
		public static final Type<OpenNotice> TYPE = new Type<>(id("open_notice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenNotice> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> buf.writeUtf(payload.json(), MAX_JSON_LENGTH),
				buf -> new OpenNotice(buf.readUtf(MAX_JSON_LENGTH)));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record CloseNotice() implements CustomPacketPayload {
		public static final Type<CloseNotice> TYPE = new Type<>(id("close_notice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CloseNotice> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> {
				},
				buf -> new CloseNotice());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record OpenConfig(String json, boolean editable) implements CustomPacketPayload {
		public static final Type<OpenConfig> TYPE = new Type<>(id("open_config"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfig> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> {
					buf.writeBoolean(payload.editable());
					buf.writeUtf(payload.json(), MAX_JSON_LENGTH);
				},
				buf -> {
					boolean editable = buf.readBoolean();
					String json = buf.readUtf(MAX_JSON_LENGTH);
					return new OpenConfig(json, editable);
				});

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record TaxChoice(long noticeId, int choice) implements CustomPacketPayload {
		public static final Type<TaxChoice> TYPE = new Type<>(id("tax_choice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, TaxChoice> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> {
					buf.writeLong(payload.noticeId());
					buf.writeVarInt(payload.choice());
				},
				buf -> new TaxChoice(buf.readLong(), buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record RequestConfig() implements CustomPacketPayload {
		public static final Type<RequestConfig> TYPE = new Type<>(id("request_config"));
		public static final StreamCodec<RegistryFriendlyByteBuf, RequestConfig> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> {
				},
				buf -> new RequestConfig());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record SaveConfig(String json) implements CustomPacketPayload {
		public static final Type<SaveConfig> TYPE = new Type<>(id("save_config"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SaveConfig> STREAM_CODEC = StreamCodec.of(
				(buf, payload) -> buf.writeUtf(payload.json(), MAX_JSON_LENGTH),
				buf -> new SaveConfig(buf.readUtf(MAX_JSON_LENGTH)));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
