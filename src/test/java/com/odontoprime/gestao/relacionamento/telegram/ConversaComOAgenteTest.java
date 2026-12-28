package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.agente.AgenteDaClinica;
import com.odontoprime.gestao.agente.ConfirmacaoDoPedido;
import com.odontoprime.gestao.agente.RespostaDoAgente;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.web.client.ResourceAccessException;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Protege as filas entre o Telegram e o agente: uma conversa lenta não segura as outras, a mesma
 * conversa é respondida em ordem, e excesso de mensagens vira um aviso em vez de encher a memória.
 * O agente e o Telegram são simulados; as threads são de verdade.
 */
class ConversaComOAgenteTest {

    private static final String TELEFONE = "5571999998888";
    private static final long ESPERA = 5_000;

    private final AgenteDaClinica agente = mock(AgenteDaClinica.class);
    private final ConfirmacaoDoPedido confirmacao = mock(ConfirmacaoDoPedido.class);
    private final ClienteTelegram telegram = mock(ClienteTelegram.class);
    private final ConversaComOAgente conversa = new ConversaComOAgente(agente, confirmacao, telegram);

    // O agente simulado prende a pergunta "lenta" até o teste liberar.
    private final CountDownLatch lentaComecou = new CountDownLatch(1);
    private final CountDownLatch liberarLenta = new CountDownLatch(1);

    @BeforeEach
    void prepararAgente() {
        when(agente.ativo()).thenReturn(true);
        when(agente.responder(anyString(), anyString())).thenAnswer(chamada -> {
            String pergunta = chamada.getArgument(1);
            if ("lenta".equals(pergunta)) {
                lentaComecou.countDown();
                liberarLenta.await(ESPERA, TimeUnit.MILLISECONDS);
            }
            return "ignorada".equals(pergunta) ? Optional.empty() : Optional.of(new RespostaDoAgente("resposta: " + pergunta, Optional.empty()));
        });
    }

    @AfterEach
    void encerrar() throws InterruptedException {
        liberarLenta.countDown();
        conversa.destroy();
    }

    @Test
    void textoLivreVaiProAgente() {
        assertThat(conversa.aceita("tem horário amanhã?")).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"  ", "/start"})
    void comandoOuMensagemSemTextoNaoVaiProAgente(String texto) {
        assertThat(conversa.aceita(texto)).isFalse();
    }

    @Test
    void agenteDesligadoNaoAceitaNada() {
        when(agente.ativo()).thenReturn(false);

        assertThat(conversa.aceita("tem horário amanhã?")).isFalse();
    }

    @Test
    void mostraDigitandoEDepoisResponde() {
        conversa.receber(1, TELEFONE, "oi");

        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "resposta: oi");
        InOrder ordem = inOrder(telegram);
        ordem.verify(telegram).mostrarDigitando(1);
        ordem.verify(telegram).enviarMensagem(1, "resposta: oi");
    }

    @Test
    void mensagemIgnoradaPeloLimiteNaoRecebeResposta() {
        conversa.receber(1, TELEFONE, "ignorada");
        conversa.receber(1, TELEFONE, "depois");

        // Quando a segunda é respondida, a primeira já passou pela fila.
        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "resposta: depois");
        verify(telegram, times(1)).enviarMensagem(anyLong(), anyString());
    }

    @Test
    void mensagemLongaNaoGastaOAgente() {
        conversa.receber(1, TELEFONE, "a".repeat(ConversaComOAgente.TAMANHO_MAXIMO + 1));

        verify(telegram).enviarMensagem(1, ConversaComOAgente.MENSAGEM_LONGA);
        verify(agente, never()).responder(anyString(), anyString());
    }

    @Test
    void mesmaConversaERespondidaEmOrdem() throws InterruptedException {
        conversa.receber(1, TELEFONE, "lenta");
        assertThat(lentaComecou.await(ESPERA, TimeUnit.MILLISECONDS)).isTrue();
        conversa.receber(1, TELEFONE, "rápida");

        liberarLenta.countDown();

        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "resposta: rápida");
        InOrder ordem = inOrder(telegram);
        ordem.verify(telegram).enviarMensagem(1, "resposta: lenta");
        ordem.verify(telegram).enviarMensagem(1, "resposta: rápida");
    }

    @Test
    void conversaLentaNaoSeguraAOutra() throws InterruptedException {
        conversa.receber(1, TELEFONE, "lenta");
        assertThat(lentaComecou.await(ESPERA, TimeUnit.MILLISECONDS)).isTrue();

        conversa.receber(2, "5571988887777", "rápida");

        // A lenta ainda está presa quando a outra conversa recebe a resposta.
        verify(telegram, timeout(ESPERA)).enviarMensagem(2, "resposta: rápida");
        verify(telegram, never()).enviarMensagem(1, "resposta: lenta");
    }

    @Test
    void filaCheiaAvisaEmVezDeAcumular() throws InterruptedException {
        conversa.receber(1, TELEFONE, "lenta");
        assertThat(lentaComecou.await(ESPERA, TimeUnit.MILLISECONDS)).isTrue();
        for (int i = 0; i < ConversaComOAgente.MENSAGENS_POR_FILA; i++) {
            conversa.receber(1, TELEFONE, "na fila " + i);
        }
        verify(telegram, never()).enviarMensagem(1, ConversaComOAgente.OCUPADO);

        conversa.receber(1, TELEFONE, "uma a mais");

        verify(telegram).enviarMensagem(1, ConversaComOAgente.OCUPADO);
    }

    @Test
    void falhaDoTelegramNaoParaAFila() {
        doThrow(new ResourceAccessException("sem rede")).when(telegram).enviarMensagem(1, "resposta: primeira");

        conversa.receber(1, TELEFONE, "primeira");
        conversa.receber(1, TELEFONE, "segunda");

        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "resposta: segunda");
    }

    @Test
    void semODigitandoARespostaVaiDoMesmoJeito() {
        doThrow(new ResourceAccessException("sem rede")).when(telegram).mostrarDigitando(anyLong());

        conversa.receber(1, TELEFONE, "oi");

        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "resposta: oi");
    }

    @Test
    void pedidoPendenteVaiComOsBotoes() {
        String pedido = "0199f000-0000-7000-8000-0000000000aa";
        when(agente.responder(TELEFONE, "marca às 9h"))
                .thenReturn(Optional.of(new RespostaDoAgente("Marcar esta consulta?", Optional.of(pedido))));

        conversa.receber(1, TELEFONE, "marca às 9h");

        verify(telegram, timeout(ESPERA)).enviarComBotoes(1, "Marcar esta consulta?", BotoesDoPedido.para(pedido));
    }

    @Test
    void toqueConfirmaOuDesisteEMandaOResultado() {
        when(confirmacao.confirmar(TELEFONE, "p1")).thenReturn("Pronto!");
        when(confirmacao.desistir(TELEFONE, "p2")).thenReturn("Tudo bem.");

        assertThat(conversa.receberToque(1, TELEFONE, "p1", true)).isTrue();
        assertThat(conversa.receberToque(1, TELEFONE, "p2", false)).isTrue();

        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "Pronto!");
        verify(telegram, timeout(ESPERA)).enviarMensagem(1, "Tudo bem.");
    }
}
