package com.odontoprime.gestao.agente.pedido;

/** O modelo pediu algo que não dá pra montar. A mensagem volta pra ele, que corrige ou pergunta ao paciente. */
class PedidoInvalido extends RuntimeException {

    PedidoInvalido(String mensagem) {
        super(mensagem);
    }
}
