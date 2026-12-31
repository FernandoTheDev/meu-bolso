package br.com.fernandothedev.exemplo;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Tempo financeiro puro e testável (1.8.2).
 *
 * Uma única referência temporal injetável ({@code nowMs}) atravessa
 * parser, projeção e telas: teste de virada de mês/ano não depende do
 * relógio da máquina. Intervalos são sempre [início, fimExclusivo).
 * Data explícita inválida nunca é "corrigida" em silêncio: quem chama
 * recebe {@link #INVALID} e pede esclarecimento.
 */
public final class FinanceTime {

    public static final TimeZone TZ = TimeZone.getTimeZone("America/Sao_Paulo");
    public static final long INVALID = Long.MIN_VALUE;

    private FinanceTime() { }

    public static boolean isLeapYear(int year) {
        return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
    }

    public static int daysInMonth(int year, int month1to12) {
        switch (month1to12) {
            case 1: case 3: case 5: case 7: case 8: case 10: case 12:
                return 31;
            case 4: case 6: case 9: case 11:
                return 30;
            case 2:
                return isLeapYear(year) ? 29 : 28;
            default:
                return 0;
        }
    }

    /** Validação estrita: 29/02/2026 e 31/04 não existem. */
    public static boolean isValidDate(int year, int month1to12, int day) {
        return month1to12 >= 1 && month1to12 <= 12 && day >= 1
                && day <= daysInMonth(year, month1to12);
    }

    static Calendar cal(long nowMs) {
        Calendar c = Calendar.getInstance(TZ);
        c.setTimeInMillis(nowMs);
        return c;
    }

    public static long startOfDay(long nowMs) {
        Calendar c = cal(nowMs);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static long addDays(long ts, int days) {
        Calendar c = cal(ts);
        c.add(Calendar.DAY_OF_MONTH, days);
        return c.getTimeInMillis();
    }

    /**
     * Intervalo [início, fimExclusivo) do período, contra o relógio
     * injetado. "Últimos 30 dias" são 30 dias de calendário incluindo
     * hoje: [hoje-29d 00:00, amanhã 00:00). Nem 31 dias, nem pedaço
     * do dia seguinte.
     */
    public static long[] periodRange(PeriodKind period, int periodMonth,
            long nowMs) {
        if (period == null) period = PeriodKind.MES;
        Calendar start = cal(startOfDay(nowMs));
        Calendar end = cal(startOfDay(nowMs));
        switch (period) {
            case HOJE:
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case ONTEM:
                start.add(Calendar.DAY_OF_MONTH, -1);
                break;
            case SEMANA:
            case SEMANA_PASSADA:
            case SEMANA_RETRASADA: {
                int dow = start.get(Calendar.DAY_OF_WEEK); // 1=domingo
                int back = (dow + 5) % 7; // até segunda
                start.add(Calendar.DAY_OF_MONTH, -back);
                if (period == PeriodKind.SEMANA_PASSADA) {
                    start.add(Calendar.DAY_OF_MONTH, -7);
                } else if (period == PeriodKind.SEMANA_RETRASADA) {
                    start.add(Calendar.DAY_OF_MONTH, -14);
                }
                end.setTimeInMillis(start.getTimeInMillis());
                end.add(Calendar.DAY_OF_MONTH, 7);
                break;
            }
            case DIAS_7: case DIAS_15: case DIAS_30:
            case DIAS_60: case DIAS_90: case DIAS_365: {
                int days = period == PeriodKind.DIAS_7 ? 7
                        : period == PeriodKind.DIAS_15 ? 15
                        : period == PeriodKind.DIAS_30 ? 30
                        : period == PeriodKind.DIAS_60 ? 60
                        : period == PeriodKind.DIAS_90 ? 90 : 365;
                start.add(Calendar.DAY_OF_MONTH, -(days - 1));
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            }
            case ANO_PASSADO:
                start.add(Calendar.YEAR, -1);
                // cai no ANO abaixo com o ano já recuado
            case ANO:
                start.set(Calendar.MONTH, 0);
                start.set(Calendar.DAY_OF_MONTH, 1);
                end.setTimeInMillis(start.getTimeInMillis());
                end.add(Calendar.YEAR, 1);
                break;
            case MES_NOMEADO:
                if (periodMonth >= 1 && periodMonth <= 12) {
                    int year = start.get(Calendar.YEAR);
                    if (periodMonth - 1 > start.get(Calendar.MONTH)) year--;
                    start.set(Calendar.YEAR, year);
                    start.set(Calendar.MONTH, periodMonth - 1);
                    start.set(Calendar.DAY_OF_MONTH, 1);
                    end.setTimeInMillis(start.getTimeInMillis());
                    end.add(Calendar.MONTH, 1);
                    break;
                }
                // sem mês válido cai no mês corrente abaixo
            case MES_PASSADO:
            case MES_RETRASADO:
                if (period == PeriodKind.MES_PASSADO
                        || period == PeriodKind.MES_RETRASADO) {
                    start.set(Calendar.DAY_OF_MONTH, 1);
                    start.add(Calendar.MONTH,
                            period == PeriodKind.MES_RETRASADO ? -2 : -1);
                    end.setTimeInMillis(start.getTimeInMillis());
                    end.add(Calendar.MONTH, 1);
                    break;
                }
            default: // MES e demais: mês corrente
                start.set(Calendar.DAY_OF_MONTH, 1);
                end.setTimeInMillis(start.getTimeInMillis());
                end.add(Calendar.MONTH, 1);
                break;
        }
        return new long[]{start.getTimeInMillis(), end.getTimeInMillis()};
    }

    public static String periodLabel(PeriodKind period, int periodMonth) {
        if (period == null) period = PeriodKind.MES;
        switch (period) {
            case HOJE: return "hoje";
            case ONTEM: return "ontem";
            case SEMANA: return "nesta semana";
            case SEMANA_PASSADA: return "na semana passada";
            case SEMANA_RETRASADA: return "na semana retrasada";
            case DIAS_7: return "nos últimos 7 dias";
            case DIAS_15: return "nos últimos 15 dias";
            case DIAS_30: return "nos últimos 30 dias";
            case DIAS_60: return "nos últimos 60 dias";
            case DIAS_90: return "nos últimos 90 dias";
            case DIAS_365: return "nos últimos 365 dias";
            case ANO: return "neste ano";
            case ANO_PASSADO: return "no ano passado";
            case MES_PASSADO: return "no mês passado";
            case MES_RETRASADO: return "no mês retrasado";
            case MES_NOMEADO:
                if (periodMonth >= 1 && periodMonth <= 12) {
                    String[] names = {"janeiro", "fevereiro", "março",
                        "abril", "maio", "junho", "julho", "agosto",
                        "setembro", "outubro", "novembro", "dezembro"};
                    return "em " + names[periodMonth - 1];
                }
                return "neste mês";
            default:
                return "neste mês";
        }
    }

    /**
     * Resolve ano/mês de uma data explícita parcial contra o relógio
     * injetado, sem inventar dia: devolve {ano, mês} ou null quando a
     * data resolvida não existe (29/02 em ano não bissexto, 31/04...).
     * "dia 28" falado no dia 5, sem mês, é o mês anterior (verbo no
     * passado não lança no futuro); "5 de dezembro" em janeiro é o
     * dezembro passado.
     */
    public static int[] resolveYearMonth(int day, int month, int year,
            long nowMs) {
        Calendar now = cal(nowMs);
        int y = year > 0 ? year : now.get(Calendar.YEAR);
        int m = month >= 1 && month <= 12 ? month
                : now.get(Calendar.MONTH) + 1;
        if (month == 0 && year == 0
                && day > now.get(Calendar.DAY_OF_MONTH)) {
            m--;
            if (m < 1) { m = 12; y--; }
        }
        if (month > 0 && year == 0 && m > now.get(Calendar.MONTH) + 1) {
            y--;
        }
        if (!isValidDate(y, m, day)) return null;
        return new int[]{y, m};
    }

    /**
     * Timestamp de uma ação informal contra o relógio injetado.
     * Data explícita manda; depois deslocamento de dia; período
     * grosso passado sem dia NÃO vira hoje: devolve {@link #INVALID}
     * para a camada de confirmação pedir o dia.
     */
    public static long actionTimestamp(InformalFinance.Action a, long nowMs) {
        if (a.explicitDay > 0) {
            int[] ym = resolveYearMonth(a.explicitDay, a.explicitMonth,
                    a.explicitYear, nowMs);
            if (ym == null) return INVALID;
            Calendar c = cal(nowMs);
            c.set(Calendar.YEAR, ym[0]);
            c.set(Calendar.MONTH, ym[1] - 1); // dezembro: 12 -> 11
            c.set(Calendar.DAY_OF_MONTH, a.explicitDay);
            c.set(Calendar.HOUR_OF_DAY, 12);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        }
        if (a.hasDayOffset) {
            Calendar c = cal(nowMs);
            c.add(Calendar.DAY_OF_MONTH, a.dayOffset);
            return c.getTimeInMillis();
        }
        if (a.period == PeriodKind.ONTEM) return addDays(nowMs, -1);
        if (a.dateImprecise) return INVALID;
        return nowMs;
    }
}
