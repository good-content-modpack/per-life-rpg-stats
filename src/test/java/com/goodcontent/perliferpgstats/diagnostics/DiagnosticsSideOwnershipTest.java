package com.goodcontent.perliferpgstats.diagnostics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.Test;

class DiagnosticsSideOwnershipTest {
    @Test void serverOnlyOwnersHandleAggregateTicksAndTeardown() {
        var types = Arrays.stream(PlaytestDiagnostics.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(SubscribeEvent.class))
                .map(method -> method.getParameterTypes()[0]).collect(Collectors.toSet());
        assertEquals(Set.of(TickEvent.ServerTickEvent.class, ServerStoppedEvent.class), types);
        assertEquals(Set.of(PlaytestDiagnostics.Startup.class), Set.of(PlaytestDiagnostics.class.getDeclaredClasses()));
    }
}
