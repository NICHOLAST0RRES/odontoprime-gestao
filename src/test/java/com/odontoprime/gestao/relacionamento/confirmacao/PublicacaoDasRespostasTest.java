package com.odontoprime.gestao.relacionamento.confirmacao;

import com.odontoprime.gestao.TesteDeIntegracao;
import com.odontoprime.gestao.mensageria.MensageriaConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a publicação das respostas pro Atendimento, com o RabbitMQ de verdade: cada resposta
 * sai no clinica.eventos com a routing key certa e o JSON que o .NET lê; resposta recusada ou
 * repetida não publica nada; e o registro do Modulith marca o evento como entregue.
 */
class PublicacaoDasRespostasTest extends TesteDeIntegracao {

    private static final String FILA = "teste.respostas-do-paciente";
    private static final UUID CONSULTA = UUID.fromString("0199f000-0000-7000-8000-0000000000ff");
    private static final String QUINTA_9H = "2026-10-15T09:00:00-03:00";
    private static final long CHAT = 42;

    @Autowired
    private RespostaAoLembrete respostas;

    @Autowired
    private AmqpAdmin amqp;

    @Autowired
    private RabbitTemplate rabbit;

    private UUID lembrete;

    @BeforeEach
    void filaOuvindoAsRespostas() {
        // Faz o papel da fila que o Atendimento declara na parte B.
        Queue fila = new Queue(FILA, true);
        TopicExchange exchange = new TopicExchange(MensageriaConfig.EXCHANGE, true, false);
        amqp.declareQueue(fila);
        for (String chave : new String[] {"presenca.confirmada", "remarcacao.solicitada", "cancelamento.solicitado"}) {
            Binding binding = BindingBuilder.bind(fila).to(exchange).with(chave);
            amqp.declareBinding(binding);
        }
        amqp.purgeQueue(FILA, false);

        jdbc.update("""
                insert into ultimo_evento_por_consulta (consulta_id, ocorrido_em, tipo) values (?, now(), 'ConsultaAgendada')
                """, CONSULTA);
        notificacao("ConsultaAgendada", "{\"dataHora\": \"" + QUINTA_9H + "\"}");
        lembrete = notificacao("LembreteDeConsulta",
                "{\"lembrete\": \"VESPERA\", \"pacienteNome\": \"Maria Souza\", \"dataHora\": \"" + QUINTA_9H + "\"}");
    }

    @Test
    void confirmacaoPublicaPresencaConfirmadaComOContratoDoAtendimento() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);

        Message mensagem = receber();
        assertThat(mensagem).isNotNull();
        assertThat(mensagem.getMessageProperties().getReceivedRoutingKey()).isEqualTo("presenca.confirmada");

        String json = new String(mensagem.getBody(), StandardCharsets.UTF_8);
        assertThat(json)
                .contains("\"eventoId\":\"")
                .contains("\"consultaId\":\"" + CONSULTA + "\"")
                .contains("\"dataHora\":\"" + QUINTA_9H + "\"")
                .contains("\"ocorridoEm\":\"");
    }

    @Test
    void pedidoDeRemarcacaoPublicaRemarcacaoSolicitada() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.REMARCACAO);

        assertThat(receber().getMessageProperties().getReceivedRoutingKey()).isEqualTo("remarcacao.solicitada");
    }

    @Test
    void simCancelarPublicaCancelamentoSolicitado() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CANCELAMENTO);

        assertThat(receber().getMessageProperties().getReceivedRoutingKey()).isEqualTo("cancelamento.solicitado");
    }

    @Test
    void respostaRecusadaNaoPublicaNada() {
        jdbc.update("update ultimo_evento_por_consulta set tipo = 'ConsultaCancelada' where consulta_id = ?", CONSULTA);
        notificacao("ConsultaCancelada", "{\"dataHoraOriginal\": \"" + QUINTA_9H + "\"}");

        assertThat(respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA)).isEqualTo(Desfecho.CONSULTA_MUDOU);

        assertThat(rabbit.receive(FILA, 1000)).isNull();
        assertThat(contar("event_publication")).isZero();
    }

    @Test
    void segundoToqueNaoPublicaDeNovo() {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);
        assertThat(receber()).isNotNull();

        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);

        assertThat(rabbit.receive(FILA, 1000)).isNull();
    }

    @Test
    void registroDoModulithMarcaOEventoComoEntregue() throws InterruptedException {
        respostas.registrar(lembrete, CHAT, RespostaDoPaciente.CONFIRMADA);
        assertThat(receber()).isNotNull();

        // A marcação de entregue acontece logo depois do envio: espera até 5s.
        int entregues = 0;
        for (int tentativa = 0; tentativa < 50 && entregues == 0; tentativa++) {
            Integer total = jdbc.queryForObject(
                    "select count(*) from event_publication where completion_date is not null", Integer.class);
            entregues = total == null ? 0 : total;
            if (entregues == 0) {
                Thread.sleep(100);
            }
        }
        assertThat(entregues).isEqualTo(1);
        assertThat(contar("event_publication")).isEqualTo(1);
    }

    private Message receber() {
        return rabbit.receive(FILA, 5000);
    }

    private UUID notificacao(String tipo, String evento) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into notificacoes (id, message_id, consulta_id, tipo, evento, status, criada_em, chat_id)
                values (?, null, ?, ?, ?::jsonb, 'ENVIADA', clock_timestamp(), ?)
                """, id, CONSULTA, tipo, evento, CHAT);
        return id;
    }
}
