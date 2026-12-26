/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import java.util.Locale;

final class AuctionRules {
    static final String DONUT_COMMAND = "ah sell {price}";
    private AuctionRules() {}

    static String command(String template, long price, int count, boolean perItem) {
        if (template == null || price <= 0 || count <= 0) return null;
        String command = template.strip();
        if (command.startsWith("/")) command = command.substring(1);
        if (command.isBlank() || command.length() > 220 || command.indexOf("{price}") < 0
            || command.indexOf("{price}") != command.lastIndexOf("{price}")
            || command.chars().anyMatch(Character::isISOControl)) return null;
        long total;
        try { total = perItem ? Math.multiplyExact(price, count) : price; }
        catch (ArithmeticException ignored) { return null; }
        return command.replace("{price}", Long.toString(total));
    }

    static boolean matchesConfirmation(String message, String confirmation) {
        return message != null && confirmation != null && !confirmation.isBlank()
            && message.strip().toLowerCase(Locale.ROOT).equals(confirmation.strip().toLowerCase(Locale.ROOT));
    }

    static String captureMessage(String message) {
        if (message == null || message.isBlank() || message.length() > 256
            || message.chars().anyMatch(Character::isISOControl)) return null;
        return message;
    }
}
