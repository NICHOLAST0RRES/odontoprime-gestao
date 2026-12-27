package com.odontoprime.gestao.agente.conversa;

import com.odontoprime.gestao.TesteDeIntegracao;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protege a cota do modelo, com um Redis de verdade: quem exagera é avisado uma vez e depois ignorado,
 * sem atrapalhar os outros, e nenhum contador fica sem prazo.
 */
class LimiteDeMensagensTest extends TesteDeIntegracao {

    private static final String MARIA = "5571999998888";
    private static final String JOAO = "5571988887777";

    @Test
    void acimaDoLimiteDoMinutoAvisaUmaVezEDepoisIgnora() {
        LimiteDeMensagens limite = limite(2, 100, 100);

        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.LIBERADA);
        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.LIBERADA);
        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.AVISAR_MINUTO);
        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.IGNORAR);
    }

    @Test
    void oExageroDeUmNaoAtrapalhaOOutro() {
        LimiteDeMensagens limite = limite(1, 100, 2);
        for (int i = 0; i < 5; i++) {
            limite.avaliar(MARIA);
        }

        // As barradas da Maria também não gastaram o limite global.
        assertThat(limite.avaliar(JOAO)).isEqualTo(Decisao.LIBERADA);
    }

    @Test
    void acimaDoLimiteDoDiaAvisaUmaVezEDepoisIgnora() {
        LimiteDeMensagens limite = limite(100, 1, 100);

        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.LIBERADA);
        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.AVISAR_DIA);
        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.IGNORAR);
    }

    @Test
    void mensagemBarradaNoMinutoNaoGastaODia() {
        LimiteDeMensagens limite = limite(1, 2, 100);
        for (int i = 0; i < 5; i++) {
            limite.avaliar(MARIA);
        }

        redis.delete("agente:limite:minuto:" + MARIA);   // passou o minuto

        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.LIBERADA);
    }

    @Test
    void somaDeTodosAcimaDaCotaRespondeOcupado() {
        LimiteDeMensagens limite = limite(100, 100, 1);

        assertThat(limite.avaliar(MARIA)).isEqualTo(Decisao.LIBERADA);
        assertThat(limite.avaliar(JOAO)).isEqualTo(Decisao.OCUPADO);
    }

    @Test
    void todoContadorTemPrazo() {
        limite(100, 100, 100).avaliar(MARIA);

        assertThat(redis.getExpire("agente:limite:minuto:" + MARIA)).isBetween(1L, 60L);
        assertThat(redis.getExpire("agente:limite:dia:" + MARIA)).isBetween(1L, 86_400L);
        assertThat(redis.getExpire("agente:limite:global")).isBetween(1L, 60L);
    }

    private LimiteDeMensagens limite(int porMinuto, int porDia, int globalPorMinuto) {
        return new LimiteDeMensagens(redis, new LimitesDoAgente(porMinuto, porDia, globalPorMinuto));
    }
}
