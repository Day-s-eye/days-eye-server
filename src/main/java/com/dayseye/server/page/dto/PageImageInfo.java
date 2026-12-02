package com.dayseye.server.page.dto;

import com.dayseye.server.page.domain.CaptureMode;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/** 현재 사진 (openapi PageImage). url·thumbUrl은 5분 유효 presigned URL */
public record PageImageInfo(int version, String url, String thumbUrl, CaptureMode captureMode, UserRef uploadedBy,
                            OffsetDateTime uploadedAt, String clientRef) {
}
