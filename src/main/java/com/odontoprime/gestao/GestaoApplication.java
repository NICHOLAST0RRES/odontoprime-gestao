package com.odontoprime.gestao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Ponto de entrada do Gestão. Cada subpacote direto deste pacote é um módulo do Spring Modulith
 * (hoje: mensageria e relacionamento; o financeiro entra na Fase 5).
 */
@SpringBootApplication
public class GestaoApplication {

	public static void main(String[] args) {
		SpringApplication.run(GestaoApplication.class, args);
	}

}
