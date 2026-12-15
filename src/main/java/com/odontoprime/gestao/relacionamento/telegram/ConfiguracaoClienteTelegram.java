package com.odontoprime.gestao.relacionamento.telegram;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/** Monta o ClienteTelegram com o token na URL e o tempo de leitura maior que a espera do polling. */
@Configuration
@EnableConfigurationProperties(PropriedadesDoTelegram.class)
public class ConfiguracaoClienteTelegram {

    @Bean
    ClienteTelegram clienteTelegram(RestClient.Builder builder, PropriedadesDoTelegram propriedades) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        // A leitura espera mais que o polling: o Telegram pode segurar a resposta pelos 25s inteiros.
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
        fabrica.setReadTimeout(propriedades.esperaDoPolling().plusSeconds(10));

        RestClient http = builder
                .baseUrl("https://api.telegram.org/bot" + propriedades.token())
                .requestFactory(fabrica)
                .build();
        return new ClienteTelegram(http, propriedades.esperaDoPolling());
    }
}
