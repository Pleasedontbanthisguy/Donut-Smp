/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

public final class ActivityBudgetTest {
    public static void main(String[] args) {
        var budget = new ActivityBudget();
        check(budget.accept(ActivityBudget.Source.BLOCK, 2), "first block report accepted");
        check(budget.accept(ActivityBudget.Source.BLOCK, 2), "second block report accepted");
        check(!budget.accept(ActivityBudget.Source.BLOCK, 2), "block source stops at its budget");
        check(budget.accept(ActivityBudget.Source.BREAK, 2), "block noise cannot starve break reports");
        check(budget.skipped() == 1, "skipped reports are visible");
        budget.nextTick();
        check(budget.accept(ActivityBudget.Source.BLOCK, 2) && budget.skipped() == 1, "new tick resets allowances but keeps loss count");
        budget.clear();
        check(budget.skipped() == 0 && budget.accept(ActivityBudget.Source.BLOCK, 1), "clear resets both counters");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
