package com.odontoprime.gestao.agente.conversa;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Quantas mensagens o agente atende, lido de gestao.agente.limites.* */
@ConfigurationProperties("gestao.agente.limites")
public record LimitesDoAgente(int porMinuto, int porDia, int globalPorMinuto) {
}
