package com.odontoprime.gestao.relacionamento.envio;

import com.odontoprime.gestao.relacionamento.confirmacao.RespostaDoPaciente;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificacaoPendente(UUID id, String tipo, int tentativas,
                                  String pacienteNome, String pacienteTelefone, String profissionalNome,
                                  String lembrete, OffsetDateTime dataHora, OffsetDateTime dataHoraAnterior,
                                  RespostaDoPaciente resposta) {

    public boolean ehLembrete() {
        return "LembreteDeConsulta".equals(tipo);
    }

    public boolean ehLembreteDeDuasHoras() {
        return ehLembrete() && "DUAS_HORAS".equals(lembrete);
    }

    /** Lembrete sem resposta: sai com os botões "Confirmo" e "Preciso remarcar". */
    public boolean pedeResposta() {
        return ehLembrete() && resposta == null;
    }

    public boolean pacienteDisseQueNaoVem() {
        return resposta == RespostaDoPaciente.REMARCACAO || resposta == RespostaDoPaciente.CANCELAMENTO;
    }
}


