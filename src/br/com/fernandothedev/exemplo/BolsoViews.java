package br.com.fernandothedev.exemplo;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.OvershootInterpolator;

/**
 * Componentes visuais da marca extraídos da MainActivity na 1.3.9:
 * vidro fosco, toggle próprio e logo. Desenho idêntico ao anterior;
 * a paleta continua vindo dos campos estáticos da MainActivity, que
 * troca os valores conforme o tema claro/escuro.
 */
/**
 * Vidro fosco da marca (glass): gradiente branco translúcido mais claro
 * no topo, reflexo suave na metade superior e borda fina clara. É o
 * tratamento dos controles sobre o petróleo (ocultar saldo, avatar do
 * perfil). Sem blur de fundo: atrás é o gradiente sólido do painel,
 * então o fosco é simulado com translucidez + reflexo — funciona igual
 * do Android 7 ao atual, sem depender de RenderEffect (API 31+).
 */
class GlassDrawable extends Drawable {
    final float radius;
    final float density;
    GlassDrawable(float radiusPx, float density) {
        this.radius = radiusPx;
        this.density = density;
    }
    float dpPx(float v) { return v * density; }
    @Override public void draw(Canvas canvas) {
        RectF r = new RectF(getBounds());
        float rad = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom,
                new int[]{Color.argb(72, 255, 255, 255),
                        Color.argb(34, 255, 255, 255),
                        Color.argb(22, 255, 255, 255)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(r, rad, rad, p);
        // reflexo: faixa clara e suave na parte de cima do vidro
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        shine.setShader(new LinearGradient(r.left, r.top, r.left, r.top + r.height() * 0.62f,
                Color.argb(52, 255, 255, 255), Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP));
        canvas.drawRect(r.left, r.top, r.right, r.top + r.height() * 0.62f, shine);
        canvas.restore();
        // borda fina clara, como a quina do vidro
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, dpPx(1f) * 0.75f));
        edge.setColor(Color.argb(96, 255, 255, 255));
        float inset = edge.getStrokeWidth() / 2f;
        canvas.drawRoundRect(new RectF(r.left + inset, r.top + inset,
                r.right - inset, r.bottom - inset), rad, rad, edge);
    }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
    @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
}

/**
 * Toggle próprio da marca (nada de interruptor padrão do Android): trilho tonal que
 * vira petróleo, botão branco deslizante com a moedinha lima da logo.
 * Área de toque de 64x48dp; desenho de 54x32dp centrado.
 */
interface OnToggleListener { void onToggle(boolean checked); }

class BolsoToggle extends View {
    float dpPx(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
    int dpPx(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
    @Override protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
    boolean checked;
    float frac; // 0 desligado .. 1 ligado (anima com leve overshoot)
    OnToggleListener listener;
    ValueAnimator anim;
    BolsoToggle(Context ctx, boolean initial) {
        super(ctx);
        checked = initial;
        frac = initial ? 1f : 0f;
        setClickable(true);
        setFocusable(true);
        setContentDescription("Saldo oculto ao abrir");
        setOnClickListener(new OnClickListener() {
            public void onClick(View v) { setChecked(!checked, true); }
        });
    }
    void setChecked(boolean value, boolean animate) {
        if (value == checked && animate) return;
        checked = value;
        if (anim != null) anim.cancel();
        if (animate) {
            anim = ValueAnimator.ofFloat(frac, value ? 1f : 0f);
            anim.setDuration(300);
            anim.setInterpolator(new OvershootInterpolator(1.4f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator a) {
                    frac = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        } else {
            frac = value ? 1f : 0f;
            invalidate();
        }
        if (listener != null) listener.onToggle(value);
    }
    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(dpPx(64), dpPx(48)); // toque >= 48dp
    }
    int blend(int a, int b, float f) {
        f = Math.max(0f, Math.min(1f, f));
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float tw = dpPx(54), th = dpPx(32);
        float left = (getWidth() - tw) / 2f, top = (getHeight() - th) / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // trilho: tonal quente desligado -> petróleo ligado
        p.setColor(blend(MainActivity.TRACK_OFF, MainActivity.PRIMARY, frac));
        canvas.drawRoundRect(new RectF(left, top, left + tw, top + th), th / 2f, th / 2f, p);
        // botão branco deslizante (overshoot contido dentro do trilho)
        float thumbR = dpPx(13);
        float cx = left + dpPx(16) + (tw - dpPx(32)) * Math.max(0f, Math.min(1f, frac));
        float cy = top + th / 2f;
        p.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, thumbR, p);
        // a moedinha lima da logo dentro do botão
        p.setColor(MainActivity.ACCENT);
        float coinR = dpPx(4.5f) * (0.75f + 0.25f * Math.max(0f, Math.min(1f, frac)));
        canvas.drawCircle(cx + dpPx(3), cy - dpPx(3), coinR, p);
        // corpo do "b" em miniatura, pra assinar o componente
        p.setColor(MainActivity.PRIMARY);
        canvas.drawRoundRect(new RectF(cx - dpPx(5.5f), cy - dpPx(6), cx - dpPx(2.5f), cy + dpPx(6)),
                dpPx(1.5f), dpPx(1.5f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dpPx(2.2f));
        canvas.drawCircle(cx + dpPx(1.5f), cy + dpPx(2.5f), dpPx(3.6f), p);
        p.setStyle(Paint.Style.FILL);
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(checked);
        if (Build.VERSION.SDK_INT >= 30) {
            info.setStateDescription(checked ? "Ligado" : "Desligado");
        }
    }
}

// ---------- logo bolso. ----------
class LogoView extends View {
    boolean withBg;
    LogoView(Context ctx, boolean withBg) {
        super(ctx);
        this.withBg = withBg;
    }
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h);
        float ox = (w - s) / 2f, oy = (h - s) / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (withBg) {
            p.setColor(MainActivity.PRIMARY);
            canvas.drawRoundRect(new RectF(ox, oy, ox + s, oy + s), s * 0.30f, s * 0.30f, p);
        }
        int fg = withBg ? Color.WHITE : MainActivity.PRIMARY;
        p.setColor(fg);
        canvas.drawRoundRect(new RectF(ox + s * 0.30f, oy + s * 0.20f,
                ox + s * 0.41f, oy + s * 0.80f), s * 0.055f, s * 0.055f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.105f);
        canvas.drawCircle(ox + s * 0.565f, oy + s * 0.615f, s * 0.155f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(MainActivity.ACCENT);
        canvas.drawCircle(ox + s * 0.715f, oy + s * 0.285f, s * 0.075f, p);
    }
}
