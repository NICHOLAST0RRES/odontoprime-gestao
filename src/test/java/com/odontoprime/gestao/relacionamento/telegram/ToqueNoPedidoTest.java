package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Chat;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Mensagem;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Toque;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Protege o caminho do toque num pedido do agente: vai pra conversa com o telefone do vínculo,
 * dado adulterado não passa, e o lembrete continua com o tratamento dele.
 */
class ToqueNoPedidoTest {

    private static final String PEDIDO = "0199f000-0000-7000-8000-0000000000aa";
    private static final String TELEFONE = "5571999998888";

    private final VinculoDoTelegram vinculo = mock(VinculoDoTelegram.class);
    private final ConversaComOAgente conversa = mock(ConversaComOAgente.class);
    private final ClienteTelegram telegram = mock(ClienteTelegram.class);
    private final ToqueNoPedido toqueNoPedido = new ToqueNoPedido(vinculo, conversa, telegram);

    @BeforeEach
    void vinculado() {
        when(vinculo.telefoneVinculadoA(42)).thenReturn(Optional.of(TELEFONE));
        when(conversa.receberToque(anyLong(), anyString(), anyString(), anyBoolean())).thenReturn(true);
    }

    @Test
    void confirmarVaiPraConversaETiraOsBotoes() {
        toqueNoPedido.tratar(toque(BotoesDoPedido.para(PEDIDO).get(0).dado()));

        verify(conversa).receberToque(42, TELEFONE, PEDIDO, true);
        verify(telegram).responderToque("toque-1", ToqueNoPedido.AVISO_CONFIRMOU);
        verify(telegram).removerBotoes(42, 555);
    }

    @Test
    void agoraNaoVaiPraConversaComoDesistencia() {
        toqueNoPedido.tratar(toque(BotoesDoPedido.para(PEDIDO).get(1).dado()));

        verify(conversa).receberToque(42, TELEFONE, PEDIDO, false);
    }

    @Test
    void filaCheiaDeixaOsBotoesPraTentarDeNovo() {
        when(conversa.receberToque(42, TELEFONE, PEDIDO, true)).thenReturn(false);

        toqueNoPedido.tratar(toque("pedido:sim:" + PEDIDO));

        verify(telegram).responderToque("toque-1", ToqueNoPedido.AVISO_OCUPADO);
        verify(telegram, never()).removerBotoes(anyLong(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"pedido:sim:nao-e-um-id", "pedido:talvez:" + PEDIDO, "pedido:"})
    void dadoAdulteradoNaoPassa(String dado) {
        toqueNoPedido.tratar(toque(dado));

        verifyNoInteractions(conversa);
        verify(telegram).responderToque("toque-1", ToqueNoPedido.AVISO_INVALIDO);
    }

    @Test
    void conversaSemVinculoNaoConfirmaNada() {
        when(vinculo.telefoneVinculadoA(42)).thenReturn(Optional.empty());

        toqueNoPedido.tratar(toque("pedido:sim:" + PEDIDO));

        verifyNoInteractions(conversa);
    }

    @Test
    void oReceptorSeparaOsToquesDoPedidoEDoLembrete() {
        Toque doPedido = toque("pedido:sim:" + PEDIDO);
        Toque doLembrete = toque("confirmar:" + PEDIDO);
        when(telegram.buscarAtualizacoes(anyLong()))
                .thenReturn(List.of(new Update(1, null, doPedido), new Update(2, null, doLembrete)));
        ToqueNoLembrete noLembrete = mock(ToqueNoLembrete.class);
        ToqueNoPedido noPedido = mock(ToqueNoPedido.class);

        new ReceptorDoTelegram(telegram, vinculo, new PropriedadesDoTelegram("token", Duration.ZERO),
                noLembrete, noPedido).buscarMensagens();

        verify(noPedido).tratar(doPedido);
        verify(noLembrete).tratar(doLembrete);
        verify(vinculo, never()).tratar(any());
    }

    private static Toque toque(String dado) {
        return new Toque("toque-1", new Usuario(99),
                new Mensagem(555, new Chat(42, "private"), null, "Marcar esta consulta?", null), dado);
    }
}
