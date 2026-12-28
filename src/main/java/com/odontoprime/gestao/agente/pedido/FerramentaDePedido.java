package com.odontoprime.gestao.agente.pedido;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * O que o modelo enxerga no lugar das ferramentas que mudam a agenda. Tem o mesmo nome, mas não executa:
 * só cria o pedido que o paciente vai confirmar no botão. O modelo propõe, o paciente autoriza.
 */
public class FerramentaDePedido implements ToolCallback {

    static final String AGUARDANDO = "Pedido criado, mas NADA foi alterado ainda. O paciente vai receber um resumo com os "
            + "botões Confirmar e Agora não. Encerre sem chamar outra ferramenta.";
    static final String UM_POR_VEZ = "Já existe um pedido aguardando o paciente. Só um por vez: encerre a resposta.";

    private final Alteracao alteracao;
    private final MontagemDoPedido montagem;
    private final PedidoDaVez daVez;
    private final ToolDefinition definicao;

    public FerramentaDePedido(Alteracao alteracao, MontagemDoPedido montagem, PedidoDaVez daVez) {
        this.alteracao = alteracao;
        this.montagem = montagem;
        this.daVez = daVez;
        this.definicao = definir(alteracao);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definicao;
    }

    @Override
    public String call(String parametros) {
        if (daVez.pedido().isPresent()) {
            return UM_POR_VEZ;
        }
        try {
            daVez.registrar(montagem.montar(alteracao, parametros));
            return AGUARDANDO;
        } catch (PedidoInvalido e) {
            return "O pedido não foi criado. " + e.getMessage();
        }
    }

    // Sem pacienteId nem observação: o modelo só enxerga o que pode preencher.
    private static ToolDefinition definir(Alteracao alteracao) {
        return switch (alteracao) {
            case AGENDAR -> definicao(alteracao,
                    "Prepara a marcação de uma consulta, que o paciente confirma num botão. Só use quando ele já "
                            + "escolheu o dentista, o atendimento, o dia e o horário.",
                    """
                    {"type": "object",
                     "properties": {
                       "dentistaId": {"type": "string", "description": "Id do dentista, de listar_dentistas ou buscar_horarios_livres."},
                       "inicio": {"type": "string", "description": "Início, exatamente como veio de buscar_horarios_livres. Exemplo: 2026-10-12T09:00:00-03:00."},
                       "tipoAtendimento": {"type": "integer", "description": "1 = Avaliação, 2 = Limpeza, 3 = Restauração, 4 = Canal, 5 = Urgência."}
                     },
                     "required": ["dentistaId", "inicio", "tipoAtendimento"]}
                    """);
            case REAGENDAR -> definicao(alteracao,
                    "Prepara a mudança de horário de uma consulta, que o paciente confirma num botão. "
                            + "Mantém o dentista e o atendimento.",
                    """
                    {"type": "object",
                     "properties": {
                       "consultaId": {"type": "string", "description": "Id da consulta, de consultas_do_paciente."},
                       "novoInicio": {"type": "string", "description": "Novo início, exatamente como veio de buscar_horarios_livres."}
                     },
                     "required": ["consultaId", "novoInicio"]}
                    """);
            case CANCELAR -> definicao(alteracao,
                    "Prepara o cancelamento de uma consulta, que o paciente confirma num botão.",
                    """
                    {"type": "object",
                     "properties": {
                       "consultaId": {"type": "string", "description": "Id da consulta, de consultas_do_paciente."}
                     },
                     "required": ["consultaId"]}
                    """);
        };
    }

    private static ToolDefinition definicao(Alteracao alteracao, String descricao, String parametros) {
        return ToolDefinition.builder()
                .name(alteracao.ferramenta())
                .description(descricao)
                .inputSchema(parametros)
                .build();
    }
}
