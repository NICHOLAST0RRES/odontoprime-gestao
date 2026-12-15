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

    private final JdbcTemplate jdbc;
    private final ClienteTelegram telegram;
    private final Clock relogio;

    public VinculoDoTelegram(JdbcTemplate jdbc, ClienteTelegram telegram, Clock relogio) {
        this.jdbc = jdbc;
        this.telegram = telegram;
        this.relogio = relogio;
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

        if (mensagem.contact() == null) {
            telegram.pedirTelefone(chatId, BOAS_VINDAS);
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

        // Upsert: o mesmo telefone numa conversa nova passa a valer pela nova.
        jdbc.update("""
                insert into contatos_telegram (telefone, chat_id, vinculado_em)
                values (?, ?, ?)
                on conflict (telefone) do update
                    set chat_id = excluded.chat_id, vinculado_em = excluded.vinculado_em
                """, telefone.get(), chatId, OffsetDateTime.now(relogio));

        telegram.enviarMensagem(chatId, VINCULADO);
    }
}
