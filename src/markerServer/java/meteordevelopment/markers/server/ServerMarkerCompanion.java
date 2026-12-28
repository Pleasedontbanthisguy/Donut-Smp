/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.markers.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import meteordevelopment.markers.ServerMarkerPayload;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ServerMarkerCompanion implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        PayloadTypeRegistry.clientboundPlay().register(ServerMarkerPayload.TYPE, ServerMarkerPayload.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> registerCommands(dispatcher));
    }

    static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("servermarker")
            .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
            .then(literal("show")
                .then(argument("player", EntityArgument.player())
                    .then(argument("pos", BlockPosArgument.blockPos())
                        .then(argument("label", StringArgumentType.greedyString())
                            .executes(args -> show(args.getSource(), EntityArgument.getPlayer(args, "player"),
                                BlockPosArgument.getBlockPos(args, "pos"), StringArgumentType.getString(args, "label")))))))
            .then(literal("clear")
                .then(argument("player", EntityArgument.player())
                    .executes(args -> send(args.getSource(), EntityArgument.getPlayer(args, "player"), ServerMarkerPayload.clear())))));
    }

    private static int show(CommandSourceStack source, ServerPlayer player, BlockPos pos, String label) {
        var level = source.getLevel();
        if (player.level() != level) {
            source.sendFailure(Component.literal("The target player must be in your dimension."));
            return 0;
        }
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            source.sendFailure(Component.literal("Choose a marker inside this world's bounds."));
            return 0;
        }
        if (!ServerMarkerPayload.validLabel(label)) {
            source.sendFailure(Component.literal("Use a visible label up to 64 characters, without formatting codes."));
            return 0;
        }
        return send(source, player, ServerMarkerPayload.show(new ServerMarkerPayload.Marker(level.dimension().identifier(), pos, label, 30)));
    }

    private static int send(CommandSourceStack source, ServerPlayer player, ServerMarkerPayload payload) {
        if (!ServerPlayNetworking.canSend(player, ServerMarkerPayload.TYPE)) {
            source.sendFailure(Component.literal("This player has not advertised support for Server Marker."));
            return 0;
        }
        ServerPlayNetworking.send(player, payload);
        source.sendSuccess(() -> Component.literal(payload.marker().isPresent()
            ? "Sent a 30-second marker. The recipient must enable Server Marker to display it."
            : "Cleared the recipient's server marker."), false);
        return 1;
    }
}
