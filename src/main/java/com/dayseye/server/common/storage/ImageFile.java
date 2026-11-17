package com.dayseye.server.common.storage;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import org.springframework.web.multipart.MultipartFile;

/**
 * 업로드 이미지 검사 (명세 공통 규칙 11): jpg·png, 10MB 이하, 확장자와 파일 앞부분(매직 바이트)이 같은 형식이어야 한다.
 * 확장자만 바꾼 파일(예: gif를 .jpg로)이나 내용이 이미지가 아닌 파일은 400 INVALID_FILE.
 * 10MB를 넘는 요청은 여기까지 오기 전에 MaxUploadSizeExceededException → 400 INVALID_FILE.
 *
 * @param extension   저장할 확장자 (jpg 또는 png)
 * @param contentType image/jpeg 또는 image/png
 */
public record ImageFile(byte[] bytes, String extension, String contentType) {

    public static final String FIELD = "image";
    public static final String REASON = "jpg, png만 가능 (10MB 이하)";
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    public static ImageFile from(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw invalid();
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw invalid();
        }
        if ((name.endsWith(".jpg") || name.endsWith(".jpeg")) && startsWith(bytes, JPEG_MAGIC)) {
            return new ImageFile(bytes, "jpg", "image/jpeg");
        }
        if (name.endsWith(".png") && startsWith(bytes, PNG_MAGIC)) {
            return new ImageFile(bytes, "png", "image/png");
        }
        throw invalid();
    }

    public static BusinessException invalid() {
        return BusinessException.withField(ErrorCode.INVALID_FILE, FIELD, REASON);
    }

    private static boolean startsWith(byte[] bytes, byte[] magic) {
        return bytes.length >= magic.length && Arrays.equals(Arrays.copyOf(bytes, magic.length), magic);
    }
}
