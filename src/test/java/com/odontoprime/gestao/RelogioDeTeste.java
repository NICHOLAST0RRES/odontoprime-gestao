package com.odontoprime.gestao;

import java.time.*;

/**
 * Relógio que os testes ajustam para viajar no tempo. Substitui o Clock real nos testes de integração.
 */
public class RelogioDeTeste extends Clock {

    private Instant agora = Instant.parse("2026-10-12T13:00:00Z");

    public void ajustar(OffsetDateTime momento) {
        this.agora = momento.toInstant();
    }

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return agora; }
}
