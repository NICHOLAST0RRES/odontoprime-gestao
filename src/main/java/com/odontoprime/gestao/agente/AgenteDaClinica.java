package com.odontoprime.gestao.agente;

import com.odontoprime.gestao.agente.atendimento.ClienteDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.FerramentasDoAtendimento;
import com.odontoprime.gestao.agente.atendimento.PedidoDeToken;
import com.odontoprime.gestao.agente.atendimento.PropriedadesDoAtendimento;
import com.odontoprime.gestao.agente.conversa.Decisao;
import com.odontoprime.gestao.agente.conversa.LimiteDeMensagens;
import com.odontoprime.gestao.agente.conversa.MemoriaDaConversa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Responde a pergunta de um paciente em linguagem natural, com os dados do Atendimento. */
@Service
public class AgenteDaClinica {

    static final String FALE_COM_A_RECEPCAO =
            "Por este número não consigo atender por conversa. Fale com a recepção da clínica, por favor.";
    static final String INDISPONIVEL =
            "Não consegui responder agora. Tente de novo em instantes ou fale com a recepção.";
    static final String MUITAS_MENSAGENS =
            "Recebi muitas mensagens seguidas. Espere um minuto e mande de novo, por favor.";
    static final String LIMITE_DO_DIA =
            "Você chegou ao limite de mensagens por hoje. Pra continuar, fale com a recepção, por favor.";
    static final String OCUPADO = "Estou com muitas conversas agora. Tente de novo em instantes, por favor.";

    private static final String INSTRUCOES = """
            Você é o assistente da clínica odontológica OdontoPrime e conversa com um paciente pelo Telegram.
            Hoje é %s, no fuso da clínica.

            Regras:
            - Responda em português, em poucas frases, sem Markdown.
            - Horários, dentistas e consultas vêm sempre das ferramentas. Nunca invente.
            - Use as mensagens anteriores pra entender respostas curtas, como "de manhã" ou o nome de um dentista.
            - Chame a ferramenta antes de responder. Nunca diga que vai buscar algo: responda já com o resultado.
            - Você só consulta. Se pedirem pra marcar, remarcar ou cancelar, não prometa nem comece a fazer:
              diga que por aqui ainda não é possível e oriente a falar com a recepção.
            - Mostre no máximo 5 horários, espalhados pelo dia, e pergunte de qual período a pessoa prefere.
            - Não dê diagnóstico nem indique remédio. Dor forte, sangramento ou inchaço: oriente a ligar pra clínica.
            - Não mostre Ids nem nomes de ferramentas.
            - Se o assunto não for a clínica, diga que só pode ajudar com as consultas.
            """;

    private static final Logger log = LoggerFactory.getLogger(AgenteDaClinica.class);
    private static final DateTimeFormatter DATA =
            DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.forLanguageTag("pt-BR"));

    private final ChatClient chat;
    private final ClienteDoAtendimento atendimento;
    private final FerramentasDoAtendimento ferramentas;
    private final PropriedadesDoAtendimento propriedades;
    private final LimiteDeMensagens limite;
    private final MemoriaDaConversa memoria;
    private final Clock relogio;
    private final ZoneId fuso;

    public AgenteDaClinica(ChatClient.Builder chat, ClienteDoAtendimento atendimento,
                           FerramentasDoAtendimento ferramentas, PropriedadesDoAtendimento propriedades,
                           LimiteDeMensagens limite, MemoriaDaConversa memoria, Clock relogio,
                           @Value("${gestao.clinica.fuso-horario}") String fuso) {
        this.chat = chat.build();
        this.atendimento = atendimento;
        this.ferramentas = ferramentas;
        this.propriedades = propriedades;
        this.limite = limite;
        this.memoria = memoria;
        this.relogio = relogio;
        this.fuso = ZoneId.of(fuso);
    }

    /** Sem a chave do Atendimento, o bot segue só com os avisos. */
    public boolean ativo() {
        return propriedades.ativo();
    }

    /** O texto pra mandar ao paciente. Vazio quando ele já foi avisado de que passou do limite. */
    public Optional<String> responder(String telefone, String pergunta) {
        if (!ativo()) {
            return Optional.of(INDISPONIVEL);
        }
        try {
            Decisao decisao = limite.avaliar(telefone);
            return switch (decisao) {
                case LIBERADA -> Optional.of(conversar(telefone, pergunta));
                case AVISAR_MINUTO -> Optional.of(MUITAS_MENSAGENS);
                case AVISAR_DIA -> Optional.of(LIMITE_DO_DIA);
                case OCUPADO -> Optional.of(OCUPADO);
                case IGNORAR -> Optional.empty();
            };
        } catch (RuntimeException e) {
            // Redis, Atendimento, MCP ou Bedrock fora do ar: o paciente recebe um aviso, não o erro.
            log.warn("O agente não conseguiu responder", e);
            return Optional.of(INDISPONIVEL);
        }
    }

    private String conversar(String telefone, String pergunta) {
        PedidoDeToken pedido = atendimento.pedirToken(telefone);
        if (pedido.situacao() != PedidoDeToken.Situacao.EMITIDO) {
            return FALE_COM_A_RECEPCAO;
        }
        List<Message> historico = memoria.historico(telefone);
        Optional<String> resposta = ferramentas.usar(pedido.token(),
                disponiveis -> perguntar(historico, pergunta, disponiveis));

        // Só entra na memória o que deu certo: um aviso de falha confundiria o modelo na próxima.
        resposta.ifPresent(texto -> memoria.guardar(telefone, pergunta, texto));
        return resposta.orElse(INDISPONIVEL);
    }

    private Optional<String> perguntar(List<Message> historico, String pergunta, ToolCallbackProvider disponiveis) {
        // Data calculada do instante, sem withZone: o relógio dos testes ignora a troca de fuso.
        String hoje = LocalDate.ofInstant(relogio.instant(), fuso).format(DATA);
        ChatResponse resposta = chat.prompt()
                .system(INSTRUCOES.formatted(hoje))
                .messages(historico)
                .user(pergunta)
                .tools(disponiveis)
                .call()
                .chatResponse();

        Generation resultado = resposta == null ? null : resposta.getResult();
        if (resultado == null) {
            return Optional.empty();
        }
        // No limite de ferramentas, o Spring AI devolve um aviso técnico em inglês no lugar da resposta.
        boolean passouDoLimite = ToolCallLimitExceededException.FINISH_REASON
                .equals(resultado.getMetadata().getFinishReason());
        String texto = resultado.getOutput().getText();
        if (passouDoLimite || texto == null || texto.isBlank()) {
            return Optional.empty();
        }
        // Às vezes o modelo escreve a quebra de linha como texto: \n
        return Optional.of(texto.replace("\\n", "\n").strip());
    }
}
