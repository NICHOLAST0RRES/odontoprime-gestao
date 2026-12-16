package com.odontoprime.gestao.relacionamento.lembretes;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class PoliticaDeLembretes {

    static final LocalTime HORA_DA_VESPERA = LocalTime.of(18, 0);
    static final Duration ANTECEDENCIA_NO_DIA = Duration.ofHours(2);
    static final LocalTime PRIMEIRO_HORARIO_DO_DIA = LocalTime.of(7, 0);
    static final Duration ANTECEDENCIA_MINIMA = Duration.ofHours(1);

    private final ZoneId fusoDaClinica;

    public PoliticaDeLembretes(ZoneId fusoDaClinica) {
        this.fusoDaClinica = fusoDaClinica;
    }

    /** Os lembretes da consulta, em ordem de envio. Pode vir vazia. */
    public List<LembreteCalculado> calcular(OffsetDateTime dataHoraDaConsulta, Instant agora) {
        // A véspera é contada no calendário da clínica, não no do servidor (UTC).
        ZonedDateTime consulta = dataHoraDaConsulta.atZoneSameInstant(fusoDaClinica);
        List<LembreteCalculado> lembretes = new ArrayList<>();

        ZonedDateTime vespera = consulta.toLocalDate().minusDays(1)
                .atTime(HORA_DA_VESPERA)
                .atZone(fusoDaClinica);
        if (agora.isBefore(vespera.toInstant())) {
            lembretes.add(new LembreteCalculado(TipoDeLembrete.VESPERA, vespera.toOffsetDateTime()));
        }

        duasHorasAntes(consulta)
                .filter(horario -> !agora.isAfter(horario.toInstant()))
                .ifPresent(horario -> lembretes.add(
                        new LembreteCalculado(TipoDeLembrete.DUAS_HORAS, horario.toOffsetDateTime())));

        return lembretes;
    }

    /** 2h antes, adiado pras 7h se cair de madrugada. Se o adiamento deixar menos de 1h, não há lembrete. */
    private Optional<ZonedDateTime> duasHorasAntes(ZonedDateTime consulta) {
        ZonedDateTime horario = consulta.minus(ANTECEDENCIA_NO_DIA);
        ZonedDateTime primeiroDoDia = horario.toLocalDate().atTime(PRIMEIRO_HORARIO_DO_DIA).atZone(fusoDaClinica);
        if (horario.isBefore(primeiroDoDia)) {
            horario = primeiroDoDia;
        }

        boolean aindaServe = !horario.isAfter(consulta.minus(ANTECEDENCIA_MINIMA));
        return aindaServe ? Optional.of(horario) : Optional.empty();
    }
}
