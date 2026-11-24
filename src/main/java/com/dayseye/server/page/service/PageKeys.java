package com.dayseye.server.page.service;

/** S3 키 규칙 (ERD 상단 Note). 워커도 같은 규칙으로 텍스트를 올린다 (docs/worker/작업_큐_계약.md) */
public final class PageKeys {

    private PageKeys() {
    }

    /** 원본 사진. 확장자는 올린 형식 그대로 (jpg 또는 png) */
    public static String original(long projectId, long pageId, int imageVersion, String extension) {
        return imageDir(projectId, pageId, imageVersion) + "original." + extension;
    }

    /** 썸네일은 항상 jpg */
    public static String thumb(long projectId, long pageId, int imageVersion) {
        return imageDir(projectId, pageId, imageVersion) + "thumb.jpg";
    }

    /** 텍스트 본문(md). 버전은 page_texts.version */
    public static String textMd(long projectId, long pageId, int textVersion) {
        return "projects/" + projectId + "/pages/" + pageId + "/texts/v" + textVersion + ".md";
    }

    private static String imageDir(long projectId, long pageId, int imageVersion) {
        return "projects/" + projectId + "/pages/" + pageId + "/img/v" + imageVersion + "/";
    }
}
