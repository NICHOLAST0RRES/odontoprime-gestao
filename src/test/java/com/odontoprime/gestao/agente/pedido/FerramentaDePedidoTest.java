package com.odontoprime.gestao.agente.pedido;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Protege o pedido que o modelo cria: o resumo usa os nomes do Atendimento, e não o que o modelo disse;
 * dado errado não vira botão; e só cabe um pedido por resposta. As ferramentas de leitura são simuladas.
 */
class FerramentaDePedidoTest {

    private static final String ANA = "0199f000-0000-7000-8000-0000000000a1";
    private static final String CONSULTA = "0199f000-0000-7000-8000-0000000000c1";

    private final JsonMapper json = JsonMapper.builder().build();
    private final ToolCallback dentistas = mock(ToolCallback.class);
    private final ToolCallback horarios = mock(ToolCallback.class);
    private final ToolCallback consultas = mock(ToolCallback.class);
    private final MontagemDoPedido montagem =
            new MontagemDoPedido(dentistas, horarios, consultas, ZoneId.of("America/Bahia"));
    private final PedidoDaVez daVez = new PedidoDaVez();

    @BeforeEach
    void prepararAtendimento() {
        responde(dentistas, """
                [{"id": "%s", "nome": "Dra. Ana Ribeiro", "atendimento": []}]""".formatted(ANA));
        responde(horarios, """
                {"horarios": [{"dentistaId": "%s", "dentista": "Dra. Ana Ribeiro",
                  "inicio": "2026-12-28T09:00:00-03:00", "fim": "2026-12-28T09:45:00-03:00"}],
                 "haMaisHorarios": false}""".formatted(ANA));
        responde(consultas, """
                {"consultas": [{"id": "%s", "dentista": "Dra. Ana Ribeiro", "tipoAtendimento": "Limpeza",
                  "status": "Agendada", "inicio": "2026-12-28T09:00:00-03:00", "fim": "2026-12-28T09:45:00-03:00"}]}"""
                .formatted(CONSULTA));
    }

    @Test
    void agendarCriaOPedidoComOsNomesDoAtendimento() {
        String aoModelo = agendar(ANA, "2026-12-28T09:00:00-03:00", 2);

        PedidoPendente pedido = daVez.pedido().orElseThrow();
        assertThat(aoModelo).isEqualTo(FerramentaDePedido.AGUARDANDO);
        assertThat(pedido.resumo()).isEqualTo("Limpeza com Dra. Ana Ribeiro\nsegunda-feira, 28/12, às 09:00");
        assertThat(pedido.argumentos()).isEqualTo(Map.of(
                "dentistaId", ANA, "inicio", "2026-12-28T09:00:00-03:00", "tipoAtendimento", 2));
    }

    @Test
    void parametroQueOModeloInventouNaoVaiProAtendimento() {
        ferramenta(Alteracao.CANCELAR).call("""
                {"consultaId": "%s", "pacienteId": "outra-pessoa"}""".formatted(CONSULTA));

        assertThat(daVez.pedido().orElseThrow().argumentos()).isEqualTo(Map.of("consultaId", CONSULTA));
    }

    @Test
    void reagendarMostraOHorarioAntigoEONovo() {
        ferramenta(Alteracao.REAGENDAR).call("""
                {"consultaId": "%s", "novoInicio": "2026-12-29T10:30:00-03:00"}""".formatted(CONSULTA));

        assertThat(daVez.pedido().orElseThrow().resumo()).isEqualTo("Limpeza com Dra. Ana Ribeiro\n"
                + "De: segunda-feira, 28/12, às 09:00\nPara: terça-feira, 29/12, às 10:30");
    }

    @ParameterizedTest
    @CsvSource({
            "0199f000-0000-7000-8000-0000000000ff, 2026-12-28T09:00:00-03:00, 2, dentista não existe",
            "0199f000-0000-7000-8000-0000000000a1, 2026-12-28T15:00:00-03:00, 2, não está livre",
            "0199f000-0000-7000-8000-0000000000a1, 2026-12-28T09:00:00,       2, Horário inválido",
            "0199f000-0000-7000-8000-0000000000a1, 2026-12-28T09:00:00-03:00, 9, de 1 a 5"})
    void dadoErradoVoltaProModeloEmVezDeVirarBotao(String dentista, String inicio, int tipo, String motivo) {
        assertThat(agendar(dentista, inicio, tipo)).contains(motivo);
        assertThat(daVez.pedido()).isEmpty();
    }

    @Test
    void listaCortadaNaoProvaQueOHorarioEstaOcupado() {
        responde(horarios, "{\"horarios\": [], \"haMaisHorarios\": true}");

        agendar(ANA, "2026-12-28T17:00:00-03:00", 2);

        assertThat(daVez.pedido()).isPresent();
    }

    @Test
    void consultaQueNaoEDoPacienteNaoViraPedido() {
        String aoModelo = ferramenta(Alteracao.CANCELAR).call("{\"consultaId\": \"de-outra-pessoa\"}");

        assertThat(aoModelo).contains("Consulta não encontrada");
        assertThat(daVez.pedido()).isEmpty();
    }

    @Test
    void soCabeUmPedidoPorResposta() {
        agendar(ANA, "2026-12-28T09:00:00-03:00", 2);

        String aoModelo = ferramenta(Alteracao.CANCELAR).call("{\"consultaId\": \"" + CONSULTA + "\"}");

        assertThat(aoModelo).isEqualTo(FerramentaDePedido.UM_POR_VEZ);
        assertThat(daVez.pedido().orElseThrow().alteracao()).isEqualTo(Alteracao.AGENDAR);
    }

    @ParameterizedTest
    @EnumSource(Alteracao.class)
    void osParametrosSaoUmJsonValidoESemPacienteId(Alteracao alteracao) {
        String parametros = ferramenta(alteracao).getToolDefinition().inputSchema();

        assertThat(json.readTree(parametros).path("required").size()).isPositive();
        assertThat(parametros).doesNotContain("pacienteId");
    }

    private String agendar(String dentista, String inicio, int tipo) {
        return ferramenta(Alteracao.AGENDAR).call("""
                {"dentistaId": "%s", "inicio": "%s", "tipoAtendimento": %d}""".formatted(dentista, inicio, tipo));
    }

    private FerramentaDePedido ferramenta(Alteracao alteracao) {
        return new FerramentaDePedido(alteracao, montagem, daVez);
    }

    // Do jeito que o Spring AI entrega: uma lista de conteúdos, com o JSON da ferramenta dentro do texto.
    private void responde(ToolCallback ferramenta, String conteudo) {
        when(ferramenta.call(anyString())).thenReturn(
                json.writeValueAsString(List.of(Map.of("type", "text", "text", conteudo))));
    }
}
