package com.taxes.tax;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import com.taxes.TaxesMod;
import com.taxes.config.TaxConfig;
import com.taxes.data.TaxWorldData;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

// reads/writes <world>/taxes/ json files.
public final class TaxStore {
	private static final Gson STATE_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private TaxStore() {
	}

	public static Path directory(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("taxes");
	}

	public static TaxConfig loadConfig(MinecraftServer server) {
		Path file = directory(server).resolve("config.json");
		String raw = read(file);
		if (raw == null) {
			TaxConfig defaults = new TaxConfig();
			saveConfig(server, defaults);
			return defaults;
		}
		return TaxConfig.fromJson(raw);
	}

	public static void saveConfig(MinecraftServer server, TaxConfig config) {
		write(directory(server).resolve("config.json"), config.toJson());
	}

	public static TaxWorldData loadState(MinecraftServer server) {
		String raw = read(directory(server).resolve("state.json"));
		TaxWorldData data = null;
		if (raw != null && !raw.isBlank()) {
			try {
				data = STATE_GSON.fromJson(raw, TaxWorldData.class);
			} catch (RuntimeException exception) {
				TaxesMod.LOGGER.error("could not parse taxes state file, starting fresh", exception);
			}
		}
		if (data == null) {
			data = new TaxWorldData();
		}
		data.sanitize();
		return data;
	}

	public static void saveState(MinecraftServer server, TaxWorldData data) {
		write(directory(server).resolve("state.json"), STATE_GSON.toJson(data));
	}

	private static String read(Path file) {
		try {
			if (!Files.isRegularFile(file)) {
				return null;
			}
			return Files.readString(file, StandardCharsets.UTF_8);
		} catch (IOException exception) {
			TaxesMod.LOGGER.error("could not read {}", file, exception);
			return null;
		}
	}

	private static void write(Path file, String content) {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, content, StandardCharsets.UTF_8);
			try {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException atomicUnsupported) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException exception) {
			TaxesMod.LOGGER.error("could not write {}", file, exception);
		}
	}
}
