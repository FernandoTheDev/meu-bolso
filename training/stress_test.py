#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Bateria de estresse v13+: gera milhares de casos rotulados independentes
(moldes próprios, gírias, typos, negações, ambíguos, fora do domínio,
valores/datas estranhos) e avalia o classificador Java real via
StressHarness. Saída: training/STRESS_REPORT.md + stress_cases.tsv.

Uso: python3 training/stress_test.py [--round N]
Requer harness compilado em /tmp/bolso-test (ver StressHarness.java).
"""
import os
import random
import subprocess
import sys
from collections import Counter, defaultdict

BASE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.dirname(BASE)
SEED = 777

CATS = ["mercado", "lazer", "transporte", "contas", "moradia", "saude"]
PERIODS = ["esse mes", "mes passado", "essa semana", "hoje", "ontem", ""]
VALUES = ["50", "200 reais", "1.250,00", "5 mil", "2k", "oitenta reais",
          "mil e quinhentos", "R$ 99,90", "37 conto"]
PLACES = ["Jamaica", "praia", "Lisboa", "Gramado", "Orlando"]
OBJECTS = ["moto", "celular", "notebook", "carro", "bicicleta"]

# moldes independentes por intenção (não copiados dos templates de treino)
TEMPLATES = {
 "saldo": ["meu saldo atual e quanto mesmo", "sobrou quanto na minha conta",
           "to positivo ou negativo no saldo", "grana disponivel agora quanto"],
 "gastos_total": ["no total saiu quanto do meu bolso {p}",
                  "somando tudo gastei quanto {p}", "meu gasto geral {p} foi quanto"],
 "gastos_categoria": ["com {c} eu gastei quanto {p}", "saiu quanto so de {c}",
                      "{c} me custou quanto {p}"],
 "comparar_categorias": ["eu gastei mais no {c}", "{c} ta pesando demais",
                         "qual categoria mais pesa", "onde meu dinheiro mais vai",
                         "em que eu gasto mais", "{c} devora meu salario",
                         "onde gastei mais dinheiro", "onde gasto mais {p}",
                         "em que gastei mais", "qual categoria ficou mais cara",
                         "onde saiu mais dinheiro {p}", "o que mais pesa no orcamento"],
 "entradas": ["entrou quanto de dinheiro {p}", "minha renda {p} somou quanto",
              "recebi quanto no total {p}"],
 "maior_gasto": ["qual foi a pancada mais cara {p}", "meu gasto mais alto qual foi"],
 "comparar_meses": ["to gastando mais que mes passado ou menos",
                    "melhorei nos gastos comparado ao mes anterior"],
 "meta": ["falta quanto pra minha meta", "minha meta ta em quantos por cento"],
 "caixinha_status": ["minha caixinha ta com quanto", "quanto ja juntei no cofrinho"],
 "caixinha_simulacao": ["guardando {v} por mes junto em quanto tempo",
                        "se eu separar {v} todo mes chego quando"],
 "fixos_status": ["meus custos fixos somam quanto por mes",
                  "quanto sai de conta fixa todo mes"],
 "fixos_vencimento": ["o que falta pagar esse mes", "qual conta vence primeiro"],
 "posso_gastar": ["posso gastar {v} hoje sem quebrar", "cabe gastar {v} agora"],
 "resumo": ["me da um panorama das minhas financas", "como anda meu dinheiro"],
 "economizar": ["onde da pra economizar aqui", "o que eu corto pra sobrar mais"],
 "projecao": ["vou fechar o mes no azul ou no vermelho",
              "se continuar assim quanto gasto no mes"],
 "media": ["gasto quanto por dia em media", "minha media diaria de gasto"],
 "ultimos": ["me mostra os ultimos lancamentos", "o que lancei por ultimo"],
 "dia_semana": ["qual dia da semana eu mais gasto", "que dia sai mais dinheiro"],
 "mes_mais_caro": ["qual foi meu mes mais caro", "mes que mais gastei qual"],
 "dias_sem_gastar": ["quantos dias to sem gastar", "minha sequencia sem gastar"],
 "melhor_dia_compras": ["qual melhor dia pra fazer mercado",
                        "que dia vale mais ir as compras"],
 "acao_gasto": ["gastei {v} no {c} hoje", "torrei {v} com {c} ontem",
                "saiu {v} de {c} agora"],
 "acao_entrada": ["recebi {v} de freela", "caiu {v} na conta hoje",
                  "ganhei {v} de salario"],
 "acao_guardar": ["guarda {v} na caixinha", "separa {v} pro cofrinho"],
 "plano_viagem": ["quero viajar pra {lugar}", "sonho em conhecer {lugar}",
                  "planejo uma viagem pra {lugar} ano que vem"],
 "plano_compra": ["quero comprar uma {obj}", "to juntando pra trocar de {obj}"],
 "memoria_listar": ["o que tu lembra de mim", "o que voce guardou sobre mim"],
 "memoria_consultar": ["quando e minha viagem mesmo", "qual era meu plano mesmo"],
 "memoria_esquecer": ["esquece a viagem, nao vou mais", "apaga essa memoria"],
 "planejamento_retomar": ["como ta meu planejamento", "continua meu plano de onde paramos"],
 "saudacao": ["oi", "bom dia", "e ai", "opa, voltei"],
 "como_esta": ["como voce ta", "tudo bem com voce"],
 "agradecimento": ["valeu demais", "obrigado pela ajuda"],
 "despedida": ["tchau, ate amanha", "fui, ate mais"],
 "frustracao": ["to apertado esse mes, socorro", "gastei demais e to ferrado"],
 "motivacao": ["me motiva a continuar guardando", "to quase desistindo de economizar"],
 "conceito_fixo": ["o que e custo fixo", "pra que serve custo fixo"],
 "conceito_caixinha": ["pra que serve a caixinha", "o que e caixinha"],
 "ajuda": ["o que voce sabe fazer", "quais perguntas posso fazer"],
 "correcao": ["nao era isso, quis dizer {c}", "na verdade foi em {c}"],
 "cartao_fatura": ["minha fatura veio quanto", "quanto devo no cartao",
                   "limite disponivel do cartao quanto", "quando vence a fatura",
                   "parcelas do cartao somam quanto"],
 "orcamento_categoria": ["estourei o orcamento de {c}", "quanto falta do teto de {c}",
                         "orcamento de {c} como ta", "posso gastar mais com {c} esse mes"],
 "contas_saldo": ["saldo de cada conta", "quanto tem em cada carteira",
                  "minhas contas somam quanto", "quanto ta na poupanca"],
 "fluxo_caixa": ["fluxo de caixa dos proximos meses", "projecao de saldo futuro",
                 "daqui a tres meses quanto tenho", "vou ter dinheiro mes que vem"],
}
OUT_OF_DOMAIN = [
 "qual a capital da franca", "me conta uma historia de terror",
 "quem ganhou o jogo ontem", "como faz bolo de cenoura",
 "qual a previsao do tempo amanha", "traduz isso pra ingles",
 "quem foi o primeiro presidente do brasil", "me indica um filme bom",
 "como conserta uma torneira vazando", "qual o sentido da vida",
 "escreve um poema sobre o mar", "quanto e a raiz quadrada de 144",
]
AMBIGUOUS = [
 "e ai, como ta", "me mostra isso", "quanto foi mesmo", "e o outro",
 "aquele negocio la", "como ficou aquilo", "me fala dele",
]


def typo(text, rng):
    words = text.split()
    if not words:
        return text
    i = rng.randrange(len(words))
    w = words[i]
    if len(w) > 3:
        j = rng.randrange(1, len(w) - 1)
        words[i] = w[:j] + w[j + 1] + w[j] + w[j + 2:]
    return " ".join(words)


def slang(text, rng):
    swaps = [("voce", "vc"), ("para", "pra"), ("esta", "ta"), ("estou", "to"),
             ("dinheiro", "grana"), ("mercado", "mercadinho")]
    for a, b in swaps:
        if a in text and rng.random() < 0.7:
            text = text.replace(a, b)
    return text


def generate():
    rng = random.Random(SEED)
    cases = []  # (text, expected, kind)
    for intent, templates in TEMPLATES.items():
        for t in templates:
            for _ in range(30):
                text = t.format(c=rng.choice(CATS), p=rng.choice(PERIODS),
                                v=rng.choice(VALUES), lugar=rng.choice(PLACES),
                                obj=rng.choice(OBJECTS)).strip()
                text = " ".join(text.split())
                kind = "base"
                r = rng.random()
                if r < 0.18:
                    text, kind = typo(text, rng), "typo"
                elif r < 0.36:
                    text, kind = slang(text, rng), "giria"
                elif r < 0.44:
                    text, kind = "mano, " + text, "abertura"
                elif r < 0.52:
                    text, kind = text + " por favor", "fecho"
                cases.append((text, intent, kind))
    for t in OUT_OF_DOMAIN:
        for suffix in ["", " por favor", " ai", " pra mim"]:
            cases.append((t + suffix, "__ood__", "fora_dominio"))
    for t in AMBIGUOUS:
        cases.append((t, "__amb__", "ambiguo"))
    # negações que NÃO devem virar ação
    for t, exp in [("nao gastei nada hoje", "gastos_total"),
                   ("nao quero guardar agora", "negacao"),
                   ("nao vou viajar mais", "memoria_esquecer"),
                   ("nunca gastei com lazer", "gastos_categoria")]:
        cases.append((t, exp, "negacao"))
    rng.shuffle(cases)
    return cases


def main():
    round_no = 1
    if "--round" in sys.argv:
        round_no = int(sys.argv[sys.argv.index("--round") + 1])
    cases = generate()
    tsv = os.path.join(BASE, "stress_cases.tsv")
    with open(tsv, "w", encoding="utf-8") as fh:
        for text, exp, kind in cases:
            fh.write(f"{text}\t{exp}\t{kind}\n")
    out = subprocess.run(
        ["java", "-cp", "/tmp/bolso-test", "StressHarness",
         os.path.join(APP, "assets/model/bolso_model.bin"), tsv],
        capture_output=True, text=True, cwd=APP)
    if out.returncode != 0:
        print(out.stdout[-3000:], out.stderr[-3000:])
        sys.exit(1)
    rows = []
    for line in out.stdout.splitlines():
        parts = line.split("\t")
        if len(parts) == 6:
            rows.append(parts)  # text expected kind predicted conf second
    total = correct = 0
    by_kind = defaultdict(lambda: [0, 0])
    by_intent = defaultdict(lambda: [0, 0])
    confusions = Counter()
    ood_conf = []
    amb_conf = []
    errors = []
    for text, exp, kind, pred, conf, second in rows:
        conf = float(conf)
        if exp == "__ood__":
            ood_conf.append(conf)
            continue
        if exp == "__amb__":
            amb_conf.append(conf)
            continue
        total += 1
        ok = pred == exp
        correct += ok
        by_kind[kind][1] += 1
        by_kind[kind][0] += ok
        by_intent[exp][1] += 1
        by_intent[exp][0] += ok
        if not ok:
            confusions[(exp, pred)] += 1
            if len(errors) < 60:
                errors.append((text, exp, pred, conf, second))
    lines = [f"# Estresse do assistente — rodada {round_no}\n",
             f"- Casos rotulados: **{total}** (+{len(ood_conf)} fora do domínio, "
             f"+{len(amb_conf)} ambíguos)\n",
             f"- Acurácia geral: **{correct}/{total} = {100.0*correct/total:.2f}%**\n",
             f"- Fora do domínio: confiança média {sum(ood_conf)/max(1,len(ood_conf)):.3f}, "
             f"máxima {max(ood_conf) if ood_conf else 0:.3f} "
             f"(ideal: baixa, para cair em clarificação/fallback)\n",
             f"- Ambíguos: confiança média {sum(amb_conf)/max(1,len(amb_conf)):.3f}\n",
             "\n## Por tipo de perturbação\n"]
    for kind, (ok, n) in sorted(by_kind.items()):
        lines.append(f"- {kind}: {ok}/{n} = {100.0*ok/n:.1f}%\n")
    lines.append("\n## Intenções mais fracas\n")
    weak = sorted(by_intent.items(), key=lambda kv: kv[1][0] / kv[1][1])[:12]
    for intent, (ok, n) in weak:
        lines.append(f"- {intent}: {ok}/{n} = {100.0*ok/n:.1f}%\n")
    lines.append("\n## Confusões principais\n")
    for (exp, pred), n in confusions.most_common(15):
        lines.append(f"- esperado `{exp}` → `{pred}` x{n}\n")
    lines.append("\n## Amostra de erros\n")
    for text, exp, pred, conf, second in errors[:30]:
        lines.append(f"- \"{text}\" esperado {exp}, veio {pred} ({conf:.2f}, 2ª {second})\n")
    report = os.path.join(BASE, "STRESS_REPORT.md")
    mode = "w" if round_no == 1 else "a"
    with open(report, mode, encoding="utf-8") as fh:
        if round_no > 1:
            fh.write("\n---\n")
        fh.writelines(lines)
    print("".join(lines))


if __name__ == "__main__":
    main()
