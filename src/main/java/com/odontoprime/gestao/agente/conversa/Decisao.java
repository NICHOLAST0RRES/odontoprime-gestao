package com.odontoprime.gestao.agente.conversa;

/** O que fazer com uma mensagem, segundo os limites. */
public enum Decisao {

    LIBERADA,
    /** A primeira acima do limite do minuto: avisa. */
    AVISAR_MINUTO,
    /** A primeira acima do limite do dia: avisa. */
    AVISAR_DIA,
    /** O paciente já foi avisado: não responde, senão o próprio aviso vira spam. */
    IGNORAR,
    /** O limite somado de todos os pacientes estourou. */
    OCUPADO
}
