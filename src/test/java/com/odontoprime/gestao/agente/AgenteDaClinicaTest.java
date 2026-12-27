package com.odontoprime.gestao.agente;

import com.odontoprime.gestao.agente.atendimento.ClienteDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.FerramentasDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken.Situacao;
import com.odontoprime.gestao.agente.atendimento.PropriedadesDoAtendimento;
import com.odontoprime.gestao.agente.conversa.Decisao;
import com.odontoprime.gestao.agente.conversa.LimiteDeMensagens;
import com.odontoprime.gestao.agente.conversa.MemoriaDaConversa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Protege o que chega ao paciente: sem token o modelo nem é chamado, qualquer falha vira um aviso
 * educado e o aviso técnico do limite de ferramentas não vaza. O modelo e o Atendimento são simulados.
 */
class AgenteDaClinicaTest {

    private static final String TELEFONE = "5571999998888";
    private static final String TOKEN = "token-da-maria";

    private final ChatModel modelo = mock(ChatModel.class);
    private final ClienteDoAtendimento atendimento = mock(ClienteDoAtendimento.class);
    private final FerramentasDoAtendimento ferramentas = mock(FerramentasDoAtendimento.class);
    private final LimiteDeMensagens limite = mock(LimiteDeMensagens.class);
    private final MemoriaDaConversa memoria = mock(MemoriaDaConversa.class);

    @BeforeEach
    void caminhoFeliz() {
        when(limite.avaliar(TELEFONE)).thenReturn(Decisao.LIBERADA);
        when(memoria.historico(TELEFONE)).thenReturn(List.of());
        when(modelo.getOptions()).thenReturn(ChatOptions.builder().build());
        when(atendimento.pedirToken(TELEFONE)).thenReturn(
                new PedidoDeToken(Situacao.EMITIDO, TOKEN, OffsetDateTime.parse("2026-12-24T02:30:00Z")));
        when(ferramentas.usar(eq(TOKEN), any())).thenAnswer(chamada -> {
            Function<ToolCallbackProvider, ?> acao = chamada.getArgument(1);
            return acao.apply(ToolCallbackProvider.from(List.of()));
        });
    }

    @Test
    void devolveOTextoDoModelo() {
        modeloResponde("  Você tem uma consulta amanhã.\n", "end_turn");

        assertThat(agente("chave").responder(TELEFONE, "tenho consulta?")).contains("Você tem uma consulta amanhã.");
    }

    @Test
    void quebraDeLinhaEscritaComoTextoViraQuebraDeVerdade() {
        modeloResponde("Horários:\\n- 08:00", "end_turn");

        assertThat(agente("chave").responder(TELEFONE, "tem horário?")).contains("Horários:\n- 08:00");
    }

    @Test
    void soFicaAtivoComAChaveDoAtendimento() {
        assertThat(agente("chave").ativo()).isTrue();
        assertThat(agente("").ativo()).isFalse();
    }

    @Test
    void oModeloRecebeADataDaClinica() {
        modeloResponde("ok", "end_turn");

        agente("chave").responder(TELEFONE, "que dia é hoje?");

        // 01:30 de quinta em UTC ainda é noite de quarta em Salvador.
        assertThat(promptEnviado().getSystemMessage().getText()).contains("quarta-feira, 23/12/2026");
    }

    @Test
    void oModeloRecebeAConversaAnteriorEDepoisAPergunta() {
        when(memoria.historico(TELEFONE)).thenReturn(List.of(
                new UserMessage("tem horário segunda?"), new AssistantMessage("Com a Dra. Ana ou o Dr. Carlos?")));
        modeloResponde("Ela tem às 08:00.", "end_turn");

        agente("chave").responder(TELEFONE, "Dra. Ana");

        assertThat(promptEnviado().getInstructions()).extracting(Message::getText).endsWith(
                "tem horário segunda?", "Com a Dra. Ana ou o Dr. Carlos?", "Dra. Ana");
        verify(memoria).guardar(TELEFONE, "Dra. Ana", "Ela tem às 08:00.");
    }

    @Test
    void falhaNaoEntraNaMemoria() {
        modeloResponde("", "end_turn");

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
        verify(memoria, never()).guardar(anyString(), anyString(), anyString());
    }

    @ParameterizedTest
    @CsvSource({"AVISAR_MINUTO,seguidas", "AVISAR_DIA,limite", "OCUPADO,muitas conversas"})
    void acimaDoLimiteAvisaSemChamarOModelo(Decisao decisao, String trechoDoAviso) {
        when(limite.avaliar(TELEFONE)).thenReturn(decisao);

        assertThat(agente("chave").responder(TELEFONE, "oi").orElseThrow()).contains(trechoDoAviso);
        verifyNoInteractions(atendimento, ferramentas);
    }

    @Test
    void quemJaFoiAvisadoNaoRecebeOutraResposta() {
        when(limite.avaliar(TELEFONE)).thenReturn(Decisao.IGNORAR);

        assertThat(agente("chave").responder(TELEFONE, "oi")).isEmpty();
        verifyNoInteractions(atendimento, ferramentas);
    }

    @Test
    void redisForaDoArViraAvisoSemGastarOModelo() {
        when(limite.avaliar(TELEFONE)).thenThrow(new QueryTimeoutException("Redis"));

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
        verifyNoInteractions(atendimento, ferramentas);
    }

    @Test
    void perguntaComChavesChegaComoFoiEscrita() {
        modeloResponde("ok", "end_turn");

        agente("chave").responder(TELEFONE, "meu nome é {nome} {");

        assertThat(promptEnviado().getUserMessage().getText()).isEqualTo("meu nome é {nome} {");
    }

    @ParameterizedTest
    @EnumSource(value = Situacao.class, names = {"SEM_PACIENTE", "TELEFONE_COMPARTILHADO"})
    void semTokenMandaPraRecepcaoSemChamarOModelo(Situacao situacao) {
        when(atendimento.pedirToken(TELEFONE)).thenReturn(new PedidoDeToken(situacao, null, null));

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.FALE_COM_A_RECEPCAO);
        verifyNoInteractions(ferramentas);
    }

    @Test
    void semChaveOAgenteFicaDesligado() {
        assertThat(agente("").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
        verifyNoInteractions(atendimento, ferramentas);
    }

    @Test
    void avisoDoLimiteDeFerramentasNaoChegaAoPaciente() {
        modeloResponde("Total tool call limit (6) exceeded for this turn", ToolCallLimitExceededException.FINISH_REASON);

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
    }

    @Test
    void atendimentoForaDoArViraAviso() {
        when(atendimento.pedirToken(TELEFONE)).thenThrow(new ResourceAccessException("sem rede"));

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
    }

    @Test
    void falhaDoModeloViraAviso() {
        when(modelo.call(any(Prompt.class))).thenThrow(new IllegalStateException("ThrottlingException"));

        assertThat(agente("chave").responder(TELEFONE, "oi")).contains(AgenteDaClinica.INDISPONIVEL);
    }

    private AgenteDaClinica agente(String chave) {
        Clock relogio = Clock.fixed(Instant.parse("2026-12-24T01:30:00Z"), ZoneOffset.UTC);
        return new AgenteDaClinica(ChatClient.builder(modelo), atendimento, ferramentas,
                new PropriedadesDoAtendimento("http://atendimento", chave), limite, memoria, relogio, "America/Bahia");
    }

    private void modeloResponde(String texto, String motivoDoFim) {
        Generation geracao = new Generation(new AssistantMessage(texto),
                ChatGenerationMetadata.builder().finishReason(motivoDoFim).build());
        when(modelo.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(geracao)));
    }

    private Prompt promptEnviado() {
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(modelo).call(prompt.capture());
        return prompt.getValue();
    }
}
