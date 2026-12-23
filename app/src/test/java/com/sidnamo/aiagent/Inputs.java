package com.sidnamo.aiagent;

/** Test helpers: 64x64 screenshot-lane policy inputs (1.0.13). */
final class Inputs {
    static int gray(float v){int g=Math.round(Math.max(0,Math.min(1,v))*255);return 0xff000000|g<<16|g<<8|g;}
    static int[] fill(int color){int[] p=new int[VisualEncoder.PIXELS];java.util.Arrays.fill(p,color);return p;}
    static FineEncoder.Input of(int[] pixels){return VisualEncoder.encode(VisualEncoder.frame(pixels),null,new SceneHints.Hint(SceneHints.Genre.UNKNOWN,0));}
    /** Black frame; every call returns a new object (identity matters for TemporalCredit). */
    static FineEncoder.Input blank(){return of(new int[VisualEncoder.PIXELS]);}
    /** Black frame with a gray block given in old 16x16 units (x0,y0 inclusive, x1,y1 exclusive). */
    static FineEncoder.Input block(int x0,int y0,int x1,int y1,float value){
        int[] p=fill(0xff000000);AgentBenchmark.block(p,x0,y0,x1,y1,gray(value));return of(p);
    }
    static FineEncoder.Input withExtras(FineEncoder.Input in,float first){
        float[] e=in.extras().clone();e[0]=first;return new FineEncoder.Input(in.current(),in.previous(),e);
    }
    static ConvPolicy policy(long seed){return new ConvPolicy(new java.util.Random(seed),VisualEncoder.EXTRAS);}
    static byte[] model(ConvPolicy p){
        try{var out=new java.io.ByteArrayOutputStream();p.writeModel(out);return out.toByteArray();}catch(java.io.IOException e){throw new AssertionError(e);}
    }
    static ConvPolicy reload(ConvPolicy p){
        try{return ConvPolicy.readModel(new java.io.ByteArrayInputStream(model(p)),new java.util.Random(2),VisualEncoder.EXTRAS);}catch(java.io.IOException e){throw new AssertionError(e);}
    }
    private Inputs(){}
}
