package com.odontoprime.gestao.agente.atendimento;

import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.Map;

public class ClienteDoAtendimento {

    static final String CABECALHO_DA_CHAVE = "X-Chave-Do-Gestao";

    private final RestClient http;

    public ClienteDoAtendimento(RestClient http) {
        this.http = http;
    }

    public PedidoDeToken pedirToken(String telefone) {
        try {
            TokenEmitido emitido = http.post()
                    .uri("/Autenticacao/token-paciente-por-telefone")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("telefone", telefone))
                    .retrieve()
                    .body(TokenEmitido.class);
            if (emitido == null || emitido.token() == null) {
                throw new IllegalStateException("O Atendimento respondeu sem o token");
            }
            return PedidoDeToken.emitido(emitido.token(), emitido.expiraEm());
        } catch (HttpClientErrorException.NotFound e) {
            return PedidoDeToken.negado(PedidoDeToken.Situacao.SEM_PACIENTE);
        } catch (HttpClientErrorException.Conflict e) {
            return PedidoDeToken.negado(PedidoDeToken.Situacao.TELEFONE_COMPARTILHADO);
        }
        // Chave errada, erro 500 e falta de rede sobem como exceção.
    }

    private record TokenEmitido(String token, OffsetDateTime expiraEm) { }
}
