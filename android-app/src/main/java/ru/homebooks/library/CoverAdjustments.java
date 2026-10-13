package ru.homebooks.library;

/** The same colour transform is used for the on-screen preview and saved image. */
final class CoverAdjustments {
    private CoverAdjustments() {}
    static float[] matrix(int brightness,float saturation){
        float s=Math.max(0f,Math.min(2f,saturation)),inverse=1f-s;
        float r=.213f*inverse,g=.715f*inverse,b=.072f*inverse;
        float offset=Math.max(-100,Math.min(100,brightness))*2.55f;
        return new float[]{r+s,g,b,0,offset,r,g+s,b,0,offset,r,g,b+s,0,offset,0,0,0,1,0};
    }
}
