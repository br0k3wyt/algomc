package net.algomc.shops.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SlotsTest {
    @Test
    void countsAndRoom() {
        Slots.View[] inv = {
            new Slots.View(false, true, 60, 64),
            new Slots.View(true, false, 0, 64),
            new Slots.View(false, false, 10, 64),
            new Slots.View(false, true, 64, 64),
        };
        assertEquals(124, Slots.count(inv.length, i -> inv[i]));
        assertEquals(4 + 64, Slots.room(inv.length, i -> inv[i], 64));
        assertEquals(16, Slots.room(inv.length, i -> inv[i], 16));
    }

    @Test
    void priceLine() {
        Shop s = new Shop();
        s.amount = 128;
        s.price = 1;
        assertEquals("128 - 1 <>", s.priceLine());
        s.blocks = true;
        assertEquals("128 - 1 []", s.priceLine());
    }
}
