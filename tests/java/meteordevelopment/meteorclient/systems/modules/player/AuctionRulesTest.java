/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

public final class AuctionRulesTest {
    public static void main(String[] args) {
        expect("auction sell 1000", AuctionRules.command("/auction sell {price}", 1000, 64, false));
        expect("ah sell 64000", AuctionRules.command(" ah sell {price} ", 1000, 64, true));
        expect("ah sell 128", AuctionRules.command(AuctionRules.DONUT_COMMAND, 2, 64, true));
        expect("ah sell 9223372036854775807", AuctionRules.command("ah sell {price}", Long.MAX_VALUE, 1, true));
        expect(null, AuctionRules.command("ah sell {price}", Long.MAX_VALUE, 2, true));
        expect(null, AuctionRules.command("ah sell {price}", 0, 1, false));
        expect(null, AuctionRules.command("ah sell {price}", -1, 1, false));
        expect(null, AuctionRules.command("ah sell {price}", 1, 0, false));
        expect(null, AuctionRules.command(null, 1, 1, false));
        expect(null, AuctionRules.command("ah sell", 1, 1, false));
        expect(null, AuctionRules.command("ah sell {price} {price}", 1, 1, false));
        expect(null, AuctionRules.command("ah sell {price}\nstop", 1, 1, false));
        expect(null, AuctionRules.command("a".repeat(221) + "{price}", 1, 1, false));

        check(AuctionRules.matchesConfirmation("  Item Listed!  ", "item listed!"));
        check(!AuctionRules.matchesConfirmation("Item was not listed!", "listed"));
        check(!AuctionRules.matchesConfirmation("Item Listed!", ""));
        check(!AuctionRules.matchesConfirmation(null, "Item Listed!"));
        check(!AuctionRules.matchesConfirmation("Item Listed!", null));
        expect("Listed for $2", AuctionRules.captureMessage("Listed for $2"));
        expect(null, AuctionRules.captureMessage(null));
        expect(null, AuctionRules.captureMessage("  "));
        expect(null, AuctionRules.captureMessage("first\nsecond"));
        expect(null, AuctionRules.captureMessage("a".repeat(257)));
    }

    private static void expect(String expected, String actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError("Unexpected confirmation match");
    }
}
