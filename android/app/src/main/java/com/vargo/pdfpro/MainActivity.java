package com.vargo.pdfpro;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import com.tom_roush.pdfbox.pdmodel.interactive.form.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@SuppressWarnings("deprecation")
public final class MainActivity extends Activity {
    private static final int OPEN = 1, MERGE = 2, INSERT_IMAGE = 3, SAVE = 4, CAMERA = 5, IMPORT_SCAN = 6, SPLIT = 7;
    private static final int NAVY = 0xff10294a;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private PdfWorkspace pdf;
    private PageCanvas canvas;
    private LinearLayout empty, navigation;
    private TextView title, indicator;
    private Button tools;
    private Uri sourceUri;
    private boolean canOverwrite, dirty, busy, dark;
    private String name = "Document.pdf", password = "";
    private int page, ink = 0xff2557b7;
    private float stroke = 3;
    private File pendingExport, cameraFile;
    private final List<Bitmap> scans = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        if (getPreferences(0).getBoolean("dark", false)) setTheme(R.style.AppThemeDark);
        super.onCreate(state);
        PDFBoxResourceLoader.init(getApplicationContext());
        dark = getPreferences(0).getBoolean("dark", false);
        createLayout();
        if (state != null) {
            String cameraPath = state.getString("camera");
            if (cameraPath != null) cameraFile = new File(cameraPath);
        }
        handleIntent(getIntent());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (cameraFile != null) state.putString("camera", cameraFile.getAbsolutePath());
        super.onSaveInstanceState(state);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        Uri uri = Intent.ACTION_VIEW.equals(intent.getAction()) ? intent.getData() : null;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            uri = android.os.Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class) : legacySharedUri(intent);
        }
        if (uri != null) {
            Uri documentUri = uri;
            discard(() -> open(documentUri, "", false));
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri legacySharedUri(Intent intent) { return intent.getParcelableExtra(Intent.EXTRA_STREAM); }

    private void createLayout() {
        LinearLayout root = column();
        root.setBackgroundColor(dark ? 0xff131c29 : 0xfff5f8fc);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(12), dp(4), dp(8), dp(4));
        top.setBackgroundColor(NAVY);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.vargo_logo);
        logo.setBackgroundColor(Color.WHITE);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        top.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));
        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(17);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(dp(10), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(action("File", this::fileMenu));
        tools = action("Tools", this::toolsMenu);
        top.addView(tools);
        root.addView(top);

        FrameLayout surface = new FrameLayout(this);
        canvas = new PageCanvas(this);
        canvas.backdrop = dark ? 0xff263345 : 0xffdce6f2;
        surface.addView(canvas, new FrameLayout.LayoutParams(-1, -1));
        empty = column();
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(20), dp(24), dp(20));
        TextView welcome = new TextView(this);
        welcome.setText("VARGO PDF Pro");
        welcome.setTextSize(28);
        welcome.setTypeface(null, Typeface.BOLD);
        welcome.setGravity(Gravity.CENTER);
        empty.addView(welcome);
        empty.addView(action("Open PDF", () -> discard(() -> pick(OPEN, "application/pdf"))));
        empty.addView(action("Scan Document", this::scanMenu));
        empty.addView(action("Recent Documents", this::recent));
        surface.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        root.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));

        navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.addView(action("Previous", () -> showPage(page - 1)));
        indicator = new TextView(this);
        indicator.setGravity(Gravity.CENTER);
        indicator.setTextSize(16);
        indicator.setOnClickListener(v -> goToPage());
        navigation.addView(indicator, new LinearLayout.LayoutParams(0, -1, 1));
        navigation.addView(action("Next", () -> showPage(page + 1)));
        root.addView(navigation, new LinearLayout.LayoutParams(-1, dp(52)));
        setContentView(root);
        update();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private Button action(String label, Runnable listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(v -> { if (!busy) listener.run(); });
        return button;
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private void update() {
        boolean loaded = pdf != null;
        title.setText(loaded ? name + (dirty ? " *" : "") : "VARGO PDF Pro");
        tools.setEnabled(loaded);
        empty.setVisibility(loaded ? View.GONE : View.VISIBLE);
        navigation.setVisibility(loaded ? View.VISIBLE : View.GONE);
        if (loaded) indicator.setText((page + 1) + " / " + pdf.count());
    }

    private void pick(int request, String type) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(type);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, request);
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CAMERA) {
            if (result == RESULT_OK && cameraFile != null) {
                File captured = cameraFile;
                work("Opening photo…", () -> ScanTools.read(captured), this::cropScan);
            }
            cameraFile = null;
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) {
            if (request == SAVE) clearExport();
            return;
        }
        Uri uri = data.getData();
        if (request == OPEN) {
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            try { getContentResolver().takePersistableUriPermission(uri, flags); }
            catch (SecurityException ignored) { }
            open(uri, "", (flags & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0);
        } else if (request == SAVE) {
            File staged = pendingExport;
            pendingExport = null;
            if (staged != null) writeCopy(staged, uri, false);
        } else if (request == SPLIT) {
            split(uri);
        } else if (request == MERGE) {
            mutate(() -> {
                try (InputStream input = stream(uri); PdfWorkspace other = PdfWorkspace.open(input, "")) {
                    pdf.merge(other);
                }
            });
        } else if (request == IMPORT_SCAN) {
            work("Opening photo…", () -> ScanTools.read(getContentResolver(), uri), this::cropScan);
        } else if (request == INSERT_IMAGE) {
            work("Opening image…", () -> ScanTools.read(getContentResolver(), uri), image ->
                arm("Drag to place the image", points -> {
                    try { pdf.addImage(page, first(points), last(points), image); }
                    finally { image.recycle(); }
                }));
        }
    }

    private InputStream stream(Uri uri) throws IOException {
        InputStream input = getContentResolver().openInputStream(uri);
        if (input == null) throw new IOException("The file provider could not open this file.");
        return input;
    }

    private void open(Uri uri, String supplied, boolean writable) {
        work("Opening PDF…", () -> {
            try (InputStream input = stream(uri)) {
                PdfWorkspace candidate = PdfWorkspace.open(input, supplied);
                if (candidate.count() == 0) {
                    candidate.close();
                    throw new IOException("This PDF has no pages.");
                }
                try {
                    return new Opened(candidate, candidate.render(0, 1800), displayName(uri));
                } catch (Exception failure) {
                    candidate.close();
                    throw failure;
                }
            } catch (InvalidPasswordException failure) {
                return null;
            }
        }, opened -> {
            if (opened == null) {
                ask("Enter PDF Password", "", true, value -> open(uri, value, writable));
                return;
            }
            changeDocument(opened);
            sourceUri = uri;
            canOverwrite = writable;
            password = supplied;
            remember(uri);
        });
    }

    private record Opened(PdfWorkspace pdf, Bitmap bitmap, String name) { }

    private void changeDocument(Opened opened) {
        PdfWorkspace old = pdf;
        if (old != null) worker.execute(() -> closeQuietly(old));
        pdf = opened.pdf();
        canvas.mark(null);
        canvas.setPage(opened.bitmap(), true);
        name = opened.name();
        page = 0;
        dirty = false;
        sourceUri = null;
        canOverwrite = false;
        password = "";
        update();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) return cursor.getString(0);
        } catch (RuntimeException ignored) { }
        return "Document.pdf";
    }

    private void remember(Uri uri) {
        boolean persisted = getContentResolver().getPersistedUriPermissions().stream()
            .anyMatch(grant -> grant.getUri().equals(uri) && grant.isReadPermission());
        if (!persisted) return;
        List<String> history = history();
        history.remove(uri.toString());
        history.add(0, uri.toString());
        getPreferences(0).edit().putString("recent", String.join("\n", history.subList(0, Math.min(12, history.size())))).apply();
    }

    private List<String> history() {
        ArrayList<String> items = new ArrayList<>();
        String value = getPreferences(0).getString("recent", "");
        if (!value.isEmpty()) Collections.addAll(items, value.split("\n"));
        return items;
    }

    private void recent() {
        List<String> history = history();
        if (history.isEmpty()) { toast("No recent documents."); return; }
        String[] names = history.stream().map(Uri::parse).map(this::displayName).toArray(String[]::new);
        menu("Recent Documents", names, choice -> discard(() -> {
            Uri uri = Uri.parse(history.get(choice));
            boolean writable = getContentResolver().getPersistedUriPermissions().stream()
                .anyMatch(grant -> grant.getUri().equals(uri) && grant.isWritePermission());
            open(uri, "", writable);
        }));
    }

    private void fileMenu() {
        List<String> choices = new ArrayList<>(Arrays.asList("Open PDF", "Recent Documents", "Scan Document"));
        if (pdf != null) {
            if (canOverwrite) choices.add("Save");
            choices.addAll(Arrays.asList("Save a Copy", "Share PDF", "Protect a Copy", "Rename Document", "Close Document"));
        }
        choices.add(dark ? "Use Light Theme" : "Use Dark Theme");
        menu("File", choices.toArray(new String[0]), index -> {
            switch (choices.get(index)) {
                case "Open PDF" -> discard(() -> pick(OPEN, "application/pdf"));
                case "Recent Documents" -> recent();
                case "Scan Document" -> scanMenu();
                case "Save" -> new AlertDialog.Builder(this).setTitle("Replace the original PDF?")
                    .setPositiveButton("Replace", (d, w) -> export("overwrite", ""))
                    .setNegativeButton("Cancel", null).show();
                case "Save a Copy" -> export("save", "");
                case "Share PDF" -> export("share", "");
                case "Protect a Copy" -> ask("Password for Copy", "", true, value -> {
                    if (value.isEmpty()) toast("Enter a password.");
                    else export("save", value);
                });
                case "Rename Document" -> ask("Document Name", name, false, value -> {
                    if (!value.trim().isEmpty()) rename(pdfName(value));
                });
                case "Close Document" -> discard(this::closeDocument);
                default -> {
                    dark = !dark;
                    getPreferences(0).edit().putBoolean("dark", dark).apply();
                    setTheme(dark ? R.style.AppThemeDark : R.style.AppTheme);
                    createLayout();
                    render(true);
                }
            }
        });
    }

    private void rename(String newName) {
        if (sourceUri == null || !canOverwrite || !DocumentsContract.isDocumentUri(this, sourceUri)) {
            name = newName;
            update();
            toast("Name updated for the next export.");
            return;
        }
        work("Renaming PDF…", () -> {
            Uri renamed = DocumentsContract.renameDocument(getContentResolver(), sourceUri, newName);
            if (renamed == null) throw new IOException("The file provider does not support renaming this document.");
            return renamed;
        }, renamed -> {
            sourceUri = renamed;
            name = displayName(renamed);
            remember(renamed);
            update();
        });
    }

    private void toolsMenu() {
        if (pdf == null) return;
        List<String> choices = new ArrayList<>(Arrays.asList("Find Text", "Page Thumbnails", "Go to Page", "Bookmarks"));
        if (pdf.document.getCurrentAccessPermission().canExtractContent()) choices.add("Copy Page Text");
        if (pdf.document.getCurrentAccessPermission().canModify()) {
            choices.addAll(Arrays.asList("Annotate", "Add Text", "Add Image", "Sign by Hand",
                "Fill Form", "Organize Pages", "Recognize Text on Page"));
        }
        menu("Tools", choices.toArray(new String[0]), option -> {
            switch (choices.get(option)) {
                case "Find Text" -> ask("Find Text", "", false, this::search);
                case "Copy Page Text" -> work("Reading page…", () -> pdf.text(page), value -> {
                    if (value.trim().isEmpty()) toast("This page has no selectable text.");
                    else {
                        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("PDF text", value));
                        toast("Page text copied.");
                    }
                });
                case "Page Thumbnails" -> thumbnails();
                case "Go to Page" -> goToPage();
                case "Bookmarks" -> showBookmarks();
                case "Annotate" -> annotations();
                case "Add Text" -> ask("Text to Add", "", false, text -> {
                    if (!text.trim().isEmpty()) arm("Tap to place the text", points -> pdf.addText(page, first(points), text));
                });
                case "Add Image" -> pick(INSERT_IMAGE, "image/*");
                case "Sign by Hand" -> signature();
                case "Fill Form" -> form();
                case "Organize Pages" -> organize();
                case "Recognize Text on Page" -> mutate(() -> {
                    Bitmap bitmap = pdf.render(page, 2100);
                    try { ScanTools.ocr(pdf, page, bitmap); }
                    finally { bitmap.recycle(); }
                });
                default -> { }
            }
        });
    }

    private void showPage(int index) {
        if (pdf == null || busy || index < 0 || index >= pdf.count()) return;
        page = index;
        canvas.mark(null);
        render(true);
    }

    private void render(boolean reset) {
        if (pdf != null) work("Rendering page…", () -> pdf.render(page, 1800), bitmap -> {
            canvas.setPage(bitmap, reset);
            update();
        });
    }

    private void search(String query) {
        if (query.trim().isEmpty()) return;
        work("Searching document…", () -> {
            LinkedHashMap<String, Integer> matches = new LinkedHashMap<>();
            String needle = query.toLowerCase(Locale.ROOT);
            for (int i = 0; i < pdf.count(); i++) {
                String text = pdf.text(i).replaceAll("\\s+", " ").trim();
                int match = text.toLowerCase(Locale.ROOT).indexOf(needle);
                if (match >= 0) matches.put("Page " + (i + 1) + "  •  " +
                    text.substring(Math.max(0, match - 22), Math.min(text.length(), match + query.length() + 35)), i);
            }
            return matches;
        }, matches -> destinations("Search Results", matches));
    }

    private void goToPage() {
        if (!busy && pdf != null) ask("Go to Page", Integer.toString(page + 1), false,
            value -> pageNumber(value, this::showPage));
    }

    private void pageNumber(String value, Consumer<Integer> consumer) {
        try {
            int number = Integer.parseInt(value.trim()) - 1;
            if (number < 0 || number >= pdf.count()) throw new NumberFormatException();
            consumer.accept(number);
        } catch (NumberFormatException invalid) { toast("Enter a page from 1 to " + pdf.count() + "."); }
    }

    private void showBookmarks() {
        work("Reading bookmarks…", pdf::bookmarks, value -> destinations("Bookmarks", value));
    }

    private void destinations(String label, Map<String, Integer> values) {
        if (values.isEmpty()) { toast("No " + label.toLowerCase(Locale.ROOT) + " found."); return; }
        List<Integer> pages = new ArrayList<>(values.values());
        menu(label, values.keySet().toArray(new String[0]), index -> showPage(pages.get(index)));
    }

    private void thumbnails() {
        int start = page / 12 * 12;
        thumbnailBatch(start);
    }

    private void thumbnailBatch(int start) {
        work("Loading thumbnails…", () -> {
            List<Bitmap> images = new ArrayList<>();
            for (int i = start; i < Math.min(pdf.count(), start + 12); i++) images.add(pdf.render(i, 180));
            return images;
        }, images -> {
            ScrollView scroll = new ScrollView(this);
            LinearLayout rows = column();
            scroll.addView(rows);
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Page Thumbnails").setView(scroll)
                .setNegativeButton("Close", null).create();
            for (int i = 0; i < images.size(); i++) {
                int index = start + i;
                LinearLayout row = new LinearLayout(this);
                ImageView image = new ImageView(this);
                image.setImageBitmap(images.get(i));
                row.addView(image, new LinearLayout.LayoutParams(dp(85), dp(100)));
                row.addView(action("Page " + (index + 1), () -> { dialog.dismiss(); showPage(index); }));
                rows.addView(row);
            }
            if (start > 0) rows.addView(action("Earlier Pages", () -> { dialog.dismiss(); thumbnailBatch(start - 12); }));
            if (start + 12 < pdf.count()) rows.addView(action("Later Pages", () -> { dialog.dismiss(); thumbnailBatch(start + 12); }));
            dialog.setOnDismissListener(d -> images.forEach(Bitmap::recycle));
            dialog.show();
        });
    }

    private void annotations() {
        String[] choices = {"Highlight", "Underline", "Strikeout", "Comment", "Freehand", "Rectangle", "Ellipse",
            "Manage Page Annotations", "Color and Width"};
        menu("Annotate", choices, index -> {
            String choice = choices[index];
            switch (choice) {
                case "Highlight", "Underline", "Strikeout" ->
                    arm("Drag over the text to mark", points -> pdf.addMarkup(page,
                        choice.equals("Strikeout") ? "StrikeOut" : choice, first(points), last(points),
                        choice.equals("Highlight") && ink == 0xff2557b7 ? 0xffffca28 : ink));
                case "Comment" -> ask("Comment", "", false, value -> {
                    if (!value.trim().isEmpty()) arm("Tap to place the comment", points -> pdf.addNote(page, first(points), value));
                });
                case "Freehand" -> arm("Draw on the page", points -> pdf.addInk(page, points, ink, stroke, "Freehand"));
                case "Rectangle", "Ellipse" -> arm("Drag to draw the shape", points -> pdf.addShape(page,
                    choice.equals("Rectangle") ? "Square" : "Circle", first(points), last(points), ink, stroke));
                case "Manage Page Annotations" -> manageAnnotations();
                default -> menu("Color", new String[] {"Blue", "Black", "Red", "Green", "Yellow"}, color -> {
                    ink = new int[] {0xff2557b7, Color.BLACK, 0xffbd2738, 0xff23794a, 0xffffca28}[color];
                    menu("Line Width", new String[] {"Thin", "Medium", "Thick"}, width -> stroke = new float[] {1, 3, 6}[width]);
                });
            }
        });
    }

    private void manageAnnotations() {
        work("Reading annotations…", () -> {
            List<PDAnnotation> values = pdf.page(page).getAnnotations();
            Map<Integer, String> items = new LinkedHashMap<>();
            for (int i = 0; i < values.size(); i++) {
                PDAnnotation entry = values.get(i);
                if (!"Widget".equals(entry.getSubtype()) && !entry.isReadOnly()) {
                    String subject = entry instanceof com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup markup
                        ? markup.getSubject() : null;
                    items.put(i, (subject == null ? entry.getSubtype() : subject) +
                        (entry.getContents() == null ? "" : "  •  " + entry.getContents()));
                }
            }
            return items;
        }, items -> {
            if (items.isEmpty()) { toast("No editable annotations on this page."); return; }
            List<Integer> indices = new ArrayList<>(items.keySet());
            menu("Page Annotations", items.values().toArray(new String[0]), option -> {
                int index = indices.get(option);
                String label = items.get(index);
                boolean overlay = label.startsWith("Added text") || label.startsWith("Added image");
                List<String> actions = new ArrayList<>();
                if (overlay) actions.add("Move and Resize");
                if (label.startsWith("Text")) actions.add("Edit Comment");
                actions.add("Delete Annotation");
                menu(label, actions.toArray(new String[0]), which -> {
                    switch (actions.get(which)) {
                        case "Move and Resize" -> arm("Drag the new placement box", points ->
                            pdf.resizeOverlay(page, index, first(points), last(points)));
                        case "Edit Comment" -> ask("Comment", "", false, value -> mutate(() ->
                            pdf.page(page).getAnnotations().get(index).setContents(value)));
                        default -> mutate(() -> pdf.page(page).getAnnotations().remove(index));
                    }
                });
            });
        });
    }

    private void signature() {
        SignaturePad pad = new SignaturePad(this);
        boolean saved = getPreferences(0).contains("signature");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Draw Signature").setView(pad)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Use Signature", (d, w) -> {
                List<PointF> points = pad.normalized();
                if (points.size() < 2) { toast("Draw your signature first."); return; }
                new AlertDialog.Builder(this).setTitle("Save Signature for Reuse?")
                    .setPositiveButton("Save and Place", (dd, ww) -> {
                        StringBuilder value = new StringBuilder();
                        for (PointF point : points) {
                            if (point == null) value.append("break;");
                            else value.append(point.x).append(',').append(point.y).append(';');
                        }
                        getPreferences(0).edit().putString("signature", value.toString()).apply();
                        placeSignature(points);
                    }).setNegativeButton("Place Once", (dd, ww) -> placeSignature(points)).show();
            });
        if (saved) dialog.setNeutralButton("Saved Signature", (d, w) -> savedSignature());
        dialog.show();
    }

    private void savedSignature() {
        menu("Saved Signature", new String[] {"Place Signature", "Delete Saved Signature"}, index -> {
            if (index == 1) {
                getPreferences(0).edit().remove("signature").apply();
                toast("Saved signature deleted.");
                return;
            }
            List<PointF> points = new ArrayList<>();
            for (String pair : getPreferences(0).getString("signature", "").split(";")) {
                if (pair.isEmpty()) continue;
                if (pair.equals("break")) { points.add(null); continue; }
                String[] xy = pair.split(",");
                points.add(new PointF(Float.parseFloat(xy[0]), Float.parseFloat(xy[1])));
            }
            placeSignature(points);
        });
    }

    private void placeSignature(List<PointF> signature) {
        arm("Drag a box for the signature", points -> {
            PointF first = first(points), last = last(points);
            float left = Math.min(first.x, last.x), top = Math.min(first.y, last.y);
            float width = Math.abs(last.x - first.x), height = Math.abs(last.y - first.y);
            if (width < .015f || height < .008f) throw new IOException("Drag a larger box for the signature.");
            List<PointF> placed = new ArrayList<>();
            for (PointF point : signature) placed.add(point == null ? null :
                new PointF(left + point.x * width, top + point.y * height));
            pdf.addInk(page, placed, Color.BLACK, 2.2f, "Handwritten signature");
        });
    }

    private void form() {
        work("Reading form fields…", pdf::fields, fields -> {
            if (fields.isEmpty()) { toast("No editable AcroForm fields found."); return; }
            menu("Form Fields", fields.stream().map(field -> field.getFullyQualifiedName() + "  •  " +
                field.getValueAsString()).toArray(String[]::new), option -> editField(fields.get(option)));
        });
    }

    private void editField(PDField field) {
        String label = field.getFullyQualifiedName();
        if (field instanceof PDCheckBox box) {
            menu(label, new String[] {"Checked", "Unchecked"}, index -> mutate(() -> {
                if (index == 0) box.check(); else box.unCheck();
            }));
        } else if (field instanceof PDRadioButton radio) {
            List<String> values = new ArrayList<>(radio.getOnValues());
            List<String> labels = radio.getExportValues();
            if (labels == null || labels.size() != values.size()) labels = values;
            List<String> choices = labels;
            menu(label, choices.toArray(new String[0]), index -> mutate(() -> radio.setValue(choices.get(index))));
        } else if (field instanceof PDChoice choice) {
            List<String> labels = choice.getOptionsDisplayValues();
            List<String> values = choice.getOptionsExportValues();
            if (values.isEmpty()) { toast("This field has no options."); return; }
            if (choice.isMultiSelect()) {
                boolean[] selected = new boolean[values.size()];
                for (int i = 0; i < selected.length; i++) selected[i] = choice.getValue().contains(values.get(i));
                new AlertDialog.Builder(this).setTitle(label)
                    .setMultiChoiceItems(labels.toArray(new String[0]), selected, (d, i, checked) -> selected[i] = checked)
                    .setPositiveButton("Apply", (d, w) -> mutate(() -> {
                        List<String> selection = new ArrayList<>();
                        for (int i = 0; i < selected.length; i++) if (selected[i]) selection.add(values.get(i));
                        choice.setValue(selection);
                    })).setNegativeButton("Cancel", null).show();
            } else menu(label, labels.toArray(new String[0]), index -> mutate(() -> choice.setValue(values.get(index))));
        } else ask(label, field.getValueAsString(), false, value -> mutate(() -> field.setValue(value)));
    }

    private void organize() {
        String[] choices = {"Merge Another PDF", "Export Page Range", "Move Page", "Rotate Page",
            "Insert Blank Page", "Duplicate Page", "Delete Page", "Split After Current Page"};
        menu("Organize Pages", choices, index -> {
            switch (index) {
                case 0 -> pick(MERGE, "application/pdf");
                case 1 -> ask("Page Range (for example, 2–5)", (page + 1) + "-" + (page + 1), false, this::extract);
                case 2 -> ask("Move Current Page to Position", Integer.toString(page + 1), false,
                    value -> pageNumber(value, target -> mutate(() -> { pdf.move(page, target); page = target; })));
                case 3 -> mutate(() -> pdf.page(page).setRotation((pdf.page(page).getRotation() + 90) % 360));
                case 4 -> mutate(() -> { pdf.insertBlank(page); page++; });
                case 5 -> mutate(() -> { pdf.duplicate(page); page++; });
                case 6 -> {
                    if (pdf.count() == 1) { toast("Keep at least one page in the document."); return; }
                    new AlertDialog.Builder(this).setTitle("Delete page " + (page + 1) + "?")
                        .setNegativeButton("Cancel", null).setPositiveButton("Delete", (d, w) -> mutate(() -> {
                            pdf.document.removePage(page);
                            page = Math.min(page, pdf.count() - 1);
                        })).show();
                }
                case 7 -> {
                    if (page >= pdf.count() - 1) { toast("Choose a page before the last page."); return; }
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), SPLIT);
                }
                default -> { }
            }
        });
    }

    private void split(Uri folder) {
        work("Splitting PDF…", () -> {
            File first = temp("split-a-", ".pdf");
            File second = temp("split-b-", ".pdf");
            try {
                try (OutputStream output = new FileOutputStream(first)) { pdf.extract(output, 0, page); }
                try (OutputStream output = new FileOutputStream(second)) { pdf.extract(output, page + 1, pdf.count() - 1); }
                Uri directory = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder));
                String base = name.substring(0, name.length() - (name.toLowerCase(Locale.ROOT).endsWith(".pdf") ? 4 : 0));
                List<Uri> created = new ArrayList<>();
                try {
                    exportPart(first, directory, base + " - Part 1.pdf", created);
                    exportPart(second, directory, base + " - Part 2.pdf", created);
                } catch (Exception failure) {
                    for (Uri file : created) {
                        try { DocumentsContract.deleteDocument(getContentResolver(), file); }
                        catch (Exception ignored) { }
                    }
                    throw failure;
                }
            } finally {
                first.delete();
                second.delete();
            }
            return true;
        }, done -> toast("Both parts were saved."));
    }

    private void exportPart(File staged, Uri directory, String name, List<Uri> created) throws IOException {
        Uri target = DocumentsContract.createDocument(getContentResolver(), directory, "application/pdf", name);
        if (target == null) throw new IOException("Could not create a PDF in the selected folder.");
        created.add(target);
        copyTo(staged, target);
    }

    private void extract(String selection) {
        String[] parts = selection.trim().split("\\s*[-–]\\s*");
        try {
            if (parts.length > 2) throw new NumberFormatException();
            int start = Integer.parseInt(parts[0]) - 1;
            int end = parts.length == 1 ? start : Integer.parseInt(parts[1]) - 1;
            if (start < 0 || end < start || end >= pdf.count()) throw new NumberFormatException();
            work("Exporting pages…", () -> {
                File staged = temp("pages-", ".pdf");
                try (OutputStream output = new FileOutputStream(staged)) { pdf.extract(output, start, end); }
                return staged;
            }, staged -> savePicker(staged, "Extracted Pages.pdf"));
        } catch (NumberFormatException invalid) { toast("Enter a valid page or continuous range."); }
    }

    private static PointF first(List<PointF> points) { return points.get(0); }

    private static PointF last(List<PointF> points) { return points.get(points.size() - 1); }

    private void arm(String instructions, MarkOperation operation) {
        toast(instructions);
        canvas.inkColor = ink;
        canvas.inkWidth = dp(2);
        canvas.mark(points -> {
            canvas.mark(null);
            mutate(() -> operation.run(points));
        });
    }

    private void mutate(Operation operation) {
        work("Updating PDF…", () -> {
            operation.run();
            return true;
        }, result -> { dirty = true; render(false); });
    }

    private void export(String mode, String protection) {
        work("Preparing PDF…", () -> {
            File staged = temp("vargo-", ".pdf");
            pdf.save(staged, password);
            if (!protection.isEmpty()) {
                File protectedFile = temp("protected-", ".pdf");
                try { PdfWorkspace.protectCopy(staged, protectedFile, password, protection); }
                finally { staged.delete(); }
                return protectedFile;
            }
            return staged;
        }, staged -> {
            if (mode.equals("share")) {
                Uri uri = fileUri(staged);
                Intent send = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri(name, uri));
                startActivity(Intent.createChooser(send, "Share PDF"));
            } else if (mode.equals("overwrite")) writeCopy(staged, sourceUri, true);
            else savePicker(staged, name);
        });
    }

    private void savePicker(File staged, String suggestedName) {
        clearExport();
        pendingExport = staged;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pdf")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, suggestedName), SAVE);
    }

    private void writeCopy(File staged, Uri destination, boolean overwrite) {
        work("Saving PDF…", () -> {
            try { copyTo(staged, destination); }
            finally { staged.delete(); }
            return true;
        }, done -> {
            if (overwrite) dirty = false;
            update();
            toast(overwrite ? "Document saved." : "Copy saved.");
        });
    }

    private void copyTo(File staged, Uri destination) throws IOException {
        try (InputStream input = new FileInputStream(staged);
             OutputStream output = getContentResolver().openOutputStream(destination, "wt")) {
            if (output == null) throw new IOException("The file provider could not save this file.");
            byte[] buffer = new byte[64 * 1024];
            int bytes;
            while ((bytes = input.read(buffer)) != -1) output.write(buffer, 0, bytes);
        }
    }

    private void clearExport() {
        if (pendingExport != null) pendingExport.delete();
        pendingExport = null;
    }

    private File temp(String prefix, String extension) throws IOException {
        File directory = new File(getCacheDir(), "exports");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not create temporary storage.");
        return File.createTempFile(prefix, extension, directory);
    }

    private Uri fileUri(File file) {
        return FileProvider.getUriForFile(this, getPackageName() + ".files", file);
    }

    private String pdfName(String value) {
        String trimmed = value.trim();
        return trimmed.toLowerCase(Locale.ROOT).endsWith(".pdf") ? trimmed : trimmed + ".pdf";
    }

    private void scanMenu() {
        List<String> options = new ArrayList<>(Arrays.asList("Add Page with Camera", "Import Photo"));
        if (!scans.isEmpty()) options.addAll(Arrays.asList("Create PDF (" + scans.size() + " pages)", "Remove Last Page", "Clear Scan"));
        menu("Scan Document", options.toArray(new String[0]), index -> {
            switch (index) {
                case 0 -> capture();
                case 1 -> pick(IMPORT_SCAN, "image/*");
                case 2 -> discard(() -> menu("Create PDF", new String[] {"Searchable PDF (OCR)", "Image PDF"}, mode -> createScan(mode == 0)));
                case 3 -> { scans.remove(scans.size() - 1).recycle(); scanMenu(); }
                case 4 -> { scans.forEach(Bitmap::recycle); scans.clear(); }
                default -> { }
            }
        });
    }

    private void capture() {
        try {
            cameraFile = temp("capture-", ".jpg");
            Uri location = fileUri(cameraFile);
            Intent capture = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, location);
            capture.setClipData(ClipData.newRawUri("Scan photo", location));
            capture.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(capture, CAMERA);
        } catch (IOException | ActivityNotFoundException failure) { error("Camera unavailable", failure); }
    }

    private void cropScan(Bitmap bitmap) {
        ScanTools.CropView crop = new ScanTools.CropView(this, bitmap);
        new AlertDialog.Builder(this).setTitle("Drag the corners to crop the page")
            .setView(crop).setNegativeButton("Cancel", (d, w) -> bitmap.recycle())
            .setPositiveButton("Add Page", (d, w) -> work("Correcting perspective…", () -> {
                try { return crop.corrected(); }
                finally { bitmap.recycle(); }
            }, corrected -> { scans.add(corrected); scanMenu(); }))
            .setOnCancelListener(d -> bitmap.recycle()).show();
    }

    private void createScan(boolean ocr) {
        work(ocr ? "Recognizing text in scan…" : "Creating scan…", () -> {
            PdfWorkspace scanned = new PdfWorkspace(new PDDocument());
            try {
                for (Bitmap image : scans) ScanTools.append(scanned, image, ocr);
                return new Opened(scanned, scanned.render(0, 1800), "Scan.pdf");
            } catch (Exception failure) {
                scanned.close();
                throw failure;
            }
        }, opened -> {
            scans.forEach(Bitmap::recycle);
            scans.clear();
            changeDocument(opened);
            dirty = true;
            update();
        });
    }

    private void discard(Runnable action) {
        if (busy) return;
        if (!dirty) action.run();
        else new AlertDialog.Builder(this).setTitle("Discard unsaved changes?")
            .setPositiveButton("Discard", (d, w) -> action.run()).setNegativeButton("Cancel", null).show();
    }

    private void closeDocument() {
        PdfWorkspace old = pdf;
        pdf = null;
        dirty = false;
        sourceUri = null;
        canvas.mark(null);
        canvas.setPage(null, true);
        if (old != null) worker.execute(() -> closeQuietly(old));
        update();
    }

    @Override public void onBackPressed() {
        if (pdf != null) discard(this::closeDocument);
        else super.onBackPressed();
    }

    @Override public void onDestroy() {
        PdfWorkspace old = pdf;
        if (old != null) worker.execute(() -> closeQuietly(old));
        worker.shutdown();
        super.onDestroy();
    }

    private static void closeQuietly(PdfWorkspace pdf) {
        try { pdf.close(); } catch (IOException ignored) { }
    }

    private <T> void work(String message, Callable<T> operation, Consumer<T> done) {
        if (busy) return;
        busy = true;
        ProgressBar spinner = new ProgressBar(this);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(message)
            .setView(spinner).setCancelable(false).show();
        worker.execute(() -> {
            try {
                T result = operation.call();
                runOnUiThread(() -> {
                    busy = false;
                    dialog.dismiss();
                    if (!isDestroyed()) done.accept(result);
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    busy = false;
                    dialog.dismiss();
                    if (!isDestroyed()) error("Could not complete the operation", failure);
                });
            }
        });
    }

    private void menu(String label, String[] choices, Consumer<Integer> selected) {
        new AlertDialog.Builder(this).setTitle(label).setItems(choices, (d, index) -> selected.accept(index))
            .setNegativeButton("Cancel", null).show();
    }

    private void ask(String label, String initial, boolean secret, Consumer<String> consumer) {
        EditText input = new EditText(this);
        input.setText(initial);
        if (secret) input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(label).setView(input)
            .setPositiveButton("Apply", (d, w) -> consumer.accept(input.getText().toString()))
            .setNegativeButton("Cancel", null).create();
        input.requestFocus();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    private void error(String title, Exception exception) {
        android.util.Log.e("VargoPdf", title, exception);
        new AlertDialog.Builder(this).setTitle(title)
            .setMessage("The document or selected file could not be processed. Try another file or reopen the document.")
            .setPositiveButton("OK", null).show();
    }

    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_SHORT).show(); }

    private interface Operation { void run() throws Exception; }
    private interface MarkOperation { void run(List<PointF> points) throws Exception; }
}
