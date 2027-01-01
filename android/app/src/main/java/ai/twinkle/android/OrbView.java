package ai.twinkle.android;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator animator;
    private float phase;

    OrbView(Context context) {
        super(context);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        animator.setDuration(6500);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> {
            phase = (float) value.getAnimatedValue();
            invalidate();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!animator.isStarted()) animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float radius = Math.min(getWidth(), getHeight()) * .34f;
        paint.setShader(new RadialGradient(cx, cy, radius * 1.65f,
                new int[]{0x9933D9FF, 0x333C83FF, 0x003144FF}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius * 1.65f, paint);
        paint.setShader(new RadialGradient(cx - radius * .28f, cy - radius * .33f, radius * 1.5f,
                new int[]{0xFFB7F6FF, 0xFF2FB8F2, 0xFF1747C8, 0xFF08152E},
                new float[]{0f, .22f, .68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius * (1f + .025f * (float) Math.sin(phase)), paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(0xAA72E9FF);
        canvas.save();
        canvas.rotate((float) Math.toDegrees(phase), cx, cy);
        canvas.drawOval(cx - radius * 1.35f, cy - radius * .42f,
                cx + radius * 1.35f, cy + radius * .42f, paint);
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx + (float) Math.cos(phase) * radius * 1.35f,
                cy + (float) Math.sin(phase) * radius * .42f, 5f, paint);
    }
}
