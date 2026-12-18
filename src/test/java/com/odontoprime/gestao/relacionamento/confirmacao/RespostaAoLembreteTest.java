package com.odontoprime.gestao.relacionamento.confirmacao;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a regra de quando uma resposta vale: só pra notificação de lembrete enviada pra
 * mesma conversa, só se a consulta continua no mesmo horário, e só a primeira resposta por
 * horário. Usa o banco de verdade, montando as linhas que o Inbox e o envio gravariam.
 */
class RespostaAoLembreteTest extends TesteDeIntegracao {

    private static final UUID CONSULTA = UUID.fromString("0199f000-0000-7000-8000-0000000000ee");
    private static final String QUINTA_9H = "2026-10-15T09:00:00-03:00";
    private static final String SEXTA_14H = "2026-10-16T14:00:00-03:00";
    private static final long CHAT = 42;

    @Autowired
    private RespostaAoLembrete respostas;

    private UUID lembrete;

    @BeforeEach
    void consultaAgendadaComLembreteEnviado() {
        ultimoEvento("ConsultaAgendada", "{\"dataHora\": \"" + QUINTA_9H + "\"}");
        lembrete = lembreteEnviado(QUINTA_9H, CHAT);
    }

    @Test
    void primeiraRespostaEhRegistrada() {
        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.REGISTRADA);

        assertThat(respostaGravada()).isEqualTo("CONFIRMADA");
    }

    @Test
    void pedidoDeCancelamentoEhRegistrado() {
        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CANCELAMENTO)).isEqualTo(Desfecho.REGISTRADA);

        assertThat(respostaGravada()).isEqualTo("CANCELAMENTO");
    }

    @Test
    void segundoToqueNaoMudaAPrimeiraResposta() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);

        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.REMARCACAO))
                .isEqualTo(Desfecho.JA_RESPONDIDA);

        assertThat(contar("confirmacoes")).isEqualTo(1);
        assertThat(respostaGravada()).isEqualTo("CONFIRMADA");
    }

    @Test
    void toqueDeOutraConversaNaoVale() {
        // O callback_data pode ser adulterado: o id certo vindo de outro chat não confirma nada.
        assertThat(respostas.registrar(lembrete, 43, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.NAO_ENCONTRADA);

        assertThat(contar("confirmacoes")).isZero();
    }

    @Test
    void notificacaoQueNaoEhLembreteNaoVale() {
        UUID aviso = notificacao("ConsultaAgendada", "{\"dataHora\": \"" + QUINTA_9H + "\"}", CHAT);

        assertThat(respostas.registrar(aviso, CHAT, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.NAO_ENCONTRADA);
    }

    @Test
    void consultaCanceladaDepoisDoLembreteNaoAceitaResposta() {
        ultimoEvento("ConsultaCancelada", "{\"dataHoraOriginal\": \"" + QUINTA_9H + "\"}");

        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.CONSULTA_MUDOU);

        assertThat(contar("confirmacoes")).isZero();
    }

    @Test
    void consultaRemarcadaDepoisDoLembreteNaoAceitaResposta() {
        ultimoEvento("ConsultaReagendada",
                "{\"dataHoraAnterior\": \"" + QUINTA_9H + "\", \"dataHoraNova\": \"" + SEXTA_14H + "\"}");

        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.CONSULTA_MUDOU);
    }

    @Test
    void horarioNovoPedeConfirmacaoNova() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);

        ultimoEvento("ConsultaReagendada",
                "{\"dataHoraAnterior\": \"" + QUINTA_9H + "\", \"dataHoraNova\": \"" + SEXTA_14H + "\"}");
        UUID lembreteDoHorarioNovo = lembreteEnviado(SEXTA_14H, CHAT);

        assertThat(respostas.registrar(lembreteDoHorarioNovo, CHAT, RespostaDoPaciente.REMARCACAO))
                .isEqualTo(Desfecho.REGISTRADA);
        assertThat(contar("confirmacoes")).isEqualTo(2);
    }

    /** O que o Inbox grava ao aplicar um evento: a notificação do evento e o último evento da consulta. */
    private void ultimoEvento(String tipo, String evento) {
        notificacao(tipo, evento, null);
        jdbc.update("""
                insert into ultimo_evento_por_consulta (consulta_id, ocorrido_em, tipo) values (?, now(), ?)
                on conflict (consulta_id) do update set ocorrido_em = excluded.ocorrido_em, tipo = excluded.tipo
                """, CONSULTA, tipo);
    }

    /** O que o disparo e o envio gravam: o lembrete, já enviado pra uma conversa. */
    private UUID lembreteEnviado(String dataHora, long chat) {
        return notificacao("LembreteDeConsulta",
                "{\"lembrete\": \"VESPERA\", \"pacienteNome\": \"Maria Souza\", \"dataHora\": \"" + dataHora + "\"}",
                chat);
    }

    private UUID notificacao(String tipo, String evento, Long chat) {
        UUID id = UUID.randomUUID();
        // clock_timestamp() muda a cada linha: a ordem por criada_em fica igual à ordem de inserção.
        jdbc.update("""
                insert into notificacoes (id, message_id, consulta_id, tipo, evento, status, criada_em, chat_id)
                values (?, null, ?, ?, ?::jsonb, 'ENVIADA', clock_timestamp(), ?)
                """, id, CONSULTA, tipo, evento, chat);
        return id;
    }

    private String respostaGravada() {
        return jdbc.queryForObject("select resposta from confirmacoes where consulta_id = ?", String.class, CONSULTA);
    }
}
