package com.odontoprime.gestao.agente.atendimento;

import com.odontoprime.gestao.agente.pedido.Alteracao;
import com.odontoprime.gestao.agente.pedido.FerramentaDePedido;
import com.odontoprime.gestao.agente.pedido.MontagemDoPedido;
import com.odontoprime.gestao.agente.pedido.PedidoDaVez;
import com.odontoprime.gestao.agente.pedido.PedidoPendente;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.McpToolNamePrefixGenerator;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Ferramentas MCP do Atendimento, sempre com o token de um único paciente. */
@Component
public class FerramentasDoAtendimento {

    private static final String DENTISTAS = "listar_dentistas";
    private static final String HORARIOS = "buscar_horarios_livres";

    /** O que o modelo usa direto. As que mudam a agenda ele só enxerga como FerramentaDePedido. */
    static final Set<String> DE_LEITURA = Set.of(DENTISTAS, HORARIOS, ConsultasDeQuemConversa.NOME);

    private static final Logger log = LoggerFactory.getLogger(FerramentasDoAtendimento.class);

    private final PropriedadesDoAtendimento propriedades;
    private final ZoneId fuso;

    public FerramentasDoAtendimento(PropriedadesDoAtendimento propriedades,
                                    @Value("${gestao.clinica.fuso-horario}") String fuso) {
        this.propriedades = propriedades;
        this.fuso = ZoneId.of(fuso);
    }

    /** Entrega ao modelo as ferramentas do paciente. Um pedido de mudança fica no daVez, sem executar. */
    public <T> T usar(String token, PedidoDaVez daVez, Function<ToolCallbackProvider, T> acao) {
        return conectar(token, mcp -> acao.apply(ToolCallbackProvider.from(paraOModelo(mcp, daVez))));
    }

    /** Executa o pedido que o paciente confirmou. Devolve false se o Atendimento recusou. */
    public boolean executar(String token, PedidoPendente pedido) {
        return conectar(token, mcp -> {
            CallToolResult resultado = mcp.callTool(CallToolRequest.builder(pedido.alteracao().ferramenta())
                    .arguments(pedido.argumentos())
                    .build());
            boolean recusado = Boolean.TRUE.equals(resultado.isError());
            if (recusado) {
                log.info("O Atendimento recusou {}: {}", pedido.alteracao(), resultado.content());
            }
            return !recusado;
        });
    }

    /** Uma conexão por uso: o token de um paciente nunca serve a pergunta de outro. */
    private <T> T conectar(String token, Function<McpSyncClient, T> acao) {
        HttpClientStreamableHttpTransport transporte = HttpClientStreamableHttpTransport
                .builder(propriedades.url())
                .endpoint("/mcp")
                .connectTimeout(Duration.ofSeconds(5))
                .addHttpRequestCustomizer((requisicao, metodo, uri, corpo, contexto) ->
                        requisicao.setHeader("Authorization", "Bearer " + token))
                .build();

        McpSyncClient mcp = McpClient.sync(transporte).requestTimeout(Duration.ofSeconds(15)).build();
        try {
            mcp.initialize();
            return acao.apply(mcp);
        } finally {
            mcp.closeGracefully();
        }
    }

    private List<ToolCallback> paraOModelo(McpSyncClient mcp, PedidoDaVez daVez) {
        // O filtro só deixa passar as de leitura: as que mudam a agenda nem chegam perto do modelo.
        Map<String, ToolCallback> leitura = new HashMap<>();
        for (ToolCallback ferramenta : SyncMcpToolCallbackProvider.builder()
                .mcpClients(mcp)
                .toolFilter((conexao, ferramenta) -> DE_LEITURA.contains(ferramenta.name()))
                .toolNamePrefixGenerator(McpToolNamePrefixGenerator.noPrefix())
                .build()
                .getToolCallbacks()) {
            leitura.put(ferramenta.getToolDefinition().name(), ferramenta);
        }
        if (!leitura.keySet().containsAll(DE_LEITURA)) {
            throw new IllegalStateException("O Atendimento não ofereceu todas as ferramentas: " + leitura.keySet());
        }

        ToolCallback consultas = leitura.get(ConsultasDeQuemConversa.NOME);
        MontagemDoPedido montagem = new MontagemDoPedido(leitura.get(DENTISTAS), leitura.get(HORARIOS), consultas, fuso);

        List<ToolCallback> todas = new ArrayList<>();
        todas.add(leitura.get(DENTISTAS));
        todas.add(leitura.get(HORARIOS));
        todas.add(new ConsultasDeQuemConversa(consultas));
        for (Alteracao alteracao : Alteracao.values()) {
            todas.add(new FerramentaDePedido(alteracao, montagem, daVez));
        }
        return todas;
    }
}
