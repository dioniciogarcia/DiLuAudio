package com.dilu.audio;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Shared look of the phone and TV apps: type, shapes, buttons and sliders. */
final class Ui {
    static final int MATCH=ViewGroup.LayoutParams.MATCH_PARENT, WRAP=ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Typeface[] FONTS=new Typeface[5];

    static int dp(Context c,float n){return Math.round(c.getResources().getDisplayMetrics().density*n);}

    static Typeface font(Context c,int weight){
        int i=weight/100-4;
        if(FONTS[i]==null){int[] ids={R.font.jakarta_regular,R.font.jakarta_medium,R.font.jakarta_semibold,R.font.jakarta_bold,R.font.jakarta_extrabold};FONTS[i]=c.getResources().getFont(ids[i]);}
        return FONTS[i];
    }

    static TextView text(Context c,CharSequence s,float size,float line,int weight,int colorRes){
        TextView t=new TextView(c);t.setText(s);style(t,size,line,weight);t.setTextColor(c.getColor(colorRes));return t;
    }
    static void style(TextView t,float size,float line,int weight){
        t.setTextSize(size);t.setTypeface(font(t.getContext(),weight));
        t.setLetterSpacing(size>=26?-.03f:size==20?-.015f:0);
        t.setFontFeatureSettings("tnum");
        if(Build.VERSION.SDK_INT>=28){t.setIncludeFontPadding(false);t.setLineHeight(Math.round(t.getTextSize()*line/size));}
    }
    static TextView heading(Context c,String s,float size,float line,int weight){
        TextView t=text(c,s,size,line,weight,R.color.ink);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);return t;
    }

    static GradientDrawable shape(int color,float radiusPx){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radiusPx);return d;}
    static GradientDrawable card(Context c,int radiusDp){return shape(c.getColor(R.color.surface),dp(c,radiusDp));}
    static Drawable pressable(Context c,int color,float radiusPx){
        int ink=c.getColor(R.color.ink);
        return new RippleDrawable(ColorStateList.valueOf((ink&0xffffff)|0x33000000),shape(color,radiusPx),shape(0xffffffff,radiusPx));
    }

    static LinearLayout col(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static LinearLayout.LayoutParams size(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    static void add(LinearLayout l,View v,int topDp){LinearLayout.LayoutParams p=size(MATCH,WRAP);p.topMargin=dp(l.getContext(),topDp);l.addView(v,p);}
    static void addWrapped(LinearLayout l,View v,int topDp){LinearLayout.LayoutParams p=size(WRAP,WRAP);p.topMargin=dp(l.getContext(),topDp);l.addView(v,p);}
    static LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,WRAP,1);}
    /** Pushes what follows to the bottom, but keeps at least minDp when the page has to scroll. */
    static void spring(LinearLayout l,int minDp){View v=new View(l.getContext());v.setMinimumHeight(dp(l.getContext(),minDp));l.addView(v,new LinearLayout.LayoutParams(MATCH,WRAP,1));}
    static void gap(LinearLayout row,int widthDp){row.addView(new View(row.getContext()),size(dp(row.getContext(),widthDp),1));}
    static View divider(Context c){View v=new View(c);v.setBackgroundColor(c.getColor(R.color.line));return v;}
    static void addDivider(LinearLayout l,int startDp){LinearLayout.LayoutParams p=size(MATCH,Math.max(1,dp(l.getContext(),1)));p.setMarginStart(dp(l.getContext(),startDp));l.addView(divider(l.getContext()),p);}

    static ImageView icon(Context c,int res,int sizeDp,int color){
        ImageView v=new ImageView(c);v.setImageResource(res);v.setImageTintList(ColorStateList.valueOf(color));
        v.setLayoutParams(size(dp(c,sizeDp),dp(c,sizeDp)));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;
    }
    /** Colored circle with an icon. The view is at least 48dp so small circles keep a full touch target. */
    static ImageView circle(Context c,int res,int circleDp,int iconDp,int fill,int color){
        ImageView v=icon(c,res,iconDp,color);
        int box=Math.max(48,circleDp),ring=dp(c,(box-circleDp)/2f),pad=dp(c,(box-iconDp)/2f);
        v.setBackground(new android.graphics.drawable.InsetDrawable(pressable(c,fill,dp(c,circleDp)/2f),ring));
        v.setPadding(pad,pad,pad,pad);v.setLayoutParams(size(dp(c,box),dp(c,box)));return v;
    }
    static ImageView roundButton(Context c,int res,String label,Runnable r){
        ImageView v=circle(c,res,44,22,c.getColor(R.color.button),c.getColor(R.color.ink));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);v.setContentDescription(label);click(v,r);return v;
    }
    static void click(View v,Runnable r){
        v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->r.run());
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo n){super.onInitializeAccessibilityNodeInfo(host,n);n.setClassName(Button.class.getName());}});
    }

    /** Fully rounded button with an optional icon; label() returns its text view. */
    static LinearLayout button(Context c,String label,int iconRes,boolean primary,int heightDp,Runnable r){
        LinearLayout b=row(c);b.setGravity(Gravity.CENTER);b.setMinimumHeight(dp(c,heightDp));b.setPadding(dp(c,20),dp(c,10),dp(c,20),dp(c,10));
        int fill=c.getColor(primary?R.color.primary:R.color.button),text=primary?R.color.on_primary:R.color.ink;
        b.setBackground(pressable(c,fill,dp(c,heightDp)/2f));
        if(iconRes!=0){b.addView(icon(c,iconRes,22,c.getColor(text)));gap(b,10);}
        TextView t=text(c,label,primary&&heightDp>=60?18:16,24,700,text);t.setGravity(Gravity.CENTER);t.setTag("label");b.addView(t,size(WRAP,WRAP));
        click(b,r);return b;
    }
    static TextView label(View button){return button.findViewWithTag("label");}
    static void enable(View v,boolean on){if(v.isEnabled()!=on){v.setEnabled(on);v.setAlpha(on?1:.45f);}}
    static void setText(TextView t,CharSequence s){if(!s.toString().contentEquals(t.getText()))t.setText(s);}
    static void show(View v,boolean on){int x=on?View.VISIBLE:View.GONE;if(v.getVisibility()!=x)v.setVisibility(x);}

    private static LayerDrawable track(Context c){
        float r=dp(c,4);GradientDrawable back=shape(c.getColor(R.color.track),r),fill=shape(c.getColor(R.color.accent),r);
        LayerDrawable d=new LayerDrawable(new Drawable[]{back,new ClipDrawable(fill,Gravity.START,ClipDrawable.HORIZONTAL)});
        d.setId(0,android.R.id.background);d.setId(1,android.R.id.progress);
        for(int i=0;i<2;i++){d.setLayerHeight(i,dp(c,8));d.setLayerGravity(i,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);}
        return d;
    }
    static SeekBar slider(Context c,int max,String label){
        SeekBar s=new SeekBar(c);s.setMax(max);s.setProgressDrawable(track(c));
        GradientDrawable thumb=new GradientDrawable();thumb.setShape(GradientDrawable.OVAL);thumb.setColor(c.getColor(R.color.ink));thumb.setSize(dp(c,26),dp(c,26));
        s.setThumb(thumb);s.setThumbOffset(0);s.setSplitTrack(false);s.setBackground(null);s.setPadding(0,0,0,0);s.setMinimumHeight(dp(c,48));s.setContentDescription(label);return s;
    }
    /** Read-only progress line, 0 to 1000. */
    static ProgressLine line(Context c){return new ProgressLine(c);}
    static final class ProgressLine extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);private int value;
        ProgressLine(Context c){super(c);setMinimumHeight(dp(c,8));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void set(long done,long goal){int v=(int)Math.max(0,Math.min(1000,goal<=0?0:done*1000/goal));if(v!=value){value=v;invalidate();}}
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),dp(getContext(),8));}
        @Override protected void onDraw(android.graphics.Canvas c){float r=getHeight()/2f;paint.setColor(getContext().getColor(R.color.track));c.drawRoundRect(0,0,getWidth(),getHeight(),r,r,paint);if(value>0){paint.setColor(getContext().getColor(R.color.accent));c.drawRoundRect(0,0,Math.max(getHeight(),getWidth()*value/1000f),getHeight(),r,r,paint);}}
    }

    /** TV button: light fill and an accent ring while the remote is on it. */
    static LinearLayout tvButton(Context c,String label,int iconRes,Runnable r){
        LinearLayout b=row(c);b.setPadding(dp(c,27),dp(c,6),dp(c,27),dp(c,6));b.setMinimumHeight(dp(c,57));
        GradientDrawable ring=shape(0,dp(c,29));ring.setStroke(dp(c,3),c.getColor(R.color.accent));
        LayerDrawable on=new LayerDrawable(new Drawable[]{ring,shape(c.getColor(R.color.ink),dp(c,23))});on.setLayerInset(1,dp(c,6),dp(c,6),dp(c,6),dp(c,6));
        LayerDrawable off=new LayerDrawable(new Drawable[]{shape(c.getColor(R.color.button),dp(c,23))});off.setLayerInset(0,dp(c,6),dp(c,6),dp(c,6),dp(c,6));
        StateListDrawable bg=new StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},on);bg.addState(new int[0],off);b.setBackground(bg);
        ColorStateList ink=new ColorStateList(new int[][]{{android.R.attr.state_focused},{}},new int[]{0xff0f172a,c.getColor(R.color.ink)});
        ImageView i=icon(c,iconRes,18,0);i.setImageTintList(ink);i.setDuplicateParentStateEnabled(true);b.addView(i);gap(b,9);
        TextView t=text(c,label,16,22,700,R.color.ink);t.setTextColor(ink);t.setDuplicateParentStateEnabled(true);b.addView(t,size(WRAP,WRAP));
        click(b,r);return b;
    }
}
