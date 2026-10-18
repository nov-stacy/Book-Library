package ru.homebooks.library;

import org.junit.Test;
import static org.junit.Assert.*;

public class CoverGeometryTest {
    @Test public void freeFrameCanMoveAndLocksSquareInLandscapePhoto() {
        CoverGeometry crop = new CoverGeometry();
        crop.moveHandle(0,.2f,.1f,2,.04f,.04f);
        crop.moveHandle(4,.8f,.9f,2,.04f,.04f);
        assertArrayEquals(new int[]{600,400}, crop.dimensions(1000,500));
        crop.moveRectangle(-2,2);
        assertEquals(0,crop.points[0],.0001f);
        assertEquals(1,crop.points[5],.0001f);
        crop.setAspect(1,2);
        crop.moveHandle(0,.1f,.1f,2,.04f,.04f);
        int[] size = crop.dimensions(1000,500);
        assertEquals(size[0],size[1]);
    }
    @Test public void quarterTurnsPreserveCropAndInvertOutputAspect() {
        CoverGeometry crop = new CoverGeometry();
        crop.setAspect(.8f,1);
        CoverGeometry before = crop.copy();
        crop.rotateClockwise();
        assertEquals(1.25f,crop.aspect,.0001f);
        int[] original = before.dimensions(1000,1000), turned = crop.dimensions(1000,1000);
        assertEquals(original[0],turned[1]);
        assertEquals(original[1],turned[0]);
        for (int i=0;i<3;i++) crop.rotateClockwise();
        assertArrayEquals(before.points,crop.points,.0001f);
        assertEquals(0,crop.rotation);
    }
    @Test public void cornerDraftIsIndependentRejectsCrossingAndSupportsOutputRatios() {
        CoverGeometry applied = new CoverGeometry(), draft = applied.copy();
        draft.setMode(CoverGeometry.CORNERS);
        draft.moveHandle(0,.2f,.1f,2,.04f,.04f);
        assertArrayEquals(CoverCrop.full(),applied.points,0);
        float[] valid = draft.points.clone();
        draft.moveHandle(0,.9f,.9f,2,.04f,.04f);
        assertArrayEquals(valid,draft.points,0);
        draft.setAspect(.8f,2);
        int[] size = draft.dimensions(1000,500);
        assertEquals(.8f,size[0]/(float)size[1],.003f);
        draft.setMode(CoverGeometry.FREE);
        assertEquals(0,draft.aspect,0);
        assertEquals(draft.points[1],draft.points[3],0);
        assertEquals(draft.points[0],draft.points[6],0);
    }
    @Test public void smallZoomedCropIsValidButCrossedAndNonfiniteCropsAreNot() {
        assertTrue(CoverGeometry.validQuad(new float[]{.1f,.1f,.15f,.1f,.15f,.15f,.1f,.15f}));
        assertFalse(CoverGeometry.validQuad(new float[]{0,0,1,1,1,0,0,1}));
        assertFalse(CoverGeometry.validQuad(new float[]{Float.NaN,0,1,0,1,1,0,1}));
        assertFalse(CoverGeometry.validQuad(new float[]{0,0}));
    }
}
