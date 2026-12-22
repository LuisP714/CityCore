package com.mineglicht.citycore.security.internal.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class SiegeCommandTest {

    @Test
    void minutosYSegundos() {
        assertEquals("7:32", SiegeCommand.formatTime(Duration.ofSeconds(452)));
        assertEquals("0:05", SiegeCommand.formatTime(Duration.ofSeconds(5)));
        assertEquals("10:00", SiegeCommand.formatTime(Duration.ofMinutes(10)));
    }

    @Test
    void conHoras() {
        assertEquals("1:05:00", SiegeCommand.formatTime(Duration.ofMinutes(65)));
        assertEquals("2:00:00", SiegeCommand.formatTime(Duration.ofSeconds(7200)));
    }

    @Test
    void redondeaHaciaArribaAlSegundo() {
        assertEquals("0:01", SiegeCommand.formatTime(Duration.ofMillis(200)));
        assertEquals("0:00", SiegeCommand.formatTime(Duration.ZERO));
    }
}
