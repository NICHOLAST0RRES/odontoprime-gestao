package com.odontoprime.gestao.relacionamento.envio;

import com.odontoprime.gestao.TesteDeIntegracao;
import com.odontoprime.gestao.relacionamento.lembretes.AgendaDeLembretes;
import com.odontoprime.gestao.relacionamento.lembretes.DadosDaConsulta;
import com.odontoprime.gestao.relacionamento.lembretes.DisparoDeLembretes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.odontoprime.gestao.relacionamento.telegram.BotoesDoLembrete;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Protege a decisão sobre o destino de cada notificação: enviar, ficar sem canal, expirar,
 * tentar de novo ou desistir. Usa o banco de verdade e o Telegram simulado da classe base.
 * O último teste vai de ponta a ponta (agenda, disparo e envio) e confere que a data que o
 * próprio Postgres escreve no JSON do lembrete é lida certo pelo Java.
 */
class EnvioDeNotificacoesTest extends TesteDeIntegracao {

    // O relógio de teste começa na segunda, 12/10/2026, às 10h em Salvador.
    private static final String QUINTA_9H = "2026-10-15T09:00:00-03:00";
    private static final String DOMINGO_9H = "2026-10-11T09:00:00-03:00";
    private static final UUID CONSULTA = UUID.fromString("0199f000-0000-7000-8000-0000000000dd");

    @Autowired
    private EnvioDeNotificacoes envio;

    @Autowired
    private AgendaDeLembretes agenda;

    @Autowired
    private DisparoDeLembretes disparo;

    @Test
    void pacienteVinculadoRecebeAMensagem() {
        vincular();
        // A clínica guarda o telefone com máscara: tem que achar o vínculo mesmo assim.
        UUID id = notificacao(agendada("(71) 99999-8888", QUINTA_9H), 0);

        assertThat(envio.enviarPendentes()).isEqualTo(1);

        verify(telegram).enviarMensagem(eq(42L), contains("quinta-feira, 15/10, às 09:00"));
        assertThat(status(id)).isEqualTo("ENVIADA");
    }

    @Test
    void semVinculoFicaSemCanal() {
        UUID id = notificacao(agendada("71999998888", QUINTA_9H), 0);

        assertThat(envio.enviarPendentes()).isZero();

        assertThat(status(id)).isEqualTo("SEM_CANAL");
        verifyNoInteractions(telegram);
    }

    @Test
    void consultaQueJaPassouExpira() {
        vincular();
        UUID id = notificacao(agendada("71999998888", DOMINGO_9H), 0);

        envio.enviarPendentes();

        assertThat(status(id)).isEqualTo("EXPIRADA");
        verifyNoInteractions(telegram);
    }

    @Test
    void falhaDeRedeContaUmaTentativaEContinuaPendente() {
        vincular();
        doThrow(new ResourceAccessException("sem rede")).when(telegram).enviarMensagem(anyLong(), anyString());
        UUID id = notificacao(agendada("71999998888", QUINTA_9H), 0);

        envio.enviarPendentes();

        assertThat(status(id)).isEqualTo("PENDENTE");
        assertThat(tentativas(id)).isEqualTo(1);
    }

    @Test
    void naQuintaFalhaDesiste() {
        vincular();
        doThrow(new ResourceAccessException("sem rede")).when(telegram).enviarMensagem(anyLong(), anyString());
        UUID id = notificacao(agendada("71999998888", QUINTA_9H), 4);

        envio.enviarPendentes();

        assertThat(status(id)).isEqualTo("FALHOU");
        assertThat(tentativas(id)).isEqualTo(5);
    }

    @Test
    void botBloqueadoDesisteNaHora() {
        vincular();
        doThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN)).when(telegram).enviarMensagem(anyLong(), anyString());
        UUID id = notificacao(agendada("71999998888", QUINTA_9H), 0);

        envio.enviarPendentes();

        assertThat(status(id)).isEqualTo("FALHOU");
        assertThat(tentativas(id)).isEqualTo(1);
    }

    @Test
    void limiteDeEnvioTentaDeNovo() {
        vincular();
        doThrow(new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS))
                .when(telegram).enviarMensagem(anyLong(), anyString());
        UUID id = notificacao(agendada("71999998888", QUINTA_9H), 0);

        envio.enviarPendentes();

        assertThat(status(id)).isEqualTo("PENDENTE");
        assertThat(tentativas(id)).isEqualTo(1);
    }

    @Test
    void lembreteDisparadoChegaAoPaciente() {
        vincular();
        agenda.agendar(new DadosDaConsulta(UUID.randomUUID(), "Maria Souza", "71999998888", "Dra. Ana",
                OffsetDateTime.parse(QUINTA_9H)));
        relogio.ajustar(OffsetDateTime.parse("2026-10-14T18:00:00-03:00"));
        disparo.disparar();

        assertThat(envio.enviarPendentes()).isEqualTo(1);

        verify(telegram).enviarComBotoes(eq(42L), contains("é amanhã, quinta-feira, 15/10, às 09:00"), anyList());
    }

    @Test
    void lembreteSemRespostaSaiComOsBotoesDaPropriaNotificacao() {
        vincular();
        UUID id = notificacao("LembreteDeConsulta", lembrete("VESPERA", QUINTA_9H), 0);

        envio.enviarPendentes();

        verify(telegram).enviarComBotoes(eq(42L), contains("Você confirma a presença?"), eq(BotoesDoLembrete.para(id)));
        assertThat(status(id)).isEqualTo("ENVIADA");
        // Guardado pra conferir, no toque, que o botão veio da mesma conversa.
        assertThat(jdbc.queryForObject("select chat_id from notificacoes where id = ?", Long.class, id)).isEqualTo(42L);
    }

    @Test
    void duasHorasDeQuemConfirmouSaiSemBotoes() {
        vincular();
        UUID id = notificacao("LembreteDeConsulta", lembrete("DUAS_HORAS", QUINTA_9H), 0);
        responder(id, "CONFIRMADA");

        envio.enviarPendentes();

        verify(telegram).enviarMensagem(eq(42L), contains("Até daqui a pouco"));
        verify(telegram, never()).enviarComBotoes(anyLong(), anyString(), anyList());
        assertThat(status(id)).isEqualTo("ENVIADA");
    }

    @Test
    void duasHorasDeQuemCancelouEDispensado() {
        vincular();
        UUID id = notificacao("LembreteDeConsulta", lembrete("DUAS_HORAS", QUINTA_9H), 0);
        responder(id, "CANCELAMENTO");

        assertThat(envio.enviarPendentes()).isZero();

        assertThat(status(id)).isEqualTo("DISPENSADA");
        verifyNoInteractions(telegram);
    }

    @Test
    void duasHorasDeQuemPediuRemarcacaoEDispensado() {
        vincular();
        UUID id = notificacao("LembreteDeConsulta", lembrete("DUAS_HORAS", QUINTA_9H), 0);
        responder(id, "REMARCACAO");

        assertThat(envio.enviarPendentes()).isZero();

        assertThat(status(id)).isEqualTo("DISPENSADA");
        verifyNoInteractions(telegram);
    }

    private void vincular() {
        jdbc.update("insert into contatos_telegram (telefone, chat_id, vinculado_em) values ('5571999998888', 42, now())");
    }

    private UUID notificacao(String evento, int tentativas) {
        return notificacao("ConsultaAgendada", evento, tentativas);
    }

    private UUID notificacao(String tipo, String evento, int tentativas) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into notificacoes (id, message_id, consulta_id, tipo, evento, status, criada_em, tentativas)
                values (?, null, ?, ?, ?::jsonb, 'PENDENTE', now(), ?)
                """, id, CONSULTA, tipo, evento, tentativas);
        return id;
    }

    /** A resposta do paciente a um lembrete anterior, pro mesmo horário da consulta. */
    private void responder(UUID notificacaoId, String resposta) {
        jdbc.update("""
                insert into confirmacoes (consulta_id, data_hora_consulta, resposta, notificacao_id, respondida_em)
                values (?, ?::timestamptz, ?, ?, now())
                """, CONSULTA, QUINTA_9H, resposta, notificacaoId);
    }

    private static String lembrete(String tipo, String dataHora) {
        return """
                {"lembrete": "%s", "pacienteNome": "Maria Souza", "pacienteTelefone": "71999998888",
                 "profissionalNome": "Dra. Ana", "dataHora": "%s"}
                """.formatted(tipo, dataHora);
    }

    private static String agendada(String telefone, String dataHora) {
        return """
                {"consultaId": "0199f000-0000-7000-8000-0000000000dd", "pacienteNome": "Maria Souza",
                 "pacienteTelefone": "%s", "profissionalNome": "Dra. Ana",
                 "dataHora": "%s", "ocorridoEm": "2026-10-12T10:00:00-03:00"}
                """.formatted(telefone, dataHora);
    }

    private String status(UUID id) {
        return jdbc.queryForObject("select status from notificacoes where id = ?", String.class, id);
    }

    private int tentativas(UUID id) {
        Integer total = jdbc.queryForObject("select tentativas from notificacoes where id = ?", Integer.class, id);
        return total == null ? 0 : total;
    }
}
