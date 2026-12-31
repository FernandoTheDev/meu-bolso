package br.com.fernandothedev.exemplo;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * Sons do Bibo (1.4.0), sintetizados no próprio app: nenhum arquivo de
 * áudio, nenhuma licença de terceiros, poucos KB de código.
 *
 * Entrada tem cascata de moedas, gasto tem descida suave, toque no Bibo
 * faz um pop curto que varia, comemoração tem sininho e choro tem
 * descida triste. Volume discreto por construção (amplitude baixa),
 * respeita o modo silencioso/vibrar do aparelho e a configuração
 * "Sons do Bibo" no Perfil. Nada de som surpresa alto: se o aparelho
 * estiver no silencioso, o Bibo fica quieto.
 */
final class BiboSounds {
    static final int COIN = 1;      // entrada de dinheiro
    static final int SPEND = 2;     // gasto/saída
    static final int TAP = 3;       // toque no Bibo
    static final int CELEBRATE = 4; // meta/caixinha/sincronização boa
    static final int SAD = 5;       // choro/erro
    static final int DIZZY = 6;     // scroll rápido

    private static final int SAMPLE_RATE = 22050;
    private static int tapCount = 0;

    private BiboSounds() { }

    static boolean enabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean("bibo_sound", true);
    }

    /** Toca o som pedido, se configuração e modo do aparelho permitirem. */
    static void play(final Context ctx, final SharedPreferences prefs,
                     final int kind) {
        if (ctx == null || !enabled(prefs)) return;
        try {
            AudioManager am = (AudioManager)
                    ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null
                    && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
                return; // silencioso ou vibrar: Bibo quieto
            }
        } catch (Exception ignored) {
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                try {
                    short[] pcm = render(kind);
                    AudioTrack track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setSampleRate(SAMPLE_RATE)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build())
                            .setBufferSizeInBytes(pcm.length * 2)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();
                    track.write(pcm, 0, pcm.length);
                    track.play();
                    Thread.sleep(pcm.length * 1000L / SAMPLE_RATE + 60);
                    track.release();
                } catch (Exception ignored) {
                    // Som é enfeite: falhar aqui nunca quebra o app.
                }
            }
        }, "bibo-sound").start();
    }

    /** Gera o PCM de cada som: senos com envelope, sem estalo. */
    static short[] render(int kind) {
        switch (kind) {
            case COIN: {
                // Cascata de moedas: notas agudas subindo com tilintar.
                double[] notes = {1568, 2093, 2637, 3136, 2637, 3520};
                return melody(notes, 0.075, 0.16, 0.30);
            }
            case SPEND: {
                double[] notes = {660, 520, 392};
                return melody(notes, 0.11, 0.20, 0.22);
            }
            case TAP: {
                // Pop curto, sobe um tom a cada toque em sequência.
                tapCount = (tapCount + 1) % 5;
                double base = 520 + tapCount * 70;
                return melody(new double[]{base, base * 1.5}, 0.055, 0.10, 0.20);
            }
            case CELEBRATE: {
                double[] notes = {1047, 1319, 1568, 2093};
                return melody(notes, 0.10, 0.28, 0.26);
            }
            case SAD: {
                double[] notes = {523, 466, 415, 349};
                return melody(notes, 0.14, 0.26, 0.20);
            }
            case DIZZY: {
                // Ondinha de tontura: frequência oscilando.
                int n = (int) (SAMPLE_RATE * 0.45);
                short[] out = new short[n];
                double phase = 0;
                for (int i = 0; i < n; i++) {
                    double t = i / (double) SAMPLE_RATE;
                    double freq = 700 + 320 * Math.sin(t * Math.PI * 7);
                    phase += 2 * Math.PI * freq / SAMPLE_RATE;
                    double env = Math.sin(Math.PI * i / n);
                    out[i] = (short) (Math.sin(phase) * env * 0.16 * 32767);
                }
                return out;
            }
            default:
                return new short[0];
        }
    }

    /**
     * Melodia simples: cada nota entra com ataque curto e decai, com um
     * harmônico leve para não soar seno puro de laboratório.
     */
    private static short[] melody(double[] notes, double stepSec,
                                  double tailSec, double volume) {
        int total = (int) (SAMPLE_RATE
                * (stepSec * notes.length + tailSec));
        short[] out = new short[total];
        for (int n = 0; n < notes.length; n++) {
            int start = (int) (n * stepSec * SAMPLE_RATE);
            int len = total - start;
            for (int i = 0; i < len; i++) {
                double t = i / (double) SAMPLE_RATE;
                double attack = Math.min(1.0, t / 0.008);
                double decay = Math.exp(-t * 9.0);
                double v = Math.sin(2 * Math.PI * notes[n] * t) * 0.82
                        + Math.sin(2 * Math.PI * notes[n] * 2 * t) * 0.18;
                double sample = v * attack * decay * volume;
                int idx = start + i;
                int mixed = out[idx] + (int) (sample * 32767);
                out[idx] = (short) Math.max(-32767, Math.min(32767, mixed));
            }
        }
        return out;
    }
}
