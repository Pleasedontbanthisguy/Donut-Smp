package meteordevelopment.meteorclient.utils.misc;

import org.meteordev.starscript.Starscript;
import org.meteordev.starscript.compiler.Compiler;
import org.meteordev.starscript.compiler.Parser;
import org.meteordev.starscript.value.ValueMap;

public final class ClientBrandingTest {
    public static void main(String[] args) throws Exception {
        Starscript script = new Starscript();
        String displayName = "Pastagamer08";
        ValueMap client = new ValueMap().set("name", displayName).set("version", "26.4");
        MeteorStarscript.registerClientAliases(script, client);
        check(evaluate(script, "{u.name} {u.version}").equals(displayName + " 26.4"), "saved U script alias");
        check(evaluate(script, "{meteor.name} {meteor.version}").equals(displayName + " 26.4"), "existing Meteor script alias");
        client.set("version", "next");
        check(evaluate(script, "{u.version} {meteor.version}").equals("next next"), "both aliases use the same map");

        Class<?> option = Class.forName("meteordevelopment.meteorclient.gui.tabs.builtin.GuiTab$ThemeOption");
        var factory = option.getDeclaredMethod("of", String.class, String.class);
        factory.setAccessible(true);
        Object builtIn = factory.invoke(null, "Meteor", displayName);
        Object addon = factory.invoke(null, "Example Theme", displayName);
        check(builtIn.toString().equals(displayName), "built-in theme uses the client display name");
        check(addon.toString().equals("Example Theme"), "addon theme label");
        var name = option.getDeclaredMethod("name");
        name.setAccessible(true);
        check(name.invoke(builtIn).equals("Meteor"), "saved theme identifier stays compatible");
    }
    private static String evaluate(Starscript script, String expression) {
        return script.run(Compiler.compile(Parser.parse(expression))).toString();
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
