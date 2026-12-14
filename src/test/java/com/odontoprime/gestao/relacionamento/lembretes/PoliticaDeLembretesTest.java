package com.odontoprime.gestao.relacionamento.lembretes;

import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.assertThat;

public class PoliticaDeLembretesTest {
    private final PoliticaDeLembretes politica = new PoliticaDeLembretes(ZoneId.of("America/Bahia"));

    // Consulta na quinta, 15/10/2026, às 9h em Salvador.
    private static final OffsetDateTime CONSULTA = em(15, 9, 0);

    @Test
    void marcadaDiasAntesRecebeLembreteNaVespera() {
        assertThat(politica.calcular(CONSULTA, em(12, 10, 0).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.VESPERA, em(14, 18, 0)));
    }

    @Test
    void marcadaNaVesperaAntesDasDezoitoAindaRecebeOLembreteDaVespera() {
        assertThat(politica.calcular(CONSULTA, em(14, 17, 59).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.VESPERA, em(14, 18, 0)));
    }

    @Test
    void marcadaAsDezoitoEmPontoJaRecebeOReserva() {
        assertThat(politica.calcular(CONSULTA, em(14, 18, 0).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.RESERVA, em(15, 7, 0)));
    }

    @Test
    void marcadaDepoisDasDezoitoDaVesperaRecebeLembreteDuasHorasAntes() {
        assertThat(politica.calcular(CONSULTA, em(14, 21, 30).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.RESERVA, em(15, 7, 0)));
    }

    @Test
    void marcadaComExatamenteDuasHorasRecebeOLembreteNaHora() {
        assertThat(politica.calcular(CONSULTA, em(15, 7, 0).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.RESERVA, em(15, 7, 0)));
    }

    @Test
    void faltandoMenosDeDuasHorasNaoTemLembrete() {
        assertThat(politica.calcular(CONSULTA, em(15, 7, 30).toInstant())).isEmpty();
    }

    @Test
    void vesperaEContadaNoCalendarioDaClinicaENaoEmUtc() {
        // 22h de quinta em Salvador já é 01h de sexta em UTC.
        OffsetDateTime consultaEmUtc = OffsetDateTime.of(2026, 10, 16, 1, 0, 0, 0, ZoneOffset.UTC);

        assertThat(politica.calcular(consultaEmUtc, em(12, 10, 0).toInstant()))
                .map(LembreteCalculado::enviarEm)
                .map(OffsetDateTime::toInstant)
                .contains(Instant.parse("2026-10-14T21:00:00Z")); // quarta às 18h em Salvador
    }

    // Um horário de Salvador em outubro de 2026.
    private static OffsetDateTime em(int dia, int hora, int minuto) {
        return OffsetDateTime.of(2026, 10, dia, hora, minuto, 0, 0, ZoneOffset.ofHours(-3));
    }
}
