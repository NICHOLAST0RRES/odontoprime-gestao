package com.odontoprime.gestao.relacionamento.lembretes;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DadosDaConsulta(UUID consultaId, String pacienteNome, String pacienteTelefone,
                              String profissionalNome, OffsetDateTime dataHora) {
}
