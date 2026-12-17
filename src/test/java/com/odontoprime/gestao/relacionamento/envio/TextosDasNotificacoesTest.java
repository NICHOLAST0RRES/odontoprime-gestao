package com.odontoprime.gestao.relacionamento.envio;

import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Protege o que o paciente lê: o texto de cada tipo de notificação, a conversão pro fuso da clínica,
 * a falta do profissional e o tipo desconhecido. Teste de unidade, sem Spring.
 */
class TextosDasNotificacoesTest {

    private final TextosDasNotificacoes textos = new TextosDasNotificacoes("America/Bahia");

    // Em UTC, como o Postgres devolve: 12h UTC = 9h em Salvador. 15/10/2026 é uma quinta.
    private static final OffsetDateTime QUINTA_9H = OffsetDateTime.parse("2026-10-15T12:00:00Z");
    private static final OffsetDateTime TERCA_10H = OffsetDateTime.parse("2026-10-13T13:00:00Z");

    @Test
    void agendada() {
        assertThat(textos.montar(notificacao("ConsultaAgendada", null, "Dra. Ana", QUINTA_9H, null)))
                .isEqualTo("Olá, Maria! Sua consulta com Dra. Ana está marcada para quinta-feira, 15/10, às 09:00.");
    }

    @Test
    void reagendadaMostraDeOndeParaOnde() {
        assertThat(textos.montar(notificacao("ConsultaReagendada", null, "Dra. Ana", QUINTA_9H, TERCA_10H)))
                .isEqualTo("Olá, Maria! Sua consulta com Dra. Ana foi remarcada de terça-feira, 13/10, às 10:00 "
                        + "para quinta-feira, 15/10, às 09:00.");
    }

    @Test
    void cancelada() {
        assertThat(textos.montar(notificacao("ConsultaCancelada", null, null, QUINTA_9H, null)))
                .isEqualTo("Olá, Maria. Sua consulta de quinta-feira, 15/10, às 09:00 foi cancelada. "
                        + "Para marcar outro horário, fale com a clínica.");
    }

    @Test
    void lembreteDaVesperaPedeConfirmacao() {
        assertThat(textos.montar(notificacao("LembreteDeConsulta", "VESPERA", "Dra. Ana", QUINTA_9H, null)))
                .isEqualTo("Lembrete: Maria, sua consulta com Dra. Ana é amanhã, quinta-feira, 15/10, às 09:00. "
                        + "Você confirma a presença?");
    }

    @Test
    void lembreteDeDuasHorasSemRespostaPedeConfirmacao() {
        assertThat(textos.montar(notificacao("LembreteDeConsulta", "DUAS_HORAS", "Dra. Ana", QUINTA_9H, null)))
                .isEqualTo("Lembrete: Maria, sua consulta com Dra. Ana é hoje, às 09:00. Você confirma a presença?");
    }

    @Test
    void lembreteDeDuasHorasDeQuemConfirmouSoAvisa() {
        NotificacaoPendente confirmada = new NotificacaoPendente(UUID.randomUUID(), "LembreteDeConsulta", 0,
                "Maria Souza", "71999998888", "Dra. Ana", "DUAS_HORAS", QUINTA_9H, null, RespostaDoPaciente.CONFIRMADA);

        assertThat(textos.montar(confirmada))
                .isEqualTo("Até daqui a pouco, Maria! Sua consulta com Dra. Ana é hoje, às 09:00.");
    }

    @Test
    void semProfissionalOTextoContinuaCerto() {
        assertThat(textos.montar(notificacao("ConsultaAgendada", null, null, QUINTA_9H, null)))
                .isEqualTo("Olá, Maria! Sua consulta está marcada para quinta-feira, 15/10, às 09:00.");
    }

    @Test
    void tipoDesconhecidoEhErro() {
        assertThatThrownBy(() -> textos.montar(notificacao("PagamentoRecebido", null, null, QUINTA_9H, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static NotificacaoPendente notificacao(String tipo, String lembrete, String profissional,
                                                   OffsetDateTime dataHora, OffsetDateTime anterior) {
        return new NotificacaoPendente(UUID.randomUUID(), tipo, 0, "Maria Souza", "71999998888",
                profissional, lembrete, dataHora, anterior, null);
    }
}
