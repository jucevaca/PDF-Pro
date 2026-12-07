package com.vargo.pdfpro;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.graphics.RectF;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission;
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor;
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import com.tom_roush.pdfbox.pdmodel.interactive.form.*;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*;
import com.tom_roush.pdfbox.rendering.PDFRenderer;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.util.Matrix;
import java.io.*;
import java.util.*;

final class PdfWorkspace implements Closeable {
    final PDDocument document;

    PdfWorkspace(PDDocument document) { this.document = document; }

    static PdfWorkspace open(InputStream input, String password) throws IOException {
        return new PdfWorkspace(PDDocument.load(input, password, MemoryUsageSetting.setupTempFileOnly()));
    }

    int count() { return document.getNumberOfPages(); }

    Bitmap render(int pageIndex, int pixels) throws IOException {
        PDRectangle bounds = page(pageIndex).getCropBox();
        float longestEdge = Math.max(bounds.getWidth(), bounds.getHeight());
        return new PDFRenderer(document).renderImage(pageIndex, Math.min(6, pixels / longestEdge));
    }

    PDPage page(int index) { return document.getPage(index); }

    PointF toPdf(int index, PointF normalized) {
        PDPage page = page(index);
        PDRectangle box = page.getCropBox();
        float u = normalized.x;
        float v = normalized.y;
        int rotation = page.getRotation();
        PointF point = switch (rotation) {
            case 90 -> new PointF(v, u);
            case 180 -> new PointF(1 - u, v);
            case 270 -> new PointF(1 - v, 1 - u);
            default -> new PointF(u, 1 - v);
        };
        return new PointF(box.getLowerLeftX() + point.x * box.getWidth(),
            box.getLowerLeftY() + point.y * box.getHeight());
    }

    void addInk(int index, List<PointF> points, int color, float width, String subject)
            throws IOException {
        List<float[]> lines = new ArrayList<>();
        List<Float> coordinates = new ArrayList<>();
        RectF bounds = null;
        for (PointF normalized : points) {
            if (normalized == null) {
                addStroke(lines, coordinates);
                continue;
            }
            PointF point = toPdf(index, normalized);
            coordinates.add(point.x);
            coordinates.add(point.y);
            if (bounds == null) {
                bounds = new RectF(point.x, point.y, point.x, point.y);
            } else {
                bounds.left = Math.min(bounds.left, point.x);
                bounds.top = Math.min(bounds.top, point.y);
                bounds.right = Math.max(bounds.right, point.x);
                bounds.bottom = Math.max(bounds.bottom, point.y);
            }
        }
        addStroke(lines, coordinates);
        if (bounds == null || lines.isEmpty()) return;
        bounds.inset(-width, -width);
        PDAnnotationMarkup annotation = new PDAnnotationMarkup();
        annotation.getCOSObject().setName(com.tom_roush.pdfbox.cos.COSName.SUBTYPE, "Ink");
        annotation.setRectangle(rectangle(bounds));
        annotation.setInkList(lines.toArray(new float[0][]));
        annotation.setColor(pdfColor(color));
        annotation.setBorderStyle(border(width));
        annotation.setSubject(subject);
        annotation.setPrinted(true);
        annotation.constructAppearances();
        page(index).getAnnotations().add(annotation);
    }

    private static void addStroke(List<float[]> lines, List<Float> coordinates) {
        if (coordinates.size() >= 4) {
            float[] line = new float[coordinates.size()];
            for (int i = 0; i < line.length; i++) line[i] = coordinates.get(i);
            lines.add(line);
        }
        coordinates.clear();
    }

    void addMarkup(int index, String subtype, PointF start, PointF end, int color)
            throws IOException {
        float left = Math.min(start.x, end.x);
        float right = Math.max(start.x, end.x);
        float top = Math.min(start.y, end.y);
        float bottom = Math.max(start.y, end.y);
        PointF tl = toPdf(index, new PointF(left, top));
        PointF tr = toPdf(index, new PointF(right, top));
        PointF bl = toPdf(index, new PointF(left, bottom));
        PointF br = toPdf(index, new PointF(right, bottom));
        PDAnnotationTextMarkup markup = new PDAnnotationTextMarkup(subtype);
        markup.setRectangle(rectangle(bounds(tl, br)));
        markup.setQuadPoints(new float[] {tl.x, tl.y, tr.x, tr.y, bl.x, bl.y, br.x, br.y});
        markup.setColor(pdfColor(color));
        markup.setPrinted(true);
        markup.constructAppearances();
        page(index).getAnnotations().add(markup);
    }

    void addShape(int index, String subtype, PointF start, PointF end, int color, float width)
            throws IOException {
        PDAnnotationSquareCircle shape = new PDAnnotationSquareCircle(subtype);
        shape.setRectangle(rectangle(bounds(toPdf(index, start), toPdf(index, end))));
        shape.setColor(pdfColor(color));
        shape.setBorderStyle(border(width));
        shape.setPrinted(true);
        shape.constructAppearances();
        page(index).getAnnotations().add(shape);
    }

    void addNote(int index, PointF at, String contents) throws IOException {
        PointF point = toPdf(index, at);
        PDAnnotationText note = new PDAnnotationText();
        note.setContents(contents);
        note.setRectangle(new PDRectangle(point.x, point.y - 20, 20, 20));
        note.setPrinted(true);
        note.constructAppearances();
        page(index).getAnnotations().add(note);
    }

    void addText(int index, PointF at, String value) throws IOException {
        String[] lines = value.split("\\R", -1);
        float width = 0;
        for (String line : lines) width = Math.max(width, PDType1Font.HELVETICA.getStringWidth(line) * .014f);
        PointF origin = toPdf(index, at);
        var page = page(index);
        float height = lines.length * 17 + 4;
        float angle = (float) Math.toRadians(page.getRotation());
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        width += 4;
        PointF opposite = new PointF(origin.x + width * cos + height * sin,
            origin.y + width * sin - height * cos);
        var rect = rectangle(bounds(origin, opposite));
        var stamp = stamp(index, rect, "Added text");
        stamp.setContents(value);
        try (PDPageContentStream stream = new PDPageContentStream(document, stamp.getNormalAppearanceStream())) {
            stream.beginText();
            stream.setFont(PDType1Font.HELVETICA, 14);
            stream.setLeading(17);
            stream.setTextMatrix(Matrix.getRotateInstance(angle,
                origin.x - rect.getLowerLeftX() + 16 * sin,
                origin.y - rect.getLowerLeftY() - 16 * cos));
            for (String line : lines) {
                stream.showText(line);
                stream.newLine();
            }
            stream.endText();
        }
        page.getAnnotations().add(stamp);
    }

    void addImage(int index, PointF start, PointF end, Bitmap image) throws IOException {
        PointF topLeft = toPdf(index, new PointF(Math.min(start.x, end.x), Math.min(start.y, end.y)));
        PointF topRight = toPdf(index, new PointF(Math.max(start.x, end.x), Math.min(start.y, end.y)));
        PointF bottomLeft = toPdf(index, new PointF(Math.min(start.x, end.x), Math.max(start.y, end.y)));
        PointF bottomRight = toPdf(index, new PointF(Math.max(start.x, end.x), Math.max(start.y, end.y)));
        PDRectangle rect = rectangle(bounds(topLeft, bottomRight));
        var stamp = stamp(index, rect, "Added image");
        try (PDPageContentStream stream = new PDPageContentStream(document, stamp.getNormalAppearanceStream())) {
            stream.drawImage(JPEGFactory.createFromImage(document, image),
                new Matrix(topRight.x - topLeft.x, topRight.y - topLeft.y,
                    topLeft.x - bottomLeft.x, topLeft.y - bottomLeft.y,
                    bottomLeft.x - rect.getLowerLeftX(), bottomLeft.y - rect.getLowerLeftY()));
        }
        page(index).getAnnotations().add(stamp);
    }

    private PDAnnotationRubberStamp stamp(int index, PDRectangle rect, String label) {
        var stamp = new PDAnnotationRubberStamp();
        stamp.setRectangle(rect);
        stamp.setPage(page(index));
        stamp.setSubject(label);
        stamp.setPrinted(true);
        var stream = new PDAppearanceStream(document);
        stream.setResources(new PDResources());
        stream.setBBox(new PDRectangle(rect.getWidth(), rect.getHeight()));
        var appearance = new PDAppearanceDictionary();
        appearance.setNormalAppearance(stream);
        stamp.setAppearance(appearance);
        return stamp;
    }

    void resizeOverlay(int index, int annotation, PointF start, PointF end) throws IOException {
        page(index).getAnnotations().get(annotation)
            .setRectangle(rectangle(bounds(toPdf(index, start), toPdf(index, end))));
    }

    void merge(PdfWorkspace other) throws IOException {
        new PDFMergerUtility().appendDocument(document, other.document);
    }

    void move(int source, int target) {
        if (source == target) return;
        PDPage moving = page(source);
        document.removePage(source);
        if (target == count()) document.addPage(moving);
        else document.getPages().insertBefore(moving, page(target));
    }

    void insertBlank(int index) {
        document.getPages().insertAfter(new PDPage(page(index).getMediaBox()), page(index));
    }

    void duplicate(int index) throws IOException {
        PDPage copy = document.importPage(page(index));
        document.getPages().remove(copy);
        document.getPages().insertAfter(copy, page(index));
    }

    void extract(OutputStream output, int start, int end) throws IOException {
        try (PDDocument copy = new PDDocument()) {
            for (int index = start; index <= end; index++) {
                PDPage imported = copy.importPage(page(index));
                imported.setResources(page(index).getResources());
            }
            copy.save(output);
        }
    }

    String text(int index) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(index + 1);
        stripper.setEndPage(index + 1);
        return stripper.getText(document);
    }

    Map<String, Integer> bookmarks() throws IOException {
        LinkedHashMap<String, Integer> result = new LinkedHashMap<>();
        PDDocumentOutline outline = document.getDocumentCatalog().getDocumentOutline();
        if (outline != null) readBookmarks(outline, result, "", 0);
        return result;
    }

    private void readBookmarks(PDOutlineNode node, Map<String, Integer> result,
            String indent, int depth) throws IOException {
        if (depth > 32) return;
        int visited = 0;
        for (PDOutlineItem item : node.children()) {
            if (++visited > 2000) break;
            PDPage destination = item.findDestinationPage(document);
            int index = destination == null ? -1 : document.getPages().indexOf(destination);
            if (index >= 0) {
                result.put(indent + item.getTitle() + "  •  " + (index + 1), index);
            }
            readBookmarks(item, result, indent + "  ", depth + 1);
        }
    }

    List<PDField> fields() {
        List<PDField> fields = new ArrayList<>();
        PDAcroForm form = document.getDocumentCatalog().getAcroForm();
        if (form == null || form.hasXFA()) return fields;
        for (PDField field : form.getFieldTree()) {
            if (!field.isReadOnly() && (field instanceof PDTextField || field instanceof PDChoice
                    || field instanceof PDCheckBox || field instanceof PDRadioButton)) {
                fields.add(field);
            }
        }
        return fields;
    }


    void save(File file, String password) throws IOException {
        if (document.isEncrypted()) {
            var permissions = new AccessPermission(document.getEncryption().getPermissions());
            applyProtection(document, password, permissions);
        }
        document.save(file);
    }

    static void protectCopy(File original, File destination, String currentPassword, String password)
            throws IOException {
        try (PDDocument copy = PDDocument.load(original, currentPassword)) {
            applyProtection(copy, password, new AccessPermission());
            copy.save(destination);
        }
    }

    private static void applyProtection(PDDocument pdf, String password, AccessPermission permissions)
            throws IOException {
        var policy = new StandardProtectionPolicy(UUID.randomUUID().toString(), password, permissions);
        policy.setEncryptionKeyLength(256);
        policy.setPreferAES(true);
        pdf.protect(policy);
    }

    PDPageContentStream append(PDPage page) throws IOException {
        return new PDPageContentStream(document, page,
            PDPageContentStream.AppendMode.APPEND, true, true);
    }

    private static RectF bounds(PointF first, PointF second) {
        return new RectF(Math.min(first.x, second.x), Math.min(first.y, second.y),
            Math.max(first.x, second.x), Math.max(first.y, second.y));
    }

    private static PDRectangle rectangle(RectF bounds) {
        return new PDRectangle(bounds.left, bounds.top,
            Math.max(1, bounds.width()), Math.max(1, bounds.height()));
    }

    private static PDColor pdfColor(int color) {
        return new PDColor(new float[] {(color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
            (color & 255) / 255f}, PDDeviceRGB.INSTANCE);
    }

    private static PDBorderStyleDictionary border(float width) {
        var border = new PDBorderStyleDictionary();
        border.setWidth(width);
        return border;
    }

    @Override public void close() throws IOException { document.close(); }
}
