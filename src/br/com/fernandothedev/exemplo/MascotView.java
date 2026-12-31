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
import android.view.MotionEvent;
import android.view.View;

/**
 * Bibo, o mascote do bolso. (v17)
 *
 * Identidade: só a cabeça de um urso, redonda e fofa, sem corpo —
 * orelhas redondas com interior creme, focinho creme, nariz escuro,
 * bochechas sutis e a moedinha lima da logo pendurada na orelha direita
 * (com o "b" da marca gravado). O pelo é o verde-petróleo da marca nos
 * dois temas (no escuro o PRIMARY já clareia), então ele é legível como
 * urso sem virar urso marrom genérico. Poucos detalhes, formas simples e
 * traços grossos: a expressão mora nos olhos, na boca e nas
 * sobrancelhas, e ele continua legível no tamanho de avatar (36dp).
 * Patinhas só flutuando ao redor da cabeça em algumas reações
 * (comemorar, pensar) — nunca braço ligado a corpo inexistente.
 * Desenhado 100% em Canvas vetorial próprio: sem emoji, sem imagem
 * externa.
 *
 * Vida própria, leve: respiração/idle sutil, piscar periódico, olhar que
 * segue o toque e volta pro centro, pulinho ao tocar, cabecinha que
 * inclina de leve pensando/sonolento. Expressões: neutro, feliz,
 * surpreso, sonolento, comemorando, preocupado, pensando e de óculos de
 * sol (reação à troca de tema). O loop de animação só roda com a view
 * anexada e visível (~30fps, desenho simples) e pausa fora de tela.
 */
public class MascotView extends View {
    public static final int NEUTRAL = 0;
    public static final int HAPPY = 1;
    public static final int SURPRISED = 2;
    public static final int SLEEPY = 3;
    public static final int CELEBRATE = 4;
    public static final int WORRIED = 5;
    public static final int THINKING = 6;
    public static final int SUNGLASSES = 7;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Reusados a cada quadro: o Bibo redesenha animado e alocar
    // RectF/Path novos por desenho só gera lixo para o GC.
    private final RectF tmpRect = new RectF();
    private final RectF headRect = new RectF();
    private final Path tmpPath = new Path();

    private RectF rect(float l, float t, float r, float b) {
        tmpRect.set(l, t, r, b);
        return tmpRect;
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Typeface font;

    private int baseExpression = NEUTRAL;
    private int expression = NEUTRAL;
    private long expressionUntil = 0;
    private float lookX = 0f, lookY = 0f;       // olhar atual (-1..1)
    private float targetLookX = 0f, targetLookY = 0f;
    private long lookUntil = 0;
    private long nextBlinkAt = 0;
    private long blinkStartAt = -1;
    private long bounceStartAt = -1;
    private boolean running = false;
    private boolean tapCelebrates = false;

    private final Runnable frame = new Runnable() {
        public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            if (expressionUntil > 0 && now > expressionUntil) {
                expression = baseExpression;
                expressionUntil = 0;
            }
            if (now > lookUntil) { targetLookX = 0f; targetLookY = 0f; }
            lookX += (targetLookX - lookX) * 0.18f;
            lookY += (targetLookY - lookY) * 0.18f;
            if (blinkStartAt < 0 && now >= nextBlinkAt) blinkStartAt = now;
            if (blinkStartAt >= 0 && now - blinkStartAt > 170) {
                blinkStartAt = -1;
                nextBlinkAt = now + 2400 + (long) (Math.random() * 2400);
            }
            invalidate();
            handler.postDelayed(this, 33);
        }
    };

    public MascotView(Context ctx) {
        super(ctx);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Bibo, mascote do bolso.");
        nextBlinkAt = System.currentTimeMillis() + 1400 + (long) (Math.random() * 1600);
    }

    public void setFont(Typeface f) { font = f; }

    public void setBaseExpression(int expr) {
        baseExpression = expr;
        if (expressionUntil == 0) expression = expr;
        invalidate();
    }

    /** Expressão temporária (reação), depois volta pra base. */
    public void react(int expr, long durationMs) {
        expression = expr;
        expressionUntil = System.currentTimeMillis() + durationMs;
        bounceStartAt = System.currentTimeMillis();
        invalidate();
    }

    /** Olha para uma direção normalizada (-1..1) por um tempinho. */
    public void lookAt(float nx, float ny) {
        targetLookX = Math.max(-1f, Math.min(1f, nx));
        targetLookY = Math.max(-1f, Math.min(1f, ny));
        lookUntil = System.currentTimeMillis() + 1600;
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
            lookAt((e.getX() - cx) / Math.max(1f, cx), (e.getY() - cy) / Math.max(1f, cy));
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            tapCelebrates = !tapCelebrates;
            react(tapCelebrates ? CELEBRATE : HAPPY, 1500);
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

    private void sparkle(Canvas canvas, float x, float y, float r, int color) {
        Path p = tmpPath; p.reset();
        p.moveTo(x, y - r);
        p.quadTo(x, y, x + r, y);
        p.quadTo(x, y, x, y + r);
        p.quadTo(x, y, x - r, y);
        p.quadTo(x, y, x, y - r);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(p, paint);
    }

    /** Patinha flutuante: almofadinha oval + três dedinhos, sem braço. */
    private void paw(Canvas canvas, float x, float y, float r, float tiltDeg,
                     int fur, int pad) {
        canvas.save();
        canvas.rotate(tiltDeg, x, y);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fur);
        // dedinhos
        canvas.drawCircle(x - r * 0.62f, y - r * 0.55f, r * 0.34f, paint);
        canvas.drawCircle(x, y - r * 0.78f, r * 0.36f, paint);
        canvas.drawCircle(x + r * 0.62f, y - r * 0.55f, r * 0.34f, paint);
        // almofada principal
        canvas.drawOval(rect(x - r * 0.85f, y - r * 0.55f,
                x + r * 0.85f, y + r * 0.85f), paint);
        // miolo creme da almofada
        paint.setColor(pad);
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
        boolean small = s < dp(44);   // avatar: só formas grandes
        boolean tiny = s < dp(30);

        // respiração + bob sutil; pulinho de reação (squash & stretch leve)
        float breathe = 1f + 0.012f * (float) Math.sin(now / 900.0);
        float bob = 0.006f * s * (float) Math.sin(now / 900.0 + 0.6);
        float squashX = 1f, squashY = breathe;
        if (bounceStartAt > 0) {
            float p = (now - bounceStartAt) / 520f;
            if (p >= 1f) bounceStartAt = -1;
            else {
                float jump = (float) Math.sin(p * Math.PI);
                bob -= 0.055f * s * jump;
                squashY = breathe * (1f + 0.07f * jump);
                squashX = 1f - 0.045f * jump;
            }
        }
        // cabecinha inclina de leve: pensando pende, sonolento balança
        float tilt = 0f;
        if (expression == THINKING) tilt = 4f;
        else if (expression == SLEEPY) tilt = 2.5f * (float) Math.sin(now / 1100.0);
        else if (expression == CELEBRATE) tilt = 3f * (float) Math.sin(now / 300.0);

        canvas.save();
        canvas.translate(cx, cy + bob);
        canvas.rotate(tilt);
        canvas.scale(squashX, squashY);
        canvas.translate(-cx, -cy);

        int fur = MainActivity.PRIMARY;
        int furLight = MainActivity.PRIMARY2;
        int furDark = blend(fur, Color.BLACK, 0.22f);
        int ink = Color.rgb(18, 32, 28);
        int cream = Color.rgb(242, 233, 212);
        int creamSoft = blend(cream, fur, 0.18f);

        float headCy = cy + 0.03f * s;
        float earDX = 0.265f * s, earY = cy - 0.26f * s, earR = 0.155f * s;

        // orelhas redondas (atrás da cabeça), interior creme
        float earWiggle = expression == CELEBRATE
                ? 0.012f * s * (float) Math.sin(now / 220.0) : 0f;
        paint.setStyle(Paint.Style.FILL);
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * earDX;
            float ey = earY + (side < 0 ? earWiggle : -earWiggle);
            paint.setColor(furDark);
            canvas.drawCircle(ex, ey, earR, paint);
            paint.setColor(creamSoft);
            canvas.drawCircle(ex, ey + 0.012f * s, earR * 0.55f, paint);
        }

        // cabeça: círculo bem redondo com gradiente petróleo
        headRect.set(cx - 0.375f * s, headCy - 0.355f * s,
                cx + 0.375f * s, headCy + 0.355f * s);
        paint.setShader(new LinearGradient(headRect.left, headRect.top, headRect.right, headRect.bottom,
                furLight, fur, Shader.TileMode.CLAMP));
        canvas.drawOval(headRect, paint);
        paint.setShader(null);
        // brilho suave no topo da cabeça
        canvas.save();
        Path clip = tmpPath; clip.reset();
        clip.addOval(headRect, Path.Direction.CW);
        canvas.clipPath(clip);
        paint.setShader(new LinearGradient(0, headRect.top, 0, headCy,
                Color.argb(34, 255, 255, 255), Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP));
        canvas.drawRect(headRect.left, headRect.top, headRect.right, headCy, paint);
        paint.setShader(null);
        canvas.restore();

        // moedinha lima pendurada na orelha direita (a moeda da logo)
        float coinBounce = expression == CELEBRATE || expression == HAPPY
                ? Math.abs((float) Math.sin(now / 260.0)) * 0.03f * s : 0f;
        float coinX = cx + 0.375f * s, coinY = cy - 0.345f * s - coinBounce;
        float coinR = 0.085f * s;
        paint.setColor(MainActivity.ACCENT);
        canvas.drawCircle(coinX, coinY, coinR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.016f * s);
        paint.setColor(blend(MainActivity.ACCENT, Color.BLACK, 0.28f));
        canvas.drawCircle(coinX, coinY, coinR * 0.76f, paint);
        paint.setStyle(Paint.Style.FILL);
        if (!small) {
            // "b" da marca gravado na moeda
            paint.setColor(blend(fur, Color.BLACK, 0.15f));
            canvas.drawRoundRect(rect(coinX - 0.030f * s, coinY - 0.050f * s,
                    coinX - 0.012f * s, coinY + 0.050f * s), 0.009f * s, 0.009f * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.018f * s);
            canvas.drawCircle(coinX + 0.015f * s, coinY + 0.019f * s, 0.028f * s, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // bochechas sutis
        if (!tiny) {
            paint.setColor(Color.argb(105, 244, 150, 130));
            canvas.drawOval(rect(cx - 0.315f * s, cy + 0.075f * s,
                    cx - 0.205f * s, cy + 0.15f * s), paint);
            canvas.drawOval(rect(cx + 0.205f * s, cy + 0.075f * s,
                    cx + 0.315f * s, cy + 0.15f * s), paint);
        }

        // focinho creme
        float muzzleCy = cy + 0.175f * s;
        paint.setColor(cream);
        canvas.drawOval(rect(cx - 0.195f * s, muzzleCy - 0.135f * s,
                cx + 0.195f * s, muzzleCy + 0.135f * s), paint);

        // nariz escuro, arredondado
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

        // olhos
        float eyeY = cy - 0.055f * s;
        float eyeDX = 0.155f * s;
        float blink = 1f;
        if (blinkStartAt >= 0) {
            float p = (now - blinkStartAt) / 170f;
            blink = Math.max(0.08f, Math.abs(p * 2f - 1f));
        }
        boolean arcEyes = expression == HAPPY || expression == CELEBRATE;
        boolean closedEyes = expression == SLEEPY;
        if (expression == SUNGLASSES) {
            // óculos de sol: reação ao tema claro
            paint.setColor(ink);
            canvas.drawRoundRect(rect(cx - 0.285f * s, eyeY - 0.080f * s,
                    cx - 0.030f * s, eyeY + 0.080f * s), 0.065f * s, 0.065f * s, paint);
            canvas.drawRoundRect(rect(cx + 0.030f * s, eyeY - 0.080f * s,
                    cx + 0.285f * s, eyeY + 0.080f * s), 0.065f * s, 0.065f * s, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.034f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(cx - 0.030f * s, eyeY - 0.02f * s, cx + 0.030f * s, eyeY - 0.02f * s, paint);
            canvas.drawLine(cx - 0.285f * s, eyeY - 0.03f * s, cx - 0.365f * s, eyeY - 0.075f * s, paint);
            canvas.drawLine(cx + 0.285f * s, eyeY - 0.03f * s, cx + 0.365f * s, eyeY - 0.075f * s, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(MainActivity.ACCENT);
            canvas.drawRoundRect(rect(cx - 0.23f * s, eyeY - 0.048f * s,
                    cx - 0.135f * s, eyeY - 0.02f * s), 0.014f * s, 0.014f * s, paint);
            canvas.drawRoundRect(rect(cx + 0.085f * s, eyeY - 0.048f * s,
                    cx + 0.18f * s, eyeY - 0.02f * s), 0.014f * s, 0.014f * s, paint);
        } else if (arcEyes || closedEyes) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.038f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(ink);
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * eyeDX;
                Path arc = tmpPath; arc.reset();
                if (arcEyes) { // olhinho feliz ^ ^
                    arc.moveTo(ex - 0.058f * s, eyeY + 0.022f * s);
                    arc.quadTo(ex, eyeY - 0.058f * s, ex + 0.058f * s, eyeY + 0.022f * s);
                } else { // fechado, sonolento
                    arc.moveTo(ex - 0.058f * s, eyeY - 0.012f * s);
                    arc.quadTo(ex, eyeY + 0.048f * s, ex + 0.058f * s, eyeY - 0.012f * s);
                }
                canvas.drawPath(arc, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        } else {
            // olho de urso: bolinha escura grande, brilho branco, segue o olhar
            float eyeR = (expression == SURPRISED ? 0.052f : 0.046f) * s;
            float px = lookX * 0.030f * s;
            float py = lookY * 0.024f * s;
            if (expression == THINKING) { px = 0.028f * s; py = -0.026f * s; }
            if (expression == WORRIED) { py = 0.016f * s; }
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * eyeDX + px;
                float ey = eyeY + py;
                paint.setColor(ink);
                canvas.drawOval(rect(ex - eyeR, ey - eyeR * 1.12f * blink,
                        ex + eyeR, ey + eyeR * 1.12f * blink), paint);
                if (blink > 0.3f) {
                    paint.setColor(Color.WHITE);
                    canvas.drawCircle(ex + eyeR * 0.34f, ey - eyeR * 0.38f,
                            eyeR * 0.30f, paint);
                    if (!small) {
                        canvas.drawCircle(ex - eyeR * 0.30f, ey + eyeR * 0.42f,
                                eyeR * 0.16f, paint);
                    }
                }
            }
        }

        // sobrancelhas expressivas (requisito do Fernando): grossas e claras
        if (expression != SUNGLASSES) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.034f * s);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(blend(fur, Color.BLACK, 0.45f));
            float browBase = eyeY - 0.105f * s;
            float browHalf = 0.062f * s;
            for (int side = -1; side <= 1; side += 2) {
                float bx = cx + side * eyeDX;
                float innerX = bx - side * browHalf;
                float outerX = bx + side * browHalf;
                float innerY = browBase, outerY = browBase, lift = 0f;
                switch (expression) {
                    case HAPPY:
                        lift = -0.018f * s; innerY += 0.012f * s; outerY += 0.012f * s;
                        break;
                    case CELEBRATE:
                        lift = -0.034f * s; innerY += 0.014f * s; outerY += 0.014f * s;
                        break;
                    case SURPRISED:
                        lift = -0.045f * s; innerY += 0.010f * s; outerY += 0.016f * s;
                        break;
                    case WORRIED: // pontas de dentro sobem: cara de preocupação
                        innerY -= 0.042f * s; outerY += 0.020f * s;
                        break;
                    case THINKING: // uma sobe, a outra fica: dúvida
                        if (side > 0) { lift = -0.040f * s; innerY += 0.008f * s; }
                        else { innerY += 0.016f * s; outerY += 0.010f * s; }
                        break;
                    case SLEEPY: // baixas e relaxadas
                        lift = 0.022f * s; innerY -= 0.006f * s; outerY += 0.014f * s;
                        break;
                    default: // neutro: arco suave
                        innerY += 0.010f * s; outerY += 0.010f * s;
                        break;
                }
                Path brow = tmpPath; brow.reset();
                brow.moveTo(innerX, innerY + lift);
                brow.quadTo(bx, browBase - 0.026f * s + lift, outerX, outerY + lift);
                canvas.drawPath(brow, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        // boca de urso: risquinho do nariz + dois arcos (o "ω" fofo)
        float mouthTop = noseY + 0.045f * s;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ink);
        if (expression == CELEBRATE || expression == HAPPY) {
            // bocão aberto de alegria dentro do focinho
            paint.setStyle(Paint.Style.FILL);
            float mw = expression == CELEBRATE ? 0.085f * s : 0.068f * s;
            float mh = expression == CELEBRATE ? 0.088f * s : 0.064f * s;
            float my = mouthTop + 0.018f * s;
            Path mouth = tmpPath; mouth.reset();
            mouth.moveTo(cx - mw, my);
            mouth.quadTo(cx, my + mh, cx + mw, my);
            mouth.quadTo(cx, my + 0.020f * s, cx - mw, my);
            mouth.close();
            canvas.drawPath(mouth, paint);
            // linguinha
            paint.setColor(Color.rgb(232, 122, 120));
            canvas.drawOval(rect(cx - mw * 0.45f, my + mh * 0.38f,
                    cx + mw * 0.45f, my + mh * 0.88f), paint);
        } else if (expression == SURPRISED) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawOval(rect(cx - 0.034f * s, mouthTop + 0.008f * s,
                    cx + 0.034f * s, mouthTop + 0.088f * s), paint);
        } else if (expression == WORRIED) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            float my = mouthTop + 0.038f * s;
            Path wave = tmpPath; wave.reset();
            wave.moveTo(cx - 0.062f * s, my);
            wave.quadTo(cx - 0.031f * s, my - 0.030f * s, cx, my);
            wave.quadTo(cx + 0.031f * s, my + 0.030f * s, cx + 0.062f * s, my);
            canvas.drawPath(wave, paint);
        } else if (expression == SLEEPY) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            canvas.drawOval(rect(cx - 0.027f * s, mouthTop + 0.016f * s,
                    cx + 0.027f * s, mouthTop + 0.068f * s), paint);
        } else if (expression == THINKING) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            float my = mouthTop + 0.042f * s;
            canvas.drawLine(cx - 0.012f * s, my + 0.008f * s, cx + 0.068f * s, my - 0.008f * s, paint);
        } else { // neutro / óculos: boca de urso clássica
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.028f * s);
            canvas.drawLine(cx, mouthTop, cx, mouthTop + 0.030f * s, paint);
            float my = mouthTop + 0.030f * s;
            Path left = tmpPath; left.reset();
            left.moveTo(cx, my);
            left.quadTo(cx - 0.038f * s, my + 0.042f * s, cx - 0.075f * s, my + 0.004f * s);
            canvas.drawPath(left, paint);
            Path right = tmpPath; right.reset();
            right.moveTo(cx, my);
            right.quadTo(cx + 0.038f * s, my + 0.042f * s, cx + 0.075f * s, my + 0.004f * s);
            canvas.drawPath(right, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // patinhas flutuantes ao redor da cabeça (só reações, tamanho ok)
        if (!small && expression == CELEBRATE) {
            float wave = 0.020f * s * (float) Math.sin(now / 240.0);
            paw(canvas, cx - 0.435f * s, cy - 0.10f * s + wave, 0.085f * s, -18f, furDark, creamSoft);
            paw(canvas, cx + 0.435f * s, cy - 0.10f * s - wave, 0.085f * s, 18f, furDark, creamSoft);
        } else if (!small && expression == THINKING) {
            // uma patinha perto do queixo, pensando
            paw(canvas, cx + 0.40f * s, cy + 0.24f * s, 0.075f * s, 24f, furDark, creamSoft);
        } else if (!small && expression == WORRIED) {
            // patinhas nas bochechas, ai ai
            paw(canvas, cx - 0.42f * s, cy + 0.16f * s, 0.072f * s, -14f, furDark, creamSoft);
            paw(canvas, cx + 0.42f * s, cy + 0.16f * s, 0.072f * s, 14f, furDark, creamSoft);
        }

        // detalhes de expressão
        if (!small && expression == CELEBRATE) {
            float tw = 0.5f + 0.5f * (float) Math.sin(now / 240.0);
            sparkle(canvas, cx - 0.45f * s, cy - 0.36f * s, (0.035f + 0.02f * tw) * s, MainActivity.ACCENT);
            sparkle(canvas, cx + 0.46f * s, cy + 0.10f * s, (0.045f - 0.016f * tw) * s, Color.WHITE);
            sparkle(canvas, cx - 0.46f * s, cy + 0.18f * s, (0.028f + 0.014f * tw) * s, Color.WHITE);
        }
        if (!small && expression == WORRIED) {
            // gotinha de suor
            float dropY = cy - 0.20f * s + 0.02f * s * (float) Math.sin(now / 500.0);
            Path drop = tmpPath; drop.reset();
            drop.moveTo(cx - 0.42f * s, dropY - 0.05f * s);
            drop.quadTo(cx - 0.365f * s, dropY + 0.02f * s, cx - 0.42f * s, dropY + 0.045f * s);
            drop.quadTo(cx - 0.475f * s, dropY + 0.02f * s, cx - 0.42f * s, dropY - 0.05f * s);
            paint.setColor(Color.rgb(140, 210, 225));
            canvas.drawPath(drop, paint);
        }
        if (!small && expression == SLEEPY) {
            paint.setColor(MainActivity.MUTED);
            if (font != null) paint.setTypeface(font);
            for (int i = 0; i < 3; i++) {
                float phase = ((now / 1400f) + i * 0.33f) % 1f;
                paint.setTextSize((0.09f + i * 0.035f) * s);
                paint.setAlpha(Math.round(220 * (1f - phase)));
                canvas.drawText("Z", cx + (0.32f + i * 0.09f) * s,
                        cy - (0.30f + i * 0.10f) * s - phase * 0.05f * s, paint);
            }
            paint.setAlpha(255);
        }
        if (!small && expression == THINKING) {
            paint.setColor(Color.argb(200, 255, 255, 255));
            canvas.drawCircle(cx - 0.40f * s, cy - 0.28f * s, 0.028f * s, paint);
            canvas.drawCircle(cx - 0.46f * s, cy - 0.38f * s, 0.042f * s, paint);
        }

        canvas.restore();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
