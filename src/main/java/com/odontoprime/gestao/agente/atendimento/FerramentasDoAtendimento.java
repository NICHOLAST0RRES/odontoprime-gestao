package com.odontoprime.gestao.agente.atendimento;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.McpToolNamePrefixGenerator;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import java.util.Set;

@Component
public class FerramentasDoAtendimento {

    /** Só leitura. Marcar, remarcar e cancelar entram junto com a confirmação do paciente. */
    static final Set<String> PERMITIDAS =
            Set.of("listar_dentistas", "buscar_horarios_livres", "consultas_do_paciente");

    private final PropriedadesDoAtendimento propriedades;

    public FerramentasDoAtendimento(PropriedadesDoAtendimento propriedades) {
        this.propriedades = propriedades;
    }

    /** Uma conexão por uso: o token de um paciente nunca serve a pergunta de outro. */
    public <T> T usar(String token, Function<ToolCallbackProvider, T> acao) {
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
            ToolCallbackProvider doAtendimento = SyncMcpToolCallbackProvider.builder()
                    .mcpClients(mcp)
                    .toolFilter((conexao, ferramenta) -> PERMITIDAS.contains(ferramenta.name()))
                    .toolNamePrefixGenerator(McpToolNamePrefixGenerator.noPrefix())
                    .build();
            return acao.apply(ToolCallbackProvider.from(Stream.of(doAtendimento.getToolCallbacks())
                    .map(FerramentasDoAtendimento::adaptar)
                    .toList()));
        } finally {
            mcp.closeGracefully();
        }
    }

    private static ToolCallback adaptar(ToolCallback ferramenta) {
        boolean listaConsultas = ConsultasDeQuemConversa.NOME.equals(ferramenta.getToolDefinition().name());
        return listaConsultas ? new ConsultasDeQuemConversa(ferramenta) : ferramenta;
    }
}
