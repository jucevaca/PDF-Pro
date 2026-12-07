package com.vargo.pdfpro;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import androidx.exifinterface.media.ExifInterface;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode;
import com.tom_roush.pdfbox.util.Matrix;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class ScanTools {
    private ScanTools() { }

    static Bitmap read(File file) throws IOException {
        try { return decode(() -> new FileInputStream(file)); }
        finally { file.delete(); }
    }

    static Bitmap read(ContentResolver resolver, Uri uri) throws IOException {
        return decode(() -> resolver.openInputStream(uri));
    }

    private static Bitmap decode(Input source) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = source.open()) { BitmapFactory.decodeStream(input, null, options); }
        int longest = Math.max(options.outWidth, options.outHeight);
        if (longest <= 0) throw new IOException("This image could not be decoded.");
        options.inSampleSize = 1;
        while (longest / options.inSampleSize > 2700) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap bitmap;
        try (InputStream input = source.open()) { bitmap = BitmapFactory.decodeStream(input, null, options); }
        if (bitmap == null) throw new IOException("This image could not be decoded.");
        int rotation = 0;
        boolean flip = false;
        try (InputStream input = source.open()) {
            ExifInterface exif = new ExifInterface(input);
            rotation = exif.getRotationDegrees();
            flip = exif.isFlipped();
        } catch (IOException ignored) { }
        if (rotation == 0 && !flip) return bitmap;
        android.graphics.Matrix matrix = new android.graphics.Matrix();
        if (flip) matrix.setScale(-1, 1);
        matrix.postRotate(rotation);
        Bitmap oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (oriented != bitmap) bitmap.recycle();
        return oriented;
    }

    static void append(PdfWorkspace pdf, Bitmap image, boolean recognize) throws Exception {
        float scale = 792f / Math.max(image.getWidth(), image.getHeight());
        PDPage page = new PDPage(new PDRectangle(image.getWidth() * scale, image.getHeight() * scale));
        pdf.document.addPage(page);
        try (PDPageContentStream stream = pdf.append(page)) {
            stream.drawImage(JPEGFactory.createFromImage(pdf.document, image), 0, 0,
                page.getMediaBox().getWidth(), page.getMediaBox().getHeight());
        }
        if (recognize) ocr(pdf, pdf.count() - 1, image);
    }

    static void ocr(PdfWorkspace pdf, int pageIndex, Bitmap image) throws Exception {
        Text result;
        try (TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)) {
            result = Tasks.await(recognizer.process(InputImage.fromBitmap(image, 0)), 90, TimeUnit.SECONDS);
        }
        List<Text.Line> lines = new ArrayList<>();
        for (Text.TextBlock block : result.getTextBlocks()) lines.addAll(block.getLines());
        if (lines.isEmpty()) return;
        try (PDPageContentStream stream = pdf.append(pdf.page(pageIndex))) {
            stream.beginText();
            stream.setRenderingMode(RenderingMode.NEITHER);
            for (Text.Line line : lines) {
                Rect bounds = line.getBoundingBox();
                if (bounds == null || bounds.width() < 1 || bounds.height() < 1) continue;
                StringBuilder latin = new StringBuilder();
                for (int i = 0; i < line.getText().length(); i++) {
                    String character = line.getText().substring(i, i + 1);
                    try { PDType1Font.HELVETICA.getStringWidth(character); latin.append(character); }
                    catch (IllegalArgumentException unsupported) { latin.append(' '); }
                }
                String text = latin.toString().trim();
                if (text.isEmpty()) continue;
                PointF baseline = pdf.toPdf(pageIndex, new PointF((float) bounds.left / image.getWidth(),
                    (float) bounds.bottom / image.getHeight()));
                PointF right = pdf.toPdf(pageIndex, new PointF((float) bounds.right / image.getWidth(),
                    (float) bounds.bottom / image.getHeight()));
                PointF top = pdf.toPdf(pageIndex, new PointF((float) bounds.left / image.getWidth(),
                    (float) bounds.top / image.getHeight()));
                float size = (float) Math.hypot(top.x - baseline.x, top.y - baseline.y);
                float width = (float) Math.hypot(right.x - baseline.x, right.y - baseline.y);
                float nominalWidth = PDType1Font.HELVETICA.getStringWidth(text) * size / 1000f;
                if (nominalWidth <= 0 || size <= 0 || width <= 0) continue;
                stream.setFont(PDType1Font.HELVETICA, size);
                stream.setHorizontalScaling(100f * width / nominalWidth);
                stream.setTextMatrix(Matrix.getRotateInstance(
                    Math.atan2(right.y - baseline.y, right.x - baseline.x), baseline.x, baseline.y));
                stream.showText(text);
            }
            stream.endText();
        }
    }

    static final class CropView extends View {
        private final Bitmap image;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF preview = new RectF();
        private final float[] corners = {.03f, .03f, .97f, .03f, .97f, .97f, .03f, .97f};
        private int selected = -1;

        CropView(Context context, Bitmap image) {
            super(context);
            this.image = image;
            setContentDescription("Document crop preview. Drag each corner to the edge of the paper.");
        }

        @Override protected void onMeasure(int width, int height) {
            setMeasuredDimension(MeasureSpec.getSize(width),
                resolveSize((int) (330 * getResources().getDisplayMetrics().density), height));
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min((getWidth() - 24f) / image.getWidth(), (getHeight() - 24f) / image.getHeight());
            float width = image.getWidth() * scale, height = image.getHeight() * scale;
            preview.set((getWidth() - width) / 2, (getHeight() - height) / 2,
                (getWidth() + width) / 2, (getHeight() + height) / 2);
            canvas.drawBitmap(image, null, preview, paint);
            paint.setColor(0xff168bff);
            paint.setStrokeWidth(4);
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                canvas.drawLine(x(i), y(i), x(next), y(next), paint);
                canvas.drawCircle(x(i), y(i), 10, paint);
            }
        }

        private float x(int i) { return preview.left + preview.width() * corners[i * 2]; }
        private float y(int i) { return preview.top + preview.height() * corners[i * 2 + 1]; }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                double closest = Double.MAX_VALUE;
                for (int i = 0; i < 4; i++) {
                    double distance = Math.hypot(event.getX() - x(i), event.getY() - y(i));
                    if (distance < closest) { closest = distance; selected = i; }
                }
            }
            if (selected >= 0 && event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                corners[selected * 2] = clamp((event.getX() - preview.left) / preview.width());
                corners[selected * 2 + 1] = clamp((event.getY() - preview.top) / preview.height());
                invalidate();
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                selected = -1;
                performClick();
            }
            return true;
        }

        @Override public boolean performClick() { return super.performClick(); }

        Bitmap corrected() throws IOException {
            float[] from = corners.clone();
            for (int i = 0; i < from.length; i += 2) {
                from[i] *= image.getWidth();
                from[i + 1] *= image.getHeight();
            }
            for (int i = 0; i < 4; i++) {
                int a = i * 2, b = (i + 1) % 4 * 2, c = (i + 2) % 4 * 2;
                float cross = (from[b] - from[a]) * (from[c + 1] - from[b + 1])
                    - (from[b + 1] - from[a + 1]) * (from[c] - from[b]);
                if (cross <= 0) throw new IOException("Keep the four crop corners in order.");
            }
            int width = (int) Math.max(distance(from, 0, 1), distance(from, 3, 2));
            int height = (int) Math.max(distance(from, 0, 3), distance(from, 1, 2));
            if (width < 30 || height < 30) throw new IOException("The crop is too small.");
            android.graphics.Matrix matrix = new android.graphics.Matrix();
            float[] to = {0, 0, width, 0, width, height, 0, height};
            if (!matrix.setPolyToPoly(from, 0, to, 0, 4)) throw new IOException("The crop cannot be corrected.");
            Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(image, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
            return result;
        }

        private static double distance(float[] points, int a, int b) {
            return Math.hypot(points[a * 2] - points[b * 2], points[a * 2 + 1] - points[b * 2 + 1]);
        }

        private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
    }

    private interface Input { InputStream open() throws IOException; }
}
