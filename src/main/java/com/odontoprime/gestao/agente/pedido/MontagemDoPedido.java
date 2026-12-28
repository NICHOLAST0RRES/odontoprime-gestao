package com.odontoprime.gestao.agente.pedido;

import org.springframework.ai.tool.ToolCallback;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Transforma o que o modelo pediu num pedido que o paciente entende. Os nomes e os horários vêm do
 * Atendimento, a partir dos Ids: se o modelo trocou o dentista, o nome errado aparece na confirmação.
 */
public class MontagemDoPedido {

    /** Os tipos de atendimento, como a ferramenta agendar os descreve. */
    private static final Map<Integer, String> TIPOS =
            Map.of(1, "Avaliação", 2, "Limpeza", 3, "Restauração", 4, "Canal", 5, "Urgência");

    private static final DateTimeFormatter QUANDO =
            DateTimeFormatter.ofPattern("EEEE, dd/MM, 'às' HH:mm", Locale.forLanguageTag("pt-BR"));

    private final ToolCallback dentistas;
    private final ToolCallback horariosLivres;
    private final ToolCallback consultas;
    private final ZoneId fuso;
    private final JsonMapper json = JsonMapper.builder().build();

    public MontagemDoPedido(ToolCallback dentistas, ToolCallback horariosLivres, ToolCallback consultas, ZoneId fuso) {
        this.dentistas = dentistas;
        this.horariosLivres = horariosLivres;
        this.consultas = consultas;
        this.fuso = fuso;
    }

    PedidoPendente montar(Alteracao alteracao, String parametros) {
        JsonNode pedido = lerParametros(parametros);
        return switch (alteracao) {
            case AGENDAR -> agendar(pedido);
            case REAGENDAR -> reagendar(pedido);
            case CANCELAR -> cancelar(pedido);
        };
    }

    private PedidoPendente agendar(JsonNode pedido) {
        int tipo = pedido.path("tipoAtendimento").asInt(0);
        if (!TIPOS.containsKey(tipo)) {
            throw new PedidoInvalido("tipoAtendimento precisa ser de 1 a 5. Pergunte ao paciente qual é o atendimento.");
        }
        String dentistaId = texto(pedido, "dentistaId");
        String dentista = nomeDoDentista(dentistaId);
        OffsetDateTime inicio = momento(texto(pedido, "inicio"));
        exigirHorarioLivre(dentistaId, tipo, inicio);

        return novo(Alteracao.AGENDAR,
                Map.of("dentistaId", dentistaId, "inicio", comSegundos(inicio), "tipoAtendimento", tipo),
                TIPOS.get(tipo) + " com " + dentista + "\n" + quando(inicio));
    }

    private PedidoPendente reagendar(JsonNode pedido) {
        JsonNode consulta = consultaDoPaciente(texto(pedido, "consultaId"));
        OffsetDateTime novoInicio = momento(texto(pedido, "novoInicio"));

        return novo(Alteracao.REAGENDAR,
                Map.of("consultaId", texto(consulta, "id"), "novoInicio", comSegundos(novoInicio)),
                descricao(consulta) + "\nDe: " + quando(momento(texto(consulta, "inicio")))
                        + "\nPara: " + quando(novoInicio));
    }

    private PedidoPendente cancelar(JsonNode pedido) {
        JsonNode consulta = consultaDoPaciente(texto(pedido, "consultaId"));

        return novo(Alteracao.CANCELAR,
                Map.of("consultaId", texto(consulta, "id")),
                descricao(consulta) + "\n" + quando(momento(texto(consulta, "inicio"))));
    }

    private String nomeDoDentista(String dentistaId) {
        for (JsonNode dentista : consultar(dentistas, Map.of())) {
            if (dentistaId.equalsIgnoreCase(texto(dentista, "id"))) {
                return texto(dentista, "nome");
            }
        }
        throw new PedidoInvalido("Esse dentista não existe. Use um Id de listar_dentistas.");
    }

    // Avisa antes de mostrar o botão. Quem garante mesmo é o Atendimento, na hora de executar.
    private void exigirHorarioLivre(String dentistaId, int tipo, OffsetDateTime inicio) {
        String dia = inicio.toLocalDate().toString();
        JsonNode resposta = consultar(horariosLivres, Map.of(
                "dataInicial", dia, "dataFinal", dia, "tipoAtendimento", tipo, "dentistaId", dentistaId));

        for (JsonNode horario : resposta.path("horarios")) {
            if (momento(texto(horario, "inicio")).isEqual(inicio)) {
                return;
            }
        }
        // A lista vem cortada em dias cheios de horários: não estar nela só vale quando ela veio inteira.
        if (!resposta.path("haMaisHorarios").asBoolean(false)) {
            throw new PedidoInvalido("Esse horário não está livre. Busque outro em buscar_horarios_livres.");
        }
    }

    private JsonNode consultaDoPaciente(String consultaId) {
        for (JsonNode consulta : consultar(consultas, Map.of()).path("consultas")) {
            if (consultaId.equalsIgnoreCase(texto(consulta, "id"))) {
                return consulta;
            }
        }
        throw new PedidoInvalido("Consulta não encontrada. Busque de novo em consultas_do_paciente.");
    }

    // O Spring AI devolve o resultado do MCP como uma lista de conteúdos, e o JSON da ferramenta é o texto do primeiro.
    private JsonNode consultar(ToolCallback ferramenta, Map<String, Object> parametros) {
        JsonNode conteudos = json.readTree(ferramenta.call(json.writeValueAsString(parametros)));
        return json.readTree(conteudos.path(0).path("text").asString("{}"));
    }

    private JsonNode lerParametros(String parametros) {
        try {
            return json.readTree(parametros);
        } catch (JacksonException e) {
            throw new PedidoInvalido("Os parâmetros não são um JSON válido.");
        }
    }

    private static String texto(JsonNode objeto, String campo) {
        String valor = objeto.path(campo).asString("");
        if (valor.isBlank()) {
            throw new PedidoInvalido("Faltou o campo " + campo + ".");
        }
        return valor;
    }

    private OffsetDateTime momento(String texto) {
        try {
            return OffsetDateTime.parse(texto).atZoneSameInstant(fuso).toOffsetDateTime();
        } catch (DateTimeException e) {
            throw new PedidoInvalido("Horário inválido: copie o inicio exatamente como veio de buscar_horarios_livres.");
        }
    }

    private static String descricao(JsonNode consulta) {
        return texto(consulta, "tipoAtendimento") + " com " + texto(consulta, "dentista");
    }

    // O toString corta os segundos zerados; o formato completo é o que o Atendimento devolve.
    private static String comSegundos(OffsetDateTime momento) {
        return momento.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static String quando(OffsetDateTime momento) {
        return momento.format(QUANDO);
    }

    private static PedidoPendente novo(Alteracao alteracao, Map<String, Object> argumentos, String resumo) {
        return new PedidoPendente(UUID.randomUUID().toString(), alteracao, argumentos, resumo);
    }
}
