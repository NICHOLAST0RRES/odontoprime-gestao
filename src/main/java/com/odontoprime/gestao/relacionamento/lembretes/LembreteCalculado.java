package com.odontoprime.gestao.relacionamento.lembretes;

import java.time.OffsetDateTime;

public record LembreteCalculado(TipoDeLembrete tipo, OffsetDateTime enviarEm) {
}
