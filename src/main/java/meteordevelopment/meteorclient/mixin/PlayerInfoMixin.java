/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.LocalAppearance;
import meteordevelopment.meteorclient.systems.modules.player.NameProtect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
    @Shadow
    public abstract GameProfile getProfile();

    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin onLocalPreview(PlayerSkin original) {
        LocalAppearance appearance = LocalAppearance.get();
        return appearance == null ? original : appearance.previewSkin(getProfile().id(), original);
    }

    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void onGetTexture(CallbackInfoReturnable<PlayerSkin> cir) {
        if (getProfile().name().equals(Minecraft.getInstance().getUser().getName())) {
            if (Modules.get().get(NameProtect.class).skinProtect()) {
                cir.setReturnValue(DefaultPlayerSkin.get(getProfile()));
            }
        }
    }
}
