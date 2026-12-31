package br.com.fernandothedev.exemplo;

import java.util.HashMap;
import java.util.Map;

/**
 * Modelos de dados do app, extraídos da MainActivity na 1.3.9.
 * São registros simples persistidos em SharedPreferences como JSON;
 * os campos e valores padrão são os mesmos de antes da extração.
 */
interface CatTap { void onTap(String cat); }
interface MonthTap { void onTap(int year, int month); }
interface WeekdayTap { void onTap(int weekdayIdx); }

class Tx {
    long id;
    boolean income;
    long cents;
    String desc;
    String cat;
    long ts;
    String profileId = "p1";   // quem lançou
    String profileName = "Fernando";
    String kind = "";          // "" normal, "fixed" custo fixo, "box" caixinha, "transfer", "fatura"
    String refId = "";         // id da caixinha ou chave do custo fixo pago
    String accountId = "principal"; // v14: conta/carteira do lançamento
    String tags = "";          // v14: tags separadas por vírgula
    // Categorização adaptativa: origem da categoria, chave do
    // destinatário e sugestão aguardando confirmação.
    String catSource = "";     // manual|aprendida|automatica|sugerida
    String catKey = "";
    String suggestedCat = "";
    boolean suggestionDismissed = false;
}

class Profile {
    String id;
    String name;
    int colorIdx;
    String photo = ""; // v18: arquivo interno da foto ("" = inicial colorida)
}

class FixedCost {
    String id;
    String name;
    long cents;
    String cat;
    int day;
    String profileId; // "casa" = compartilhado
    Map<String, Long> paidTxByMonth = new HashMap<String, Long>(); // "2026-12" -> txId
}

/** Memória de longo prazo do assistente: plano, fato ou compromisso. */
class MemoryItem {
    String id;
    String type;       // viagem|compra|evento|sonho|fato|compromisso
    String title;
    String detail = "";   // destino/objeto
    long dateTs = 0;      // 0 = sem data
    long budgetCents = 0; // 0 = sem orçamento
    String state = "planejando"; // planejando|guardando|concluido|arquivado
    String profileId = "p1";
    String profileName = "Fernando";
    long createdTs;
    long lastTs;
    String boxId = "";
    String lastCheckinDay = "";
}

class Box {
    String id;
    String name;
    long target;
    int colorIdx;
    String icon;      // chave do ícone vetorial
    long deadlineTs;  // 0 = sem prazo
}
