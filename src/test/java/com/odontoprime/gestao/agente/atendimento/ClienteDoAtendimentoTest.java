package com.odontoprime.gestao.agente.atendimento;

import com.odontoprime.gestao.agente.atendimento.PedidoDeToken.Situacao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Protege o pedido de token ao Atendimento, com um servidor HTTP falso no lugar dele:
 * "não posso atender" (404 e 409) vira situação, falha de verdade vira exceção,
 * e nem o token nem a chave aparecem quando os records são impressos.
 */
class ClienteDoAtendimentoTest {

    private static final String URL = "http://atendimento";
    private static final String TELEFONE = "5571999998888";

    private MockRestServiceServer servidor;
    private ClienteDoAtendimento cliente;

    @BeforeEach
    void montar() {
        RestClient.Builder builder = RestClient.builder().baseUrl(URL);
        servidor = MockRestServiceServer.bindTo(builder).build();
        cliente = new ClienteDoAtendimento(builder.build());
    }

    @Test
    void mandaOTelefoneERecebeOToken() {
        servidor.expect(requestTo(URL + "/Autenticacao/token-paciente-por-telefone"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.telefone").value(TELEFONE))
                .andRespond(withSuccess("""
                        {"token": "abc.def.ghi", "expiraEm": "2026-10-12T14:00:00+00:00"}
                        """, MediaType.APPLICATION_JSON));

        PedidoDeToken pedido = cliente.pedirToken(TELEFONE);

        assertThat(pedido.situacao()).isEqualTo(Situacao.EMITIDO);
        assertThat(pedido.token()).isEqualTo("abc.def.ghi");
        assertThat(pedido.expiraEm()).isEqualTo(OffsetDateTime.parse("2026-10-12T14:00:00Z"));
        servidor.verify();
    }

    @Test
    void telefoneSemPacienteNaoEErro() {
        responder(HttpStatus.NOT_FOUND);

        PedidoDeToken pedido = cliente.pedirToken(TELEFONE);

        assertThat(pedido.situacao()).isEqualTo(Situacao.SEM_PACIENTE);
        assertThat(pedido.token()).isNull();
    }

    @Test
    void telefoneDeMaisDeUmPacienteNaoEErro() {
        responder(HttpStatus.CONFLICT);

        PedidoDeToken pedido = cliente.pedirToken(TELEFONE);

        assertThat(pedido.situacao()).isEqualTo(Situacao.TELEFONE_COMPARTILHADO);
        assertThat(pedido.token()).isNull();
    }

    @Test
    void chaveErradaViraExcecao() {
        responder(HttpStatus.UNAUTHORIZED);

        assertThatThrownBy(() -> cliente.pedirToken(TELEFONE))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }

    @Test
    void erroDoAtendimentoViraExcecao() {
        servidor.expect(requestTo(URL + "/Autenticacao/token-paciente-por-telefone")).andRespond(withServerError());

        assertThatThrownBy(() -> cliente.pedirToken(TELEFONE)).isInstanceOf(HttpServerErrorException.class);
    }

    @Test
    void respostaSemTokenViraExcecao() {
        servidor.expect(requestTo(URL + "/Autenticacao/token-paciente-por-telefone"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> cliente.pedirToken(TELEFONE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void segredosNaoAparecemNoToString() {
        PedidoDeToken pedido = PedidoDeToken.emitido("token-secreto", OffsetDateTime.parse("2026-10-12T14:00:00Z"));
        PropriedadesDoAtendimento propriedades = new PropriedadesDoAtendimento(URL, "chave-secreta");

        assertThat(pedido.toString()).doesNotContain("token-secreto");
        assertThat(propriedades.toString()).doesNotContain("chave-secreta");
    }

    private void responder(HttpStatus status) {
        servidor.expect(requestTo(URL + "/Autenticacao/token-paciente-por-telefone")).andRespond(withStatus(status));
    }
}
