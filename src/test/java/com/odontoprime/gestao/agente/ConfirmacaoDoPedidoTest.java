package com.odontoprime.gestao.agente;

import com.odontoprime.gestao.agente.atendimento.ClienteDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.FerramentasDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken.Situacao;
import com.odontoprime.gestao.agente.conversa.MemoriaDaConversa;
import com.odontoprime.gestao.agente.pedido.Alteracao;
import com.odontoprime.gestao.agente.pedido.PedidoPendente;
import com.odontoprime.gestao.agente.pedido.PedidosPendentes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.web.client.ResourceAccessException;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Protege o que acontece depois do toque: executa uma vez só, e o paciente nunca lê "nada mudou"
 * quando a agenda pode ter mudado, nem "marquei" quando não marcou.
 */
class ConfirmacaoDoPedidoTest {

    private static final String TELEFONE = "5571999998888";
    private static final PedidoPendente PEDIDO = new PedidoPendente("p1", Alteracao.AGENDAR,
            Map.of("dentistaId", "d1"), "Limpeza com Dra. Ana Ribeiro\nsegunda-feira, 28/12, às 09:00");

    private final PedidosPendentes pedidos = mock(PedidosPendentes.class);
    private final ClienteDoAtendimento atendimento = mock(ClienteDoAtendimento.class);
    private final FerramentasDoAtendimento ferramentas = mock(FerramentasDoAtendimento.class);
    private final MemoriaDaConversa memoria = mock(MemoriaDaConversa.class);
    private final ConfirmacaoDoPedido confirmacao =
            new ConfirmacaoDoPedido(pedidos, atendimento, ferramentas, memoria);

    @BeforeEach
    void caminhoFeliz() {
        when(pedidos.retirar(TELEFONE, "p1")).thenReturn(Optional.of(PEDIDO));
        when(atendimento.pedirToken(TELEFONE)).thenReturn(
                new PedidoDeToken(Situacao.EMITIDO, "token", OffsetDateTime.parse("2026-12-28T13:00:00Z")));
        when(ferramentas.executar("token", PEDIDO)).thenReturn(true);
    }

    @Test
    void confirmarExecutaEContaOResultado() {
        String texto = confirmacao.confirmar(TELEFONE, "p1");

        assertThat(texto).isEqualTo(PEDIDO.textoDoSucesso());
        verify(memoria).guardar(TELEFONE, "Confirmar", texto);
    }

    @Test
    void pedidoQueNaoValeMaisNaoExecuta() {
        when(pedidos.retirar(TELEFONE, "p1")).thenReturn(Optional.empty());

        assertThat(confirmacao.confirmar(TELEFONE, "p1")).isEqualTo(ConfirmacaoDoPedido.NAO_VALE_MAIS);
        verifyNoInteractions(atendimento, ferramentas);
    }

    @Test
    void recusaDoAtendimentoNaoViraSucesso() {
        when(ferramentas.executar("token", PEDIDO)).thenReturn(false);

        assertThat(confirmacao.confirmar(TELEFONE, "p1")).isEqualTo(Alteracao.AGENDAR.recusa());
    }

    @Test
    void falhaAntesDeExecutarDizQueNadaMudou() {
        when(atendimento.pedirToken(TELEFONE)).thenThrow(new ResourceAccessException("sem rede"));

        assertThat(confirmacao.confirmar(TELEFONE, "p1")).isEqualTo(ConfirmacaoDoPedido.NADA_MUDOU);
        verifyNoInteractions(ferramentas);
    }

    @Test
    void falhaDuranteAExecucaoNaoRepeteNemPromete() {
        when(ferramentas.executar(anyString(), any())).thenThrow(new IllegalStateException("tempo esgotado"));

        assertThat(confirmacao.confirmar(TELEFONE, "p1")).isEqualTo(ConfirmacaoDoPedido.SEM_CERTEZA);
        verify(ferramentas, times(1)).executar("token", PEDIDO);
    }

    @Test
    void falhaDaMemoriaNaoEscondeOSucesso() {
        doThrow(new QueryTimeoutException("Redis")).when(memoria).guardar(anyString(), anyString(), anyString());

        assertThat(confirmacao.confirmar(TELEFONE, "p1")).isEqualTo(PEDIDO.textoDoSucesso());
    }

    @Test
    void desistirDescartaSemExecutar() {
        assertThat(confirmacao.desistir(TELEFONE, "p1")).isEqualTo(ConfirmacaoDoPedido.DESISTIU);
        verify(pedidos).retirar(TELEFONE, "p1");
        verifyNoInteractions(atendimento, ferramentas);
    }
}
