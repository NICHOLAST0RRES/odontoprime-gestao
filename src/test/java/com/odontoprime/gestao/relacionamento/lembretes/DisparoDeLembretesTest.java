package com.odontoprime.gestao.relacionamento.lembretes;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class DisparoDeLembretesTest extends TesteDeIntegracao {

    private static final UUID CONSULTA = UUID.fromString("0199f000-0000-7000-8000-0000000000cc");

    @Autowired
    private AgendaDeLembretes agenda;

    @Autowired
    private DisparoDeLembretes disparo;

    @BeforeEach
    void consultaDeQuintaAgendadaNaSegunda() {
        // Segunda às 10h, marca a consulta de quinta às 9h: o lembrete fica para quarta às 18h.
        relogio.ajustar(em(12, 10, 0));
        agenda.agendar(new DadosDaConsulta(CONSULTA, "Maria Souza", "71999990000", "Dra. Ana", em(15, 9, 0)));
    }

    @Test
    void lembreteVencidoViraNotificacaoEFicaEnviado() {
        relogio.ajustar(em(14, 18, 0));

        assertThat(disparo.disparar()).isEqualTo(1);

        assertThat(statusDoLembrete()).isEqualTo("ENVIADO");
        assertThat(notificacoesDeLembrete()).isEqualTo(1);
    }

    @Test
    void lembreteQueAindaNaoVenceuNaoSai() {
        relogio.ajustar(em(14, 17, 59));

        assertThat(disparo.disparar()).isZero();

        assertThat(statusDoLembrete()).isEqualTo("AGENDADO");
        assertThat(notificacoesDeLembrete()).isZero();
    }

    @Test
    void lembreteCanceladoNaoSai() {
        agenda.cancelar(CONSULTA);
        relogio.ajustar(em(14, 19, 0));

        assertThat(disparo.disparar()).isZero();

        assertThat(notificacoesDeLembrete()).isZero();
    }

    @Test
    void dispararDuasVezesNaoDuplica() {
        relogio.ajustar(em(14, 18, 0));

        assertThat(disparo.disparar()).isEqualTo(1);
        assertThat(disparo.disparar()).isZero();

        assertThat(notificacoesDeLembrete()).isEqualTo(1);
    }

    @Test
    void notificacaoLevaOsDadosDoLembrete() {
        relogio.ajustar(em(14, 18, 0));
        disparo.disparar();

        String paciente = jdbc.queryForObject(
                "select evento ->> 'pacienteNome' from notificacoes where consulta_id = ?", String.class, CONSULTA);
        String tipo = jdbc.queryForObject(
                "select evento ->> 'lembrete' from notificacoes where consulta_id = ?", String.class, CONSULTA);

        assertThat(paciente).isEqualTo("Maria Souza");
        assertThat(tipo).isEqualTo("VESPERA");
    }

    private String statusDoLembrete() {
        // A consulta tem dois lembretes: estes testes acompanham o da véspera.
        return jdbc.queryForObject("select status from lembretes where consulta_id = ? and tipo = 'VESPERA'",
                String.class, CONSULTA);
    }

    private int notificacoesDeLembrete() {
        Integer total = jdbc.queryForObject("""
                select count(*) from notificacoes
                where consulta_id = ? and tipo = 'LembreteDeConsulta' and message_id is null
                """, Integer.class, CONSULTA);
        return total == null ? 0 : total;
    }

    // Um horário de Salvador em outubro de 2026 (12/10 é segunda-feira).
    private static OffsetDateTime em(int dia, int hora, int minuto) {
        return OffsetDateTime.of(2026, 10, dia, hora, minuto, 0, 0, ZoneOffset.ofHours(-3));
    }

}
