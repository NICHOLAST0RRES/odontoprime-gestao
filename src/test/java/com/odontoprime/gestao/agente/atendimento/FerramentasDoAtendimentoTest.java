package com.odontoprime.gestao.agente.atendimento;

import com.odontoprime.gestao.agente.pedido.Alteracao;
import com.odontoprime.gestao.agente.pedido.FerramentaDePedido;
import com.odontoprime.gestao.agente.pedido.PedidoDaVez;
import com.odontoprime.gestao.agente.pedido.PedidoPendente;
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
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege o acesso às ferramentas do Atendimento, com um servidor MCP mínimo no lugar dele:
 * o agente só enxerga as ferramentas de leitura permitidas, e cada uso vai com o token
 * do próprio paciente, sem sobrar nada do paciente anterior.
 */
class FerramentasDoAtendimentoTest {

    private static final PedidoPendente CANCELAMENTO =
            new PedidoPendente("p1", Alteracao.CANCELAR, Map.of("consultaId", "c1"), "Limpeza com Dra. Ana Ribeiro");

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<String> autorizacoes = new CopyOnWriteArrayList<>();
    private final List<String> chamadas = new CopyOnWriteArrayList<>();
    private volatile boolean recusar;
    private HttpServer servidor;
    private FerramentasDoAtendimento ferramentas;

    @BeforeEach
    void subirServidorMcp() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/mcp", this::responder);
        servidor.start();
        String url = "http://" + servidor.getAddress().getAddress().getHostAddress() + ":" + servidor.getAddress().getPort();
        ferramentas = new FerramentasDoAtendimento(new PropriedadesDoAtendimento(url, "chave"), "America/Bahia");
    }

    @AfterEach
    void pararServidor() {
        servidor.stop(0);
    }

    @Test
    void oModeloNaoRecebeNenhumaFerramentaQueExecuta() {
        Map<String, ToolCallback> recebidas = ferramentasDoModelo("token-da-maria");

        // buscar_pacientes fica de fora, e as que mudam a agenda chegam como pedido.
        assertThat(recebidas).containsOnlyKeys("listar_dentistas", "buscar_horarios_livres", "consultas_do_paciente",
                "agendar", "reagendar", "cancelar");
        assertThat(List.of(recebidas.get("agendar"), recebidas.get("reagendar"), recebidas.get("cancelar")))
                .hasOnlyElementsOfType(FerramentaDePedido.class);
        assertThat(recebidas.get("consultas_do_paciente")).isInstanceOf(ConsultasDeQuemConversa.class);
    }

    @Test
    void executarChamaAFerramentaComOsArgumentosEOTokenDoPaciente() {
        assertThat(ferramentas.executar("token-da-maria", CANCELAMENTO)).isTrue();

        assertThat(chamadas).containsExactly("cancelar {\"consultaId\":\"c1\"}");
        assertThat(autorizacoes).containsOnly("Bearer token-da-maria");
    }

    @Test
    void recusaDoAtendimentoNaoContaComoExecutado() {
        recusar = true;

        assertThat(ferramentas.executar("token-da-maria", CANCELAMENTO)).isFalse();
    }

    @Test
    void cadaUsoVaiComOTokenDoProprioPaciente() {
        ferramentasDoModelo("token-da-maria");
        assertThat(autorizacoes).isNotEmpty().containsOnly("Bearer token-da-maria");

        autorizacoes.clear();
        ferramentasDoModelo("token-do-joao");
        assertThat(autorizacoes).isNotEmpty().containsOnly("Bearer token-do-joao");
    }

    private Map<String, ToolCallback> ferramentasDoModelo(String token) {
        return ferramentas.usar(token, new PedidoDaVez(), disponiveis -> Stream.of(disponiveis.getToolCallbacks())
                .collect(Collectors.toMap(ferramenta -> ferramenta.getToolDefinition().name(), Function.identity())));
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
        if ("tools/call".equals(pedido.get("method").asString())) {
            JsonNode parametros = pedido.get("params");
            chamadas.add(parametros.get("name").asString() + " " + parametros.get("arguments"));
            enviar(troca, pedido, "{\"content\": [{\"type\": \"text\", \"text\": \"{}\"}], \"isError\": " + recusar + "}");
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

        enviar(troca, pedido, resultado);
    }

    private static void enviar(HttpExchange troca, JsonNode pedido, String resultado) throws IOException {
        byte[] resposta = ("{\"jsonrpc\": \"2.0\", \"id\": " + pedido.get("id") + ", \"result\": " + resultado + "}")
                .getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().set("Content-Type", "application/json");
        troca.sendResponseHeaders(200, resposta.length);
        troca.getResponseBody().write(resposta);
        troca.close();
    }
}
