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
    CategoryKind catKind = CategoryKind.CUSTOM;
    void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
    long ts;
    String profileId = "p1";   // quem lançou
    String profileName = "Fernando";
    TxKind kind = TxKind.NORMAL; // enum com código estável; string só no JSON
    String kindRaw = "";       // chave original se kind == UNKNOWN
    String refId = "";         // id da caixinha ou chave do custo fixo pago
    String accountId = "principal"; // v14: conta/carteira do lançamento
    String tags = "";          // v14: tags separadas por vírgula (borda)
    int tagMask = 0;           // TagKind bits, calculado uma vez em setTags
    void setTags(String t) { tags = t == null ? "" : t; tagMask = TagKind.maskOf(tags); }
    // Categorização adaptativa: origem da categoria, chave do
    // destinatário e sugestão aguardando confirmação.
    CatSource catSource = CatSource.NONE;
    String catSourceRaw = "";  // chave original se UNKNOWN
    String catKey = "";
    String suggestedCat = "";
    CategoryKind suggestedCatKind = CategoryKind.CUSTOM;
    void setSuggestedCat(String c) { suggestedCat = c == null ? "" : c; suggestedCatKind = CategoryKind.fromKey(suggestedCat); }
    boolean suggestionDismissed = false;
    // Conciliação Meu Caixa x banco: id do vínculo ("" = sem
    // vínculo) e início do período do fechamento da loja.
    String linkId = "";
    long reconPeriodStart = 0;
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
    CategoryKind catKind = CategoryKind.CUSTOM;
    void setCat(String c) { cat = c; catKind = CategoryKind.fromKey(c); }
    int day;
    String profileId; // "casa" = compartilhado
    Map<Integer, Long> paidTxByMonth = new HashMap<Integer, Long>(); // MonthKeys: ano*12+mes-1 -> txId; "2026-12" só no JSON
    Map<String, Long> paidUnknownByMonth = new HashMap<String, Long>(); // chave antiga malformada, preservada sem perda
}

/** Memória de longo prazo do assistente: plano, fato ou compromisso. */
class MemoryItem {
    String id;
    MemoryType type = MemoryType.FACT;
    String typeRaw = "";
    String title;
    String detail = "";   // destino/objeto
    long dateTs = 0;      // 0 = sem data
    long budgetCents = 0; // 0 = sem orçamento
    MemoryState state = MemoryState.PLANNING;
    String stateRaw = "";
    String profileId = "p1";
    String profileName = "Fernando";
    long createdTs;
    long lastTs;
    String boxId = "";
    int lastCheckinDay = 0; // DayKeys AAAAMMDD; string só no JSON
}

class Box {
    String id;
    String name;
    long target;
    int colorIdx;
    BoxIcon icon = BoxIcon.TARGET;
    String iconRaw = ""; // chave original se UNKNOWN
    long deadlineTs;  // 0 = sem prazo
}
