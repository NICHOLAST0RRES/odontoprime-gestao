package com.odontoprime.gestao.relacionamento.lembretes;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a regra de quando o paciente é lembrado: véspera às 18h pra quem marcou antes disso,
 * 2h antes pra todo mundo, nunca antes das 7h e nunca com menos de 1h de antecedência.
 * Teste de unidade, sem Spring: o "agora" é passado como parâmetro.
 */
class PoliticaDeLembretesTest {

    private final PoliticaDeLembretes politica = new PoliticaDeLembretes(ZoneId.of("America/Bahia"));

    // Consulta na quinta, 15/10/2026, às 9h em Salvador.
    private static final OffsetDateTime CONSULTA = em(15, 9, 0);

    private static final LembreteCalculado VESPERA = new LembreteCalculado(TipoDeLembrete.VESPERA, em(14, 18, 0));
    private static final LembreteCalculado DUAS_HORAS = new LembreteCalculado(TipoDeLembrete.DUAS_HORAS, em(15, 7, 0));

    @Test
    void marcadaDiasAntesRecebeAVesperaEODeDuasHoras() {
        assertThat(politica.calcular(CONSULTA, em(12, 10, 0).toInstant())).containsExactly(VESPERA, DUAS_HORAS);
    }

    @Test
    void marcadaNaVesperaAntesDasDezoitoAindaRecebeOsDois() {
        assertThat(politica.calcular(CONSULTA, em(14, 17, 59).toInstant())).containsExactly(VESPERA, DUAS_HORAS);
    }

    @Test
    void marcadaAsDezoitoEmPontoSoRecebeODeDuasHoras() {
        assertThat(politica.calcular(CONSULTA, em(14, 18, 0).toInstant())).containsExactly(DUAS_HORAS);
    }

    @Test
    void marcadaDepoisDasDezoitoDaVesperaSoRecebeODeDuasHoras() {
        assertThat(politica.calcular(CONSULTA, em(14, 21, 30).toInstant())).containsExactly(DUAS_HORAS);
    }

    @Test
    void marcadaComExatamenteDuasHorasRecebeOLembreteNaHora() {
        assertThat(politica.calcular(CONSULTA, em(15, 7, 0).toInstant())).containsExactly(DUAS_HORAS);
    }

    @Test
    void faltandoMenosDeDuasHorasNaoTemLembrete() {
        assertThat(politica.calcular(CONSULTA, em(15, 7, 30).toInstant())).isEmpty();
    }

    @Test
    void consultaAsOitoRecebeAsSeteENaoAsSeis() {
        // 2h antes seria 6h: nenhum aviso sai antes das 7h.
        assertThat(politica.calcular(em(15, 8, 0), em(12, 10, 0).toInstant()))
                .contains(new LembreteCalculado(TipoDeLembrete.DUAS_HORAS, em(15, 7, 0)));
    }

    @Test
    void consultaAsSeteEMeiaSoTemAVespera() {
        // Adiado pras 7h, o lembrete sairia só 30 minutos antes: menos de 1h não vale.
        assertThat(politica.calcular(em(15, 7, 30), em(12, 10, 0).toInstant()))
                .containsExactly(new LembreteCalculado(TipoDeLembrete.VESPERA, em(14, 18, 0)));
    }

    @Test
    void vesperaEContadaNoCalendarioDaClinicaENaoEmUtc() {
        // 22h de quinta em Salvador já é 01h de sexta em UTC.
        OffsetDateTime consultaEmUtc = OffsetDateTime.of(2026, 10, 16, 1, 0, 0, 0, ZoneOffset.UTC);

        assertThat(politica.calcular(consultaEmUtc, em(12, 10, 0).toInstant()))
                .map(lembrete -> lembrete.enviarEm().toInstant())
                .containsExactly(
                        Instant.parse("2026-10-14T21:00:00Z"),  // quarta às 18h em Salvador
                        Instant.parse("2026-10-15T23:00:00Z")); // quinta às 20h em Salvador
    }

    // Um horário de Salvador em outubro de 2026.
    private static OffsetDateTime em(int dia, int hora, int minuto) {
        return OffsetDateTime.of(2026, 10, dia, hora, minuto, 0, 0, ZoneOffset.ofHours(-3));
    }
}
