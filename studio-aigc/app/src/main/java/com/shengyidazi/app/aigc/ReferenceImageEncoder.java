package com.shengyidazi.app.aigc;

import android.content.ContentResolver;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class ReferenceImageEncoder {
    private static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_TOTAL_BYTES = 10 * 1024 * 1024;

    private ReferenceImageEncoder() {}

    public static List<String> encode(ContentResolver resolver, List<Uri> uris) throws IOException {
        List<String> result = new ArrayList<>();
        int totalBytes = 0;
        for (Uri uri : uris) {
            String subtype = supportedSubtype(resolver.getType(uri));
            byte[] bytes = readLimited(resolver, uri);
            totalBytes += bytes.length;
            if (totalBytes > MAX_TOTAL_BYTES) {
                throw new IOException("参考图压缩前总计不能超过 10 MB");
            }
            result.add("data:image/" + subtype + ";base64,"
                    + Base64.encodeToString(bytes, Base64.NO_WRAP));
        }
        return result;
    }

    private static byte[] readLimited(ContentResolver resolver, Uri uri) throws IOException {
        try (InputStream input = resolver.openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("无法读取参考图");
            byte[] buffer = new byte[8192];
            int size = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                size += read;
                if (size > MAX_IMAGE_BYTES) throw new IOException("单张参考图不能超过 4 MB");
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static String supportedSubtype(String mimeType) throws IOException {
        if ("image/jpeg".equals(mimeType) || "image/jpg".equals(mimeType)) return "jpeg";
        if ("image/png".equals(mimeType)) return "png";
        if ("image/webp".equals(mimeType)) return "webp";
        throw new IOException("参考图仅支持 JPEG、PNG 或 WebP");
    }
}
