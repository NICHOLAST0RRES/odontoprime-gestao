package com.odontoprime.gestao.relacionamento.entrada;

import com.odontoprime.gestao.TesteDeIntegracao;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaAgendada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaCancelada;
import com.odontoprime.gestao.relacionamento.atendimento.ConsultaReagendada;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testa de ponta a ponta, com PostgreSQL real, o que acontece com o lembrete quando um evento
 * de consulta chega: o Inbox decide se o evento vale e só então a agenda de lembretes muda.
 */
class VerificaInboxEgeraLembreteTest extends TesteDeIntegracao {

    private static final UUID CONSULTA = UUID.fromString("0199f000-0000-7000-8000-0000000000bb");

    @Autowired
    private VerificaInboxEgeraLembrete verificador;

    @BeforeEach
    void segundaDeManha() {
        relogio.ajustar(em(12, 10, 0));
    }

    @Test
    void agendarCriaOLembreteDaVesperaEODeDuasHoras() {
        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem());

        assertThat(lembretesAgendados()).containsExactly(em(14, 18, 0).toInstant(), em(15, 7, 0).toInstant());
    }

    @Test
    void marcadaDepoisDasDezoitoDaVesperaSoRecebeODeDuasHoras() {
        relogio.ajustar(em(14, 20, 0));

        verificador.aoAgendar(agendada(em(15, 9, 0), em(14, 20, 0)), mensagem());

        assertThat(lembretesAgendados()).containsExactly(em(15, 7, 0).toInstant());
    }

    @Test
    void mesmaMensagemDuasVezesNaoDuplicaOsLembretes() {
        Message mensagem = mensagem();

        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem);
        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem);

        assertThat(contar("lembretes")).isEqualTo(2);
    }

    @Test
    void reagendarTrocaOsLembretesSemSomar() {
        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem());

        verificador.aoReagendar(reagendada(em(15, 9, 0), em(16, 14, 0), em(12, 11, 0)), mensagem());

        assertThat(lembretesAgendados()).containsExactly(em(15, 18, 0).toInstant(), em(16, 12, 0).toInstant());
        assertThat(contarComStatus("CANCELADO")).isEqualTo(2);
    }

    @Test
    void cancelarCancelaOsDoisLembretes() {
        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem());

        verificador.aoCancelar(cancelada(em(15, 9, 0), em(12, 11, 0)), mensagem());

        assertThat(lembretesAgendados()).isEmpty();
        assertThat(contarComStatus("CANCELADO")).isEqualTo(2);
    }

    @Test
    void reagendamentoAntigoQueChegaDepoisDoCancelamentoNaoRecriaLembrete() {
        verificador.aoAgendar(agendada(em(15, 9, 0), em(12, 10, 0)), mensagem());
        verificador.aoCancelar(cancelada(em(15, 9, 0), em(12, 11, 0)), mensagem());

        // O reagendamento aconteceu às 10h30, mas só chegou depois do cancelamento.
        verificador.aoReagendar(reagendada(em(15, 9, 0), em(16, 14, 0), em(12, 10, 30)), mensagem());

        assertThat(lembretesAgendados()).isEmpty();
    }

    private List<Instant> lembretesAgendados() {
        return jdbc.query("""
                select enviar_em from lembretes
                where consulta_id = ? and status = 'AGENDADO'
                order by enviar_em
                """, (rs, i) -> rs.getObject("enviar_em", OffsetDateTime.class).toInstant(), CONSULTA);
    }

    private int contarComStatus(String status) {
        Integer total = jdbc.queryForObject(
                "select count(*) from lembretes where status = ?", Integer.class, status);
        return total == null ? 0 : total;
    }

    private static ConsultaAgendada agendada(OffsetDateTime dataHora, OffsetDateTime ocorridoEm) {
        return new ConsultaAgendada(CONSULTA, "Maria Souza", "71999990000", "Dra. Ana", dataHora, ocorridoEm);
    }

    private static ConsultaReagendada reagendada(OffsetDateTime anterior, OffsetDateTime nova, OffsetDateTime ocorridoEm) {
        return new ConsultaReagendada(CONSULTA, "Maria Souza", "71999990000", "Dra. Ana", anterior, nova, ocorridoEm);
    }

    private static ConsultaCancelada cancelada(OffsetDateTime dataHora, OffsetDateTime ocorridoEm) {
        return new ConsultaCancelada(CONSULTA, "Maria Souza", "71999990000", dataHora, ocorridoEm);
    }

    private static Message mensagem() {
        return MessageBuilder.withBody("{}".getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(UUID.randomUUID().toString())
                .build();
    }

    // Um horário de Salvador em outubro de 2026 (12/10 é segunda-feira).
    private static OffsetDateTime em(int dia, int hora, int minuto) {
        return OffsetDateTime.of(2026, 10, dia, hora, minuto, 0, 0, ZoneOffset.ofHours(-3));
    }
}
