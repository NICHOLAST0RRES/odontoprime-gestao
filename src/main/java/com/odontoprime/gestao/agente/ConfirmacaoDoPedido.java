package com.odontoprime.gestao.agente;

import com.odontoprime.gestao.agente.atendimento.ClienteDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.FerramentasDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken;
import com.odontoprime.gestao.agente.conversa.MemoriaDaConversa;
import com.odontoprime.gestao.agente.pedido.PedidoPendente;
import com.odontoprime.gestao.agente.pedido.PedidosPendentes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** O toque do paciente num pedido. É o único lugar que muda a agenda, e o modelo não participa. */
@Service
public class ConfirmacaoDoPedido {

    static final String NAO_VALE_MAIS =
            "Esse pedido não vale mais: já foi respondido, expirou ou foi trocado por outro. Se ainda quiser, me peça de novo.";
    static final String DESISTIU = "Tudo bem, não mudei nada.";
    static final String NADA_MUDOU = "Não consegui falar com a clínica agora, e nada foi alterado. Peça de novo em instantes.";
    static final String SEM_CERTEZA =
            "A clínica não respondeu a tempo, e não sei se deu certo. Antes de tentar de novo, me pergunte quais são as suas consultas.";

    private static final Logger log = LoggerFactory.getLogger(ConfirmacaoDoPedido.class);

    private final PedidosPendentes pedidos;
    private final ClienteDoAtendimento atendimento;
    private final FerramentasDoAtendimento ferramentas;
    private final MemoriaDaConversa memoria;

    public ConfirmacaoDoPedido(PedidosPendentes pedidos, ClienteDoAtendimento atendimento,
                               FerramentasDoAtendimento ferramentas, MemoriaDaConversa memoria) {
        this.pedidos = pedidos;
        this.atendimento = atendimento;
        this.ferramentas = ferramentas;
        this.memoria = memoria;
    }

    public String confirmar(String telefone, String pedidoId) {
        Optional<PedidoPendente> pedido;
        PedidoDeToken token;
        try {
            pedido = pedidos.retirar(telefone, pedidoId);
            if (pedido.isEmpty()) {
                return NAO_VALE_MAIS;
            }
            token = atendimento.pedirToken(telefone);
        } catch (RuntimeException e) {
            log.warn("O pedido não chegou a ser executado", e);
            return NADA_MUDOU;
        }
        if (token.situacao() != PedidoDeToken.Situacao.EMITIDO) {
            return AgenteDaClinica.FALE_COM_A_RECEPCAO;
        }
        String resultado = executar(token.token(), pedido.get());
        lembrar(telefone, "Confirmar", resultado);
        return resultado;
    }

    public String desistir(String telefone, String pedidoId) {
        try {
            if (pedidos.retirar(telefone, pedidoId).isEmpty()) {
                return NAO_VALE_MAIS;
            }
        } catch (RuntimeException e) {
            // Sem o Redis o pedido também não pode ser confirmado, e expira sozinho.
            log.warn("Não deu pra descartar o pedido", e);
            return DESISTIU;
        }
        lembrar(telefone, "Agora não", DESISTIU);
        return DESISTIU;
    }

    private String executar(String token, PedidoPendente pedido) {
        try {
            return ferramentas.executar(token, pedido) ? pedido.textoDoSucesso() : pedido.alteracao().recusa();
        } catch (RuntimeException e) {
            // Pode ter caído depois de gravar: não repete sozinho, pra não marcar duas vezes.
            log.warn("Sem resposta do Atendimento ao executar {}", pedido.alteracao(), e);
            return SEM_CERTEZA;
        }
    }

    // A agenda já mudou: uma falha aqui não pode virar "não deu certo" pro paciente.
    private void lembrar(String telefone, String toque, String resultado) {
        try {
            memoria.guardar(telefone, toque, resultado);
        } catch (RuntimeException e) {
            log.warn("O resultado do pedido não entrou na memória da conversa", e);
        }
    }
}
