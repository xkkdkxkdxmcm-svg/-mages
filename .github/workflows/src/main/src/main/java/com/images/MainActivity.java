package com.images;
import android.app.Activity;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;

public class MainActivity extends Activity {
    static final String URL = "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/main/sdxs-512-tinySDdistilled_Q8_0.gguf";
    static final String SHA = "409ab23582ee074c6b9d5395784fc0741b0599fb9d138686c69087c71678eb6a";
    TextView status;
    EditText prompt;
    ImageView image;
    Button get, make;
    File model, out;
    volatile Process process;
    boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new File(getFilesDir(), "model.gguf");
        out = new File(getCacheDir(), "out.png");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 200);
        get = button(root, "MODELİ İNDİR (683 MB)", this::download);
        status = new TextView(this);
        root.addView(status);
        prompt = new EditText(this);
        prompt.setHint("İngilizce yaz: a photo of a cat in a garden");
        root.addView(prompt);
        make = button(root, "FOTOĞRAF ÜRET", this::generate);
        button(root, "DURDUR", () -> { if (process != null) process.destroy(); });
        image = new ImageView(this);
        image.setAdjustViewBounds(true);
        root.addView(image);
        button(root, "GALERİYE KAYDET", this::save);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
        if (out.exists()) image.setImageBitmap(BitmapFactory.decodeFile(out.getPath()));
        status.setText(model.exists() ? "Model hazır" : "Önce modeli indir (Wi-Fi önerilir)");
        get.setEnabled(!model.exists());
    }

    Button button(LinearLayout parent, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
        return b;
    }

    void say(String s) { runOnUiThread(() -> status.setText(s)); }

    void start(boolean on) {
        busy = on;
        make.setEnabled(!on);
        get.setEnabled(!on && !model.exists());
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    void download() {
        if (busy) return;
        start(true);
        say("Bağlanıyor...");
        new Thread(() -> {
            try {
                Downloader.download(URL, model, SHA, (d, t) -> say("İndiriliyor: " + d / 1000000 + " / " + t / 1000000 + " MB"));
                say("Model hazır");
            } catch (Exception e) { say(e.getMessage()); }
            runOnUiThread(() -> start(false));
        }).start();
    }

    void generate() {
        if (busy) return;
        String text = prompt.getText().toString().trim();
        if (!model.exists()) { status.setText("Önce modeli indir"); return; }
        if (text.isEmpty()) { status.setText("Bir şey yaz"); return; }
        start(true);
        say("Model yükleniyor...");
        out.delete();
        image.setImageBitmap(null);
        new Thread(() -> {
            long begin = System.currentTimeMillis();
            StringBuilder log = new StringBuilder();
            try {
                int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
                ProcessBuilder pb = new ProcessBuilder(getApplicationInfo().nativeLibraryDir + "/libsd.so",
                        "-m", model.getPath(), "-p", text, "--cfg-scale", "1", "--steps", "1",
                        "-W", "512", "-H", "512", "-t", "" + threads,
                        "--seed", "" + (begin % 1000000000), "-o", out.getPath());
                pb.redirectErrorStream(true);
                pb.directory(getCacheDir());
                process = pb.start();
                try (Reader r = new InputStreamReader(process.getInputStream())) {
                    StringBuilder line = new StringBuilder();
                    int ch;
                    while ((ch = r.read()) != -1) {
                        if (ch != '\n' && ch != '\r') { line.append((char) ch); continue; }
                        if (line.length() > 0) {
                            String s = line.toString();
                            log.append(s).append('\n');
                            if (log.length() > 1500) log.delete(0, log.length() - 1500);
                            say("Üretiliyor... " + (System.currentTimeMillis() - begin) / 1000 + " sn\n" + s);
                        }
                        line.setLength(0);
                    }
                }
                int code = process.waitFor();
                if (code != 0 || !out.exists()) throw new IOException("Motor hatası, kod " + code + "\n" + log);
                Bitmap b = BitmapFactory.decodeFile(out.getPath());
                runOnUiThread(() -> image.setImageBitmap(b));
                say("Bitti: " + (System.currentTimeMillis() - begin) / 1000 + " saniye");
            } catch (Exception e) { say(e.getMessage()); }
            process = null;
            runOnUiThread(() -> start(false));
        }).start();
    }

    void save() {
        if (busy || !out.exists()) return;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, "images_" + System.currentTimeMillis() + ".png");
        v.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = getContentResolver().openOutputStream(uri)) {
            Files.copy(out.toPath(), o);
            status.setText("Galeriye kaydedildi");
        } catch (Exception e) { status.setText("Kaydedilemedi"); }
    }
}
