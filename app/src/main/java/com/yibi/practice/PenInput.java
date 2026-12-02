package com.yibi.practice;

/** Pressure mapping and segment geometry; never changes measured x/y samples. */
final class PenInput {
    private PenInput() {}
    static float pressure(float raw,boolean enabled,boolean stylus){
        if(!enabled||!stylus)return 1;
        if(!Float.isFinite(raw))return 1;
        return Math.max(.45f,Math.min(1.8f,.55f+Math.max(0,raw)*1.1f));
    }
    static float releasePressure(float raw,float last,boolean enabled,boolean stylus){
        // A lifted pen may report zero after contact ended; that is not a
        // measured narrow segment on the paper. Keep the last contact width.
        return enabled&&stylus&&(!Float.isFinite(raw)||raw<=0)?last:pressure(raw,enabled,stylus);
    }
    static boolean quad(float ax,float ay,float bx,float by,float ar,float br,float[] out){
        float dx=bx-ax,dy=by-ay;float length=(float)Math.hypot(dx,dy);
        if(!Float.isFinite(length)||length==0)return false;
        float nx=-dy/length,ny=dx/length;
        // All contours use the same winding as Android Path.Direction.CW.
        out[0]=ax-nx*ar;out[1]=ay-ny*ar;out[2]=bx-nx*br;out[3]=by-ny*br;
        out[4]=bx+nx*br;out[5]=by+ny*br;out[6]=ax+nx*ar;out[7]=ay+ny*ar;
        return true;
    }
}
