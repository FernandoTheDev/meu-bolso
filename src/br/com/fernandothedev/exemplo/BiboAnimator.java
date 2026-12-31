package br.com.fernandothedev.exemplo;

import java.util.Random;

/**
 * Cérebro de animação do Bibo (1.4.0): máquina de estados com mistura
 * contínua de pose, sem Android, para poder testar na JVM.
 *
 * A ideia que o Fernando pediu: nada de corte brusco. Cada estado
 * (ocioso vivo, toque, comemoração, pensando, sonolento, preocupado,
 * óculos) produz uma pose-alvo a cada quadro, e a pose atual caminha
 * até ela com amortecimento exponencial. Interromper uma animação no
 * meio não salta: a próxima parte da pose em que ele já está. Quando a
 * reação acaba, ele volta sozinho ao ocioso vivo — balanço suave de um
 * lado para o outro, respiração, piscar com intervalo variado e olhar
 * que vagueia de leve — nunca congelado estático.
 *
 * Toque repetido varia a reação (pulo, patinha acenando, girinho,
 * surpresa) sem repetir a mesma em sequência. A moedinha da orelha tem
 * molinha própria e balança com atraso, como objeto pendurado.
 */
public final class BiboAnimator {

    // Estados. Os oito primeiros espelham as expressões históricas do
    // MascotView para as chamadas existentes continuarem valendo.
    public static final int IDLE = 0;
    public static final int HAPPY = 1;
    public static final int SURPRISED = 2;
    public static final int SLEEPY = 3;
    public static final int CELEBRATE = 4;
    public static final int WORRIED = 5;
    public static final int THINKING = 6;
    public static final int SUNGLASSES = 7;
    public static final int TAP_JUMP = 8;
    public static final int TAP_WAVE = 9;
    public static final int TAP_SPIN = 10;
    public static final int LISTENING = 11;
    public static final int MONEY = 12;      // entrada: olho cifrão, chuva de moedas
    public static final int CRY = 13;        // gasto: choro
    public static final int DIZZY_DOWN = 14; // scroll rápido para baixo
    public static final int DIZZY_UP = 15;   // scroll rápido para cima

    /** Reações de toque em rodízio: nunca a mesma duas vezes seguidas. */
    private static final int[] TAP_REACTIONS = {
            TAP_JUMP, TAP_WAVE, TAP_SPIN, SURPRISED, CELEBRATE
    };

    /** Depois disso sem interação, o ocioso vira sonolento. */
    static final long SLEEP_AFTER_MS = 45000L;

    /**
     * Pose contínua do Bibo. Tudo normalizado: a view multiplica pelo
     * tamanho. Campos de expressão vão de 0 (ausente) a 1 (cheio) e são
     * misturados no desenho, então feliz virando preocupado passa por
     * todos os meios-termos em vez de trocar de desenho num quadro.
     */
    public static final class Pose {
        public float sway;        // balanço lateral (-1..1)
        public float bob;         // sobe/desce (-1..1, negativo = sobe)
        public float tiltDeg;     // inclinação da cabeça
        public float squashX = 1f;
        public float squashY = 1f;
        public float spinDeg;     // girinho do toque (0..360)
        public float eyeOpen = 1f;
        public float happyEyes;   // olhinho em arco ^ ^
        public float closedEyes;  // olho fechado de sono
        public float browLift;    // sobrancelhas levantadas
        public float browWorry;   // pontas internas sobem
        public float browThink;   // uma sobe, outra não
        public float mouthSmile;  // bocão aberto de alegria
        public float mouthOpen;   // boquinha de surpresa
        public float mouthWorried;
        public float mouthSmallO; // boquinha de sono
        public float pawAmount;   // patinhas flutuantes aparecem
        public float pawWave;     // fase do aceno (-1..1)
        public float pawMode;     // 0 comemorar, 1 queixo, 2 bochechas
        public float sparkle;
        public float sweat;
        public float zzz;
        public float thinkDots;
        public float sunglasses;
        public float coinLift;    // moedinha sobe com a molinha
        public float earWiggle;
        public float lookX;
        public float lookY;
        public float moneyEyes;   // olhos viram cifrão
        public float moneyRain;   // moedas caindo ao redor
        public float tears;       // lágrimas escorrendo
        public float dizzy;       // estrelinhas girando na cabeça

        void copyFrom(Pose o) {
            sway = o.sway; bob = o.bob; tiltDeg = o.tiltDeg;
            squashX = o.squashX; squashY = o.squashY; spinDeg = o.spinDeg;
            eyeOpen = o.eyeOpen; happyEyes = o.happyEyes;
            closedEyes = o.closedEyes; browLift = o.browLift;
            browWorry = o.browWorry; browThink = o.browThink;
            mouthSmile = o.mouthSmile; mouthOpen = o.mouthOpen;
            mouthWorried = o.mouthWorried; mouthSmallO = o.mouthSmallO;
            pawAmount = o.pawAmount; pawWave = o.pawWave; pawMode = o.pawMode;
            sparkle = o.sparkle; sweat = o.sweat; zzz = o.zzz;
            thinkDots = o.thinkDots; sunglasses = o.sunglasses;
            coinLift = o.coinLift; earWiggle = o.earWiggle;
            lookX = o.lookX; lookY = o.lookY;
            moneyEyes = o.moneyEyes; moneyRain = o.moneyRain;
            tears = o.tears; dizzy = o.dizzy;
        }

        /** Maior salto entre duas poses, para o teste de continuidade. */
        public float maxDelta(Pose o) {
            float m = 0f;
            m = Math.max(m, Math.abs(sway - o.sway));
            m = Math.max(m, Math.abs(bob - o.bob));
            m = Math.max(m, Math.abs(tiltDeg - o.tiltDeg) / 10f);
            m = Math.max(m, Math.abs(squashX - o.squashX));
            m = Math.max(m, Math.abs(squashY - o.squashY));
            m = Math.max(m, Math.abs(eyeOpen - o.eyeOpen));
            m = Math.max(m, Math.abs(happyEyes - o.happyEyes));
            m = Math.max(m, Math.abs(closedEyes - o.closedEyes));
            m = Math.max(m, Math.abs(mouthSmile - o.mouthSmile));
            m = Math.max(m, Math.abs(mouthOpen - o.mouthOpen));
            m = Math.max(m, Math.abs(pawAmount - o.pawAmount));
            m = Math.max(m, Math.abs(sunglasses - o.sunglasses));
            m = Math.max(m, Math.abs(lookX - o.lookX));
            m = Math.max(m, Math.abs(lookY - o.lookY));
            m = Math.max(m, Math.abs(moneyEyes - o.moneyEyes));
            m = Math.max(m, Math.abs(tears - o.tears));
            m = Math.max(m, Math.abs(dizzy - o.dizzy));
            return m;
        }
    }

    private final Random random;
    private final Pose current = new Pose();
    private final Pose target = new Pose();

    private int baseState = IDLE;
    private int activeState = IDLE;
    private long activeStartAt = 0;
    private long activeUntil = 0;
    private long lastUpdateAt = -1;
    private long lastInteractionAt;
    private int tapIndex = -1;
    private boolean listening = false;
    private boolean reducedMotion = false;

    // Piscar e olhar que vagueia, com relógio próprio.
    private long nextBlinkAt;
    private long blinkStartAt = -1;
    private boolean doubleBlink = false;
    private long nextWanderAt = 0;
    private float wanderX = 0f, wanderY = 0f;
    private float externalLookX = 0f, externalLookY = 0f;
    private long externalLookUntil = 0;

    // Molinha da moedinha: posição e velocidade próprias.
    private float coinPos = 0f, coinVel = 0f;

    public BiboAnimator(long nowMs) {
        this(nowMs, new Random());
    }

    BiboAnimator(long nowMs, Random random) {
        this.random = random;
        this.lastInteractionAt = nowMs;
        this.nextBlinkAt = nowMs + 1200 + random.nextInt(1800);
    }

    public void setReducedMotion(boolean reduced) {
        reducedMotion = reduced;
    }

    /** Estado de repouso (ex.: sonolento no PIN, neutro na home). */
    public void setBaseState(int state, long nowMs) {
        baseState = state;
        if (activeUntil == 0) activeState = state;
        lastInteractionAt = nowMs;
    }

    /**
     * Reação temporária. Se outra estiver no meio, esta assume a partir
     * da pose atual — a mistura cuida de não haver salto.
     */
    public void react(int state, long durationMs, long nowMs) {
        activeState = state;
        activeStartAt = nowMs;
        activeUntil = nowMs + Math.max(1L, durationMs);
        lastInteractionAt = nowMs;
    }

    /**
     * Toque no Bibo: próxima reação do rodízio, sempre diferente da
     * anterior, mesmo se o toque anterior ainda estiver animando.
     * Devolve o estado escolhido.
     */
    public int tap(long nowMs) {
        tapIndex = (tapIndex + 1) % TAP_REACTIONS.length;
        int state = TAP_REACTIONS[tapIndex];
        long duration = state == TAP_SPIN ? 950L
                : state == TAP_WAVE ? 1500L
                : state == CELEBRATE ? 1600L : 1100L;
        react(state, duration, nowMs);
        return state;
    }

    /** Ouvindo o usuário digitar/falar: atenção suave, sem reação dura. */
    public void setListening(boolean on, long nowMs) {
        listening = on;
        if (on) lastInteractionAt = nowMs;
    }

    /** Olhar dirigido (toque, rolagem): vence o vagueio por um tempo. */
    public void lookAt(float nx, float ny, long nowMs) {
        externalLookX = clamp(nx, -1f, 1f);
        externalLookY = clamp(ny, -1f, 1f);
        externalLookUntil = nowMs + 1600L;
        lastInteractionAt = nowMs;
    }

    public int activeState() { return activeState; }

    public Pose pose() { return current; }

    /**
     * Avança a animação até nowMs e devolve a pose misturada. Chamar a
     * cada quadro; dt é limitado para pausa longa (app em fundo) não
     * virar salto na volta.
     */
    public Pose update(long nowMs) {
        float dtMs = lastUpdateAt < 0 ? 16f
                : clamp(nowMs - lastUpdateAt, 0f, 50f);
        lastUpdateAt = nowMs;

        if (activeUntil > 0 && nowMs >= activeUntil) {
            activeUntil = 0;
            activeState = baseState;
            activeStartAt = nowMs;
        }
        int state = activeState;
        if (activeUntil == 0 && listening) state = LISTENING;
        if (activeUntil == 0 && !listening && baseState == IDLE
                && nowMs - lastInteractionAt > SLEEP_AFTER_MS) {
            state = SLEEPY;
        }

        computeTarget(state, nowMs);
        blendTowardTarget(dtMs);
        updateCoin(dtMs / 1000f);
        current.coinLift = coinPos;
        return current;
    }

    // ---------- pose-alvo de cada estado ----------

    private void computeTarget(int state, long now) {
        Pose t = target;
        float amp = reducedMotion ? 0.3f : 1f;
        double time = now / 1000.0;

        // Base viva, presente em todos os estados: respiração, balanço
        // lateral lento e piscar. É o que impede o Bibo de congelar.
        t.sway = 0.45f * amp * (float) Math.sin(time * 1.9);
        t.bob = 0.16f * amp * (float) Math.sin(time * 2.4 + 0.7);
        t.tiltDeg = 2.2f * amp * (float) Math.sin(time * 1.9 + 0.4);
        t.squashX = 1f - 0.008f * amp * (float) Math.sin(time * 2.4);
        t.squashY = 1f + 0.014f * amp * (float) Math.sin(time * 2.4);
        t.spinDeg = 0f;
        t.eyeOpen = blinkFactor(now);
        t.happyEyes = 0f; t.closedEyes = 0f;
        t.browLift = 0f; t.browWorry = 0f; t.browThink = 0f;
        t.mouthSmile = 0f; t.mouthOpen = 0f;
        t.mouthWorried = 0f; t.mouthSmallO = 0f;
        t.pawAmount = 0f; t.pawWave = 0f; t.pawMode = 0f;
        t.sparkle = 0f; t.sweat = 0f; t.zzz = 0f; t.thinkDots = 0f;
        t.sunglasses = 0f; t.earWiggle = 0f;
        t.moneyEyes = 0f; t.moneyRain = 0f; t.tears = 0f; t.dizzy = 0f;

        // Olhar: dirigido vence; senão vagueia de leve no ocioso.
        if (now < externalLookUntil) {
            t.lookX = externalLookX;
            t.lookY = externalLookY;
        } else {
            if (now >= nextWanderAt) {
                nextWanderAt = now + 2400 + random.nextInt(2600);
                wanderX = (random.nextFloat() * 2f - 1f) * 0.45f;
                wanderY = (random.nextFloat() * 2f - 1f) * 0.30f;
            }
            t.lookX = wanderX * amp;
            t.lookY = wanderY * amp;
        }

        // Envelope da reação: entra e sai suave, zero nas pontas.
        float env = 1f;
        float progress = 0f;
        if (activeUntil > activeStartAt && state == activeState
                && activeUntil > 0) {
            progress = clamp((now - activeStartAt)
                    / (float) (activeUntil - activeStartAt), 0f, 1f);
            env = (float) Math.sin(progress * Math.PI);
            env = env * env * (3f - 2f * env); // smoothstep do envelope
        }

        switch (state) {
            case HAPPY:
                t.happyEyes = 1f;
                t.mouthSmile = 0.8f;
                t.browLift = 0.5f;
                t.bob -= 0.18f * amp * env;
                t.earWiggle = 0.5f * amp * (float) Math.sin(time * 9.0);
                break;
            case CELEBRATE:
                t.happyEyes = 1f;
                t.mouthSmile = 1f;
                t.browLift = 0.9f;
                t.bob -= 0.55f * amp * Math.abs((float) Math.sin(time * 7.5));
                t.tiltDeg += 3.5f * amp * (float) Math.sin(time * 7.5);
                t.squashY += 0.05f * amp * (float) Math.sin(time * 15.0);
                t.squashX -= 0.03f * amp * (float) Math.sin(time * 15.0);
                t.pawAmount = 1f;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 10.0);
                t.sparkle = 1f;
                t.earWiggle = 1f * amp * (float) Math.sin(time * 11.0);
                break;
            case TAP_JUMP: {
                float jump = (float) Math.sin(progress * Math.PI);
                t.bob -= 1.0f * amp * jump;
                // Agacha antes de subir e estica no ar, volta elástico.
                float stretch = (float) Math.sin(progress * Math.PI * 2.0);
                t.squashY += 0.10f * amp * stretch;
                t.squashX -= 0.06f * amp * stretch;
                t.happyEyes = env;
                t.mouthSmile = 0.9f * env;
                t.browLift = 0.7f * env;
                t.pawAmount = 0.8f * env;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 12.0);
                break;
            }
            case TAP_WAVE:
                t.happyEyes = env;
                t.mouthSmile = 0.85f * env;
                t.browLift = 0.6f * env;
                t.tiltDeg += 5f * amp * env;
                t.sway += 0.35f * amp * env;
                t.pawAmount = env;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 13.0) * env;
                t.earWiggle = 0.7f * amp * env * (float) Math.sin(time * 10.0);
                break;
            case TAP_SPIN: {
                // Girinho: a view usa cos(spin) como escala horizontal,
                // então 0..360 vira frente-lado-costas-lado-frente.
                float eased = progress * progress * (3f - 2f * progress);
                t.spinDeg = reducedMotion ? 0f : 360f * eased;
                t.bob -= 0.45f * amp * env;
                t.happyEyes = env;
                t.mouthSmile = 0.9f * env;
                t.browLift = 0.8f * env;
                t.pawAmount = 0.7f * env;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 11.0);
                t.sparkle = 0.7f * env;
                break;
            }
            case SURPRISED:
                t.eyeOpen = Math.min(1.25f, t.eyeOpen * 1.25f);
                t.browLift = 1f * Math.max(env, 0.6f);
                t.mouthOpen = Math.max(env, 0.7f);
                t.bob -= 0.30f * amp * env;
                t.squashY += 0.04f * amp * env;
                t.squashX -= 0.03f * amp * env;
                t.pawAmount = 0.6f * env;
                t.pawMode = 2f;
                break;
            case WORRIED:
                t.browWorry = 1f;
                t.mouthWorried = 1f;
                t.lookY = 0.35f;
                t.tiltDeg += 2f * amp * (float) Math.sin(time * 3.2);
                t.sway *= 0.4f;
                t.pawAmount = 0.9f;
                t.pawMode = 2f;
                t.sweat = 1f;
                break;
            case THINKING:
                t.browThink = 1f;
                t.tiltDeg += 4.5f * amp;
                t.lookX = 0.55f;
                t.lookY = -0.45f;
                t.sway *= 0.35f;
                t.pawAmount = 0.85f;
                t.pawMode = 1f;
                t.thinkDots = 1f;
                break;
            case LISTENING:
                // Atenção: olha para quem digita, orelha mexendo de leve.
                t.lookX = 0.15f * (float) Math.sin(time * 1.4);
                t.lookY = 0.30f;
                t.tiltDeg += 2.5f * amp;
                t.browLift = 0.25f;
                t.mouthSmile = 0.25f;
                t.earWiggle = 0.35f * amp * (float) Math.sin(time * 5.0);
                break;
            case SLEEPY:
                t.closedEyes = 1f;
                t.eyeOpen = 0.05f;
                t.mouthSmallO = 0.9f;
                t.sway = 0.30f * amp * (float) Math.sin(time * 1.1);
                t.bob = 0.10f * amp * (float) Math.sin(time * 1.5 + 0.7);
                t.tiltDeg = 3.5f * amp * (float) Math.sin(time * 1.1 + 0.4);
                t.zzz = 1f;
                t.lookX = 0f; t.lookY = 0.2f;
                break;
            case SUNGLASSES:
                t.sunglasses = 1f;
                t.mouthSmile = 0.45f;
                t.tiltDeg += 2f * amp;
                t.sway = 0.55f * amp * (float) Math.sin(time * 2.6);
                t.bob -= 0.12f * amp * Math.abs((float) Math.sin(time * 5.2));
                t.earWiggle = 0.4f * amp * (float) Math.sin(time * 8.0);
                break;
            case MONEY: {
                float e = Math.max(env, 0.75f);
                t.moneyEyes = e;
                t.moneyRain = e;
                t.mouthSmile = 0.95f * e;
                t.browLift = 0.9f * e;
                t.bob -= 0.65f * amp * Math.abs((float) Math.sin(time * 8.5));
                t.tiltDeg += 3f * amp * (float) Math.sin(time * 8.5);
                t.pawAmount = e;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 12.0);
                t.sparkle = e;
                t.earWiggle = 1f * amp * (float) Math.sin(time * 12.0);
                break;
            }
            case CRY: {
                float e = Math.max(env, 0.8f);
                t.tears = e;
                t.browWorry = e;
                t.mouthWorried = e;
                t.closedEyes = 0.55f * e;
                t.eyeOpen = Math.min(t.eyeOpen, 0.45f);
                t.lookY = 0.4f;
                t.bob += 0.22f * amp * e
                        + 0.10f * amp * (float) Math.sin(time * 9.0) * e;
                t.tiltDeg += 2.5f * amp * (float) Math.sin(time * 4.5);
                t.sway *= 0.3f;
                t.pawAmount = 0.8f * e;
                t.pawMode = 2f;
                break;
            }
            case DIZZY_DOWN: {
                // Scroll rápido para baixo: ele é jogado para baixo,
                // pula de volta para cima tonto, estrelinhas girando.
                float throwDown = (float) Math.sin(
                        Math.min(1f, progress * 1.6f) * Math.PI * 0.5);
                float jumpBack = progress > 0.35f
                        ? (float) Math.sin((progress - 0.35f) / 0.65f * Math.PI)
                        : 0f;
                t.bob += 0.9f * amp * throwDown * (1f - jumpBack)
                        - 0.85f * amp * jumpBack;
                t.squashY -= 0.10f * amp * throwDown * (1f - jumpBack);
                t.squashX += 0.07f * amp * throwDown * (1f - jumpBack);
                t.dizzy = Math.max(env, 0.7f);
                t.mouthOpen = 0.8f * Math.max(env, 0.6f);
                t.browLift = 0.8f;
                t.tiltDeg += 9f * amp * (float) Math.sin(time * 10.0) * env;
                t.lookX = 0.6f * (float) Math.sin(time * 9.0);
                t.lookY = 0.5f * (float) Math.cos(time * 9.0);
                t.pawAmount = env;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 14.0);
                break;
            }
            case DIZZY_UP: {
                // Scroll rápido para cima: ele cai, quica e fica tonto.
                float fall = (float) Math.sin(progress * Math.PI);
                t.bob += 1.05f * amp * fall;
                float bounce = progress > 0.45f
                        ? (float) Math.sin((progress - 0.45f) / 0.55f
                                * Math.PI * 2.0) * (1f - progress)
                        : 0f;
                t.bob -= 0.5f * amp * Math.abs(bounce);
                t.squashY -= 0.12f * amp * fall;
                t.squashX += 0.09f * amp * fall;
                t.dizzy = Math.max(env, 0.7f);
                t.mouthOpen = 0.8f * Math.max(env, 0.6f);
                t.browLift = 0.8f;
                t.tiltDeg -= 9f * amp * (float) Math.sin(time * 10.0) * env;
                t.lookX = -0.6f * (float) Math.sin(time * 9.0);
                t.lookY = -0.5f * (float) Math.cos(time * 9.0);
                t.pawAmount = env;
                t.pawMode = 0f;
                t.pawWave = (float) Math.sin(time * 14.0);
                break;
            }
            case IDLE:
            default:
                break;
        }
    }

    /** Piscar natural: fecha e abre em ~180ms, intervalo variado. */
    private float blinkFactor(long now) {
        if (blinkStartAt < 0 && now >= nextBlinkAt) {
            blinkStartAt = now;
            doubleBlink = random.nextInt(6) == 0;
        }
        if (blinkStartAt >= 0) {
            float p = (now - blinkStartAt) / 180f;
            if (p >= 1f) {
                blinkStartAt = -1;
                nextBlinkAt = doubleBlink
                        ? now + 260L
                        : now + 2200L + random.nextInt(2800);
                doubleBlink = false;
                return 1f;
            }
            return Math.max(0.06f, Math.abs(p * 2f - 1f));
        }
        return 1f;
    }

    /**
     * Mistura exponencial da pose atual para o alvo. Constante de tempo
     * curta o bastante para responder, longa o bastante para nenhum
     * quadro saltar: a 60fps o maior passo fica bem abaixo de 0,25.
     */
    private void blendTowardTarget(float dtMs) {
        if (dtMs <= 0f) return;
        float body = 1f - (float) Math.exp(-dtMs / 85.0);
        float face = 1f - (float) Math.exp(-dtMs / 110.0);
        Pose c = current, t = target;
        c.sway = mix(c.sway, t.sway, body);
        c.bob = mix(c.bob, t.bob, body);
        c.tiltDeg = mix(c.tiltDeg, t.tiltDeg, body);
        c.squashX = mix(c.squashX, t.squashX, body);
        c.squashY = mix(c.squashY, t.squashY, body);
        // Giro não mistura para trás: segue o alvo de perto, sem salto,
        // e ao terminar volta a 0 sem girar ao contrário.
        if (t.spinDeg == 0f && c.spinDeg > 350f) c.spinDeg = 0f;
        else c.spinDeg = mix(c.spinDeg, t.spinDeg,
                1f - (float) Math.exp(-dtMs / 45.0));
        // Pálpebra responde rápido: piscar com a mistura lenta do resto
        // do rosto viraria só um tremor, sem fechar o olho.
        c.eyeOpen = mix(c.eyeOpen, t.eyeOpen,
                1f - (float) Math.exp(-dtMs / 32.0));
        c.happyEyes = mix(c.happyEyes, t.happyEyes, face);
        c.closedEyes = mix(c.closedEyes, t.closedEyes, face);
        c.browLift = mix(c.browLift, t.browLift, face);
        c.browWorry = mix(c.browWorry, t.browWorry, face);
        c.browThink = mix(c.browThink, t.browThink, face);
        c.mouthSmile = mix(c.mouthSmile, t.mouthSmile, face);
        c.mouthOpen = mix(c.mouthOpen, t.mouthOpen, face);
        c.mouthWorried = mix(c.mouthWorried, t.mouthWorried, face);
        c.mouthSmallO = mix(c.mouthSmallO, t.mouthSmallO, face);
        c.pawAmount = mix(c.pawAmount, t.pawAmount, body);
        c.pawWave = t.pawWave;
        // Modo da patinha também mistura: a posição desliza entre
        // comemorar, queixo e bochechas em vez de teleportar.
        if (t.pawAmount > 0.05f) c.pawMode = mix(c.pawMode, t.pawMode, body);
        c.sparkle = mix(c.sparkle, t.sparkle, face);
        c.sweat = mix(c.sweat, t.sweat, face);
        c.zzz = mix(c.zzz, t.zzz, face);
        c.thinkDots = mix(c.thinkDots, t.thinkDots, face);
        c.sunglasses = mix(c.sunglasses, t.sunglasses, face);
        c.earWiggle = mix(c.earWiggle, t.earWiggle, body);
        c.lookX = mix(c.lookX, t.lookX, face);
        c.lookY = mix(c.lookY, t.lookY, face);
        c.moneyEyes = mix(c.moneyEyes, t.moneyEyes, face);
        c.moneyRain = mix(c.moneyRain, t.moneyRain, body);
        c.tears = mix(c.tears, t.tears, face);
        c.dizzy = mix(c.dizzy, t.dizzy, face);
    }

    /** Moedinha pendurada: mola amortecida atrás do movimento do corpo. */
    private void updateCoin(float dtSec) {
        if (dtSec <= 0f) return;
        float goal = -current.bob * 0.55f
                + Math.abs(current.sway) * 0.18f;
        float stiffness = 110f;
        float damping = 11f;
        float accel = (goal - coinPos) * stiffness - coinVel * damping;
        coinVel += accel * dtSec;
        coinPos += coinVel * dtSec;
        coinPos = clamp(coinPos, -0.4f, 1.1f);
    }

    private static float mix(float a, float b, float f) {
        return a + (b - a) * f;
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
