package com.sidnamo.aiagent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.22 round-score graph: x = round number, y = score. Faint dots (or min–max bars when many rounds share
 * a column) for each round, the 100-round moving average (orange line), the best so far (green line) and
 * dotted vertical lines where reward settings / buttons / the learning view changed. Display only.
 */
final class EpisodeGraphView extends View {
    private EpisodeLog.Range range;
    private List<EpisodeLog.Mark> marks=List.of();
    private String title="";
    private final Paint dot=new Paint(Paint.ANTI_ALIAS_FLAG),bar=new Paint(),avg=new Paint(Paint.ANTI_ALIAS_FLAG),best=new Paint(Paint.ANTI_ALIAS_FLAG),
        mark=new Paint(),text=new Paint(Paint.ANTI_ALIAS_FLAG),axis=new Paint();
    private final float density;

    EpisodeGraphView(Context c){
        super(c);
        density=c.getResources().getDisplayMetrics().density;
        dot.setColor(0x9990caf9);
        bar.setColor(0x5590caf9);bar.setStrokeWidth(Math.max(1,density));
        avg.setColor(0xffffa726);avg.setStyle(Paint.Style.STROKE);avg.setStrokeWidth(2*density);
        best.setColor(0xff66bb6a);best.setStyle(Paint.Style.STROKE);best.setStrokeWidth(1.5f*density);
        mark.setColor(0xaaffffff);mark.setStyle(Paint.Style.STROKE);mark.setStrokeWidth(Math.max(1,density));
        mark.setPathEffect(new DashPathEffect(new float[]{3*density,3*density},0));
        text.setColor(0xffffffff);text.setTextSize(9*density);
        axis.setColor(0x66ffffff);axis.setStrokeWidth(1);
        setBackgroundColor(0xcc202020);
    }
    void show(EpisodeLog.Range r,List<EpisodeLog.Mark> m,String head){range=r;marks=m==null?List.of():m;title=head==null?"":head;invalidate();}

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight(),line=text.getTextSize()*1.2f;
        c.drawText(title,4*density,line,text);
        var r=range;
        if(r==null||r.scores().length==0){c.drawText("기록 없음 · 판이 끝나면 표시",4*density,line*2.2f,text);return;}
        float left=30*density,right=w-4*density,top=line*1.6f,bottom=h-line*1.2f;
        if(right<=left+10||bottom<=top+10)return;
        int n=r.scores().length;
        var buckets=EpisodeLog.buckets(r.scores(),r.avg(),r.best(),Math.max(1,(int)((right-left)/(2*density))));
        int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
        for(var b:buckets){
            if(b.min()!=EpisodeLog.NONE){lo=Math.min(lo,b.min());hi=Math.max(hi,b.max());}
            if(b.best()!=EpisodeLog.NONE)hi=Math.max(hi,b.best());
        }
        if(lo==Integer.MAX_VALUE){lo=0;hi=1;}
        lo=Math.min(lo,0);if(hi<=lo)hi=lo+1;
        final float yLo=lo,ySpan=(hi-lo)*1.05f;
        final float x0=left,xw=right-left,y0=bottom,yh=bottom-top;
        java.util.function.DoubleUnaryOperator X=i->x0+(n<=1?xw/2:(float)(i/(n-1))*xw);
        java.util.function.DoubleUnaryOperator Y=v->y0-(float)((v-yLo)/ySpan)*yh;
        c.drawLine(left,bottom,right,bottom,axis);c.drawLine(left,top,left,bottom,axis);
        c.drawText(Integer.toString(hi),2*density,top+text.getTextSize(),text);
        c.drawText(Integer.toString(lo),2*density,bottom,text);
        c.drawText(String.format(Locale.ROOT,"%,d",r.first()),left,h-2*density,text);
        String last=String.format(Locale.ROOT,"%,d판",r.first()+n-1);
        c.drawText(last,right-text.measureText(last),h-2*density,text);
        // Change marks: a mark after round k sits between rounds k and k+1.
        for(var m:marks){
            double i=m.round()-r.first()+0.5;
            if(i<-0.5||i>n-0.5)continue;
            float x=(float)X.applyAsDouble(Math.max(0,Math.min(n-1,i)));
            Path p=new Path();p.moveTo(x,top);p.lineTo(x,bottom);c.drawPath(p,mark);
        }
        for(var b:buckets){
            if(b.min()==EpisodeLog.NONE)continue;
            float x=(float)X.applyAsDouble((b.from()+b.to()-1)/2.0);
            if(b.to()-b.from()>1&&b.max()>b.min())c.drawLine(x,(float)Y.applyAsDouble(b.min()),x,(float)Y.applyAsDouble(b.max()),bar);
            c.drawCircle(x,(float)Y.applyAsDouble(b.mean()),1.6f*density,dot);
        }
        Path a=new Path(),bp=new Path();boolean as=false,bs=false;
        for(var b:buckets){
            float x=(float)X.applyAsDouble(b.to()-1);
            if(!Double.isNaN(b.avg())){float y=(float)Y.applyAsDouble(b.avg());if(as)a.lineTo(x,y);else{a.moveTo(x,y);as=true;}}
            if(b.best()!=EpisodeLog.NONE){float y=(float)Y.applyAsDouble(b.best());if(bs)bp.lineTo(x,y);else{bp.moveTo(x,y);bs=true;}}
        }
        c.drawPath(bp,best);c.drawPath(a,avg);
        float lx=right-text.measureText("━ 평균100  ━ 최고")-2*density,ly=top+text.getTextSize();
        text.setColor(0xffffa726);c.drawText("━ 평균100",lx,ly,text);
        text.setColor(0xff66bb6a);c.drawText("━ 최고",lx+text.measureText("━ 평균100  "),ly,text);
        text.setColor(0xffffffff);
    }
}
