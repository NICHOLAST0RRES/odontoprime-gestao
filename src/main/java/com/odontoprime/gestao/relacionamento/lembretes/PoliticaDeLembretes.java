package com.odontoprime.gestao.relacionamento.lembretes;

import java.time.*;
import java.util.Optional;

public class PoliticaDeLembretes {

        static final LocalTime HORA_DA_VESPERA = LocalTime.of(18, 0);
        static final Duration ANTECEDENCIA_DA_RESERVA = Duration.ofHours(2);

        private final ZoneId fusoDaClinica;

        public PoliticaDeLembretes(ZoneId fusoDaClinica) {
            this.fusoDaClinica = fusoDaClinica;
        }

        public Optional<LembreteCalculado> calcular(OffsetDateTime dataHoraDaConsulta, Instant agora) {
            // A véspera é contada no calendário da clínica, não no do servidor (UTC).
            ZonedDateTime consulta = dataHoraDaConsulta.atZoneSameInstant(fusoDaClinica);
            ZonedDateTime vespera = consulta.toLocalDate().minusDays(1)
                    .atTime(HORA_DA_VESPERA)
                    .atZone(fusoDaClinica);

            if (agora.isBefore(vespera.toInstant())) {
                return Optional.of(new LembreteCalculado(TipoDeLembrete.VESPERA, vespera.toOffsetDateTime()));
            }

            Instant reserva = dataHoraDaConsulta.toInstant().minus(ANTECEDENCIA_DA_RESERVA);
            if (!agora.isAfter(reserva)) {
                return Optional.of(new LembreteCalculado(TipoDeLembrete.RESERVA,
                        reserva.atZone(fusoDaClinica).toOffsetDateTime()));
            }

            // Menos de 2h para a consulta: não há lembrete que faça sentido.
            return Optional.empty();

        }
}
