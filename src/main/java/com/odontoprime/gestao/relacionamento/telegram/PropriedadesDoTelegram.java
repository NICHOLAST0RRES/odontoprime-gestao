package com.odontoprime.gestao.relacionamento.telegram;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Configurações do canal Telegram, lidas de gestao.telegram.* */
@ConfigurationProperties("gestao.telegram")
public record PropriedadesDoTelegram(String token, Duration esperaDoPolling) {

    public PropriedadesDoTelegram {
        if (esperaDoPolling == null) {
            esperaDoPolling = Duration.ofSeconds(25);
        }
    }

    /** Sem token, o Gestão sobe normalmente, mas não fala com o Telegram. */
    public boolean ativo() {
        return token != null && !token.isBlank();
    }
}
