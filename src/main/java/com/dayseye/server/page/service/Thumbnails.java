package com.dayseye.server.page.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.storage.ImageFile;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * 페이지 사진의 썸네일(jpg, 긴 변 480px). 사진첩·목록 화면용.
 * 메모리 1GB 서버에서도 안전하게: 머리 부분에서 크기만 먼저 읽어 너무 큰 사진(1억 화소 초과)은 거부하고,
 * 원본을 통째로 펼치지 않고 줄여 가며 읽는다 (subsampling). 읽을 수 없는 사진은 400 INVALID_FILE.
 */
final class Thumbnails {

    static final int MAX_EDGE = 480;
    static final long MAX_PIXELS = 100_000_000L;

    private Thumbnails() {
    }

    static byte[] jpeg(byte[] source) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw ImageFile.invalid();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                return scale(reader);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof BusinessException business) {
                throw business;
            }
            throw ImageFile.invalid();
        }
    }

    private static byte[] scale(ImageReader reader) throws IOException {
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) {
            throw ImageFile.invalid();
        }
        // 목표 크기의 2배 정도로만 펼친 뒤 부드럽게 줄인다
        int step = Math.max(1, Math.max(width, height) / (MAX_EDGE * 2));
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(step, step, 0, 0);
        BufferedImage decoded = reader.read(0, param);

        double ratio = Math.min(1.0, (double) MAX_EDGE / Math.max(decoded.getWidth(), decoded.getHeight()));
        int targetWidth = Math.max(1, (int) Math.round(decoded.getWidth() * ratio));
        int targetHeight = Math.max(1, (int) Math.round(decoded.getHeight() * ratio));
        BufferedImage thumb = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = thumb.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(Color.WHITE); // png의 투명한 부분은 흰 바탕으로
            g.fillRect(0, 0, targetWidth, targetHeight);
            g.drawImage(decoded, 0, 0, targetWidth, targetHeight, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(thumb, "jpg", out)) {
            throw ImageFile.invalid();
        }
        return out.toByteArray();
    }
}
