package com.odontoprime.gestao.agente.atendimento;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege o acesso às ferramentas do Atendimento, com um servidor MCP mínimo no lugar dele:
 * o agente só enxerga as ferramentas de leitura permitidas, e cada uso vai com o token
 * do próprio paciente, sem sobrar nada do paciente anterior.
 */
class FerramentasDoAtendimentoTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<String> autorizacoes = new CopyOnWriteArrayList<>();
    private HttpServer servidor;
    private FerramentasDoAtendimento ferramentas;

    @BeforeEach
    void subirServidorMcp() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/mcp", this::responder);
        servidor.start();
        String url = "http://" + servidor.getAddress().getAddress().getHostAddress() + ":" + servidor.getAddress().getPort();
        ferramentas = new FerramentasDoAtendimento(new PropriedadesDoAtendimento(url, "chave"));
    }

    @AfterEach
    void pararServidor() {
        servidor.stop(0);
    }

    @Test
    void soEntregaAsFerramentasDeLeituraPermitidas() {
        List<String> nomes = nomesDasFerramentas("token-da-maria");

        // O servidor também oferece agendar, reagendar, cancelar e buscar_pacientes.
        assertThat(nomes).containsExactlyInAnyOrder(
                "listar_dentistas", "buscar_horarios_livres", "consultas_do_paciente");
    }

    @Test
    void aListaDeConsultasChegaAdaptadaAoModelo() {
        boolean adaptada = ferramentas.usar("token-da-maria", disponiveis -> Stream.of(disponiveis.getToolCallbacks())
                .anyMatch(ConsultasDeQuemConversa.class::isInstance));

        assertThat(adaptada).isTrue();
    }

    @Test
    void cadaUsoVaiComOTokenDoProprioPaciente() {
        nomesDasFerramentas("token-da-maria");
        assertThat(autorizacoes).isNotEmpty().containsOnly("Bearer token-da-maria");

        autorizacoes.clear();
        nomesDasFerramentas("token-do-joao");
        assertThat(autorizacoes).isNotEmpty().containsOnly("Bearer token-do-joao");
    }

    private List<String> nomesDasFerramentas(String token) {
        return ferramentas.usar(token, disponiveis -> Stream.of(disponiveis.getToolCallbacks())
                .map((ToolCallback ferramenta) -> ferramenta.getToolDefinition().name())
                .toList());
    }

    private void responder(HttpExchange troca) throws IOException {
        byte[] corpo = troca.getRequestBody().readAllBytes();
        if (!"POST".equals(troca.getRequestMethod())) {
            troca.sendResponseHeaders(405, -1);   // sem canal de eventos do servidor
            troca.close();
            return;
        }
        autorizacoes.add(String.valueOf(troca.getRequestHeaders().getFirst("Authorization")));

        JsonNode pedido = json.readTree(corpo);
        if (!pedido.has("id")) {
            troca.sendResponseHeaders(202, -1);   // notificação: não tem resposta
            troca.close();
            return;
        }
        String resultado = "initialize".equals(pedido.get("method").asString()) ? """
                {"protocolVersion": "2025-06-18", "capabilities": {"tools": {}},
                 "serverInfo": {"name": "atendimento-de-teste", "version": "1"}}
                """ : """
                {"tools": [%s]}
                """.formatted(String.join(",", Stream.of("listar_dentistas", "buscar_horarios_livres",
                        "consultas_do_paciente", "buscar_pacientes", "agendar", "reagendar", "cancelar")
                .map(nome -> "{\"name\": \"" + nome + "\", \"inputSchema\": {\"type\": \"object\"}}").toList()));

        byte[] resposta = ("{\"jsonrpc\": \"2.0\", \"id\": " + pedido.get("id") + ", \"result\": " + resultado + "}")
                .getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().set("Content-Type", "application/json");
        troca.sendResponseHeaders(200, resposta.length);
        troca.getResponseBody().write(resposta);
        troca.close();
    }
}
