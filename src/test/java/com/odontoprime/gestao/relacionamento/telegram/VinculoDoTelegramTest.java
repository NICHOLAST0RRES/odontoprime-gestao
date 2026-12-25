package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.TesteDeIntegracao;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Chat;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Contato;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Mensagem;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Usuario;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Protege a regra de quem pode vincular qual telefone, com o banco de verdade e o
 * ClienteTelegram simulado da classe base. Os testes do contato de outra pessoa e do grupo
 * são os que impedem os avisos de um paciente de chegarem a quem não deve.
 */
class VinculoDoTelegramTest extends TesteDeIntegracao {

    @Autowired
    private VinculoDoTelegram vinculo;

    @Test
    void contatoProprioVinculaOTelefoneNormalizado() {
        vinculo.tratar(contato(42, 99, 99L, "+55 71 99999-8888"));

        assertThat(chatDo("5571999998888")).isEqualTo(42L);
        verify(telegram).enviarTirandoTeclado(42, VinculoDoTelegram.VINCULADO);
    }

    @Test
    void mesmoContatoDeNovoNaoGravaOutraVezNemRepeteOPronto() {
        vinculo.tratar(contato(42, 99, 99L, "5571999998888"));
        OffsetDateTime primeiroVinculo = vinculadoEm("5571999998888");
        relogio.ajustar(relogio.instant().plusSeconds(60).atOffset(ZoneOffset.UTC));

        vinculo.tratar(contato(42, 99, 99L, "5571999998888"));

        verify(telegram, times(1)).enviarTirandoTeclado(42, VinculoDoTelegram.VINCULADO);
        verify(telegram).enviarTirandoTeclado(42, VinculoDoTelegram.JA_VINCULADO);
        assertThat(vinculadoEm("5571999998888")).isEqualTo(primeiroVinculo);
    }

    @Test
    void textoDeQuemJaVinculouNaoMostraOBotaoDeNovo() {
        vinculo.tratar(contato(42, 99, 99L, "5571999998888"));

        vinculo.tratar(new Update(2, new Mensagem(new Chat(42, "private"), new Usuario(99), "oi", null)));

        verify(telegram).enviarTirandoTeclado(42, VinculoDoTelegram.JA_VINCULADO);
        verify(telegram, never()).pedirTelefone(anyLong(), anyString());
    }

    @Test
    void textoDeQuemJaVinculouVaiProAgenteComOTelefoneVinculado() {
        vinculo.tratar(contato(42, 99, 99L, "5571999998888"));
        ConversaComOAgente conversa = mock(ConversaComOAgente.class);
        when(conversa.aceita("tem horário?")).thenReturn(true);

        new VinculoDoTelegram(jdbc, telegram, relogio, conversa).tratar(texto(42, "tem horário?"));

        verify(conversa).receber(42, "5571999998888", "tem horário?");
        verify(telegram, never()).enviarTirandoTeclado(42, VinculoDoTelegram.JA_VINCULADO);
    }

    @Test
    void quemNaoVinculouNuncaFalaComOAgente() {
        ConversaComOAgente conversa = mock(ConversaComOAgente.class);
        when(conversa.aceita(anyString())).thenReturn(true);

        new VinculoDoTelegram(jdbc, telegram, relogio, conversa).tratar(texto(42, "tem horário?"));

        verify(conversa, never()).receber(anyLong(), anyString(), anyString());
        verify(telegram).pedirTelefone(42, VinculoDoTelegram.BOAS_VINDAS);
    }

    @Test
    void contatoDeOutraPessoaNaoVincula() {
        vinculo.tratar(contato(42, 99, 77L, "5571999998888"));

        assertThat(contar("contatos_telegram")).isZero();
        verify(telegram).pedirTelefone(42, VinculoDoTelegram.SO_O_PROPRIO_CONTATO);
    }

    @Test
    void textoQualquerPedeOTelefone() {
        vinculo.tratar(new Update(1, new Mensagem(new Chat(42, "private"), new Usuario(99), "/start", null)));

        assertThat(contar("contatos_telegram")).isZero();
        verify(telegram).pedirTelefone(42, VinculoDoTelegram.BOAS_VINDAS);
    }

    @Test
    void telefoneEstrangeiroNaoVincula() {
        vinculo.tratar(contato(42, 99, 99L, "14155550100"));

        assertThat(contar("contatos_telegram")).isZero();
        verify(telegram).enviarMensagem(42, VinculoDoTelegram.SO_TELEFONE_DO_BRASIL);
    }

    @Test
    void mesmoTelefoneEmOutraConversaPassaAValerANova() {
        vinculo.tratar(contato(42, 99, 99L, "5571999998888"));
        vinculo.tratar(contato(43, 99, 99L, "5571999998888"));

        assertThat(contar("contatos_telegram")).isEqualTo(1);
        assertThat(chatDo("5571999998888")).isEqualTo(43L);
    }

    @Test
    void contatoMandadoNumGrupoNaoVincula() {
        Mensagem noGrupo = new Mensagem(new Chat(-100, "group"), new Usuario(99), null,
                new Contato("5571999998888", 99L));

        vinculo.tratar(new Update(1, noGrupo));

        assertThat(contar("contatos_telegram")).isZero();
        verifyNoInteractions(telegram);
    }

    @Test
    void updateSemMensagemEIgnorado() {
        vinculo.tratar(new Update(1, null));

        verifyNoInteractions(telegram);
    }

    private static Update texto(long chat, String texto) {
        return new Update(2, new Mensagem(new Chat(chat, "private"), new Usuario(99), texto, null));
    }

    private static Update contato(long chat, long remetente, Long donoDoContato, String telefone) {
        return new Update(1, new Mensagem(new Chat(chat, "private"), new Usuario(remetente), null,
                new Contato(telefone, donoDoContato)));
    }

    private OffsetDateTime vinculadoEm(String telefone) {
        return jdbc.queryForObject("select vinculado_em from contatos_telegram where telefone = ?",
                OffsetDateTime.class, telefone);
    }

    private Long chatDo(String telefone) {
        return jdbc.queryForObject("select chat_id from contatos_telegram where telefone = ?", Long.class, telefone);
    }
}
