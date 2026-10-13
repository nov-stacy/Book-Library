package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;

public class CoverAdjustmentsTest {
    private static float[] colour(int brightness,float saturation,float... input){
        float[] m=CoverAdjustments.matrix(brightness,saturation),out=new float[4];
        for(int row=0;row<4;row++){out[row]=m[row*5+4];for(int col=0;col<4;col++)out[row]+=m[row*5+col]*input[col];out[row]=Math.max(0,Math.min(255,out[row]));}return out;
    }
    @Test public void defaultPreservesColourAndAlpha(){assertArrayEquals(new float[]{25,90,185,123},colour(0,1,25,90,185,123),.01f);}
    @Test public void zeroSaturationMakesGreyAndLeavesAlpha(){float[] grey=colour(0,0,255,0,0,80);assertEquals(grey[0],grey[1],.01f);assertEquals(grey[0],grey[2],.01f);assertTrue(grey[0]>0&&grey[0]<255);assertEquals(80,grey[3],.01f);}
    @Test public void brightnessEndpointsProduceWhiteAndBlack(){assertArrayEquals(new float[]{255,255,255,255},colour(100,1,20,90,190,255),.01f);assertArrayEquals(new float[]{0,0,0,255},colour(-100,1,20,90,190,255),.01f);}
    @Test public void extraSaturationPreservesGrey(){assertArrayEquals(new float[]{90,90,90,255},colour(0,2,90,90,90,255),.01f);}
}
