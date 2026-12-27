package com.odontoprime.gestao.agente.atendimento;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * A ferramenta consultas_do_paciente, explicada pra quem atende um paciente só. A original serve também
 * à recepção e aceita o Id de qualquer um; o token já barra isso, mas o modelo não sabia de quem era
 * a lista e a atribuía a quem fosse citado na conversa.
 */
class ConsultasDeQuemConversa implements ToolCallback {

    static final String NOME = "consultas_do_paciente";
    static final String DE_QUEM_SAO = "Estas consultas são de quem está conversando com você. "
            + "Não dizem nada sobre nenhuma outra pessoa citada na conversa: ";

    // Sem o pacienteId: o modelo não pode pedir nem usar um dado que ele não sabe que existe.
    private static final String PARAMETROS = """
            {
              "type": "object",
              "properties": {
                "incluirPassadas": {
                  "type": "boolean",
                  "description": "true pra incluir também as consultas dos últimos 30 dias."
                }
              }
            }
            """;

    private final ToolCallback original;
    private final ToolDefinition definicao;

    ConsultasDeQuemConversa(ToolCallback original) {
        this.original = original;
        this.definicao = ToolDefinition.builder()
                .name(NOME)
                .description("Lista as consultas de quem está conversando com você, e só dessa pessoa. "
                        + "Nunca use quando perguntarem das consultas de outra pessoa pelo nome: nesse caso, "
                        + "responda que você só pode falar das consultas de quem está conversando.")
                .inputSchema(PARAMETROS)
                .build();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definicao;
    }

    @Override
    public String call(String parametros) {
        return DE_QUEM_SAO + original.call(parametros);
    }
}
