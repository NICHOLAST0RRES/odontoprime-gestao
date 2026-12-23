package com.odontoprime.gestao.agente.atendimento;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("gestao.atendimento")
public record PropriedadesDoAtendimento(String url, String chave) {

    public boolean ativo() {
        return chave != null && !chave.isBlank();
    }
    @Override
    public String toString() {
        return "PropriedadesDoAtendimento[url=" + url + ", chave=***]";
    }
}
