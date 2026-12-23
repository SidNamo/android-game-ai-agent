package com.sidnamo.aiagent;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;

/**
 * Score rectangle editor. Like {@link MarkerEditor}: two small non-modal accessibility overlay windows
 * (panel and rectangle). Touches on them never reach the game; the rest of the game stays live.
 * Drag inside the rectangle to move it, drag its lower-right corner to resize it.
 */
final class ScoreEditor {
    /**
     * What the rectangle is for (1.0.12: also the death region, 1.0.13: the learning view). Only the
     * text, colour and size limits differ; the safety behaviour is the same for every purpose.
     */
    record Style(String hint,String description,String clearLabel,int color,ScoreRegion.Rect initial,float maxWidth,float maxHeight){
        static final Style SCORE=new Style("점수 숫자를 사각형으로 덮으세요 · 확인=읽기 시험","점수 영역","지정 해제",0xffffeb3b,new ScoreRegion.Rect(.36f,.06f,.64f,.13f),.8f,.5f);
        static final Style VIEW=new Style("AI 가 볼 화면 범위를 덮으세요 · 확인=AI 입력 미리보기","학습 범위","지정 해제",0xff69f0ae,new ScoreRegion.Rect(.05f,.1f,.95f,.95f),1f,1f);
        static final Style DEATH=new Style("죽었을 때만 보이는 부분(결과 패널·다시 하기 버튼)을 덮으세요 · 확인=일치 시험","죽음 영역","죽음 해제",0xffff5252,new ScoreRegion.Rect(.25f,.35f,.75f,.6f),1f,1f);
    }
    interface SaveListener{void save(ScoreRegion.Rect region);}
    interface CheckListener{void check(ScoreRegion.Rect region);}
    /** 1.0.16: the digits the user sees now, to label the glyphs inside the rectangle. */
    interface LearnListener{void learn(ScoreRegion.Rect region,String digits);}
    private final Context context;
    private final WindowManager wm;
    private final Rect bounds;
    private final LinearLayout panel;
    private final TextView status,typed;
    private final StringBuilder digits=new StringBuilder();
    private final java.util.List<Button> keys=new java.util.ArrayList<>();
    private Button learn;
    private final Button save,clear,check;
    private final Box box;
    private final ImageView previewView;
    private Bitmap previewBitmap;
    private final WindowManager.LayoutParams panelParams,boxParams;
    private float left,top,right,bottom;
    private final boolean hadRegion;
    private final Style style;
    private boolean closed,panelAdded,boxAdded,saving,checking;

    ScoreEditor(Context context,Rect bounds,ScoreRegion.Rect existing,SaveListener onSave,Runnable onClear,CheckListener onCheck,LearnListener onLearn,Runnable onCancel){
        this(context,Style.SCORE,bounds,existing,onSave,onClear,onCheck,onLearn,onCancel);
    }
    ScoreEditor(Context context,Style style,Rect bounds,ScoreRegion.Rect existing,SaveListener onSave,Runnable onClear,CheckListener onCheck,Runnable onCancel){
        this(context,style,bounds,existing,onSave,onClear,onCheck,null,onCancel);
    }
    private ScoreEditor(Context context,Style style,Rect bounds,ScoreRegion.Rect existing,SaveListener onSave,Runnable onClear,CheckListener onCheck,LearnListener onLearn,Runnable onCancel){
        this.context=context;this.style=style;this.bounds=new Rect(bounds);wm=context.getSystemService(WindowManager.class);
        ScoreRegion.Rect r=existing!=null?existing:style.initial();
        left=r.left();top=r.top();right=r.right();bottom=r.bottom();
        panel=new LinearLayout(context);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(5),dp(3),dp(5),dp(3));panel.setBackgroundColor(0xe6222222);
        status=new TextView(context);status.setTextSize(12);status.setTextColor(Color.WHITE);panel.addView(status);
        previewView=new ImageView(context);previewView.setVisibility(View.GONE);previewView.setScaleType(ImageView.ScaleType.FIT_START);
        panel.addView(previewView,new LinearLayout.LayoutParams(dp(128),dp(128)));
        typed=new TextView(context);
        var row=new LinearLayout(context);
        save=button("저장");check=button("확인");clear=button(style.clearLabel());Button cancel=button("취소");
        row.addView(save,new LinearLayout.LayoutParams(0,-2,1));row.addView(check);row.addView(clear);row.addView(cancel);panel.addView(row);
        hadRegion=existing!=null;clear.setEnabled(hadRegion);
        save.setOnClickListener(v->{if(!saving&&!checking&&!closed)onSave.save(current());});
        // Reads the score once with the current rectangle (screenshot + region OCR); nothing is saved.
        check.setOnClickListener(v->{if(!saving&&!checking&&!closed)onCheck.check(current());});
        clear.setOnClickListener(v->{if(!saving&&!checking&&!closed)onClear.run();});
        cancel.setOnClickListener(v->{if(!closed)onCancel.run();});
        if(onLearn!=null){
            // Digit keypad made of plain buttons: the panel stays non-focusable (no soft keyboard, no focus
            // taken from the game) and its touches never reach the game.
            typed.setTextSize(12);typed.setTextColor(Color.WHITE);
            for(int kr=0;kr<2;kr++){
                var keyRow=new LinearLayout(context);
                for(int d=kr*5;d<kr*5+5;d++){
                    final char ch=(char)('0'+d);Button k=button(String.valueOf(ch));
                    k.setOnClickListener(v->{if(!closed&&digits.length()<7){digits.append(ch);showTyped();}});
                    keys.add(k);keyRow.addView(k,new LinearLayout.LayoutParams(0,-2,1));
                }
                panel.addView(keyRow);
            }
            var learnRow=new LinearLayout(context);
            Button back=button("⌫");back.setOnClickListener(v->{if(!closed&&digits.length()>0){digits.setLength(digits.length()-1);showTyped();}});
            keys.add(back);
            learn=button("숫자 학습");
            learn.setOnClickListener(v->{if(!saving&&!checking&&!closed&&digits.length()>0)onLearn.learn(current(),digits.toString());});
            learnRow.addView(typed,new LinearLayout.LayoutParams(0,-2,1));learnRow.addView(back);learnRow.addView(learn);
            panel.addView(learnRow);
            showTyped();
        }
        panelParams=params(Math.min(bounds.width(),dp(300)),WindowManager.LayoutParams.WRAP_CONTENT);
        panelParams.x=bounds.left;panelParams.y=bounds.top+bounds.height()/3;
        box=new Box();boxParams=params(1,1);place();
        try{
            wm.addView(box,boxParams);boxAdded=true;
            wm.addView(panel,panelParams);panelAdded=true;
            updateStatus();
        }catch(RuntimeException failure){close();throw failure;}
    }
    private int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
    private Button button(String label){Button b=new Button(context);b.setText(label);b.setTextSize(12);b.setMinWidth(0);b.setMinimumWidth(0);return b;}
    private WindowManager.LayoutParams params(int w,int h){
        var p=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;
        // Position in raw screen coordinates (same as the game bounds and gestures): do not avoid
        // the status bar or the camera cutout, otherwise the top of the game cannot be reached.
        p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;p.setFitInsetsTypes(0);
        return p;
    }
    /** 1.0.19: our window root views (rectangle and panel), for Android 13 capture hiding/masking. */
    java.util.List<View> views(){
        var out=new java.util.ArrayList<View>();
        if(closed)return out;
        if(boxAdded)out.add(box);
        if(panelAdded)out.add(panel);
        return out;
    }
    ScoreRegion.Rect current(){return new ScoreRegion.Rect(left,top,right,bottom);}
    boolean sameBounds(Rect current){return bounds.equals(current);}
    private void place(){
        boxParams.x=bounds.left+Math.round(left*bounds.width());
        boxParams.y=bounds.top+Math.round(top*bounds.height());
        boxParams.width=Math.max(dp(24),Math.round((right-left)*bounds.width()));
        boxParams.height=Math.max(dp(18),Math.round((bottom-top)*bounds.height()));
    }
    private void updateStatus(){
        status.setText(String.format(java.util.Locale.ROOT,"%s · 위치 %d%%,%d%% · 크기 %dx%d%%",style.hint(),
            Math.round(left*100),Math.round(top*100),Math.round((right-left)*100),Math.round((bottom-top)*100)));
    }
    void saving(boolean value,String message){saving=value;enable();if(message!=null)status.setText(message);}
    /** message!=null: a check is running (buttons and rectangle locked); null: unlock without changing text. */
    void checking(String message){checking=message!=null;enable();if(message!=null)status.setText(message);}
    /** Result of a check, kept until the rectangle moves. */
    void checked(String message){checking=false;enable();if(message!=null)status.setText(message);}
    /** Check result with the background-removed preview (null hides it); the editor owns and recycles the image. */
    void checked(String message,Bitmap image){
        checked(message);
        // Score digits (1.0.16): wide, short background-removed strip instead of the square 64x64 view preview.
        if(image!=null)previewView.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(48)));
        preview(image);
    }
    /** Clears the typed digits after a successful learn. */
    void learned(String message){digits.setLength(0);showTyped();checked(message);}
    private void showTyped(){
        typed.setText(digits.length()==0?"보이는 점수 입력":"입력: "+digits);
        if(learn!=null)learn.setEnabled(!saving&&!checking&&digits.length()>0);
    }
    private void enable(){
        boolean idle=!saving&&!checking;save.setEnabled(idle);check.setEnabled(idle);clear.setEnabled(idle&&hadRegion);
        for(Button k:keys)k.setEnabled(idle);
        if(learn!=null)learn.setEnabled(idle&&digits.length()>0);
    }
    private void remove(View view){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}}
    /** Shows a small image (e.g. the 64x64 the AI would see) under the text; the editor owns and recycles it. */
    void preview(Bitmap bitmap){
        if(closed){if(bitmap!=null)bitmap.recycle();return;}
        Bitmap old=previewBitmap;previewBitmap=bitmap;
        var d=new android.graphics.drawable.BitmapDrawable(context.getResources(),bitmap);d.setFilterBitmap(false);
        previewView.setImageDrawable(d);previewView.setVisibility(bitmap==null?View.GONE:View.VISIBLE);
        if(old!=null&&old!=bitmap)old.recycle();
    }
    void close(){
        if(closed)return;closed=true;if(boxAdded)remove(box);if(panelAdded)remove(panel);
        previewView.setImageDrawable(null);if(previewBitmap!=null){previewBitmap.recycle();previewBitmap=null;}
    }
    private final class Box extends View{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        float sx,sy,l,t,r,b;boolean resize;
        Box(){super(context);setContentDescription(style.description());}
        @Override protected void onDraw(Canvas c){
            paint.setStyle(Paint.Style.FILL);paint.setColor(style.color()&0x00ffffff|0x33000000);c.drawRect(0,0,getWidth(),getHeight(),paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(style.color());
            c.drawRect(dp(1),dp(1),getWidth()-dp(1),getHeight()-dp(1),paint);
            paint.setStyle(Paint.Style.FILL);int k=Math.min(dp(16),Math.min(getWidth(),getHeight())/2);
            c.drawRect(getWidth()-k,getHeight()-k,getWidth(),getHeight(),paint);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(closed||saving||checking)return true;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    sx=e.getRawX();sy=e.getRawY();l=left;t=top;r=right;b=bottom;
                    int k=Math.max(dp(22),Math.min(getWidth(),getHeight())/2);
                    resize=e.getX()>=getWidth()-k&&e.getY()>=getHeight()-k;return true;
                case MotionEvent.ACTION_MOVE:case MotionEvent.ACTION_UP:
                    float dx=(e.getRawX()-sx)/bounds.width(),dy=(e.getRawY()-sy)/bounds.height();
                    if(resize){
                        right=Math.max(l+.03f,Math.min(Math.min(1,l+style.maxWidth()),r+dx));
                        bottom=Math.max(t+.02f,Math.min(Math.min(1,t+style.maxHeight()),b+dy));
                    }else{
                        float w=r-l,h=b-t;
                        left=Math.max(0,Math.min(1-w,l+dx));top=Math.max(0,Math.min(1-h,t+dy));right=left+w;bottom=top+h;
                    }
                    place();try{wm.updateViewLayout(this,boxParams);}catch(RuntimeException ignored){}
                    invalidate();updateStatus();
                    if(previewBitmap!=null&&style==Style.SCORE)preview(null);
                    if(e.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
