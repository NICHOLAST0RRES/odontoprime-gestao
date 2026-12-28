package com.odontoprime.gestao.agente.pedido;

import java.util.Optional;

/** O pedido criado durante uma resposta do modelo. No máximo um: o paciente confirma uma coisa por vez. */
public class PedidoDaVez {

    private PedidoPendente pedido;

    public void registrar(PedidoPendente novo) {
        this.pedido = novo;
    }

    public Optional<PedidoPendente> pedido() {
        return Optional.ofNullable(pedido);
    }
}
