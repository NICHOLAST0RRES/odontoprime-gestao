package com.odontoprime.gestao.relacionamento.envio;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificacaoPendente(UUID id, String tipo, int tentativas,
                                  String pacienteNome, String pacienteTelefone, String profissionalNome,
                                  String lembrete, OffsetDateTime dataHora, OffsetDateTime dataHoraAnterior) {
}
