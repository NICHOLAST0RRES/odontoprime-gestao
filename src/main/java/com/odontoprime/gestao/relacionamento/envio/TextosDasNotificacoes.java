package com.odontoprime.gestao.relacionamento.envio;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
public class TextosDasNotificacoes {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DIA_E_HORA = DateTimeFormatter.ofPattern("EEEE, dd/MM, 'às' HH:mm", PT_BR);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm", PT_BR);

    private final ZoneId fuso;

    public TextosDasNotificacoes(@Value("${gestao.clinica.fuso-horario}") String fuso) {
        this.fuso = ZoneId.of(fuso);
    }

    public String montar(NotificacaoPendente n) {
        String nome = primeiroNome(n.pacienteNome());
        String comQuem = n.profissionalNome() == null || n.profissionalNome().isBlank()
                ? "" : " com " + n.profissionalNome();

        return switch (n.tipo()) {
            case "ConsultaAgendada" -> "Olá, %s! Sua consulta%s está marcada para %s."
                    .formatted(nome, comQuem, quando(n.dataHora()));
            case "ConsultaReagendada" -> "Olá, %s! Sua consulta%s foi remarcada de %s para %s."
                    .formatted(nome, comQuem, quando(n.dataHoraAnterior()), quando(n.dataHora()));
            case "ConsultaCancelada" -> "Olá, %s. Sua consulta de %s foi cancelada. Para marcar outro horário, fale com a clínica."
                    .formatted(nome, quando(n.dataHora()));
            case "LembreteDeConsulta" -> lembrete(n, nome, comQuem);
            default -> throw new IllegalArgumentException("Tipo de notificação sem texto: " + n.tipo());
        };
    }

    private String quando(OffsetDateTime instante) {
        return instante.atZoneSameInstant(fuso).format(DIA_E_HORA);
    }

    private String hora(OffsetDateTime instante) {
        return instante.atZoneSameInstant(fuso).format(HORA);
    }

    private static String primeiroNome(String nomeCompleto) {
        if (nomeCompleto == null || nomeCompleto.isBlank()) {
            return "paciente";
        }
        return nomeCompleto.strip().split("\\s+")[0];
    }

    private String lembrete(NotificacaoPendente n, String nome, String comQuem) {
        if (n.ehLembreteDeDuasHoras() && n.resposta() == RespostaDoPaciente.CONFIRMADA) {
            return "Até daqui a pouco, %s! Sua consulta%s é hoje, às %s."
                    .formatted(nome, comQuem, hora(n.dataHora()));
        }

        String texto = n.ehLembreteDeDuasHoras()
                ? "Lembrete: %s, sua consulta%s é hoje, às %s.".formatted(nome, comQuem, hora(n.dataHora()))
                : "Lembrete: %s, sua consulta%s é amanhã, %s.".formatted(nome, comQuem, quando(n.dataHora()));
        return n.pedeResposta() ? texto + " Você confirma a presença?" : texto;
    }

}
