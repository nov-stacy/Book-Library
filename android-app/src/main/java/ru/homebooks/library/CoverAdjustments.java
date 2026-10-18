package ru.homebooks.library;

/** The same colour transform is used for the on-screen preview and saved image. */
final class CoverAdjustments {
    private CoverAdjustments() {}
    static final int ORIGINAL=0, MONO=1, WARM=2;
    static float contrast(int value){
        int progress=Math.max(-100,Math.min(100,value));
        return 1f+progress*(progress<=0?.0055f:.0155f);
    }
    /** Matches Drawings: contrast around mid-grey, then brightness, then the selected filter. */
    static float[] matrix(int brightness,int contrast,int filter){
        float c=contrast(contrast),offset=128f*(1f-c)+Math.max(-100,Math.min(100,brightness))*1.15f;
        float[] channels=filter==MONO?new float[]{.213f,.715f,.072f,.213f,.715f,.072f,.213f,.715f,.072f}
                :new float[]{1,0,0,0,1,0,0,0,1};
        float[] scale=filter==WARM?new float[]{1.08f,1.01f,.91f}:new float[]{1,1,1};
        float[] shift=filter==WARM?new float[]{7,2,-4}:new float[]{0,0,0};
        float[] matrix=new float[20];
        for(int row=0;row<3;row++){
            for(int col=0;col<3;col++)matrix[row*5+col]=channels[row*3+col]*c*scale[row];
            matrix[row*5+4]=offset*scale[row]+shift[row];
        }
        matrix[18]=1;
        return matrix;
    }
}
