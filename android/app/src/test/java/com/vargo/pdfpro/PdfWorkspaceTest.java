package com.vargo.pdfpro;

import android.graphics.Color;
import android.graphics.PointF;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.Arrays;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class PdfWorkspaceTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Before public void initialize() {
        PDFBoxResourceLoader.init(RuntimeEnvironment.getApplication());
    }

    @Test public void preservesMultiStrokeSignatureAndTextOverlayAfterSaving() throws Exception {
        File file = files.newFile("signed.pdf");
        try (PdfWorkspace workspace = new PdfWorkspace(new PDDocument())) {
            workspace.document.addPage(new PDPage(PDRectangle.LETTER));
            workspace.addInk(0, Arrays.asList(new PointF(.2f, .3f), new PointF(.3f, .5f), null,
                new PointF(.35f, .5f), new PointF(.4f, .3f)), Color.BLACK, 3, "Handwritten signature");
            workspace.addText(0, new PointF(.1f, .1f), "VARGO test");
            workspace.resizeOverlay(0, 1, new PointF(.5f, .1f), new PointF(.8f, .2f));
            workspace.save(file, "");
        }
        try (FileInputStream source = new FileInputStream(file);
                PdfWorkspace reopened = PdfWorkspace.open(source, "")) {
            var marks = reopened.page(0).getAnnotations();
            assertEquals(2, marks.size());
            assertEquals("Ink", marks.get(0).getSubtype());
            assertNotNull(marks.get(0).getNormalAppearanceStream());
            assertEquals("VARGO test", marks.get(1).getContents());
            assertNotNull(marks.get(1).getNormalAppearanceStream());
            assertEquals(306, marks.get(1).getRectangle().getLowerLeftX(), 1f);
        }
    }

    @Test public void exportsPagesInTheirNewOrderAndEncryptsCopies() throws Exception {
        File plain = files.newFile("plain.pdf");
        File encrypted = files.newFile("encrypted.pdf");
        try (PdfWorkspace workspace = new PdfWorkspace(new PDDocument())) {
            workspace.document.addPage(new PDPage(new PDRectangle(300, 400)));
            workspace.document.addPage(new PDPage(new PDRectangle(500, 600)));
            workspace.move(0, 1);
            try (OutputStream output = new FileOutputStream(plain)) {
                workspace.extract(output, 0, 0);
            }
        }
        PdfWorkspace.protectCopy(plain, encrypted, "", "vargo-test");
        assertThrows(InvalidPasswordException.class, () -> {
            try (FileInputStream input = new FileInputStream(encrypted);
                    PdfWorkspace ignored = PdfWorkspace.open(input, "wrong")) { }
        });
        try (FileInputStream input = new FileInputStream(encrypted);
                PdfWorkspace reopened = PdfWorkspace.open(input, "vargo-test")) {
            assertEquals(1, reopened.count());
            assertEquals(500, reopened.page(0).getMediaBox().getWidth(), 1f);
        }
    }
}
