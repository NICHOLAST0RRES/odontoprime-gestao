package com.odontoprime.gestao.agente.atendimento;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a montagem do cliente: a chave do Gestão vai no cabeçalho que o Atendimento espera,
 * e sem chave configurada nenhum cabeçalho é enviado. Usa um servidor HTTP local de verdade,
 * porque a configuração troca a fábrica de requisições e o servidor falso do Spring não a veria.
 */
class ConfiguracaoDoAtendimentoTest {

    private final AtomicReference<String> chaveRecebida = new AtomicReference<>();
    private HttpServer servidor;

    @BeforeEach
    void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/", troca -> {
            troca.getRequestBody().readAllBytes();
            chaveRecebida.set(troca.getRequestHeaders().getFirst("X-Chave-Do-Gestao"));
            troca.sendResponseHeaders(404, -1);
            troca.close();
        });
        servidor.start();
    }

    @AfterEach
    void pararServidor() {
        servidor.stop(0);
    }

    @Test
    void mandaAChaveNoCabecalho() {
        clienteCom("chave-do-gestao").pedirToken("5571999998888");

        assertThat(chaveRecebida.get()).isEqualTo("chave-do-gestao");
    }

    @Test
    void semChaveNaoMandaOCabecalho() {
        clienteCom("").pedirToken("5571999998888");

        assertThat(chaveRecebida.get()).isNull();
    }

    private ClienteDoAtendimento clienteCom(String chave) {
        String url = "http://" + servidor.getAddress().getAddress().getHostAddress() + ":" + servidor.getAddress().getPort();
        return new ConfiguracaoDoAtendimento()
                .clienteDoAtendimento(RestClient.builder(), new PropriedadesDoAtendimento(url, chave));
    }
}
