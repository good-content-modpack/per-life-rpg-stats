package com.goodcontent.perliferpgstats.common.event;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MilkPreservationScopeTest {
    @Test void onlyCompletedInvestedMilkCureAndTheSameCureStackProtectAHelpfulEffect() {
        Object player = new Object(), milk = new Object(), other = new Object();
        assertFalse(MilkPreservation.preserves(player, milk, true));
        assertTrue(MilkPreservation.withCure(player, milk, true, () -> {
            assertTrue(MilkPreservation.preserves(player, milk, true));
            assertFalse(MilkPreservation.preserves(player, milk, false));
            assertFalse(MilkPreservation.preserves(other, milk, true));
            assertFalse(MilkPreservation.preserves(player, other, true));
            assertFalse(MilkPreservation.withCure(player, milk, false,
                    () -> MilkPreservation.preserves(player, milk, true)));
            return MilkPreservation.preserves(player, milk, true);
        }));
        assertFalse(MilkPreservation.preserves(player, milk, true));
        assertThrows(IllegalStateException.class, () -> MilkPreservation.withCure(player, milk, true,
                () -> { throw new IllegalStateException("injected interruption"); }));
        assertFalse(MilkPreservation.preserves(player, milk, true));
    }
}
