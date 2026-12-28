package com.odontoprime.gestao.agente.pedido;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege o "vale uma vez só e por pouco tempo", com um Redis de verdade: toque repetido, botão antigo
 * e pedido de outra pessoa não levam nada.
 */
class PedidosPendentesTest extends TesteDeIntegracao {

    private static final String MARIA = "5571999998888";
    private static final String JOAO = "5571988887777";

    @Autowired
    private PedidosPendentes pedidos;

    @Test
    void entregaOPedidoInteiroUmaVezSo() {
        PedidoPendente pedido = pedido();
        pedidos.guardar(MARIA, pedido);

        assertThat(pedidos.retirar(MARIA, pedido.id())).contains(pedido);
        assertThat(pedidos.retirar(MARIA, pedido.id())).isEmpty();
    }

    @Test
    void pedidoNovoSubstituiOAnterior() {
        PedidoPendente antigo = pedido();
        PedidoPendente novo = pedido();
        pedidos.guardar(MARIA, antigo);
        pedidos.guardar(MARIA, novo);

        // O toque no botão antigo não executa nada e não gasta o pedido novo.
        assertThat(pedidos.retirar(MARIA, antigo.id())).isEmpty();
        assertThat(pedidos.retirar(MARIA, novo.id())).contains(novo);
    }

    @Test
    void umPacienteNaoLevaOPedidoDoOutro() {
        PedidoPendente pedido = pedido();
        pedidos.guardar(MARIA, pedido);

        assertThat(pedidos.retirar(JOAO, pedido.id())).isEmpty();
        assertThat(pedidos.retirar(MARIA, pedido.id())).isPresent();
    }

    @Test
    void pedidoSemRespostaExpiraSozinho() {
        pedidos.guardar(MARIA, pedido());

        assertThat(redis.getExpire(PedidosPendentes.chave(MARIA)))
                .isPositive().isLessThanOrEqualTo(PedidosPendentes.VALIDADE.toSeconds());
    }

    private static PedidoPendente pedido() {
        return new PedidoPendente(UUID.randomUUID().toString(), Alteracao.AGENDAR,
                Map.of("dentistaId", "d1", "tipoAtendimento", 2), "Limpeza com Dra. Ana Ribeiro\nsegunda-feira, às 09:00");
    }
}
