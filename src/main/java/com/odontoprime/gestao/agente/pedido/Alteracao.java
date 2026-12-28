package com.odontoprime.gestao.agente.pedido;

/** O que o agente pode pedir pra mudar na agenda, com os textos que o paciente lê em cada etapa. */
public enum Alteracao {

    AGENDAR("agendar",
            "Marcar esta consulta?",
            "Pronto! Consulta marcada:",
            "Não consegui marcar: esse horário não está mais disponível. Me diga outro, que eu procuro."),
    REAGENDAR("reagendar",
            "Mudar o horário desta consulta?",
            "Pronto! Consulta remarcada:",
            "Não consegui remarcar: esse horário não está disponível ou a consulta mudou. Me diga outro, que eu procuro."),
    CANCELAR("cancelar",
            "Cancelar esta consulta? Não dá pra desfazer.",
            "Pronto! Consulta cancelada:",
            "Não consegui cancelar essa consulta. Fale com a recepção, por favor.");

    private final String ferramenta;
    private final String pergunta;
    private final String sucesso;
    private final String recusa;

    Alteracao(String ferramenta, String pergunta, String sucesso, String recusa) {
        this.ferramenta = ferramenta;
        this.pergunta = pergunta;
        this.sucesso = sucesso;
        this.recusa = recusa;
    }

    /** O nome da ferramenta MCP do Atendimento. */
    public String ferramenta() {
        return ferramenta;
    }

    public String pergunta() {
        return pergunta;
    }

    public String sucesso() {
        return sucesso;
    }

    public String recusa() {
        return recusa;
    }
}
