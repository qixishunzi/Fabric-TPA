package com.fabrictpa;

import java.util.Set;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.phys.Vec3;

public final class TpaCommands {
    private TpaCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, TeleportRequests requests) {
        // Only reuse the vanilla argument tree. Never change the server's /tp or /teleport.
        var vanilla = new CommandDispatcher<CommandSourceStack>();
        TeleportCommand.register(vanilla);
        var teleport = vanilla.getRoot().getChild("teleport");
        var arguments = new CommandDispatcher<CommandSourceStack>();
        teleport.getChildren().forEach(arguments.getRoot()::addChild);
        // In incomplete input, the single-entity branch can hide completions after the target.
        var suggestions = new CommandDispatcher<CommandSourceStack>();
        suggestions.getRoot().addChild(teleport.getChild("location"));
        suggestions.getRoot().addChild(teleport.getChild("targets"));

        var tpa = Commands.literal("tpa")
            .requires(source -> source.getEntity() instanceof ServerPlayer)
            .executes(context -> {
                var source = context.getSource();
                source.sendSuccess(() -> TpaMessages.help(source.permissions().hasPermission(Permissions.COMMANDS_OWNER)),
                    false);
                return Command.SINGLE_SUCCESS;
            })
            .then(Commands.literal("home")
                .executes(TpaCommands::teleportToHome))
            .then(Commands.literal("set")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_OWNER))
                .then(Commands.literal("home")
                    .executes(TpaCommands::setHome)))
            // Vanilla clients check selector permissions locally. Parse and suggest on the server instead.
            .then(Commands.argument("arguments", StringArgumentType.greedyString())
                .suggests((context, builder) -> suggestions.getCompletionSuggestions(suggestions.parse(
                    atArguments(builder.getInput(), builder.getStart()), withSelectors(context.getSource()))))
                .executes(context -> {
                    int start = context.getNodes().getLast().getRange().getStart();
                    var parsed = arguments.parse(atArguments(context.getInput(), start), withSelectors(context.getSource()));
                    Commands.validateParseResults(parsed);
                    if (parsed.getContext().getCommand() == null) {
                        throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument()
                            .createWithContext(parsed.getReader());
                    }
                    return requests.submit(TeleportPlan.resolve(context, parsed.getContext()));
                }));
        requests.registerActions(tpa);
        dispatcher.register(tpa);
    }

    private static StringReader atArguments(String input, int start) {
        StringReader reader = new StringReader(input);
        reader.setCursor(start);
        return reader;
    }

    private static CommandSourceStack withSelectors(CommandSourceStack source) {
        return source.withMaximumPermission(Permissions.COMMANDS_ENTITY_SELECTORS::equals);
    }

    private static int setHome(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        var world = player.level();
        Vec3 pos = player.position();
        FabricTpaMod.getHomeStorage(source.getServer()).setHome(player);
        source.sendSuccess(() -> TpaMessages.status("公共家已设置", ChatFormatting.GREEN, 0)
            .append("  ").append(TpaMessages.place(world, pos)), false);
        FabricTpaMod.LOGGER.info("{} set home at {} in {}.", player.getGameProfile().name(), pos,
            world.dimension().identifier());
        return Command.SINGLE_SUCCESS;
    }

    private static int teleportToHome(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        var storage = FabricTpaMod.getHomeStorage(source.getServer());
        var home = storage.getHome().orElseThrow(() -> TpaMessages.error("尚未设置公共家，请联系服主。"));
        ServerLevel world;
        try {
            world = storage.getWorld(home);
        } catch (IllegalStateException exception) {
            throw TpaMessages.error("公共家所在的维度已不存在，请联系服主重新设置。");
        }

        Vec3 pos = home.pos();
        if (!player.teleportTo(world, pos.x, pos.y, pos.z, Set.of(), home.yaw(), home.pitch(), false)) {
            throw TpaMessages.error("未能回到公共家，请稍后重试。");
        }
        var message = TpaMessages.status("回到公共家", ChatFormatting.GREEN, 0)
            .append("  ").append(TpaMessages.name(player)).append(" → ").append(TpaMessages.place(world, pos));
        for (var recipient : source.getServer().getPlayerList().getPlayers()) {
            recipient.sendSystemMessage(message);
        }
        FabricTpaMod.LOGGER.info("{} teleported home at {} in {}.", player.getGameProfile().name(), pos,
            world.dimension().identifier());
        return Command.SINGLE_SUCCESS;
    }
}
