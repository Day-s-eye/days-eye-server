package com.dayseye.server.page.service;

import com.dayseye.server.page.dto.WordConfidence;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * OCR 낱말 신뢰도를 지금 글(latestText) 위치로 옮긴다. 저장소·DB를 모르는 순수 계산.
 * <ol>
 *   <li>낱말을 OCR 원문에서 순서대로 찾아 위치를 정한다 (워커가 낱말을 이어 붙여 원문을 만들어 사이에는 띄어쓰기·줄바꿈만 있다)</li>
 *   <li>OCR 원문과 지금 글을 글자 단위로 비교(Myers diff)해 그대로 남은 글자의 새 위치를 구한다</li>
 *   <li>글자가 하나도 바뀌지 않고 붙어 있는 낱말만 새 위치로 돌려준다 (고친 글자에는 신뢰도가 없음)</li>
 * </ol>
 * 위치는 Java 문자열 위치(UTF-16)라 웹의 JavaScript 문자열 위치와 같다.
 */
public final class WordAlignment {

    /** 낱말 사이에 띄어쓰기가 아닌 글이 끼어 있어도 이만큼까지는 다음 낱말로 본다 (워커 형식이 조금 달라도 이어서 맞추게) */
    static final int MAX_GAP = 30;
    /** 바뀐 글자가 이보다 많으면 (거의 다시 쓴 글) 비교를 멈추고 앞뒤 같은 부분만 쓴다. 메모리는 약 MAX_EDITS² int */
    static final int MAX_EDITS = 1000;

    private WordAlignment() {
    }

    /** OCR이 준 낱말 하나 */
    public record Word(String text, double confidence) {
    }

    public static List<WordConfidence> align(String ocrText, List<Word> words, String latestText) {
        if (ocrText == null || latestText == null || words.isEmpty()) {
            return List.of();
        }
        int[] map = charMap(ocrText, latestText);
        List<WordConfidence> result = new ArrayList<>();
        int pos = 0;
        for (Word word : words) {
            String text = word.text();
            if (text == null || text.isEmpty()) {
                continue;
            }
            int start = ocrText.indexOf(text, pos);
            if (start < 0 || (start - pos > MAX_GAP && !ocrText.substring(pos, start).isBlank())) {
                continue; // 원문에 없는 낱말은 건너뛰고 다음 낱말을 같은 자리부터 찾는다
            }
            int end = start + text.length();
            pos = end;
            int from = map[start];
            int to = map[end - 1];
            if (from >= 0 && to - from == end - 1 - start && allMapped(map, start, end)) {
                result.add(new WordConfidence(from, to + 1, word.confidence()));
            }
        }
        return result;
    }

    private static boolean allMapped(int[] map, int start, int end) {
        for (int i = start; i < end; i++) {
            if (map[i] < 0) {
                return false;
            }
        }
        return true;
    }

    /** OCR 원문 글자마다 지금 글에서의 위치 (바뀌었거나 지워졌으면 -1) */
    static int[] charMap(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[] map = new int[n];
        Arrays.fill(map, -1);
        int prefix = 0;
        while (prefix < n && prefix < m && a.charAt(prefix) == b.charAt(prefix)) {
            map[prefix] = prefix;
            prefix++;
        }
        int suffix = 0;
        while (suffix < n - prefix && suffix < m - prefix && a.charAt(n - 1 - suffix) == b.charAt(m - 1 - suffix)) {
            map[n - 1 - suffix] = m - 1 - suffix;
            suffix++;
        }
        myers(a, prefix, n - suffix, b, prefix, m - suffix, map);
        return map;
    }

    /**
     * a[aFrom, aTo)와 b[bFrom, bTo)의 가장 짧은 편집 경로를 찾아 같은 글자를 map에 적는다 (E. Myers, 1986).
     * 단계 d마다 대각선 k = x - y에서 갈 수 있는 가장 먼 x를 기록하고, 끝에서 거꾸로 따라간다.
     */
    private static void myers(String a, int aFrom, int aTo, String b, int bFrom, int bTo, int[] map) {
        int n = aTo - aFrom;
        int m = bTo - bFrom;
        if (n == 0 || m == 0) {
            return;
        }
        int maxD = Math.min(n + m, MAX_EDITS);
        int offset = maxD + 1;
        int[] v = new int[2 * maxD + 3];
        List<int[]> trace = new ArrayList<>();
        int found = -1;
        for (int d = 0; d <= maxD && found < 0; d++) {
            for (int k = -d; k <= d; k += 2) {
                int x = (k == -d || (k != d && v[offset + k - 1] < v[offset + k + 1]))
                        ? v[offset + k + 1]
                        : v[offset + k - 1] + 1;
                int y = x - k;
                while (x < n && y < m && a.charAt(aFrom + x) == b.charAt(bFrom + y)) {
                    x++;
                    y++;
                }
                v[offset + k] = x;
                if (x >= n && y >= m) {
                    found = d;
                }
            }
            trace.add(Arrays.copyOfRange(v, offset - d, offset + d + 1)); // V_d (대각선 -d..d)
        }
        if (found < 0) {
            return; // 너무 많이 바뀜: 앞뒤 같은 부분만 쓴다
        }
        int x = n;
        int y = m;
        for (int d = found; d > 0; d--) {
            int[] prev = trace.get(d - 1); // V_{d-1}, 대각선 -(d-1)..(d-1)
            int k = x - y;
            boolean down = k == -d || (k != d && prev[k - 1 + d - 1] < prev[k + 1 + d - 1]);
            int prevK = down ? k + 1 : k - 1;
            int prevX = prev[prevK + d - 1];
            int prevY = prevX - prevK;
            int startX = down ? prevX : prevX + 1; // 편집 한 번 뒤 대각선이 시작하는 점
            int startY = startX - k;
            while (x > startX && y > startY) {
                x--;
                y--;
                map[aFrom + x] = bFrom + y;
            }
            x = prevX;
            y = prevY;
        }
        while (x > 0 && y > 0) { // d = 0: 처음부터 같은 부분
            x--;
            y--;
            map[aFrom + x] = bFrom + y;
        }
    }
}
