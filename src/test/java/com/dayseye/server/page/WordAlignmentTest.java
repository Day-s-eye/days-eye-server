package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.page.dto.WordConfidence;
import com.dayseye.server.page.service.WordAlignment;
import com.dayseye.server.page.service.WordAlignment.Word;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** OCR 낱말 신뢰도를 지금 글 위치로 옮기기 (DB·S3 없이) */
class WordAlignmentTest {

    private static final List<Word> WORDS = List.of(
            new Word("어린", 0.99), new Word("왕자는", 0.62), new Word("별에서", 0.81), new Word("왔다.", 0.95));

    @Test
    void 같은_글이면_모든_낱말이_원래_자리에_있다() {
        String ocr = "어린 왕자는\n별에서 왔다.";

        List<WordConfidence> result = WordAlignment.align(ocr, WORDS, ocr);

        assertThat(result).containsExactly(
                new WordConfidence(0, 2, 0.99), new WordConfidence(3, 6, 0.62),
                new WordConfidence(7, 10, 0.81), new WordConfidence(11, 14, 0.95));
        assertThat(ocr.substring(3, 6)).isEqualTo("왕자는");
    }

    @Test
    void 고친_낱말은_빠지고_뒤_낱말은_옮긴_자리로() {
        String ocr = "어린 왕자는\n별에서 왔다.";
        String latest = "그 어린 왕자가 별에서 왔다."; // 앞에 글이 늘고, 왕자는→왕자가, 줄바꿈→띄어쓰기

        List<WordConfidence> result = WordAlignment.align(ocr, WORDS, latest);

        assertThat(result).extracting(w -> latest.substring(w.start(), w.end()))
                .containsExactly("어린", "별에서", "왔다.");
        assertThat(result).extracting(WordConfidence::confidence).containsExactly(0.99, 0.81, 0.95);
    }

    @Test
    void 낱말_안에_띄어쓰기가_들어가면_고친_것으로_본다() {
        String ocr = "어린 왕자는\n별에서 왔다.";
        String latest = "어린 왕자는\n별 에서 왔다.";

        assertThat(WordAlignment.align(ocr, WORDS, latest)).extracting(w -> latest.substring(w.start(), w.end()))
                .containsExactly("어린", "왕자는", "왔다.");
    }

    @Test
    void 원문에_없는_낱말은_건너뛰고_다음_낱말을_계속_찾는다() {
        String ocr = "어린 왕자는 왔다.";
        List<Word> words = List.of(new Word("어린", 0.9), new Word("없는말", 0.1), new Word("왕자는", 0.6), new Word("", 0.5),
                new Word("왔다.", 0.7));

        assertThat(WordAlignment.align(ocr, words, ocr)).extracting(WordConfidence::start).containsExactly(0, 3, 7);
    }

    @Test
    void 위치는_UTF16_기준이다() {
        String ocr = "𠀀자 왕자"; // 첫 글자는 UTF-16 두 칸
        String latest = "가 𠀀자 왕자";
        List<Word> words = List.of(new Word("𠀀자", 0.5), new Word("왕자", 0.6));

        assertThat(WordAlignment.align(ocr, words, latest))
                .containsExactly(new WordConfidence(2, 5, 0.5), new WordConfidence(6, 8, 0.6));
    }

    @Test
    void 거의_다시_쓴_글이면_앞뒤_같은_부분의_낱말만() {
        StringBuilder middle = new StringBuilder();
        StringBuilder rewritten = new StringBuilder();
        Random random = new Random(1);
        for (int i = 0; i < 3000; i++) {
            middle.append((char) ('가' + random.nextInt(50)));
            rewritten.append((char) ('A' + random.nextInt(26)));
        }
        String ocr = "처음 " + middle + " 마지막";
        String latest = "처음 " + rewritten + " 마지막";
        List<Word> words = List.of(new Word("처음", 0.5), new Word(middle.toString(), 0.6), new Word("마지막", 0.7));

        assertThat(WordAlignment.align(ocr, words, latest)).extracting(WordConfidence::confidence).containsExactly(0.5, 0.7);
    }

    @Test
    void 글자_대응은_순서를_지키고_같은_글자만_가장_많이_잇는다() throws Exception {
        Method charMap = WordAlignment.class.getDeclaredMethod("charMap", String.class, String.class);
        charMap.setAccessible(true);
        Random random = new Random(42);
        for (int round = 0; round < 500; round++) {
            String a = randomText(random, random.nextInt(40));
            String b = mutate(random, a);
            int[] map = (int[]) charMap.invoke(null, a, b);

            int matched = 0;
            int last = -1;
            for (int i = 0; i < a.length(); i++) {
                if (map[i] >= 0) {
                    assertThat(map[i]).as("%s → %s", a, b).isGreaterThan(last);
                    assertThat(b.charAt(map[i])).isEqualTo(a.charAt(i));
                    last = map[i];
                    matched++;
                }
            }
            assertThat(matched).as("최장 공통 부분 %s → %s", a, b).isEqualTo(lcs(a, b));
        }
    }

    private static String randomText(Random random, int length) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < length; i++) {
            s.append("가나다 \n".charAt(random.nextInt(5)));
        }
        return s.toString();
    }

    private static String mutate(Random random, String a) {
        StringBuilder s = new StringBuilder(a);
        int edits = random.nextInt(8);
        for (int i = 0; i < edits; i++) {
            int op = random.nextInt(3);
            if (op == 0 || s.isEmpty()) {
                s.insert(random.nextInt(s.length() + 1), "가나라 ".charAt(random.nextInt(4)));
            } else if (op == 1) {
                s.deleteCharAt(random.nextInt(s.length()));
            } else {
                s.setCharAt(random.nextInt(s.length()), "라마".charAt(random.nextInt(2)));
            }
        }
        return s.toString();
    }

    private static int lcs(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                dp[i][j] = a.charAt(i - 1) == b.charAt(j - 1) ? dp[i - 1][j - 1] + 1 : Math.max(dp[i - 1][j], dp[i][j - 1]);
            }
        }
        return dp[a.length()][b.length()];
    }
}
