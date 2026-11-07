package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.LocalCredential;
import com.dayseye.server.common.util.TokenHasher;
import java.time.LocalDateTime;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 비밀번호 확인과 연속 실패 잠금 (로그인, 비밀번호 변경이 같이 쓴다. 실패 횟수도 둘이 합산).
 * - 잠긴 동안은 비밀번호가 맞아도 LOCKED
 * - 잠금 시간이 지났으면 실패 횟수를 0부터 다시 센다
 * - 틀리면 +1, 정해진 횟수(5)째 틀린 응답부터 LOCKED
 * - ASCII 33~126 밖의 문자가 들어간 입력은 BCrypt를 돌리지 않고 바로 "틀림"으로 센다 (가입 규칙상 그런 비밀번호는 없음)
 */
@Component
public class PasswordChecker {

    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("^[\\x21-\\x7E]+$");

    private final PasswordEncoder encoder;
    private final AuthProperties properties;
    /** 없는 아이디로 로그인할 때 비교할 해시 (응답 시간으로 아이디가 있는지 드러나지 않게) */
    private final String dummyHash;

    public PasswordChecker(PasswordEncoder encoder, AuthProperties properties) {
        this.encoder = encoder;
        this.properties = properties;
        this.dummyHash = encoder.encode(TokenHasher.randomToken());
    }

    public enum Result {
        MATCHED,
        MISMATCHED,
        LOCKED
    }

    public String hash(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    /**
     * FOR UPDATE로 잠근 행을 받아 확인하고, 실패 횟수·잠금을 그 행에 기록한다.
     * 호출하는 쪽 트랜잭션이 커밋해야 기록이 남는다 (실패 응답을 던져도 커밋되도록 noRollbackFor를 쓴다).
     */
    public Result check(LocalCredential credential, String rawPassword, LocalDateTime nowUtc) {
        if (credential.isLocked(nowUtc)) {
            return Result.LOCKED;
        }
        credential.releaseExpiredLock(nowUtc);
        if (!isAllowed(rawPassword) || !encoder.matches(rawPassword, credential.getPasswordHash())) {
            credential.recordFailure(nowUtc, properties.maxLoginFailures(), properties.lockDuration());
            return credential.isLocked(nowUtc) ? Result.LOCKED : Result.MISMATCHED;
        }
        credential.recordSuccess();
        return Result.MATCHED;
    }

    /** 없는 아이디: 결과는 버리고 BCrypt 비교만 한 번 돌린다 */
    public void simulateCheck(String rawPassword) {
        if (isAllowed(rawPassword)) {
            encoder.matches(rawPassword, dummyHash);
        }
    }

    private static boolean isAllowed(String rawPassword) {
        return rawPassword != null && ALLOWED_CHARACTERS.matcher(rawPassword).matches();
    }
}
