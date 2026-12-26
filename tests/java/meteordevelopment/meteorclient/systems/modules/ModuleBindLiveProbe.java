/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.server.permissions.Permissions;

import java.net.InetSocketAddress;
import java.util.IdentityHashMap;
import java.util.Map;

import static com.mojang.blaze3d.platform.InputConstants.*;

/** Exercises module bindings using synthetic events on a disposable loopback client. */
public final class ModuleBindLiveProbe {
    private boolean ran;

    public static void install() {
        var probe = new ModuleBindLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    @SuppressWarnings("unchecked")
    private void tick() {
        var mc = MeteorClient.mc;
        if (ran || mc.player == null || mc.level == null || mc.getConnection() == null || mc.gui.screen() != null
            || !mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        ran = true;
        Modules modules = Modules.get();
        Map<Module, Keybind> saved = new IdentityHashMap<>();
        Plain plain = new Plain();
        Modified modified = new Modified();
        Mouse mouse = new Mouse();
        Map<Class<? extends Module>, Module> instances;
        try {
            var field = Modules.class.getDeclaredField("moduleInstances");
            field.setAccessible(true);
            instances = (Map<Class<? extends Module>, Module>) field.get(modules);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
        try {
            for (Module module : modules.getAll()) {
                if ((module.keybind.isKey() && (module.keybind.getValue() == KEY_F24 || module.keybind.getValue() == KEY_F23
                    || module.keybind.getValue() == KEY_LCONTROL))
                    || (!module.keybind.isKey() && module.keybind.getValue() == 5)) {
                    saved.put(module, module.keybind.copy());
                    module.keybind.reset();
                }
            }
            instances.put(Plain.class, plain);
            instances.put(Modified.class, modified);
            instances.put(Mouse.class, mouse);
            plain.keybind.set(Keybind.fromKey(KEY_F24));
            modified.keybind.set(Keybind.fromKeys(KEY_F24, MOD_CONTROL));
            mouse.keybind.set(Keybind.fromButton(5));
            plain.toggleOnBindRelease = modified.toggleOnBindRelease = mouse.toggleOnBindRelease = true;

            key(KEY_F24, MOD_CONTROL, KeyAction.Press);
            check(modified.isActive() && !plain.isActive(), "modified chord must take precedence");
            key(KEY_LCONTROL, 0, KeyAction.Release);
            check(modified.isActive(), "releasing a modifier must not toggle before the main key");
            key(KEY_F24, 0, KeyAction.Release);
            check(!modified.isActive() && !plain.isActive(), "releasing the main key must end the modified hold even after Ctrl");

            key(KEY_F24, MOD_CONTROL, KeyAction.Press);
            key(KEY_F24, MOD_CONTROL | MOD_SHIFT, KeyAction.Release);
            check(!modified.isActive(), "an extra modifier on release must not leave a hold active");
            key(KEY_F24, MOD_CONTROL, KeyAction.Press);
            key(KEY_F23, 0, KeyAction.Release);
            check(modified.isActive(), "an unrelated key release must not end the hold");
            Input.setKeyState(KEY_F3, true);
            key(KEY_F24, MOD_CONTROL, KeyAction.Release);
            check(!modified.isActive(), "debug-key suppression must not swallow a held module's release");
            Input.setKeyState(KEY_F3, false);

            key(KEY_F24, MOD_CONTROL, KeyAction.Press);
            modified.disable();
            modified.enable();
            key(KEY_F24, 0, KeyAction.Release);
            check(modified.isActive(), "an old hold must not deactivate a later manual activation");
            modified.disable();
            mouse(5, KeyAction.Press);
            check(mouse.isActive(), "mouse binding must activate");
            mouse(5, KeyAction.Release);
            check(!mouse.isActive(), "mouse binding must deactivate on release");
            plain.toggleOnBindRelease = false;
            key(KEY_F24, 0, KeyAction.Press);
            key(KEY_F24, 0, KeyAction.Release);
            check(plain.isActive(), "ordinary toggle bindings must stay active after release");
            MeteorClient.LOG.info("MODULE_BIND_LIVE_PASS");
        } finally {
            Input.setKeyState(KEY_F3, false);
            plain.disable();
            modified.disable();
            mouse.disable();
            instances.remove(Plain.class);
            instances.remove(Modified.class);
            instances.remove(Mouse.class);
            saved.forEach((module, bind) -> module.keybind.set(bind));
        }
        mc.stop();
    }

    private static void key(int key, int modifiers, KeyAction action) {
        MeteorClient.EVENT_BUS.post(KeyInputEvent.get(new KeyEvent(key, 0, modifiers, false), action));
    }

    private static void mouse(int button, KeyAction action) {
        MeteorClient.EVENT_BUS.post(MouseClickEvent.get(new MouseButtonEvent(0, 0, new MouseButtonInfo(button, 0)), action));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Plain extends Module {
        Plain() { super(Categories.Misc, "bind-probe-plain", "Test module."); autoSubscribe = false; chatFeedback = false; }
    }

    private static final class Modified extends Module {
        Modified() { super(Categories.Misc, "bind-probe-modified", "Test module."); autoSubscribe = false; chatFeedback = false; }
    }

    private static final class Mouse extends Module {
        Mouse() { super(Categories.Misc, "bind-probe-mouse", "Test module."); autoSubscribe = false; chatFeedback = false; }
    }
}
