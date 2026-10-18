package ru.homebooks.library;

import android.graphics.*;

/** Geometry from Drawings, bounded to the library's cover size. Never modifies the source. */
final class CoverRenderer {
    static Bitmap rotated(Bitmap source, int rotation) {
        if (rotation == 0) return source;
        Matrix matrix = new Matrix();
        matrix.postRotate(rotation);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    static Bitmap apply(Bitmap source, CoverGeometry geometry) {
        if (!CoverGeometry.validQuad(geometry.points)) throw new IllegalArgumentException("Invalid crop");
        Bitmap rotated = rotated(source, geometry.rotation);
        try {
            int[] size = geometry.dimensions(source.getWidth(), source.getHeight());
            float scale = Math.min(1f, 1024f / Math.max(size[0], size[1]));
            int width = Math.max(1, Math.round(size[0] * scale));
            int height = Math.max(1, Math.round(size[1] * scale));
            float[] from = geometry.points.clone();
            for (int i = 0; i < 8; i += 2) {
                from[i] *= rotated.getWidth();
                from[i + 1] *= rotated.getHeight();
            }
            Matrix transform = new Matrix();
            if (!transform.setPolyToPoly(from, 0, new float[]{0, 0, width, 0, width, height, 0, height}, 0, 4)) {
                throw new IllegalArgumentException("Invalid perspective");
            }
            Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(rotated, transform, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            return result;
        } finally {
            if (rotated != source) rotated.recycle();
        }
    }

    private CoverRenderer() {}
}
