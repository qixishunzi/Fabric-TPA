package com.fabrictpa;

import java.util.HashMap;
import java.util.HashSet;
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

import static com.fabrictpa.TpaMessages.error;
import static net.minecraft.ChatFormatting.*;

// All accesses are on the server thread. A response button identifies one specific request.
final class TeleportRequests {
    private static final int TIMEOUT_SECONDS = 60;
    private final Map<Integer, Request> pending = new HashMap<>();
    private int nextId = 1;

    private record Request(int id, TeleportPlan plan, Set<ServerPlayer> participants,
                           Set<ServerPlayer> waiting, long deadline) {
        void notifyAllPlayers(String text, ChatFormatting color) {
            var message = TpaMessages.status(text, color, id);
            plan.sender().sendSystemMessage(message);
            participants.forEach(player -> player.sendSystemMessage(message));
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
        var participants = plan.participants();
        if (participants.isEmpty()) {
            return plan.execute(0, participants);
        }
        expire();
        var previous = outgoing(plan.sender());
        if (previous != null) {
            throw error("申请 #" + previous.id + " 仍在等待回复，可用 /tpa cancel 撤销。");
        }
        int id = nextId++;
        pending.put(id, new Request(id, plan, participants, new HashSet<>(participants),
            Util.getMillis() + TIMEOUT_SECONDS * 1000L));
        for (var player : participants) {
            player.sendSystemMessage(TpaMessages.incoming(plan, player, id, TIMEOUT_SECONDS, participants.size()));
        }
        plan.sender().sendSystemMessage(TpaMessages.outgoing(plan, id, TIMEOUT_SECONDS, participants.size()));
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
            pending.remove(request.id);
            request.notifyAllPlayers("申请已被拒绝", RED);
            return Command.SINGLE_SUCCESS;
        }
        request.waiting.remove(player);
        if (!request.waiting.isEmpty()) {
            player.sendSystemMessage(TpaMessages.status("已同意", GREEN, request.id)
                .append("  还需 " + request.waiting.size() + " 人同意"));
            return Command.SINGLE_SUCCESS;
        }
        pending.remove(request.id);
        if (!request.plan.stillValid(request.participants)) {
            request.notifyAllPlayers("目标状态已变化，传送已取消", YELLOW);
            return 0;
        }
        try {
            int result = request.plan.execute(request.id, request.participants);
            if (result <= 0) {
                request.notifyAllPlayers("传送失败", RED);
            }
            return result;
        } catch (CommandSyntaxException exception) {
            request.notifyAllPlayers("传送失败", RED);
            throw exception;
        }
    }

    private Request outgoing(ServerPlayer player) {
        return pending.values().stream().filter(r -> r.plan.sender() == player).findFirst().orElse(null);
    }

    private int cancel(ServerPlayer player, int id) throws CommandSyntaxException {
        expire();
        var request = outgoing(player);
        if (request == null || (id != 0 && id != request.id)) {
            throw error(id == 0 ? "没有可撤销的申请。" : "申请 #" + id + " 已失效或无法撤销。");
        }
        pending.remove(request.id);
        request.notifyAllPlayers("发起人已撤销申请", YELLOW);
        return Command.SINGLE_SUCCESS;
    }

    void expire() {
        if (pending.isEmpty()) return;
        long now = Util.getMillis();
        pending.values().removeIf(request -> {
            if (now < request.deadline) return false;
            request.notifyAllPlayers("申请已超时", GRAY);
            return true;
        });
    }

    void disconnect(ServerPlayer player) {
        pending.values().removeIf(request -> {
            if (request.plan.sender() != player && !request.participants.contains(player)) return false;
            request.notifyAllPlayers("有玩家离线，申请已取消", YELLOW);
            return true;
        });
    }

    void clear() {
        pending.clear();
    }
}
