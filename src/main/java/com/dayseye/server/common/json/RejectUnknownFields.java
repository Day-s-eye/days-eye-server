package com.dayseye.server.common.json;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 명세에서 additionalProperties: false인 요청 DTO에 붙인다. 정의되지 않은 필드가 오면 무시하지 않고
 * 400 INVALID_INPUT + fields [{field: 이름, reason: "정의되지 않은 필드입니다"}]로 거부한다.
 * (Spring 기본 설정은 모르는 필드를 무시한다. 이 애너테이션이 없는 DTO는 그대로 무시)
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface RejectUnknownFields {
}
