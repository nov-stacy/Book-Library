package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;

public class CoverAdjustmentsTest {
    private static float[] colour(int brightness, int contrast, int filter, float... input) {
        float[] matrix = CoverAdjustments.matrix(brightness, contrast, filter), out = new float[4];
        for (int row = 0; row < 4; row++) {
            out[row] = matrix[row * 5 + 4];
            for (int col = 0; col < 4; col++) out[row] += matrix[row * 5 + col] * input[col];
            out[row] = Math.max(0, Math.min(255, out[row]));
        }
        return out;
    }
    @Test public void defaultPreservesColourAndAlpha() {
        assertArrayEquals(new float[]{25,90,185,123}, colour(0,0,CoverAdjustments.ORIGINAL,25,90,185,123), .01f);
    }
    @Test public void monochromeLeavesAlphaAndUsesDrawingLuminance() {
        assertArrayEquals(new float[]{54.315f,54.315f,54.315f,80}, colour(0,0,CoverAdjustments.MONO,255,0,0,80), .01f);
    }
    @Test public void contrastKeepsMidGreyAndExpandsShadowsAndHighlights() {
        assertArrayEquals(new float[]{128,128,128,90}, colour(0,100,0,128,128,128,90), .01f);
        float[] enhanced = colour(0,100,0,64,128,192,255);
        assertTrue(enhanced[0] < 64);
        assertTrue(enhanced[2] > 192);
    }
    @Test public void warmFilterMatchesDrawingsAndRunsAfterBrightness() {
        assertArrayEquals(new float[]{127.42f,114.615f,97.465f,77}, colour(10,0,CoverAdjustments.WARM,100,100,100,77), .01f);
    }
    @Test public void brightnessAndContrastHaveDrawingsRanges() {
        assertArrayEquals(new float[]{125,165,215,45}, colour(100,0,0,10,50,100,45), .01f);
        assertEquals(.45f, CoverAdjustments.contrast(-100), .001f);
        assertEquals(2.55f, CoverAdjustments.contrast(100), .001f);
        assertArrayEquals(CoverAdjustments.matrix(100,-100,0), CoverAdjustments.matrix(500,-500,0), .001f);
    }
}
