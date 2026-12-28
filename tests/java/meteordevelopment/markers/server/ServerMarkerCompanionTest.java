/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.markers.server;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public final class ServerMarkerCompanionTest {
    public static void main(String[] args) {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        ServerMarkerCompanion.registerCommands(dispatcher);
        var command = dispatcher.getRoot().getChild("servermarker");
        check(!command.canUse(source(PermissionSet.NO_PERMISSIONS)), "ordinary players cannot publish or clear markers");
        check(command.canUse(source(PermissionSet.ALL_PERMISSIONS)), "operators can access the server marker command");
        check(command.getChildren().size() == 2
            && command.getChild("show").getChild("player").getChild("pos").getChild("label").getCommand() != null
            && command.getChild("clear").getChild("player").getCommand() != null,
            "operators can address a waypoint or a clear operation to an explicit player");
    }

    private static CommandSourceStack source(PermissionSet permissions) {
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, permissions, Component.literal("Test"), null);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
