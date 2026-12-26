package com.images;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;

public class Downloader {
    public interface Progress { void update(long done, long total); }

    // Yarıda kalırsa kaldığı yerden devam eder, sonunda SHA-256 kontrolü yapar.
    public static void download(String url, File target, String sha256, Progress p) throws Exception {
        File part = new File(target.getPath() + ".part");
        long have = part.length();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(60000);
        if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
        int code = c.getResponseCode();
        if (code == 200) have = 0;
        if (code != 416) {
            if (code != 200 && code != 206) throw new IOException("İndirme hatası: HTTP " + code);
            long total = c.getContentLengthLong() + have;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, have > 0)) {
                byte[] b = new byte[1 << 16];
                int n;
                long done = have, shown = 0;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n);
                    done += n;
                    if (done - shown > 2_000_000) { shown = done; p.update(done, total); }
                }
                if (done < total) throw new IOException("Bağlantı kesildi. Tekrar bas, kaldığı yerden devam eder.");
            }
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(part)) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : md.digest()) hex.append(String.format("%02x", x & 255));
        if (!hex.toString().equals(sha256)) {
            part.delete();
            throw new IOException("Dosya bozuk indi. Tekrar indir.");
        }
        if (!part.renameTo(target)) throw new IOException("Model kaydedilemedi");
    }
}
