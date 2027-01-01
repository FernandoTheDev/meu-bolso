package br.com.fernandothedev.exemplo;

/**
 * Frame semântico estruturado do Bibo (1.9.0): o que o usuário quer,
 * separado de como a resposta é produzida.
 *
 * Modalidade é a distinção que protege o dinheiro: pergunta, relato,
 * comando, hipótese, desejo e arrependimento nunca viram a mesma
 * operação. "Estava pensando em gastar 200" é desejo/hipótese, não
 * lançamento; "gastei 200" é relato; "lança 200" é comando que ainda
 * pede confirmação no sheet. O modelo interpreta e propõe; o código
 * determinístico autoriza, valida e executa.
 */
public final class BiboFrame {
    private BiboFrame() { }

    public enum Modality {
        PERGUNTA, RELATO, COMANDO, HIPOTESE, DESEJO, CORRECAO,
        CANCELAMENTO, SOCIAL, DESCONHECIDA
    }

    public enum Direction { ENTRADA, SAIDA, INTERNA, NENHUMA }

    public static class Frame {
        public String original = "";
        public String normalized = "";
        public String intent = "";
        public double confidence;
        public Modality modality = Modality.DESCONHECIDA;
        public Direction direction = Direction.NENHUMA;
        public boolean negated;
        public boolean hypothetical;
        public boolean needsClarification;
        public String missing = "";
    }

    static boolean has(String norm, String... words) {
        String padded = " " + norm + " ";
        for (String w : words)
            if (padded.contains(" " + w + " ")) return true;
        return false;
    }

    static boolean startsWithAny(String norm, String... prefixes) {
        for (String p : prefixes) if (norm.startsWith(p)) return true;
        return false;
    }

    /**
     * Monta o frame a partir do texto original e da intenção classificada.
     * Regras de modalidade são linguísticas e gerais (verbos/marcadores),
     * nunca frases decoradas de teste.
     */
    public static Frame build(String original, String intent,
                              double confidence) {
        Frame f = new Frame();
        f.original = original == null ? "" : original;
        f.normalized = BiboNormalize.light(f.original);
        f.intent = intent == null ? "" : intent;
        f.confidence = confidence;
        String n = f.normalized;

        f.negated = has(n, "nao", "nunca", "nem", "jamais");
        f.hypothetical = startsWithAny(n, "se ", "simula", "simular",
                "imagina", "supondo", "caso ")
                || has(n, "sobraria", "ficaria", "teria", "gastaria",
                        "pagaria", "receberia");
        boolean desire = has(n, "pensando", "queria", "pretendo",
                "planejando", "sonhando", "vontade")
                || n.contains("estava pensando") || n.contains("to pensando")
                || n.contains("estou pensando");
        boolean correction = startsWithAny(n, "nao era isso", "quis dizer",
                "corrigindo", "na verdade nao", "foi mal")
                || n.contains("quer dizer");
        boolean cancel = has(n, "cancela", "cancelar", "esquece",
                "desconsidera") || n.contains("nao lanca")
                || n.contains("nao registra") || n.contains("nao registre");
        boolean question = f.original.trim().endsWith("?")
                || startsWithAny(n, "quanto", "qual", "quais", "como",
                        "quando", "onde", "quem", "porque", "por que",
                        "posso", "da para", "e se", "sera")
                || has(n, "quanto", "qual");
        boolean command = startsWithAny(n, "lanca", "registra", "adiciona",
                "anota", "guarda", "apaga", "exclui", "muda", "troca",
                "cria", "coloca", "tira", "paga")
                || n.contains("registra ai") || n.contains("lanca ai");
        boolean report = has(n, "gastei", "paguei", "recebi", "comprei",
                "entrou", "saiu", "devolvi", "transferi", "ganhei");

        if (cancel) f.modality = Modality.CANCELAMENTO;
        else if (correction) f.modality = Modality.CORRECAO;
        else if (f.hypothetical) f.modality = Modality.HIPOTESE;
        else if (desire && !report) f.modality = Modality.DESEJO;
        else if (question) f.modality = Modality.PERGUNTA;
        else if (command) f.modality = Modality.COMANDO;
        else if (report) f.modality = Modality.RELATO;
        else if (has(n, "oi", "ola", "obrigado", "valeu", "tchau"))
            f.modality = Modality.SOCIAL;

        if (has(n, "recebi", "entrou", "ganhei", "caiu"))
            f.direction = Direction.ENTRADA;
        else if (has(n, "gastei", "paguei", "comprei", "saiu", "devolvi"))
            f.direction = Direction.SAIDA;
        else if (has(n, "transferi", "guardei", "resgatei"))
            f.direction = Direction.INTERNA;

        // confiança necessária cresce com o risco da ação: consulta
        // aceita menos certeza que lançamento, que aceita menos que
        // edição/exclusão. Abaixo disso, esclarecer em vez de chutar.
        double needed = neededConfidence(f);
        f.needsClarification = confidence > 0 && confidence < needed
                && f.modality != Modality.SOCIAL;
        if (f.needsClarification) f.missing = "intencao";
        return f;
    }

    public static double neededConfidence(Frame f) {
        switch (f.modality) {
            case PERGUNTA:
            case HIPOTESE:
            case SOCIAL:
                return 0.30;
            case RELATO:
            case COMANDO:
            case DESEJO:
                return 0.55;
            case CORRECAO:
            case CANCELAMENTO:
                return 0.65;
            default:
                return 0.50;
        }
    }

    /** Hipótese/desejo/pergunta nunca propõem lançamento. */
    public static boolean mayProposeEntry(Frame f) {
        return f.modality == Modality.RELATO
                || f.modality == Modality.COMANDO;
    }
}
