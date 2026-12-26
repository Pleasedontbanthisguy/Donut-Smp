/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.mixin;

import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.systems.modules.misc.ReconnectPolicy;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;

@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {
    @Shadow
    @Final
    private LinearLayout layout;
    @Shadow @Final private Screen parent;
    @Unique
    private Button reconnectBtn;
    @Unique private boolean retryable;
    @Unique private boolean countingDown;
    @Unique private long retryStarted;
    @Unique private long retryDelay;

    protected DisconnectedScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/DisconnectionDetails;Lnet/minecraft/network/chat/Component;)V", at = @At("RETURN"))
    private void rememberFailedAttempt(Screen parent, Component title, DisconnectionDetails details, Component buttonText, CallbackInfo ci) {
        AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
        if (autoReconnect != null) autoReconnect.onConnectFailure(this);
        retryable = ReconnectPolicy.isRetryable(details, CommonComponents.CONNECT_FAILED.equals(title));
    }

    @Inject(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V", shift = At.Shift.BEFORE))
    private void addButtons(CallbackInfo ci) {
        AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);

        if (autoReconnect == null || !autoReconnect.canReconnect(this)) return;

        updateCountdown(autoReconnect);
        reconnectBtn = null;
        if (!autoReconnect.button.get()) {
            reconnectBtn = Button.builder(Component.literal(getText(autoReconnect)), _ -> autoReconnect.reconnect(this, parent, false)).build();
            layout.addChild(reconnectBtn);

            layout.addChild(
                Button.builder(Component.literal("Toggle Auto Reconnect"), _ -> {
                    autoReconnect.toggle();
                    updateCountdown(autoReconnect);
                    reconnectBtn.setMessage(Component.literal(getText(autoReconnect)));
                }).build()
            );
        }
    }

    @Override
    public void tick() {
        AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
        if (autoReconnect == null || !autoReconnect.canReconnect(this)) return;

        updateCountdown(autoReconnect);
        if (countingDown && remainingNanos() == 0) {
            countingDown = false;
            autoReconnect.reconnect(this, parent, true);
        } else if (reconnectBtn != null) {
            String text = getText(autoReconnect);
            if (!reconnectBtn.getMessage().getString().equals(text)) reconnectBtn.setMessage(Component.literal(text));
        }
    }

    @Unique
    private void updateCountdown(AutoReconnect autoReconnect) {
        boolean start = autoReconnect.isActive() && retryable && autoReconnect.canRetry();
        if (start && !countingDown) {
            retryStarted = System.nanoTime();
            retryDelay = autoReconnect.retryDelayNanos();
        }
        countingDown = start;
    }

    @Unique
    private long remainingNanos() {
        return Math.max(0, retryDelay - (System.nanoTime() - retryStarted));
    }

    @Unique
    private String getText(AutoReconnect autoReconnect) {
        if (!autoReconnect.isActive()) return "Reconnect";
        if (!retryable) return "Reconnect manually";
        if (!autoReconnect.canRetry()) return "Reconnect (limit reached)";
        return String.format(Locale.ROOT, "Reconnect (%.1f s)", remainingNanos() / 1_000_000_000.0);
    }
}
