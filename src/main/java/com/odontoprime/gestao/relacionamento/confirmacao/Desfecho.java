package com.odontoprime.gestao.relacionamento.confirmacao;

public enum Desfecho {
    /** Primeira resposta pra esse horário: gravada. */
    REGISTRADA,
    /** O paciente já tinha respondido a esse horário: nada muda. */
    JA_RESPONDIDA,
    /** A consulta foi cancelada ou remarcada depois do lembrete: o botão não vale mais. */
    CONSULTA_MUDOU,
    /** Notificação inexistente, que não é lembrete ou que foi enviada pra outra conversa. */
    NAO_ENCONTRADA
}
