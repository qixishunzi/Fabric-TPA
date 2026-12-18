package com.fabrictpa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;

import static com.fabrictpa.TpaMessages.error;
import static net.minecraft.ChatFormatting.*;

// All accesses are on the server thread. A response button identifies one specific request.
final class TeleportRequests {
    private static final int TIMEOUT_SECONDS = 60;
    private final Map<Integer, Request> pending = new HashMap<>();
    private int nextId = 1;

    // One chat ID, but independent moves. Only targets with exactly the same
    // approvers can travel together (for example a mount and its rider).
    private record Move(TeleportPlan plan, Set<ServerPlayer> required) {}

    private record Request(int id, ServerPlayer sender, List<Move> moves,
                           Set<ServerPlayer> waiting, long deadline) {
        Set<ServerPlayer> participants() {
            var players = new HashSet<ServerPlayer>();
            for (var move : moves) players.addAll(move.required);
            return players;
        }

        void notifyRemaining(String text, ChatFormatting color) {
            var message = TpaMessages.status(text, color, id);
            sender.sendSystemMessage(message);
            participants().forEach(player -> player.sendSystemMessage(message));
        }
    }

    void registerActions(LiteralArgumentBuilder<CommandSourceStack> tpa) {
        tpa.then(response("accept", true))
            .then(response("deny", false))
            .then(Commands.literal("cancel")
                .executes(context -> cancel(context.getSource().getPlayerOrException(), 0))
                .then(Commands.argument("id", IntegerArgumentType.integer(1))
                    .executes(context -> cancel(context.getSource().getPlayerOrException(),
                        IntegerArgumentType.getInteger(context, "id")))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> response(String action, boolean accept) {
        return Commands.literal(action)
            .executes(context -> reply(context.getSource().getPlayerOrException(), 0, accept))
            .then(Commands.argument("id", IntegerArgumentType.integer(1))
                .executes(context -> reply(context.getSource().getPlayerOrException(),
                    IntegerArgumentType.getInteger(context, "id"), accept)));
    }

    int submit(TeleportPlan plan) throws CommandSyntaxException {
        var groups = new LinkedHashMap<Set<ServerPlayer>, List<Entity>>();
        for (var target : plan.targets()) {
            groups.computeIfAbsent(plan.participants(target), key -> new ArrayList<>()).add(target);
        }
        var immediate = groups.remove(Set.of());
        if (groups.isEmpty()) return plan.execute(0, Set.of());

        expire();
        var previous = outgoing(plan.sender());
        if (previous != null) {
            throw error("申请 #" + previous.id + " 仍在等待回复，可用 /tpa cancel 撤销。");
        }

        var moves = new ArrayList<Move>();
        var invited = new HashMap<ServerPlayer, List<Entity>>();
        var deferred = new ArrayList<Entity>();
        groups.forEach((required, targets) -> {
            moves.add(new Move(plan.withTargets(targets), required));
            deferred.addAll(targets);
            for (var player : required) {
                invited.computeIfAbsent(player, key -> new ArrayList<>()).addAll(targets);
            }
        });
        // Check the outgoing limit before making any part of this command take effect.
        if (immediate != null) plan.withTargets(immediate).execute(0, Set.of());
        int id = nextId++;
        pending.put(id, new Request(id, plan.sender(), moves, new HashSet<>(invited.keySet()),
            Util.getMillis() + TIMEOUT_SECONDS * 1000L));
        invited.forEach((player, targets) -> player.sendSystemMessage(
            TpaMessages.incoming(plan.withTargets(targets), player, id, TIMEOUT_SECONDS)));
        plan.sender().sendSystemMessage(TpaMessages.outgoing(plan.withTargets(deferred), id, TIMEOUT_SECONDS,
            invited.size(), moves.size() > 1));
        return Command.SINGLE_SUCCESS;
    }

    private int reply(ServerPlayer player, int id, boolean accept) throws CommandSyntaxException {
        expire();
        var matches = pending.values().stream()
            .filter(r -> (id == 0 || r.id == id) && r.waiting.contains(player)).toList();
        if (matches.isEmpty()) {
            throw error(id == 0 ? "没有需要回复的申请。" : "申请 #" + id + " 已失效或无需你回复。");
        }
        if (matches.size() > 1) {
            throw error("有 " + matches.size() + " 条待回复的申请，请点击对应按钮或指定编号。");
        }
        var request = matches.getFirst();
        if (!accept) {
            decline(request, player, false);
            return Command.SINGLE_SUCCESS;
        }

        request.waiting.remove(player);
        // Retire ready moves before invoking vanilla. A stale button cannot run them again.
        var ready = new ArrayList<Move>();
        request.moves.removeIf(move -> {
            if (!Collections.disjoint(move.required, request.waiting)) return false;
            ready.add(move);
            return true;
        });
        if (ready.isEmpty()) {
            player.sendSystemMessage(TpaMessages.status("已同意", GREEN, request.id)
                .append("  等待相关玩家确认"));
            return Command.SINGLE_SUCCESS;
        }
        if (request.moves.isEmpty()) pending.remove(request.id);
        int result = 0;
        for (var move : ready) {
            var valid = move.plan.validTargets(move.required);
            int skipped = move.plan.targets().size() - valid.size();
            if (skipped > 0) {
                failed(request, move, "目标状态已变化，已跳过 " + skipped + " 个目标");
                if (valid.isEmpty()) continue;
            }
            try {
                int moved = move.plan.withTargets(valid).execute(request.id, move.required);
                if (moved <= 0) failed(request, move, "传送失败");
                result += moved;
            } catch (CommandSyntaxException exception) {
                failed(request, move, "传送失败");
                FabricTpaMod.LOGGER.warn("Teleport #{} failed: {}", request.id, exception.getMessage());
            }
        }
        return result;
    }

    private void failed(Request request, Move move, String reason) {
        var message = TpaMessages.status(reason, RED, request.id);
        request.sender.sendSystemMessage(message);
        move.required.forEach(player -> player.sendSystemMessage(message));
    }

    private void decline(Request request, ServerPlayer player, boolean offline) {
        var affected = request.participants();
        request.moves.removeIf(move -> move.required.contains(player));
        var remaining = request.participants();
        request.waiting.retainAll(remaining);
        if (request.moves.isEmpty()) pending.remove(request.id);

        affected.removeAll(remaining);
        affected.remove(player);
        var message = TpaMessages.status(offline ? "玩家已离线" : "申请被拒绝", offline ? YELLOW : RED, request.id)
            .append("  ").append(TpaMessages.name(player));
        request.sender.sendSystemMessage(request.waiting.isEmpty() ? message
            : message.copy().append("  ·  还有 " + request.waiting.size() + " 人未回复"));
        if (!offline) player.sendSystemMessage(TpaMessages.status("已拒绝", RED, request.id));
        affected.forEach(other -> other.sendSystemMessage(message));
    }

    private Request outgoing(ServerPlayer player) {
        return pending.values().stream().filter(r -> r.sender == player).findFirst().orElse(null);
    }

    private int cancel(ServerPlayer player, int id) throws CommandSyntaxException {
        expire();
        var request = outgoing(player);
        if (request == null || (id != 0 && id != request.id)) {
            throw error(id == 0 ? "没有可撤销的申请。" : "申请 #" + id + " 已失效或无法撤销。");
        }
        pending.remove(request.id);
        request.notifyRemaining("发起人已撤销未完成的传送", YELLOW);
        return Command.SINGLE_SUCCESS;
    }

    void expire() {
        if (pending.isEmpty()) return;
        long now = Util.getMillis();
        pending.values().removeIf(request -> {
            if (now < request.deadline) return false;
            request.notifyRemaining("申请已超时", RED);
            return true;
        });
    }

    void disconnect(ServerPlayer player) {
        for (var request : List.copyOf(pending.values())) {
            if (request.sender == player) {
                pending.remove(request.id);
                request.notifyRemaining("发起人已离线，申请已取消", YELLOW);
            } else if (request.moves.stream().anyMatch(move -> move.required.contains(player))) {
                decline(request, player, true);
            }
        }
    }

    void clear() {
        pending.clear();
    }
}
