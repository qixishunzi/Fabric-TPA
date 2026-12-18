package com.fabrictpa;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.ChatFormatting.*;

final class TpaMessages {
    private TpaMessages() {}

    private static MutableComponent text(String value, ChatFormatting color) {
        return Component.literal(value).withStyle(color);
    }

    private static MutableComponent prefix() {
        return Component.empty().withStyle(GRAY)
            .append(text("[", DARK_GRAY)).append(text("TPA", AQUA).withStyle(BOLD)).append(text("] ", DARK_GRAY));
    }

    static MutableComponent status(String label, ChatFormatting color, int id) {
        var line = prefix().append(text(label, color));
        if (id > 0) line.append(text(" #" + id, GRAY));
        return line;
    }

    static CommandSyntaxException error(String reason) {
        return new SimpleCommandExceptionType(status(reason, RED, 0)).create();
    }

    static Component place(Level level, Vec3 pos) {
        var key = level.dimension();
        String dimension = key.equals(Level.OVERWORLD) ? "主世界" : key.equals(Level.NETHER) ? "下界"
            : key.equals(Level.END) ? "末地" : key.identifier().toString();
        String coords = number(pos.x) + ", " + number(pos.y) + ", " + number(pos.z);
        return text(dimension, LIGHT_PURPLE).append(text(" (" + coords + ")", GOLD))
            .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(
                Component.literal(key.identifier() + "\n" + pos))));
    }

    private static String number(double value) {
        if (!Double.isFinite(value)) return Double.toString(value);
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    static MutableComponent name(Entity entity) {
        return name(entity, null);
    }

    private static MutableComponent name(Entity entity, ServerPlayer viewer) {
        if (!(entity instanceof ServerPlayer player)) {
            return entity.getType().getDescription().copy().withStyle(AQUA);
        }
        var head = new PlayerSprite(player.getProfile(), player.isModelPartShown(PlayerModelPart.HAT));
        String label = player == viewer ? "你" : player.getGameProfile().name();
        // The adjacent label already identifies the player in plain-text logs and narration.
        return Component.object(head, Component.empty()).withStyle(WHITE)
            .append(" ").append(text(label, AQUA));
    }

    private static Component route(TeleportPlan plan, ServerPlayer viewer) {
        var targets = plan.targets();
        var to = plan.destination();
        boolean single = targets.size() == 1;
        boolean moving = viewer != null && targets.contains(viewer);
        var from = single ? name(targets.getFirst(), viewer)
            : text(targets.size() + " 个目标" + (moving ? "（含你）" : ""), AQUA);
        var line = Component.empty().withStyle(GRAY).append(from).append(text(" → ", WHITE));
        if (to == null) {
            line.append(place(plan.source().getLevel(), plan.location().getPosition(plan.source())));
        } else {
            line.append(name(to, viewer)).append(to == viewer ? "身边" : " 身边");
        }
        return line;
    }

    static Component incoming(TeleportPlan plan, ServerPlayer player, int id, int seconds) {
        var line = prefix().append(name(plan.sender())).append(text(" 发来传送申请", YELLOW))
            .append(" #" + id + "\n  ").append(route(plan, player));
        if (!plan.targets().contains(player) && plan.destination() != player) {
            line.append(text("\n  你乘坐的载具或坐骑也会被传送", YELLOW));
        }
        boolean shared = plan.targets().stream().anyMatch(target -> plan.participants(target).size() > 1);
        String hint = shared ? "相关玩家同意后传送" : "同意后立即传送";
        return line.append("\n  ").append(button("同意", GREEN, "/tpa accept " + id, hint))
            .append("  ").append(button("拒绝", RED, "/tpa deny " + id, "拒绝与你相关的传送"))
            .append("  " + seconds + " 秒内有效 · " + hint);
    }

    static Component outgoing(TeleportPlan plan, int id, int seconds, int count, boolean independent) {
        String hint = independent ? "分批传送" : "等待确认";
        if (independent && (plan.destination() == null || plan.destination() == plan.sender())
            && plan.targets().stream().allMatch(target -> plan.participants(target).size() == 1)) {
            hint = "谁同意谁传送";
        }
        return status("申请已发送", YELLOW, id).append("  ").append(route(plan, plan.sender()))
            .append("\n  已邀请 " + count + " 人 · " + hint + " · " + seconds + " 秒内有效  ")
            .append(button("撤销", GOLD, "/tpa cancel " + id, "撤销尚未完成的传送"));
    }

    static Component success(TeleportPlan plan, int id) {
        // Admin feedback shares this message, so use names instead of second-person pronouns.
        return status("传送完成", GREEN, id).append("  ").append(route(plan, null));
    }

    private static Component button(String label, ChatFormatting color, String command, String hint) {
        var tooltip = text(hint, WHITE).append("\n").append(text(command, GRAY));
        return text("[ " + label + " ]", color).withStyle(style -> style
            .withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(tooltip)));
    }

    static Component help(boolean owner) {
        var help = status("传送帮助", WHITE, 0).append("  点击命令填入聊天框")
            .append(example("/tpa <玩家>", "去对方身边", "/tpa "))
            .append(example("/tpa <玩家> @s", "邀请对方过来", "/tpa <玩家> @s"))
            .append(example("/tpa @a @s", "邀请其他玩家，谁同意谁传送", "/tpa @a @s"))
            .append(example("/tpa <x> <y> <z>", "前往坐标", "/tpa ~ ~ ~"))
            .append(example("/tpa home", "回公共家", "/tpa home"));
        if (owner) help.append(example("/tpa set home", "设置公共家", "/tpa set home"));
        return help.append("\n  ").append(text("涉及其他玩家时，需先获得对方同意。", YELLOW));
    }

    private static Component example(String syntax, String description, String input) {
        return Component.literal("\n  ").append(text(syntax, AQUA).withStyle(style -> style
            .withClickEvent(new ClickEvent.SuggestCommand(input))
            .withHoverEvent(new HoverEvent.ShowText(text("点击填入 " + input, WHITE)))))
            .append(text("  " + description, GRAY));
    }
}
