package com.dilu.audio;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/** The DiLu headphone mark. Decorative: the moving bars do not measure the sound. */
final class LogoMarkView extends View {
    private static final float[][] BARS={{43,45,72,53,64,1100},{54,38,79,48,69,800},{65,45,72,54,63,1300}};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path band=new Path();
    private final int size;
    private boolean animate;

    LogoMarkView(Context c,int color,int sizeDp){
        super(c);
        size=Ui.dp(c,sizeDp);
        paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(6);paint.setStrokeCap(Paint.Cap.ROUND);
        band.moveTo(26,65);band.lineTo(26,50);band.arcTo(26,22,82,78,180,180,false);band.lineTo(82,65);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void setAnimated(boolean on){if(animate!=on){animate=on;invalidate();}}
    @Override protected void onMeasure(int w,int h){setMeasuredDimension(size,size);}
    @Override protected void onDraw(Canvas canvas){
        canvas.scale(getWidth()/68f,getHeight()/68f);canvas.translate(-20,-16);
        canvas.drawPath(band,paint);
        boolean moving=animate&&ValueAnimator.areAnimatorsEnabled();
        long now=SystemClock.uptimeMillis();
        for(float[] b:BARS){
            float t=moving?(float)(.5-.5*Math.cos(Math.PI*now/b[5])):0;
            canvas.drawLine(b[0],b[1]+(b[3]-b[1])*t,b[0],b[2]+(b[4]-b[2])*t,paint);
        }
        if(moving)postInvalidateOnAnimation();
    }
}
