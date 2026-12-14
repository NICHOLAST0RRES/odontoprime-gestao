package com.odontoprime.gestao.relacionamento.lembretes;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;


@EnableScheduling
@Configuration
public class ConfiguracaoDosLembretes {

    @Bean
    Clock relogio() {
        return Clock.systemUTC();
    }

    @Bean
    PoliticaDeLembretes politicaDeLembretes(@Value("${gestao.clinica.fuso-horario}") String fuso) {
        return new PoliticaDeLembretes(ZoneId.of(fuso));
    }
}


