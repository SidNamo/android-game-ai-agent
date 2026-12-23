package com.sidnamo.aiagent;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Separate touchable windows: only markers and the compact panel intercept touches. */
final class MarkerEditor {
    private static final class Draft{
        MarkerLayout.Kind kind;float x,y,radius;byte[] original;int size,hold,gap;Handle handle;
        /** 1.0.21 per-direction reward in tenths (-20..20), one per kind direction. */
        byte[] rewards;
        Draft(MarkerLayout.Kind k,float x,float y,float radius,byte[] original,int size,int hold,int gap,byte[] rewards){
            this.kind=k;this.x=x;this.y=y;this.radius=radius;this.original=original;this.size=size;this.hold=hold;this.gap=gap;
            this.rewards=java.util.Arrays.copyOf(rewards==null?new byte[0]:rewards,k.directions.length);
        }
    }
    private final Context context;
    private final WindowManager wm;
    private final Rect bounds;
    /** 1.0.20: same rule as save and dispatch (system gesture areas / status bar, not fixed fractions). */
    private final TouchZone.Range zone;
    private final ArrayList<Draft> drafts=new ArrayList<>();
    private final LinearLayout panel;
    private final TextView status;
    private final Button typeButton,add,delete,save;
    private final ScrollView typeMenu;
    private final Button[] typeChoices;
    private boolean typeMenuOpen;
    private final Setting radius,size,hold,gap;
    /** 1.0.21 reward row: direction selector, value, -0.1 / +0.1. */
    private final LinearLayout rewardRow;
    private final Button rewardDirection,rewardMinus,rewardPlus;
    private final TextView rewardValue;
    private int rewardIndex;
    private int selected=-1;
    private boolean saving,closed,panelAdded;
    private final WindowManager.LayoutParams panelParams;

    MarkerEditor(Context context,Rect bounds,TouchZone.Range zone,MarkerLayout existing,Runnable onSave,Runnable onCancel){
        this.context=context;this.bounds=new Rect(bounds);this.zone=zone;wm=context.getSystemService(WindowManager.class);
        panel=new LinearLayout(context);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(5),dp(3),dp(5),dp(3));panel.setBackgroundColor(0xe6222222);
        status=new TextView(context);status.setTextSize(12);status.setTextColor(Color.WHITE);panel.addView(status);
        panelParams=params(Math.min(bounds.width(),dp(330)),WindowManager.LayoutParams.WRAP_CONTENT);
        panelParams.x=bounds.left;panelParams.y=bounds.top;
        status.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int left,top;
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();left=panelParams.x;top=panelParams.y;return true;
                    case MotionEvent.ACTION_MOVE:
                        panelParams.x=Math.max(bounds.left,Math.min(bounds.right-panel.getWidth(),left+Math.round(e.getRawX()-x)));
                        panelParams.y=Math.max(bounds.top,Math.min(bounds.bottom-panel.getHeight(),top+Math.round(e.getRawY()-y)));
                        wm.updateViewLayout(panel,panelParams);return true;
                    default:return true;
                }
            }
        });
        var row=new LinearLayout(context);
        typeButton=button("종류 선택");row.addView(typeButton,new LinearLayout.LayoutParams(0,-2,1));
        add=button("추가");row.addView(add);delete=button("삭제");row.addView(delete);panel.addView(row);
        // Keep the selector in the existing accessibility overlay window. Spinner popups
        // create a separate window and can steal the active accessibility root.
        typeMenu=new ScrollView(context);
        typeMenu.setFillViewport(false);typeMenu.setVisibility(View.GONE);
        var choices=new LinearLayout(context);choices.setOrientation(LinearLayout.VERTICAL);
        var kinds=MarkerLayout.Kind.values();typeChoices=new Button[kinds.length];
        LinearLayout choiceRow=null;
        for(int i=0;i<kinds.length;i++){
            if(i%2==0){choiceRow=new LinearLayout(context);choices.addView(choiceRow);}
            final var kind=kinds[i];Button choice=button(kind.label);typeChoices[i]=choice;
            choice.setAllCaps(false);choice.setOnClickListener(v->changeKind(kind));
            choiceRow.addView(choice,new LinearLayout.LayoutParams(0,-2,1));
        }
        typeMenu.addView(choices,new ScrollView.LayoutParams(-1,-2));
        panel.addView(typeMenu,new LinearLayout.LayoutParams(-1,Math.min(dp(240),Math.max(dp(48),bounds.height()-dp(145)))));
        typeButton.setOnClickListener(v->{
            if(closed||saving||selected<0)return;
            typeMenuOpen=!typeMenuOpen;refreshSettings();
        });
        radius=new Setting("드래그 거리",3,20,"%",p->{if(selected>=0){var d=drafts.get(selected);d.radius=p/100f;keepInside(d);updateStatus();}});
        size=new Setting("마커 크기",24,80,"dp",p->{if(selected>=0){var d=drafts.get(selected);d.size=p;position(d);}});
        hold=new Setting("누르는 시간",100,1500,"ms",p->{if(selected>=0)drafts.get(selected).hold=p;});
        gap=new Setting("두 터치 간격",40,300,"ms",p->{if(selected>=0)drafts.get(selected).gap=p;});
        rewardRow=new LinearLayout(context);rewardRow.setGravity(Gravity.CENTER_VERTICAL);
        rewardDirection=button("방향");rewardRow.addView(rewardDirection);
        rewardValue=new TextView(context);rewardValue.setTextSize(13);rewardValue.setTextColor(Color.WHITE);rewardValue.setGravity(Gravity.CENTER);
        rewardRow.addView(rewardValue,new LinearLayout.LayoutParams(0,-2,1));
        rewardMinus=button(" − ");rewardPlus=button(" + ");rewardRow.addView(rewardMinus);rewardRow.addView(rewardPlus);
        panel.addView(rewardRow);
        rewardDirection.setOnClickListener(v->{
            if(closed||saving||selected<0)return;
            var d=drafts.get(selected);rewardIndex=(rewardIndex+1)%d.kind.directions.length;refreshSettings();
        });
        rewardMinus.setOnClickListener(v->stepReward(-1));
        rewardPlus.setOnClickListener(v->stepReward(1));
        var bottom=new LinearLayout(context);save=button("저장");Button cancel=button("취소");
        bottom.addView(save,new LinearLayout.LayoutParams(0,-2,1));bottom.addView(cancel);panel.addView(bottom);
        add.setOnClickListener(v->{
            var kind=MarkerLayout.Kind.TAP;
            if(slots()+kind.directions.length>MarkerLayout.LIMIT){status.setText("행동 슬롯 최대 "+MarkerLayout.LIMIT+"개");return;}
            // Offset new markers so previously added markers remain selectable.
            float offset=(drafts.size()%7-3)*.035f;
            var d=new Draft(kind,.5f+offset,.55f,.12f,null,MarkerLayout.DEFAULT_SIZE,MarkerLayout.DEFAULT_HOLD,MarkerLayout.DEFAULT_GAP,null);
            float[] c=TouchZone.clamp(zone,kind,d.x,d.y,d.radius);d.x=c[0];d.y=c[1];
            try{attach(d);drafts.add(d);select(drafts.size()-1);}catch(RuntimeException failure){status.setText("마커 추가 실패");}
        });
        delete.setOnClickListener(v->{if(selected>=0){var d=drafts.remove(selected);remove(d.handle);select(-1);}});
        save.setOnClickListener(v->{if(!saving)onSave.run();});cancel.setOnClickListener(v->onCancel.run());
        try{
            for(var m:existing.markers()){
                var d=new Draft(m.kind(),m.x(),m.y(),m.radius(),m.patch().clone(),m.size(),m.hold(),m.gap(),m.rewards());
                attach(d);drafts.add(d);
            }
            wm.addView(panel,panelParams);panelAdded=true;select(-1);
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
    private void attach(Draft d){
        d.handle=new Handle(d);d.handle.p=params(dp(d.size),dp(d.size));place(d);
        wm.addView(d.handle,d.handle.p);
    }
    private void place(Draft d){
        var p=d.handle.p;p.width=p.height=dp(d.size);
        p.x=bounds.left+Math.round(d.x*bounds.width())-p.width/2;
        p.y=bounds.top+Math.round(d.y*bounds.height())-p.height/2;
    }
    /** Moves the centre back inside the allowed range after a radius or kind change (drag ends included). */
    private void keepInside(Draft d){
        if(TouchZone.allowed(zone,d.kind,d.x,d.y,d.radius))return;
        float[] c=TouchZone.clamp(zone,d.kind,d.x,d.y,d.radius);
        if(c[0]!=d.x||c[1]!=d.y){d.original=null;d.x=c[0];d.y=c[1];if(d.handle!=null&&d.handle.p!=null)position(d);}
    }
    private void position(Draft d){place(d);wm.updateViewLayout(d.handle,d.handle.p);d.handle.invalidate();}
    private void remove(View view){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}}
    void close(){if(closed)return;closed=true;for(var d:drafts)remove(d.handle);if(panelAdded)remove(panel);}
    boolean sameBounds(Rect current){return bounds.equals(current);}
    /** 1.0.19: our window root views (markers and panel), for Android 13 capture hiding/masking. */
    java.util.List<View> views(){
        var out=new ArrayList<View>();
        if(closed)return out;
        for(var d:drafts)if(d.handle!=null)out.add(d.handle);
        if(panelAdded)out.add(panel);
        return out;
    }
    private int slots(){int n=0;for(var d:drafts)n+=d.kind.directions.length;return n;}
    private void stepReward(int delta){
        if(closed||saving||selected<0)return;
        var d=drafts.get(selected);
        if(rewardIndex>=d.rewards.length)rewardIndex=0;
        d.rewards[rewardIndex]=(byte)Math.max(MarkerLayout.REWARD_MIN,Math.min(MarkerLayout.REWARD_MAX,d.rewards[rewardIndex]+delta));
        refreshSettings();d.handle.invalidate();
    }
    private void select(int i){
        if(i!=selected)rewardIndex=0;
        selected=i;typeMenuOpen=false;
        refreshSettings();updateStatus();for(var d:drafts)d.handle.invalidate();
    }
    private void changeKind(MarkerLayout.Kind kind){
        if(closed||saving||selected<0||!typeMenuOpen)return;
        Draft d=drafts.get(selected);
        if(slots()-d.kind.directions.length+kind.directions.length>MarkerLayout.LIMIT){
            status.setText("행동 슬롯 한도 · 기존 종류 유지");return;
        }
        // Rewards follow the directions they belong to only while the direction list stays the same.
        if(d.kind.directions.length!=kind.directions.length||!java.util.Arrays.deepEquals(d.kind.directions,kind.directions))d.rewards=new byte[kind.directions.length];
        rewardIndex=0;
        d.kind=kind;d.handle.setContentDescription(kind.label);keepInside(d);d.handle.invalidate();
        typeMenuOpen=false;refreshSettings();updateStatus();
    }
    private void refreshSettings(){
        boolean enabled=!saving&&selected>=0;
        Draft d=selected<0?null:drafts.get(selected);
        if(!enabled)typeMenuOpen=false;
        boolean settings=d!=null&&!typeMenuOpen;
        radius.show(settings&&(d.kind.directions[0][0]!=0||d.kind.directions[0][1]!=0),d==null?12:Math.round(d.radius*100),enabled);
        size.show(settings,d==null?44:d.size,enabled);
        hold.show(settings&&d.kind==MarkerLayout.Kind.HOLD,d==null?350:d.hold,enabled);
        gap.show(settings&&d.kind==MarkerLayout.Kind.DOUBLE,d==null?50:d.gap,enabled);
        rewardRow.setVisibility(settings?View.VISIBLE:View.GONE);
        if(d!=null){
            if(rewardIndex>=d.rewards.length)rewardIndex=0;
            int v=d.rewards[rewardIndex];
            rewardDirection.setText(MarkerLayout.symbol(d.kind,rewardIndex)+(d.kind.directions.length>1?" ▸":""));
            rewardDirection.setEnabled(enabled&&d.kind.directions.length>1);
            rewardValue.setText("보상 "+MarkerLayout.value(v));
            rewardMinus.setEnabled(enabled&&v>MarkerLayout.REWARD_MIN);rewardPlus.setEnabled(enabled&&v<MarkerLayout.REWARD_MAX);
        }
        typeButton.setText(d==null?"종류 선택":d.kind.label+(typeMenuOpen?" ▴":" ▾"));
        typeButton.setEnabled(enabled);add.setEnabled(!saving);delete.setEnabled(enabled);save.setEnabled(!saving);
        typeMenu.setVisibility(typeMenuOpen?View.VISIBLE:View.GONE);
        if(d!=null)for(var k:MarkerLayout.Kind.values()){
            var choice=typeChoices[k.ordinal()];
            choice.setText((d.kind==k?"✓ ":"")+k.label);
            choice.setEnabled(enabled&&slots()-d.kind.directions.length+k.directions.length<=MarkerLayout.LIMIT);
        }
        // Expansion near a screen edge must not place the selection list off-screen.
        panel.post(()->{
            if(closed||!panelAdded||!panel.isAttachedToWindow())return;
            int y=Math.max(bounds.top,Math.min(bounds.bottom-panel.getHeight(),panelParams.y));
            if(y!=panelParams.y){panelParams.y=y;wm.updateViewLayout(panel,panelParams);}
        });
    }
    private void updateStatus(){status.setText("마커 "+drafts.size()+"개 · 행동 "+slots()+"/"+MarkerLayout.LIMIT+" · 제목 끌어서 이동");}
    void saving(boolean value,String message){saving=value;refreshSettings();if(message==null)updateStatus();else status.setText(message);}
    MarkerLayout result(PixelTemplateControls.Frame frame){
        var out=new MarkerLayout();
        for(var d:drafts){
            byte[] patch=d.original!=null?d.original:MarkerLayout.patch(frame,d.x,d.y);
            if(patch==null||!out.add(new MarkerLayout.Marker(d.kind,d.x,d.y,d.radius,patch,d.size,d.hold,d.gap,d.rewards),zone))return null;
        }
        return out;
    }
    private interface Changed{void accept(int value);}
    private final class Setting{
        final LinearLayout row;final TextView label;final SeekBar seek;final int min;final String name,unit;
        Setting(String name,int min,int max,String unit,Changed changed){
            this.name=name;this.min=min;this.unit=unit;
            row=new LinearLayout(context);row.setGravity(Gravity.CENTER_VERTICAL);
            label=new TextView(context);label.setTextSize(12);label.setTextColor(Color.WHITE);row.addView(label);
            seek=new SeekBar(context);seek.setMax(max-min);row.addView(seek,new LinearLayout.LayoutParams(0,-2,1));
            panel.addView(row);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
                public void onProgressChanged(SeekBar b,int p,boolean fromUser){
                    int value=p+min;label.setText(name+" "+value+unit);
                    if(fromUser&&!saving)changed.accept(value);
                }
            });
        }
        void show(boolean visible,int value,boolean enabled){row.setVisibility(visible?View.VISIBLE:View.GONE);seek.setEnabled(enabled);seek.setProgress(value-min);label.setText(name+" "+value+unit);}
    }
    private final class Handle extends View{
        final Draft d;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);WindowManager.LayoutParams p;
        float startX,startY,x,y;boolean dragging;
        Handle(Draft d){super(context);this.d=d;setContentDescription(d.kind.label);}
        @Override protected void onDraw(Canvas c){
            float cx=getWidth()/2f,cy=getHeight()/2f;
            paint.setColor(selected>=0&&drafts.get(selected)==d?0xe61976d2:0xc0008577);c.drawCircle(cx,cy,Math.min(cx,cy)-1,paint);
            paint.setColor(Color.WHITE);paint.setStrokeWidth(dp(2));
            for(int[] dir:d.kind.directions){
                float norm=(float)Math.max(1,Math.hypot(dir[0],dir[1]));
                c.drawLine(cx,cy,cx+dir[0]*cx*.78f/norm,cy+dir[1]*cy*.78f/norm,paint);
            }
            paint.setTextSize(Math.max(dp(10),cx*.55f));paint.setTextAlign(Paint.Align.CENTER);
            String symbol=switch(d.kind){case TAP->"◎";case HOLD->"H";case DOUBLE->"2×";case FOUR->"✥";case EIGHT->"✳";case VERTICAL->"↕";case HORIZONTAL->"↔";case UP->"↑";case DOWN->"↓";case LEFT->"←";case RIGHT->"→";};
            c.drawText((drafts.indexOf(d)+1)+symbol,cx,cy+paint.getTextSize()*.3f,paint);
            // 1.0.21: non-zero direction rewards, small, under the label ("↓-1").
            var label=new StringBuilder();
            for(int i=0;i<d.rewards.length;i++)if(d.rewards[i]!=0)label.append(label.length()>0?" ":"").append(MarkerLayout.symbol(d.kind,i)).append(MarkerLayout.value(d.rewards[i]));
            if(label.length()>0){
                paint.setTextSize(Math.max(dp(8),cx*.32f));paint.setColor(0xffffeb3b);
                c.drawText(label.toString(),cx,cy+cy*.72f,paint);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(saving||closed)return true;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    select(drafts.indexOf(d));startX=e.getRawX();startY=e.getRawY();x=d.x;y=d.y;dragging=false;return true;
                case MotionEvent.ACTION_MOVE:case MotionEvent.ACTION_UP:
                    float dx=e.getRawX()-startX,dy=e.getRawY()-startY;
                    if(Math.hypot(dx,dy)>dp(3))dragging=true;
                    if(dragging){
                        float[] c=TouchZone.clamp(zone,d.kind,x+dx/bounds.width(),y+dy/bounds.height(),d.radius);
                        float nx=c[0],ny=c[1];
                        if(nx!=d.x||ny!=d.y){d.original=null;d.x=nx;d.y=ny;position(d);}
                    }
                    if(e.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
