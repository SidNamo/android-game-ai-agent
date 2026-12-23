package com.sidnamo.aiagent;

/**
 * 64x64 colour input for every policy (1.0.9 screen-share lane; 1.0.13 also the screenshot/OCR lane
 * through {@link VisualEncoder}). A frame is stored as bytes so replay memory stays bounded.
 */
final class FineEncoder {
    static final int SIDE=64, PIXELS=SIDE*SIDE, CHANNELS=4, EXTRAS=8, TENSOR=CHANNELS*PIXELS;
    /** Rows blanked at the top of the fast frame (system bar / notch strip, 1/16 of the height). */
    static final int BLANK_ROWS=4;
    /** lum: unsigned luminance 0..255; rb: signed red-blue; gm: signed green-magenta. Immutable by convention. */
    record Frame(byte[] lum,byte[] rb,byte[] gm){
        Frame{
            if(lum==null||rb==null||gm==null||lum.length!=PIXELS||rb.length!=PIXELS||gm.length!=PIXELS)
                throw new IllegalArgumentException("fine frame");
        }
    }
    /** Policy input: current frame, previous frame (motion channel) and a few scalar extras in [-1,1]. */
    record Input(Frame current,Frame previous,float[] extras){
        Input{
            if(current==null||extras==null||extras.length<EXTRAS||extras.length>256)throw new IllegalArgumentException("fine input");
        }
    }
    static Frame frame(int[] rgb){return frame(rgb,0);}
    static Frame frame(int[] rgb,int blankRows){
        if(rgb==null||rgb.length!=PIXELS)throw new IllegalArgumentException("Expected 64x64 pixels");
        byte[] lum=new byte[PIXELS],rb=new byte[PIXELS],gm=new byte[PIXELS];
        int blank=Math.max(0,Math.min(SIDE,blankRows))*SIDE;
        for(int i=blank;i<PIXELS;i++){
            int p=rgb[i],r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
            lum[i]=(byte)((3*r+6*g+b)/10);
            rb[i]=(byte)((r-b)/2);
            gm[i]=(byte)((2*g-r-b)/4);
        }
        return new Frame(lum,rb,gm);
    }
    /** Mean luminance (0..1) of a cells x cells pooling of the frame; coarse keys and inverse models. */
    static float[] pool(Frame f,int cells){
        if(f==null||cells<1||SIDE%cells!=0)throw new IllegalArgumentException("pool");
        int k=SIDE/cells;float[] out=new float[cells*cells];
        for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++)out[(y/k)*cells+x/k]+=(f.lum()[y*SIDE+x]&255);
        for(int i=0;i<out.length;i++)out[i]/=255f*k*k;
        return out;
    }
    /** Same input with more scalar extras appended (screenshot lane: region tracks, semantic roles). */
    static Input extend(Input in,float[] more){
        float[] e=java.util.Arrays.copyOf(in.extras(),in.extras().length+more.length);
        for(int i=0;i<more.length;i++)e[in.extras().length+i]=Math.max(-1,Math.min(1,Float.isFinite(more[i])?more[i]:0));
        return new Input(in.current(),in.previous(),e);
    }
    static Input input(Frame current,Frame previous,SceneHints.Hint hint){
        float[] e=new float[EXTRAS];
        if(hint!=null&&hint.genre().ordinal()<5)e[hint.genre().ordinal()]=Math.max(0,Math.min(1,hint.certainty()));
        if(previous!=null){
            long motion=0;
            for(int i=0;i<PIXELS;i++)motion+=Math.abs((current.lum()[i]&255)-(previous.lum()[i]&255));
            e[5]=Math.min(1,motion/(255f*PIXELS)*4);
        }
        long contrast=0;
        for(int y=0;y<SIDE;y++)for(int x=0;x+1<SIDE;x++){int i=y*SIDE+x;contrast+=Math.abs((current.lum()[i]&255)-(current.lum()[i+1]&255));}
        e[6]=Math.min(1,contrast/(255f*PIXELS)*4);
        e[7]=previous==null?0:1;
        return new Input(current,previous,e);
    }
    /** Channel-major tensor: luminance, temporal difference, red-blue, green-magenta; all in [-1,1]. */
    static float[] tensor(Input in){
        float[] t=new float[TENSOR];
        Frame c=in.current(),p=in.previous();
        for(int i=0;i<PIXELS;i++){
            int l=c.lum()[i]&255;
            t[i]=l/255f;
            t[PIXELS+i]=p==null?0:(l-(p.lum()[i]&255))/255f;
            t[2*PIXELS+i]=c.rb()[i]/127f;
            t[3*PIXELS+i]=c.gm()[i]/127f;
        }
        return t;
    }
    private FineEncoder(){}
}
