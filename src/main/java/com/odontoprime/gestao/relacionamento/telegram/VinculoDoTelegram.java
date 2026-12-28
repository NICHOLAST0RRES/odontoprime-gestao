package com.odontoprime.gestao.relacionamento.telegram;

import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Mensagem;
import com.odontoprime.gestao.relacionamento.telegram.ApiDoTelegram.Update;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

/** Liga a conversa do Telegram ao telefone do paciente. */
@Service
public class VinculoDoTelegram {

    static final String BOAS_VINDAS = "Olá! Aqui você recebe os avisos das suas consultas na OdontoPrime. "
            + "Toque no botão abaixo para compartilhar seu telefone e ativar os avisos.";
    static final String SO_O_PROPRIO_CONTATO = "Por segurança, compartilhe o seu próprio contato, pelo botão abaixo.";
    static final String SO_TELEFONE_DO_BRASIL = "Por enquanto, os avisos funcionam só com telefones do Brasil.";
    static final String VINCULADO = "Pronto! A partir de agora, os avisos das suas consultas chegam por aqui.";
    static final String JA_VINCULADO = "Seus avisos já estão ativos nesta conversa. É só aguardar os lembretes das suas consultas.";

    private final JdbcTemplate jdbc;
    private final ClienteTelegram telegram;
    private final Clock relogio;
    private final ConversaComOAgente conversa;

    public VinculoDoTelegram(JdbcTemplate jdbc, ClienteTelegram telegram, Clock relogio, ConversaComOAgente conversa) {
        this.jdbc = jdbc;
        this.telegram = telegram;
        this.relogio = relogio;
        this.conversa = conversa;
    }

    public void tratar(Update update) {
        Mensagem mensagem = update.message();
        if (mensagem == null || mensagem.from() == null) {
            return; // edições e outros tipos de update não interessam
        }
        if (!mensagem.chat().privado()) {
            return; // num grupo, o chat_id é do grupo: os avisos do paciente iriam pra todo mundo
        }
        long chatId = mensagem.chat().id();
        Optional<String> jaVinculado = telefoneVinculadoA(chatId);

        if (mensagem.contact() == null) {
            if (jaVinculado.isEmpty()) {
                telegram.pedirTelefone(chatId, BOAS_VINDAS);
            } else if (conversa.aceita(mensagem.text())) {
                conversa.receber(chatId, jaVinculado.get(), mensagem.text());
            } else {
                // /start, figurinha ou agente desligado. Sem o botão: era ele que deixava repetir o "Pronto!".
                telegram.enviarTirandoTeclado(chatId, JA_VINCULADO);
            }
            return;
        }
        if (!mensagem.contact().ehDe(mensagem.from().id())) {
            telegram.pedirTelefone(chatId, SO_O_PROPRIO_CONTATO);
            return;
        }

        Optional<String> telefone = Telefones.doTelegram(mensagem.contact().telefone());
        if (telefone.isEmpty()) {
            telegram.enviarMensagem(chatId, SO_TELEFONE_DO_BRASIL);
            return;
        }

        if (jaVinculado.equals(telefone)) {
            // O mesmo contato de novo: não grava outra vez nem repete o "Pronto!".
            telegram.enviarTirandoTeclado(chatId, JA_VINCULADO);
            return;
        }

        // Upsert: o mesmo telefone numa conversa nova passa a valer pela nova.
        jdbc.update("""
                insert into contatos_telegram (telefone, chat_id, vinculado_em)
                values (?, ?, ?)
                on conflict (telefone) do update
                    set chat_id = excluded.chat_id, vinculado_em = excluded.vinculado_em
                """, telefone.get(), chatId, OffsetDateTime.now(relogio));

        telegram.enviarTirandoTeclado(chatId, VINCULADO);
    }

    /** O telefone que esta conversa provou ser dela, se já vinculou. */
    Optional<String> telefoneVinculadoA(long chatId) {
        return jdbc.query("select telefone from contatos_telegram where chat_id = ? order by vinculado_em desc limit 1",
                (rs, linha) -> rs.getString(1), chatId).stream().findFirst();
    }
}
