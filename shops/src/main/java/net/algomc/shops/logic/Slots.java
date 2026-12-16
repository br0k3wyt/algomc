package net.algomc.shops.logic;

import java.util.function.IntFunction;

/** Inventory math on plain slot views, so trades can be checked before anything moves. */
public final class Slots {
    private Slots() {}

    /** One slot as seen by the trade code: does it match, how many, how many it could hold. */
    public record View(boolean empty, boolean matches, int count, int max) {}

    public static int count(int size, IntFunction<View> slot) {
        int n = 0;
        for (int i = 0; i < size; i++) {
            View v = slot.apply(i);
            if (!v.empty() && v.matches()) n += v.count();
        }
        return n;
    }

    /** Room for more of the item: free space in matching stacks plus empty slots. */
    public static int room(int size, IntFunction<View> slot, int maxStack) {
        int n = 0;
        for (int i = 0; i < size; i++) {
            View v = slot.apply(i);
            if (v.empty()) n += maxStack;
            else if (v.matches()) n += Math.max(0, Math.min(maxStack, v.max()) - v.count());
        }
        return n;
    }
}
