package com.fabrictpa.mixin;

import java.util.Collection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

// Call vanilla with the exact entities that were approved, without running selectors a second time.
@Mixin(TeleportCommand.class)
public interface TeleportCommandInvoker {
    @Invoker("teleportToEntity")
    static int toEntity(CommandSourceStack source, Collection<? extends Entity> targets, Entity destination)
        throws CommandSyntaxException {
        throw new AssertionError();
    }

    @Invoker("teleportToPos")
    static int toPosition(CommandSourceStack source, Collection<? extends Entity> targets, ServerLevel level,
                          Coordinates location, Coordinates rotation, LookAt facing) throws CommandSyntaxException {
        throw new AssertionError();
    }
}
