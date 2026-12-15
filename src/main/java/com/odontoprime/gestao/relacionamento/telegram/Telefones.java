package com.odontoprime.gestao.relacionamento.telegram;

import java.util.Optional;

/** Coloca telefones no formato 55 + DDD + número, só dígitos. */
public final class Telefones {
    private Telefones() {
    }

    /**
     * Telefone como a clínica cadastra: pode vir sem o 55 e com zero na frente do DDD.
     * Com "+" na frente, o número é tratado como internacional e precisa ser do Brasil.
     */
    public static Optional<String> normalizar(String bruto) {
        if (bruto == null || bruto.isBlank()) {
            return Optional.empty();
        }
        String limpo = bruto.strip();
        String digitos = limpo.replaceAll("\\D", "");

        if (!limpo.startsWith("+")) {
            digitos = digitos.replaceFirst("^0+", "");
            if (digitos.length() == 10 || digitos.length() == 11) {
                digitos = "55" + digitos;
            }
        }

        boolean doBrasil = digitos.startsWith("55") && (digitos.length() == 12 || digitos.length() == 13);
        return doBrasil ? Optional.of(digitos) : Optional.empty();
    }

    /** Telefone como o Telegram manda: sempre com o código do país, às vezes sem o "+". */
    public static Optional<String> doTelegram(String bruto) {
        if (bruto == null || bruto.isBlank()) {
            return Optional.empty();
        }
        return normalizar("+" + bruto.replaceAll("\\D", ""));
    }
}
