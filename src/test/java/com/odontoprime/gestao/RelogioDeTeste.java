package com.odontoprime.gestao;

import java.time.*;

/**
 * Relógio que os testes ajustam para viajar no tempo. Substitui o Clock real nos testes de integração.
 * É um bean só, compartilhado por todos os testes do mesmo contexto: por isso a classe base
 * volta ele ao início antes de cada teste, senão o horário de um teste vaza para o próximo.
 */
public class RelogioDeTeste extends Clock {

    /** Segunda, 12/10/2026, às 10h em Salvador. */
    private static final Instant INICIO = Instant.parse("2026-10-12T13:00:00Z");

    private Instant agora = INICIO;

    public void ajustar(OffsetDateTime momento) {
        this.agora = momento.toInstant();
    }

    public void voltarAoInicio() {
        this.agora = INICIO;
    }

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return agora; }
}
