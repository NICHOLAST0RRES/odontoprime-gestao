package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.confirmacao.Desfecho;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaAoLembrete;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Chat;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Mensagem;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Toque;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Protege a conversa com o paciente depois do toque: o que ele vê pra cada desfecho, quando
 * os botões somem, e que um dado adulterado nem chega a consultar o banco. Teste de unidade,
 * com a RespostaAoLembrete e o ClienteTelegram simulados.
 */
class ToqueNoLembreteTest {

    private static final UUID NOTIFICACAO = UUID.fromString("0199f000-0000-7000-8000-0000000000aa");

    private RespostaAoLembrete respostas;
    private ClienteTelegram telegram;
    private ToqueNoLembrete toqueNoLembrete;

    @BeforeEach
    void montar() {
        respostas = mock(RespostaAoLembrete.class);
        telegram = mock(ClienteTelegram.class);
        toqueNoLembrete = new ToqueNoLembrete(respostas, telegram);
    }

    @Test
    void confirmacaoRegistradaTiraOsBotoesEAgradece() {
        when(respostas.registrar(NOTIFICACAO, 42, RespostaDoPaciente.CONFIRMADA)).thenReturn(Desfecho.REGISTRADA);

        toqueNoLembrete.tratar(toque("confirmar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_CONFIRMADA);
        verify(telegram).removerBotoes(42, 555);
        verify(telegram).enviarMensagem(42, ToqueNoLembrete.MENSAGEM_CONFIRMADA);
    }

    @Test
    void pedidoDeRemarcacaoRegistradoAvisaQueAClinicaVaiLigar() {
        when(respostas.registrar(NOTIFICACAO, 42, RespostaDoPaciente.REMARCACAO)).thenReturn(Desfecho.REGISTRADA);

        toqueNoLembrete.tratar(toque("remarcar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_REMARCACAO);
        verify(telegram).enviarMensagem(42, ToqueNoLembrete.MENSAGEM_REMARCACAO);
    }

    @Test
    void consultaQueMudouTiraOsBotoesSemAgradecer() {
        when(respostas.registrar(NOTIFICACAO, 42, RespostaDoPaciente.CONFIRMADA)).thenReturn(Desfecho.CONSULTA_MUDOU);

        toqueNoLembrete.tratar(toque("confirmar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_CONSULTA_MUDOU);
        verify(telegram).removerBotoes(42, 555);
        verify(telegram, never()).enviarMensagem(anyLong(), anyString());
    }

    @Test
    void notificacaoDeOutraConversaNaoMexeEmNada() {
        when(respostas.registrar(NOTIFICACAO, 42, RespostaDoPaciente.CONFIRMADA)).thenReturn(Desfecho.NAO_ENCONTRADA);

        toqueNoLembrete.tratar(toque("confirmar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_INVALIDO);
        verify(telegram, never()).removerBotoes(anyLong(), anyLong());
        verify(telegram, never()).enviarMensagem(anyLong(), anyString());
    }

    @Test
    void naoVouComparecerSoTrocaOsBotoesPelaConfirmacao() {
        toqueNoLembrete.tratar(toque("naovou:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_TEM_CERTEZA);
        verify(telegram).trocarBotoes(42, 555, BotoesDoLembrete.confirmacaoDeCancelamento(NOTIFICACAO));
        verifyNoInteractions(respostas);
    }

    @Test
    void voltarDevolveOsBotoesDoLembreteSemGravarNada() {
        toqueNoLembrete.tratar(toque("voltar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_VOLTAR);
        verify(telegram).trocarBotoes(42, 555, BotoesDoLembrete.para(NOTIFICACAO));
        verifyNoInteractions(respostas);
    }

    @Test
    void simCancelarRegistraOCancelamento() {
        when(respostas.registrar(NOTIFICACAO, 42, RespostaDoPaciente.CANCELAMENTO)).thenReturn(Desfecho.REGISTRADA);

        toqueNoLembrete.tratar(toque("cancelar:" + NOTIFICACAO));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_CANCELAMENTO);
        verify(telegram).removerBotoes(42, 555);
        verify(telegram).enviarMensagem(42, ToqueNoLembrete.MENSAGEM_CANCELAMENTO);
    }

    @Test
    void dadoAdulteradoNemConsultaOBanco() {
        toqueNoLembrete.tratar(toque("confirmar:qualquer-coisa"));

        verify(telegram).responderToque("toque-1", ToqueNoLembrete.AVISO_INVALIDO);
        verifyNoInteractions(respostas);
    }

    private static Toque toque(String dado) {
        Mensagem doBot = new Mensagem(555, new Chat(42, "private"), null, "Lembrete...", null);
        return new Toque("toque-1", new Usuario(99), doBot, dado);
    }
}
