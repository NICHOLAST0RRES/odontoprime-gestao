package com.odontoprime.gestao.agente.atendimento;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(PropriedadesDoAtendimento.class)
public class ConfiguracaoDoAtendimento {

    @Bean
    ClienteDoAtendimento clienteDoAtendimento(RestClient.Builder builder, PropriedadesDoAtendimento propriedades) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(httpClient);
        fabrica.setReadTimeout(Duration.ofSeconds(10));

        builder.baseUrl(propriedades.url()).requestFactory(fabrica);
        if (propriedades.ativo()) {
            builder.defaultHeader(ClienteDoAtendimento.CABECALHO_DA_CHAVE, propriedades.chave());
        }
        return new ClienteDoAtendimento(builder.build());
    }

}
