package br.com.fernandothedev.exemplo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;

/**
 * Bibo, o urso do bolso. e quem conversa com o usuário (1.4.0).
 *
 * Identidade: só a cabeça de um urso, redonda e fofa, sem corpo —
 * orelhas redondas com interior creme, focinho creme, nariz escuro,
 * bochechas sutis e a moedinha lima da logo pendurada na orelha direita
 * (com o "b" da marca gravado). Poucos detalhes, formas simples e
 * traços grossos: a expressão mora nos olhos, na boca e nas
 * sobrancelhas, legível até no tamanho de avatar (36dp). Patinhas só
 * flutuando ao redor da cabeça — nunca braço ligado a corpo inexistente.
 * Desenhado 100% em Canvas vetorial próprio: sem emoji, sem imagem.
 *
 * Animação: quem manda é o {@link BiboAnimator}, máquina de estados com
 * mistura contínua de pose. Parado, o Bibo balança suave de um lado para
 * o outro, respira, pisca e o olhar vagueia, como se estivesse vivo.
 * Toque interrompe qualquer animação misturando para a próxima a partir
 * da pose atual, sem salto, e o fim de qualquer reação volta ao ocioso
 * vivo, nunca a um desenho congelado. Toque repetido varia a reação:
 * pulo, patinha acenando, girinho, surpresa, comemoração.
 *
 * Performance: sem alocação por quadro (Paint, RectF, Path e shaders
 * reusados, shader só recria quando tamanho ou tema mudam), loop só com
 * a view anexada e visível, avatar pequeno a ~30fps e Bibo grande a
 * ~60fps, pausa fora de tela e em fundo, e movimento reduzido quando o
 * sistema está com animações desligadas.
 */
public class MascotView extends View {
    public static final int NEUTRAL = BiboAnimator.IDLE;
    public static final int HAPPY = BiboAnimator.HAPPY;
    public static final int SURPRISED = BiboAnimator.SURPRISED;
    public static final int SLEEPY = BiboAnimator.SLEEPY;
    public static final int CELEBRATE = BiboAnimator.CELEBRATE;
    public static final int WORRIED = BiboAnimator.WORRIED;
    public static final int THINKING = BiboAnimator.THINKING;
    public static final int SUNGLASSES = BiboAnimator.SUNGLASSES;
    public static final int MONEY = BiboAnimator.MONEY;
    public static final int CRY = BiboAnimator.CRY;
    public static final int DIZZY_DOWN = BiboAnimator.DIZZY_DOWN;
    public static final int DIZZY_UP = BiboAnimator.DIZZY_UP;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Reusados a cada quadro: alocar RectF/Path/shader por desenho só
    // gera lixo para o GC e engasga a animação.
    private final RectF tmpRect = new RectF();
    private final RectF headRect = new RectF();
    private final Path tmpPath = new Path();
    private final Path clipPath = new Path();
    private LinearGradient headShader;
    private LinearGradient shineShader;
    private int shaderW = -1, shaderH = -1, shaderFur = 0, shaderFurLight = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BiboAnimator animator =
            new BiboAnimator(System.currentTimeMillis());
    private Typeface font;
    private boolean running = false;

    private RectF rect(float l, float t, float r, float b) {
        tmpRect.set(l, t, r, b);
        return tmpRect;
    }

    private final Runnable frame = new Runnable() {
        public void run() {
            if (!running) return;
            invalidate();
            // Avatar pequeno não precisa de 60fps; Bibo grande, sim.
            long delay = Math.min(getWidth(), getHeight()) < dp(44) ? 33 : 16;
            handler.postDelayed(this, delay);
        }
    };

    public MascotView(Context ctx) {
        super(ctx);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Bibo, o urso do bolso.");
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            animator.setReducedMotion(scale == 0f);
        } catch (Exception ignored) {
            // Sem leitura da configuração, movimento normal.
        }
    }

    public void setFont(Typeface f) { font = f; }

    public void setBaseExpression(int expr) {
        animator.setBaseState(expr, System.currentTimeMillis());
        invalidate();
    }

    /** Expressão temporária (reação), depois volta ao ocioso vivo. */
    public void react(int expr, long durationMs) {
        animator.react(expr, durationMs, System.currentTimeMillis());
        invalidate();
    }

    private Runnable tapListener;

    /** Avisado a cada toque (som do Bibo, por exemplo). */
    public void setTapListener(Runnable r) { tapListener = r; }

    /** Ouvindo o usuário digitar na conversa com o Bibo. */
    public void setListening(boolean on) {
        animator.setListening(on, System.currentTimeMillis());
        invalidate();
    }

    /** Olha para uma direção normalizada (-1..1) por um tempinho. */
    public void lookAt(float nx, float ny) {
        animator.lookAt(nx, ny, System.currentTimeMillis());
    }

    private void startLoop() {
        if (running) return;
        running = true;
        handler.removeCallbacks(frame);
        handler.post(frame);
    }

    private void stopLoop() {
        running = false;
        handler.removeCallbacks(frame);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) startLoop();
    }

    @Override protected void onDetachedFromWindow() {
        stopLoop();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) startLoop();
        else if (visibility != VISIBLE) stopLoop();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && getVisibility() == VISIBLE) startLoop();
        else if (visibility != VISIBLE) stopLoop();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        if (e.getAction() == MotionEvent.ACTION_DOWN
                || e.getAction() == MotionEvent.ACTION_MOVE) {
            lookAt((e.getX() - cx) / Math.max(1f, cx),
                    (e.getY() - cy) / Math.max(1f, cy));
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            // Cada toque, uma reação diferente, sempre misturando da
            // pose atual para a próxima, sem corte.
            animator.tap(System.currentTimeMillis());
            if (tapListener != null) tapListener.run();
            performClick();
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_CANCEL) return true;
        return super.onTouchEvent(e);
    }

    private int blend(int a, int b, float f) {
        f = Math.max(0f, Math.min(1f, f));
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    private int alpha(int color, float f) {
        int a = Math.round(255f * Math.max(0f, Math.min(1f, f)));
        return Color.argb(a, Color.red(color), Color.green(color),
                Color.blue(color));
    }

    private void sparkle(Canvas canvas, float x, float y, float r,
                         int color, float amount) {
        if (amount <= 0.02f) return;
        Path p = tmpPath; p.reset();
        float rr = r * (0.4f + 0.6f * amount);
        p.moveTo(x, y - rr);
        p.quadTo(x, y, x + rr, y);
        p.quadTo(x, y, x, y + rr);
        p.quadTo(x, y, x - rr, y);
        p.quadTo(x, y, x, y - rr);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(color, amount));
        canvas.drawPath(p, paint);
    }

    /** Patinha flutuante: almofadinha oval + três dedinhos, sem braço. */
    private void paw(Canvas canvas, float x, float y, float r, float tiltDeg,
                     int fur, int pad, float amount) {
        if (amount <= 0.02f || r <= 0f) return;
        canvas.save();
        canvas.rotate(tiltDeg, x, y);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(fur, amount));
        canvas.drawCircle(x - r * 0.62f, y - r * 0.55f, r * 0.34f, paint);
        canvas.drawCircle(x, y - r * 0.78f, r * 0.36f, paint);
        canvas.drawCircle(x + r * 0.62f, y - r * 0.55f, r * 0.34f, paint);
        canvas.drawOval(rect(x - r * 0.85f, y - r * 0.55f,
                x + r * 0.85f, y + r * 0.85f), paint);
        paint.setColor(alpha(pad, amount));
        canvas.drawOval(rect(x - r * 0.42f, y - r * 0.08f,
                x + r * 0.42f, y + r * 0.52f), paint);
        canvas.restore();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h);
        float cx = w / 2f, cy = h / 2f;
        long now = System.currentTimeMillis();
        BiboAnimator.Pose pose = animator.update(now);
        boolean small = s < dp(44);   // avatar: só formas grandes
        boolean tiny = s < dp(30);

        // Corpo: balanço lateral, sobe/desce, inclinação, squash e o
        // girinho do toque (escala horizontal pelo cosseno).
        float spinScale = (float) Math.cos(Math.toRadians(pose.spinDeg));
        if (Math.abs(spinScale) < 0.10f) {
            spinScale = spinScale < 0 ? -0.10f : 0.10f;
        }
        canvas.save();
        canvas.translate(cx + pose.sway * 0.022f * s,
                cy + pose.bob * 0.038f * s);
        canvas.rotate(pose.tiltDeg);
        canvas.scale(pose.squashX * spinScale, pose.squashY);
        canvas.translate(-cx, -cy);

        int fur = MainActivity.PRIMARY;
        int furLight = MainActivity.PRIMARY2;
        int furDark = blend(fur, Color.BLACK, 0.22f);
        int ink = Color.rgb(18, 32, 28);
        int cream = Color.rgb(242, 233, 212);
        int creamSoft = blend(cream, fur, 0.18f);

        float headCy = cy + 0.03f * s;
        float earDX = 0.265f * s, earY = cy - 0.26f * s, earR = 0.155f * s;

        // Orelhas redondas atrás da cabeça, mexendo com a pose.
        paint.setStyle(Paint.Style.FILL);
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * earDX;
            float ey = earY + side * pose.earWiggle * 0.014f * s;
            paint.setColor(furDark);
            canvas.drawCircle(ex, ey, earR, paint);
            paint.setColor(creamSoft);
            canvas.drawCircle(ex, ey + 0.012f * s, earR * 0.55f, paint);
        }

        // Cabeça redonda com gradiente petróleo (shader em cache).
        headRect.set(cx - 0.375f * s, headCy - 0.355f * s,
                cx + 0.375f * s, headCy + 0.355f * s);
        if (headShader == null || shaderW != (int) w || shaderH != (int) h
                || shaderFur != fur || shaderFurLight != furLight) {
            shaderW = (int) w; shaderH = (int) h;
            shaderFur = fur; shaderFurLight = furLight;
            headShader = new LinearGradient(headRect.left, headRect.top,
                    headRect.right, headRect.bottom,
                    furLight, fur, Shader.TileMode.CLAMP);
            shineShader = new LinearGradient(0, headRect.top, 0, headCy,
                    Color.argb(34, 255, 255, 255),
                    Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP);
        }
        paint.setShader(headShader);
        canvas.drawOval(headRect, paint);
        paint.setShader(null);
        canvas.save();
        clipPath.reset();
        clipPath.addOval(headRect, Path.Direction.CW);
        canvas.clipPath(clipPath);
        paint.setShader(shineShader);
        canvas.drawRect(headRect.left, headRect.top, headRect.right, headCy,
                paint);
        paint.setShader(null);
        canvas.restore();

        // Moedinha lima na orelha direita, com molinha própria: ela
        // atrasa e balança atrás do movimento da cabeça.
        float coinX = cx + 0.375f * s;
        float coinY = cy - 0.345f * s - pose.coinLift * 0.045f * s;
        float coinR = 0.085f * s;
        paint.setColor(MainActivity.ACCENT);
        canvas.drawCircle(coinX, coinY, coinR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.016f * s);
        paint.setColor(blend(MainActivity.ACCENT, Color.BLACK, 0.28f));
        canvas.drawCircle(coinX, coinY, coinR * 0.76f, paint);
        paint.setStyle(Paint.Style.FILL);
        if (!small) {
            paint.setColor(blend(fur, Color.BLACK, 0.15f));
            canvas.drawRoundRect(rect(coinX - 0.030f * s, coinY - 0.050f * s,
                    coinX - 0.012f * s, coinY + 0.050f * s),
                    0.009f * s, 0.009f * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.018f * s);
            canvas.drawCircle(coinX + 0.015f * s, coinY + 0.019f * s,
                    0.028f * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // Bochechas sutis, mais fortes quando ele está feliz.
        if (!tiny) {
            int cheek = Color.argb(
                    Math.round(90 + 70 * pose.mouthSmile), 244, 150, 130);
            paint.setColor(cheek);
            canvas.drawOval(rect(cx - 0.315f * s, cy + 0.075f * s,
                    cx - 0.205f * s, cy + 0.15f * s), paint);
            canvas.drawOval(rect(cx + 0.205f * s, cy + 0.075f * s,
                    cx + 0.315f * s, cy + 0.15f * s), paint);
        }

        // Focinho creme e nariz escuro arredondado.
        float muzzleCy = cy + 0.175f * s;
        paint.setColor(cream);
        canvas.drawOval(rect(cx - 0.195f * s, muzzleCy - 0.135f * s,
                cx + 0.195f * s, muzzleCy + 0.135f * s), paint);
        float noseY = cy + 0.105f * s;
        paint.setColor(ink);
        Path nose = tmpPath; nose.reset();
        nose.moveTo(cx - 0.058f * s, noseY - 0.018f * s);
        nose.quadTo(cx, noseY - 0.045f * s, cx + 0.058f * s, noseY - 0.018f * s);
        nose.quadTo(cx + 0.045f * s, noseY + 0.038f * s, cx, noseY + 0.045f * s);
        nose.quadTo(cx - 0.045f * s, noseY + 0.038f * s, cx - 0.058f * s, noseY - 0.018f * s);
        nose.close();
        canvas.drawPath(nose, paint);
        if (!tiny) {
            paint.setColor(Color.argb(160, 255, 255, 255));
            canvas.drawOval(rect(cx - 0.032f * s, noseY - 0.028f * s,
                    cx - 0.008f * s, noseY - 0.008f * s), paint);
        }

        drawEyes(canvas, pose, cx, cy, s, ink, small);
        drawBrows(canvas, pose, cx, cy, s, fur);
        drawMouth(canvas, pose, cx, s, ink, noseY);
        if (pose.sunglasses > 0.02f) {
            drawSunglasses(canvas, pose, cx, cy, s, ink);
        }

        // Patinhas flutuantes: posição desliza entre os modos conforme
        // pawMode mistura, tamanho e opacidade seguem pawAmount.
        if (!small && pose.pawAmount > 0.02f) {
            float amt = pose.pawAmount;
            float wave = pose.pawWave * 0.022f * s;
            // Posições dos três modos, interpoladas.
            float[] lx = {-0.435f, 0.40f, -0.42f};
            float[] ly = {-0.10f, 0.24f, 0.16f};
            float[] rx = {0.435f, 0.40f, 0.42f};
            float[] ry = {-0.10f, 0.24f, 0.16f};
            float mode = Math.max(0f, Math.min(2f, pose.pawMode));
            int i0 = (int) Math.floor(mode);
            int i1 = Math.min(2, i0 + 1);
            float f = mode - i0;
            float leftX = cx + (lx[i0] + (lx[i1] - lx[i0]) * f) * s;
            float leftY = cy + (ly[i0] + (ly[i1] - ly[i0]) * f) * s + wave;
            float rightX = cx + (rx[i0] + (rx[i1] - rx[i0]) * f) * s;
            float rightY = cy + (ry[i0] + (ry[i1] - ry[i0]) * f) * s - wave;
            float pawR = 0.082f * s * (0.5f + 0.5f * amt);
            // No modo queixo (1) só uma patinha aparece.
            float leftAmt = amt * (1f - Math.max(0f, 1f - Math.abs(mode - 1f)));
            paw(canvas, leftX, leftY, pawR, -18f + pose.pawWave * 10f,
                    furDark, creamSoft, leftAmt);
            paw(canvas, rightX, rightY, pawR, 18f - pose.pawWave * 10f,
                    furDark, creamSoft, amt);
        }

        // Detalhes de expressão, todos com entrada e saída suaves.
        if (!small && pose.moneyRain > 0.02f) {
            // Chuva de moedas: posições pseudoaleatórias estáveis por
            // moeda, caindo em loop com giro simulado pela largura.
            for (int i = 0; i < 14; i++) {
                float seed = (i * 0.6180339f) % 1f;
                float speed = 0.55f + seed * 0.7f;
                float fall = ((now / 1000f) * speed + seed * 3f) % 1.15f;
                float x = cx + (seed * 2f - 1f) * 0.52f * s
                        + 0.03f * s * (float) Math.sin(now / 300.0 + i);
                float y = cy - 0.62f * s + fall * 1.15f * s;
                float r = (0.030f + seed * 0.022f) * s;
                float squish = Math.abs((float) Math.cos(now / 180.0 + i * 1.7));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(alpha(MainActivity.ACCENT,
                        pose.moneyRain * (1f - fall * 0.55f)));
                canvas.drawOval(rect(x - r * (0.25f + 0.75f * squish), y - r,
                        x + r * (0.25f + 0.75f * squish), y + r), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(0.008f * s);
                paint.setColor(alpha(blend(MainActivity.ACCENT, Color.BLACK, 0.3f),
                        pose.moneyRain * (1f - fall * 0.55f)));
                canvas.drawOval(rect(x - r * 0.7f * (0.25f + 0.75f * squish),
                        y - r * 0.7f, x + r * 0.7f * (0.25f + 0.75f * squish),
                        y + r * 0.7f), paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        if (!small && pose.tears > 0.02f) {
            // Lágrimas escorrendo dos olhos, gotas em loop.
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 3; i++) {
                    float fall = ((now / 650f) + i * 0.33f
                            + (side > 0 ? 0.17f : 0f)) % 1f;
                    float x = cx + side * 0.155f * s;
                    float y = cy + 0.01f * s + fall * 0.34f * s;
                    float r = 0.026f * s * (1f - fall * 0.4f);
                    Path drop = tmpPath; drop.reset();
                    drop.moveTo(x, y - r * 1.7f);
                    drop.quadTo(x + r, y + r * 0.4f, x, y + r);
                    drop.quadTo(x - r, y + r * 0.4f, x, y - r * 1.7f);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(alpha(Color.rgb(120, 200, 230),
                            pose.tears * (1f - fall * 0.7f)));
                    canvas.drawPath(drop, paint);
                }
            }
        }
        if (!small && pose.dizzy > 0.02f) {
            // Estrelinhas girando em volta da cabeça, tonto.
            for (int i = 0; i < 3; i++) {
                double ang = now / 320.0 + i * (Math.PI * 2.0 / 3.0);
                float x = cx + (float) Math.cos(ang) * 0.42f * s;
                float y = cy - 0.42f * s + (float) Math.sin(ang) * 0.10f * s;
                sparkle(canvas, x, y, 0.045f * s, MainActivity.ACCENT,
                        pose.dizzy);
            }
        }
        if (!small) {
            float tw = 0.5f + 0.5f * (float) Math.sin(now / 240.0);
            sparkle(canvas, cx - 0.45f * s, cy - 0.36f * s,
                    (0.035f + 0.02f * tw) * s, MainActivity.ACCENT,
                    pose.sparkle);
            sparkle(canvas, cx + 0.46f * s, cy + 0.10f * s,
                    (0.045f - 0.016f * tw) * s, Color.WHITE, pose.sparkle);
            sparkle(canvas, cx - 0.46f * s, cy + 0.18f * s,
                    (0.028f + 0.014f * tw) * s, Color.WHITE, pose.sparkle);
            if (pose.sweat > 0.02f) {
                float dropY = cy - 0.20f * s
                        + 0.02f * s * (float) Math.sin(now / 500.0);
                Path drop = tmpPath; drop.reset();
                drop.moveTo(cx - 0.42f * s, dropY - 0.05f * s);
                drop.quadTo(cx - 0.365f * s, dropY + 0.02f * s,
                        cx - 0.42f * s, dropY + 0.045f * s);
                drop.quadTo(cx - 0.475f * s, dropY + 0.02f * s,
                        cx - 0.42f * s, dropY - 0.05f * s);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(alpha(Color.rgb(140, 210, 225), pose.sweat));
                canvas.drawPath(drop, paint);
            }
            if (pose.zzz > 0.02f) {
                paint.setColor(MainActivity.MUTED);
                if (font != null) paint.setTypeface(font);
                for (int i = 0; i < 3; i++) {
                    float phase = ((now / 1400f) + i * 0.33f) % 1f;
                    paint.setTextSize((0.09f + i * 0.035f) * s);
                    paint.setAlpha(Math.round(
                            220 * (1f - phase) * pose.zzz));
                    canvas.drawText("Z", cx + (0.32f + i * 0.09f) * s,
                            cy - (0.30f + i * 0.10f) * s - phase * 0.05f * s,
                            paint);
                }
                paint.setAlpha(255);
            }
            if (pose.thinkDots > 0.02f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(alpha(Color.WHITE, 0.8f * pose.thinkDots));
                float pulse = 0.85f + 0.15f * (float) Math.sin(now / 380.0);
                canvas.drawCircle(cx - 0.40f * s, cy - 0.28f * s,
                        0.028f * s * pulse, paint);
                canvas.drawCircle(cx - 0.46f * s, cy - 0.38f * s,
                        0.042f * s * pulse, paint);
            }
        }

        canvas.restore();
    }

    /**
     * Olhos misturados: bolinha normal, arco feliz e fechado de sono
     * coexistem com opacidade proporcional à pose, então a troca de
     * expressão é uma transição, não uma substituição.
     */
    private void drawEyes(Canvas canvas, BiboAnimator.Pose pose,
                          float cx, float cy, float s, int ink,
                          boolean small) {
        float eyeY = cy - 0.055f * s;
        float eyeDX = 0.155f * s;
        float arcAmt = Math.max(pose.happyEyes, pose.closedEyes);
        float ballAmt = (1f - arcAmt) * (1f - pose.sunglasses) * (1f - pose.moneyEyes);
        if (ballAmt > 0.02f) {
            float eyeR = 0.046f * s * (1f + 0.18f * pose.mouthOpen);
            float px = pose.lookX * 0.030f * s;
            float py = pose.lookY * 0.024f * s;
            float open = Math.max(0.06f, Math.min(1.2f, pose.eyeOpen));
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * eyeDX + px;
                float ey = eyeY + py;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(alpha(ink, ballAmt));
                canvas.drawOval(rect(ex - eyeR, ey - eyeR * 1.12f * open,
                        ex + eyeR, ey + eyeR * 1.12f * open), paint);
                if (open > 0.3f) {
                    paint.setColor(alpha(Color.WHITE, ballAmt));
                    canvas.drawCircle(ex + eyeR * 0.34f, ey - eyeR * 0.38f,
                            eyeR * 0.30f, paint);
                    if (!small) {
                        canvas.drawCircle(ex - eyeR * 0.30f,
                                ey + eyeR * 0.42f, eyeR * 0.16f, paint);
                    }
                }
            }
        }
        if (pose.moneyEyes > 0.02f) {
            // Olho virando cifrão: o símbolo cresce no lugar da bolinha.
            paint.setStyle(Paint.Style.FILL);
            if (font != null) paint.setTypeface(font);
            paint.setTextAlign(Paint.Align.CENTER);
            float size = 0.115f * s * (0.5f + 0.5f * pose.moneyEyes);
            paint.setTextSize(size);
            paint.setColor(alpha(blend(MainActivity.ACCENT, Color.BLACK, 0.35f),
                    pose.moneyEyes));
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * eyeDX + pose.lookX * 0.02f * s;
                canvas.drawText("R$", ex, eyeY + size * 0.36f, paint);
            }
            paint.setTextAlign(Paint.Align.LEFT);
        }
        if (arcAmt > 0.02f) {
            // A curvatura interpola entre ^ ^ feliz e arco de sono.
            float happy = pose.happyEyes;
            float curve = (-0.058f * happy + 0.048f * pose.closedEyes)
                    / Math.max(0.001f, happy + pose.closedEyes);
            float base = (0.022f * happy - 0.012f * pose.closedEyes)
                    / Math.max(0.001f, happy + pose.closedEyes);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.038f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(alpha(ink, arcAmt * (1f - pose.sunglasses)));
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * eyeDX;
                Path arc = tmpPath; arc.reset();
                arc.moveTo(ex - 0.058f * s, eyeY + base * s);
                arc.quadTo(ex, eyeY + curve * s,
                        ex + 0.058f * s, eyeY + base * s);
                canvas.drawPath(arc, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** Sobrancelhas grossas, posição contínua conforme a pose. */
    private void drawBrows(Canvas canvas, BiboAnimator.Pose pose,
                           float cx, float cy, float s, int fur) {
        float eyeY = cy - 0.055f * s;
        float eyeDX = 0.155f * s;
        float visible = 1f - pose.sunglasses;
        if (visible <= 0.02f) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.034f * s);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(alpha(blend(fur, Color.BLACK, 0.45f), visible));
        float browBase = eyeY - 0.105f * s;
        float browHalf = 0.062f * s;
        for (int side = -1; side <= 1; side += 2) {
            float bx = cx + side * eyeDX;
            float innerX = bx - side * browHalf;
            float outerX = bx + side * browHalf;
            float lift = -0.040f * s * pose.browLift
                    + 0.020f * s * pose.closedEyes;
            float innerY = browBase + lift
                    + 0.010f * s
                    - 0.052f * s * pose.browWorry
                    + (side < 0 ? 0.014f * s * pose.browThink : 0f);
            float outerY = browBase + lift
                    + 0.010f * s
                    + 0.010f * s * pose.browWorry
                    - (side > 0 ? 0.030f * s * pose.browThink : 0f);
            Path brow = tmpPath; brow.reset();
            brow.moveTo(innerX, innerY);
            brow.quadTo(bx, browBase - 0.026f * s + lift, outerX, outerY);
            canvas.drawPath(brow, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    /** Boca misturada em camadas com opacidade proporcional à pose. */
    private void drawMouth(Canvas canvas, BiboAnimator.Pose pose,
                           float cx, float s, int ink, float noseY) {
        float mouthTop = noseY + 0.045f * s;
        float expressive = Math.max(pose.mouthSmile,
                Math.max(pose.mouthOpen,
                        Math.max(pose.mouthWorried, pose.mouthSmallO)));
        paint.setStrokeCap(Paint.Cap.ROUND);

        // Boca de urso clássica, some conforme a expressão assume.
        float neutralAmt = 1f - expressive;
        if (neutralAmt > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            paint.setColor(alpha(ink, neutralAmt));
            canvas.drawLine(cx, mouthTop, cx, mouthTop + 0.030f * s, paint);
            float my = mouthTop + 0.030f * s;
            Path left = tmpPath; left.reset();
            left.moveTo(cx, my);
            left.quadTo(cx - 0.038f * s, my + 0.042f * s,
                    cx - 0.075f * s, my + 0.004f * s);
            canvas.drawPath(left, paint);
            Path right = tmpPath; right.reset();
            right.moveTo(cx, my);
            right.quadTo(cx + 0.038f * s, my + 0.042f * s,
                    cx + 0.075f * s, my + 0.004f * s);
            canvas.drawPath(right, paint);
        }
        if (pose.mouthSmile > 0.02f) {
            float amt = pose.mouthSmile;
            float mw = (0.055f + 0.030f * amt) * s;
            float mh = (0.045f + 0.043f * amt) * s;
            float my = mouthTop + 0.018f * s;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(alpha(ink, amt));
            Path mouth = tmpPath; mouth.reset();
            mouth.moveTo(cx - mw, my);
            mouth.quadTo(cx, my + mh, cx + mw, my);
            mouth.quadTo(cx, my + 0.020f * s, cx - mw, my);
            mouth.close();
            canvas.drawPath(mouth, paint);
            paint.setColor(alpha(Color.rgb(232, 122, 120), amt));
            canvas.drawOval(rect(cx - mw * 0.45f, my + mh * 0.38f,
                    cx + mw * 0.45f, my + mh * 0.88f), paint);
        }
        if (pose.mouthOpen > 0.02f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(alpha(ink, pose.mouthOpen));
            float r = 0.034f * s * (0.5f + 0.5f * pose.mouthOpen);
            canvas.drawOval(rect(cx - r, mouthTop + 0.008f * s,
                    cx + r, mouthTop + 0.008f * s + r * 2.3f), paint);
        }
        if (pose.mouthWorried > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            paint.setColor(alpha(ink, pose.mouthWorried));
            float my = mouthTop + 0.038f * s;
            float amp = 0.030f * s * pose.mouthWorried;
            Path wave = tmpPath; wave.reset();
            wave.moveTo(cx - 0.062f * s, my);
            wave.quadTo(cx - 0.031f * s, my - amp, cx, my);
            wave.quadTo(cx + 0.031f * s, my + amp, cx + 0.062f * s, my);
            canvas.drawPath(wave, paint);
        }
        if (pose.mouthSmallO > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            paint.setColor(alpha(ink, pose.mouthSmallO));
            canvas.drawOval(rect(cx - 0.027f * s, mouthTop + 0.016f * s,
                    cx + 0.027f * s, mouthTop + 0.068f * s), paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    /** Óculos de sol descendo para o rosto, não aparecendo de repente. */
    private void drawSunglasses(Canvas canvas, BiboAnimator.Pose pose,
                                float cx, float cy, float s, int ink) {
        float amt = pose.sunglasses;
        float eyeY = cy - 0.055f * s - (1f - amt) * 0.10f * s;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(ink, amt));
        canvas.drawRoundRect(rect(cx - 0.285f * s, eyeY - 0.080f * s,
                cx - 0.030f * s, eyeY + 0.080f * s),
                0.065f * s, 0.065f * s, paint);
        canvas.drawRoundRect(rect(cx + 0.030f * s, eyeY - 0.080f * s,
                cx + 0.285f * s, eyeY + 0.080f * s),
                0.065f * s, 0.065f * s, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.034f * s);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(alpha(ink, amt));
        canvas.drawLine(cx - 0.030f * s, eyeY - 0.02f * s,
                cx + 0.030f * s, eyeY - 0.02f * s, paint);
        canvas.drawLine(cx - 0.285f * s, eyeY - 0.03f * s,
                cx - 0.365f * s, eyeY - 0.075f * s, paint);
        canvas.drawLine(cx + 0.285f * s, eyeY - 0.03f * s,
                cx + 0.365f * s, eyeY - 0.075f * s, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(alpha(MainActivity.ACCENT, amt));
        canvas.drawRoundRect(rect(cx - 0.23f * s, eyeY - 0.048f * s,
                cx - 0.135f * s, eyeY - 0.02f * s),
                0.014f * s, 0.014f * s, paint);
        canvas.drawRoundRect(rect(cx + 0.085f * s, eyeY - 0.048f * s,
                cx + 0.18f * s, eyeY - 0.02f * s),
                0.014f * s, 0.014f * s, paint);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
