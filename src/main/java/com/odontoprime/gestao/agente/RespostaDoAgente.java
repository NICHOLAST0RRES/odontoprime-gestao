package com.odontoprime.gestao.agente;

import java.util.Optional;

/** O que mandar ao paciente. Com um pedido pendente, o texto vai junto dos botões de confirmação. */
public record RespostaDoAgente(String texto, Optional<String> pedidoPendente) {

    static RespostaDoAgente so(String texto) {
        return new RespostaDoAgente(texto, Optional.empty());
    }
}
