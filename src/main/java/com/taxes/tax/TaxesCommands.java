package com.taxes.tax;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

// /taxes commands.
public final class TaxesCommands {
	private TaxesCommands() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("taxes")
				.then(Commands.literal("status")
						.executes(context -> status(context, context.getSource().getPlayerOrException()))
						.then(Commands.argument("player", EntityArgument.player())
								.executes(context -> {
									if (!rejectIfNotDebug(context)) {
										return 0;
									}
									return status(context, EntityArgument.getPlayer(context, "player"));
								})))
				.then(Commands.literal("trigger")
						.executes(context -> {
							if (!rejectIfNotDebug(context)) {
								return 0;
							}
							return trigger(context, context.getSource().getPlayerOrException());
						})
						.then(Commands.argument("player", EntityArgument.player())
								.executes(context -> {
									if (!rejectIfNotDebug(context)) {
										return 0;
									}
									return trigger(context, EntityArgument.getPlayer(context, "player"));
								})))
				.then(Commands.literal("clear")
						.executes(context -> {
							if (!rejectIfNotDebug(context)) {
								return 0;
							}
							return clear(context, context.getSource().getPlayerOrException());
						})
						.then(Commands.argument("player", EntityArgument.player())
								.executes(context -> {
									if (!rejectIfNotDebug(context)) {
										return 0;
									}
									return clear(context, EntityArgument.getPlayer(context, "player"));
								})))
				.then(Commands.literal("config")
						.executes(context -> {
							TaxesEngine.handleConfigRequest(context.getSource().getPlayerOrException());
							return 1;
						}))
				.then(Commands.literal("link")
						.then(Commands.literal("add")
								.executes(context -> TaxesEngine.linkAdd(context.getSource().getPlayerOrException()) ? 1 : 0))
						.then(Commands.literal("remove")
								.executes(context -> TaxesEngine.linkRemove(context.getSource().getPlayerOrException()) ? 1 : 0))
						.then(Commands.literal("list")
								.executes(context -> {
									for (Component line : TaxesEngine.linkList(context.getSource().getPlayerOrException())) {
										context.getSource().sendSuccess(() -> line, false);
									}
									return 1;
								}))
						.then(Commands.literal("clear")
								.executes(context -> {
									TaxesEngine.linkClear(context.getSource().getPlayerOrException());
									return 1;
								}))));
	}

	// gamemaster or singleplayer host only.
	private static boolean canDebug(CommandSourceStack source) {
		if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			return true;
		}
		ServerPlayer player = source.getPlayer();
		return player != null && TaxesEngine.canEditConfig(player);
	}

	private static boolean rejectIfNotDebug(CommandContext<CommandSourceStack> context) {
		if (canDebug(context.getSource())) {
			return true;
		}
		context.getSource().sendFailure(Component.literal("You do not have permission to run tax debug commands."));
		return false;
	}

	private static int status(CommandContext<CommandSourceStack> context, ServerPlayer target) {
		for (Component line : TaxesEngine.statusLines(target)) {
			context.getSource().sendSuccess(() -> line, false);
		}
		return 1;
	}

	private static int trigger(CommandContext<CommandSourceStack> context, ServerPlayer target) {
		boolean opened = TaxesEngine.forceAssessment(target);
		if (opened) {
			context.getSource().sendSuccess(
					() -> Component.literal("Triggered tax assessment for " + target.getPlainTextName() + "."), true);
			return 1;
		}
		return 0;
	}

	private static int clear(CommandContext<CommandSourceStack> context, ServerPlayer target) {
		TaxesEngine.clearPlayer(target);
		context.getSource().sendSuccess(
				() -> Component.literal("Cleared tax record for " + target.getPlainTextName() + "."), true);
		return 1;
	}
}
