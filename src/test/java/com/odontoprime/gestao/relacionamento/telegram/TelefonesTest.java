package com.odontoprime.gestao.relacionamento.telegram;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a regra que deixa o telefone da clínica e o do Telegram no mesmo formato.
 * Se ela quebrar, o paciente vinculado deixa de receber os avisos, ou os avisos vão pro número errado.
 */
class TelefonesTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "(71) 99999-8888      | 5571999998888",
            "71 3333-4444         | 557133334444",
            "071 99999-8888       | 5571999998888",
            "+55 (71) 99999-8888  | 5571999998888",
            "(55) 99999-8888      | 5555999998888"   // DDD 55, do interior do RS
    })
    void formatosDaClinicaViramOMesmoNumero(String bruto, String esperado) {
        assertThat(Telefones.normalizar(bruto)).contains(esperado);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"99999-8888", "+1 415 555 0100"})
    void semDddOuEstrangeiroNaoNormaliza(String bruto) {
        assertThat(Telefones.normalizar(bruto)).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"5571999998888", "+5571999998888"})
    void telegramComOuSemMais(String bruto) {
        assertThat(Telefones.doTelegram(bruto)).contains("5571999998888");
    }

    @Test
    void telegramEstrangeiroComOnzeDigitosNaoViraBrasileiro() {
        // Sem a regra do "+", 14155550100 viraria 55 + 14155550100.
        assertThat(Telefones.doTelegram("14155550100")).isEmpty();
    }
}
