package dev.silverwall.programmablerobot.flow.serialization;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class FlowCompression {
    public static final String MARKER = "GZIP|";
    private FlowCompression() { }

    public static String compress(String source) {
        if (source == null) throw new IllegalArgumentException("Source cannot be null");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(source.getBytes(StandardCharsets.UTF_8));
            }
            return MARKER + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        } catch (IOException exception) {
            throw new IllegalStateException("Could not compress workflow", exception);
        }
    }

    public static String decompress(String encoded, int maxOutputBytes) {
        if (encoded == null || !encoded.startsWith(MARKER)) {
            throw new IllegalArgumentException("Compressed workflow must start with " + MARKER);
        }
        if (maxOutputBytes < 1) throw new IllegalArgumentException("maxOutputBytes must be positive");
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(encoded.substring(MARKER.length()).trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Workflow compression data is not valid Base64", exception);
        }
        try (InputStream input = new GZIPInputStream(new java.io.ByteArrayInputStream(compressed));
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (output.size() + read > maxOutputBytes) {
                    throw new IllegalArgumentException("Decompressed workflow exceeds the configured size limit");
                }
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not decompress workflow", exception);
        }
    }
}
