package br.com.fernandothedev.exemplo;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * Check-in do assistente: notificação local consentida, no fim da tarde,
 * sobre planos/caixinhas/vencimentos. Toque abre o chat com a conversa
 * retomada. Sem internet, tudo lido das preferências do aparelho.
 */
public class CheckinReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences prefs = context.getSharedPreferences("meu_bolso", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("reminders_on", false)) return;
        String text = buildText(prefs);
        if (text != null && !text.isEmpty()) {
            postNotification(context, text);
        }
        scheduleNext(context, prefs);
    }

    static String money(long cents) {
        return Money.format(cents);
    }

    static String buildText(SharedPreferences prefs) {
        try {
            long now = System.currentTimeMillis();
            // plano com data próxima ou parado há dias
            JSONArray mems = new JSONArray(prefs.getString("assistant_memories", "[]"));
            JSONArray boxes = new JSONArray(prefs.getString("boxes", "[]"));
            JSONArray txs = new JSONArray(prefs.getString("txs", "[]"));
            for (int i = 0; i < mems.length(); i++) {
                JSONObject mi = mems.getJSONObject(i);
                MemoryState state = MemoryState.fromKey(
                        mi.optString("state", "planejando"));
                if (state == MemoryState.ARCHIVED
                        || state == MemoryState.DONE) continue;
                long date = mi.optLong("date", 0);
                long last = mi.optLong("last", 0);
                boolean near = date > now && date - now < 60L * 24 * 3600 * 1000;
                boolean stale = now - last > 7L * 24 * 3600 * 1000;
                if (!near && !stale) continue;
                String title = mi.optString("title", "seu plano");
                StringBuilder sb = new StringBuilder();
                sb.append("E aí, como tá o planejamento de ").append(title).append("? ");
                if (date > 0) {
                    long months = Math.max(1, Math.round((date - now) / (30.0 * 24 * 3600 * 1000)));
                    sb.append("Faltam cerca de ").append(months)
                            .append(months == 1 ? " mês. " : " meses. ");
                }
                String boxId = mi.optString("box", "");
                if (!boxId.isEmpty()) {
                    for (int j = 0; j < boxes.length(); j++) {
                        JSONObject b = boxes.getJSONObject(j);
                        if (boxId.equals(b.optString("id"))) {
                            long target = b.optLong("target", 0);
                            long saved = 0;
                            for (int k = 0; k < txs.length(); k++) {
                                JSONObject t = txs.getJSONObject(k);
                                if (TxKind.fromKey(t.optString("kind")) == TxKind.BOX
                                        && boxId.equals(t.optString("ref"))) {
                                    saved += t.optBoolean("in") ? -t.optLong("cents") : t.optLong("cents");
                                }
                            }
                            int pct = target > 0 ? (int) Math.min(100, saved * 100 / target) : 0;
                            sb.append("A caixinha tá em ").append(pct).append("% (")
                                    .append(money(saved)).append(" de ").append(money(target)).append(").");
                        }
                    }
                } else if (mi.optLong("budget", 0) > 0) {
                    sb.append("Ainda não criamos a caixinha de ")
                            .append(money(mi.optLong("budget"))).append(".");
                }
                return sb.toString();
            }
            // custo fixo vencendo em até 3 dias e pendente
            JSONArray fixed = new JSONArray(prefs.getString("fixed_costs", "[]"));
            Calendar cal = Calendar.getInstance();
            int monthKey = MonthKeys.encode(cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1); // dezembro = 12
            String monthKeyJson = MonthKeys.keyString(monthKey);
            for (int i = 0; i < fixed.length(); i++) {
                JSONObject fc = fixed.getJSONObject(i);
                JSONObject paid = fc.optJSONObject("paid");
                boolean isPaid = paid != null && paid.has(monthKeyJson);
                int diff = fc.optInt("day", 10) - cal.get(Calendar.DAY_OF_MONTH);
                if (!isPaid && diff >= 0 && diff <= 3) {
                    return "Passando pra avisar: " + fc.optString("name") + " ("
                            + money(fc.optLong("cents")) + ") vence "
                            + (diff == 0 ? "hoje" : diff == 1 ? "amanhã" : "em " + diff + " dias")
                            + " e ainda tá pendente.";
                }
            }
            String snapshot = prefs.getString("reminder_snapshot", "");
            return snapshot == null || snapshot.isEmpty() ? null : snapshot;
        } catch (Exception e) {
            return null;
        }
    }

    static void postNotification(Context context, String text) {
        NotificationManager nm = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        String channelId = "bolso_checkin";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    channelId, "Lembretes do Bibo", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Check-ins sobre planos, caixinhas e vencimentos");
            nm.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        open.putExtra("open_assistant", true);
        open.putExtra("checkin_text", text);
        PendingIntent pi = PendingIntent.getActivity(context, 7002, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int icon = context.getResources().getIdentifier(
                "ic_launcher", "mipmap", context.getPackageName());
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, channelId)
                : new Notification.Builder(context);
        Notification n = builder
                .setSmallIcon(icon != 0 ? icon : android.R.drawable.ic_dialog_info)
                .setContentTitle("Bibo, do bolso.")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(7003, n);
        } catch (SecurityException ignored) {
            // sem permissão de notificação: check-in aparece dentro do app
        }
    }

    static void scheduleNext(Context context, SharedPreferences prefs) {
        try {
            if (!prefs.getBoolean("reminders_on", false)) return;
            ReminderFreq freq = ReminderFreq.fromKey(
                    prefs.getString("reminder_freq", "2x"));
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 18);
            cal.set(Calendar.MINUTE, 30);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            cal.add(Calendar.DAY_OF_MONTH, 1);
            if (freq == ReminderFreq.WEEKLY) {
                while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.THURSDAY) cal.add(Calendar.DAY_OF_MONTH, 1);
            } else if (freq == ReminderFreq.TWICE_WEEK) {
                while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY
                        && cal.get(Calendar.DAY_OF_WEEK) != Calendar.THURSDAY) {
                    cal.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            Intent intent = new Intent(context, CheckinReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(context, 7001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        } catch (Exception ignored) {
        }
    }
}
