package com.fabrictpa;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fabrictpa.mixin.TeleportCommandInvoker;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.commands.arguments.coordinates.RotationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;

record TeleportPlan(CommandSourceStack source, ServerPlayer sender, List<? extends Entity> targets,
                    Entity destination, Coordinates location, Coordinates rotation, LookAt facing) {
    static TeleportPlan resolve(CommandContext<CommandSourceStack> command,
                                CommandContextBuilder<CommandSourceStack> parsed) throws CommandSyntaxException {
        var source = command.getSource();
        var sender = source.getPlayerOrException();
        var context = parsed.build(command.getInput());
        var args = parsed.getArguments();
        var targets = args.containsKey("targets")
            ? List.copyOf(EntityArgument.getEntities(context, "targets")) : List.of(sender);
        if (args.containsKey("destination")) {
            var destination = EntityArgument.getEntity(context, "destination");
            // A selector such as @a includes the destination. Never teleport it to itself.
            var moving = targets.stream().filter(target -> target != destination).toList();
            if (moving.isEmpty()) throw TpaMessages.error("目标已在目的地，无需传送。");
            return new TeleportPlan(source, sender, moving, destination, null, null, null);
        }

        var location = Vec3Argument.getCoordinates(context, "location");
        if (!Level.isInSpawnableBounds(location.getBlockPos(source))) {
            throw TpaMessages.error("目标坐标超出传送范围。");
        }
        var rotation = args.containsKey("rotation") ? RotationArgument.getRotation(context, "rotation") : null;
        LookAt facing = null;
        if (args.containsKey("facingEntity")) {
            var anchor = args.containsKey("facingAnchor")
                ? EntityAnchorArgument.getAnchor(context, "facingAnchor") : EntityAnchorArgument.Anchor.FEET;
            facing = new LookAt.LookAtEntity(EntityArgument.getEntity(context, "facingEntity"), anchor);
        } else if (args.containsKey("facingLocation")) {
            facing = new LookAt.LookAtPosition(Vec3Argument.getVec3(context, "facingLocation"));
        }
        return new TeleportPlan(source, sender, targets, null, location, rotation, facing);
    }

    TeleportPlan withTargets(List<? extends Entity> selected) {
        return new TeleportPlan(source, sender, List.copyOf(selected), destination, location, rotation, facing);
    }

    Set<ServerPlayer> participants(Entity target) {
        var players = new HashSet<ServerPlayer>();
        if (destination instanceof ServerPlayer player) players.add(player);
        if (target instanceof ServerPlayer player) players.add(player);
        // A vehicle can carry players who were not selected explicitly.
        for (Entity passenger : target.getIndirectPassengers()) {
            if (passenger instanceof ServerPlayer player) players.add(player);
        }
        players.remove(sender);
        return Set.copyOf(players);
    }

    List<? extends Entity> validTargets(Set<ServerPlayer> approved) {
        if (!online(sender) || approved.stream().anyMatch(player -> !online(player))
            || (destination != null && destination.isRemoved())) return List.of();
        // A despawn or rider change affects this target only, even if other
        // targets were grouped with it for the same destination player.
        return targets.stream()
            .filter(target -> !target.isRemoved() && approved.equals(participants(target))).toList();
    }

    private boolean online(ServerPlayer player) {
        return !player.isRemoved() && source.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    int execute(int requestId, Set<ServerPlayer> participants) throws CommandSyntaxException {
        var quiet = source.withSuppressedOutput();
        int result = destination != null
            ? TeleportCommandInvoker.toEntity(quiet, targets, destination)
            : TeleportCommandInvoker.toPosition(quiet, targets, source.getLevel(), location, rotation, facing);
        if (result > 0) {
            sendResult(requestId, participants);
        }
        return result;
    }

    private void sendResult(int requestId, Set<ServerPlayer> participants) {
        var message = TpaMessages.success(this, requestId);
        // Vanilla's admin relay adds a second player name and italic brackets around the entire line.
        source.sendSuccess(() -> message, false);
        participants.forEach(player -> player.sendSystemMessage(message));
        if (source.isSilent() || !sender.commandSource().shouldInformAdmins()) return;

        var rules = source.getLevel().getGameRules();
        var players = source.getServer().getPlayerList();
        if (rules.get(GameRules.SEND_COMMAND_FEEDBACK)) {
            for (var player : players.getPlayers()) {
                if (player != sender && !participants.contains(player) && players.isOp(player.nameAndId())) {
                    player.sendSystemMessage(message);
                }
            }
        }
        if (rules.get(GameRules.LOG_ADMIN_COMMANDS)) {
            source.getServer().sendSystemMessage(message);
        }
    }
}
