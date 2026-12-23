package com.odontoprime.gestao.agente.atendimento;

import java.time.OffsetDateTime;

public record PedidoDeToken(Situacao situacao, String token, OffsetDateTime expiraEm) {

    public enum Situacao { EMITIDO, SEM_PACIENTE, TELEFONE_COMPARTILHADO }

    static PedidoDeToken emitido(String token, OffsetDateTime expiraEm) {
        return new PedidoDeToken(Situacao.EMITIDO, token, expiraEm);
    }

    static PedidoDeToken negado(Situacao situacao) {
        return new PedidoDeToken(situacao, null, null);
    }

    @Override
    public String toString() {
        return "PedidoDeToken[situacao=" + situacao + ", expiraEm=" + expiraEm + "]";
    }
}
