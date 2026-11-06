package com.dayseye.server;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class DaysEyeServerApplication {

    public static void main(String[] args) {
        useUtc();
        SpringApplication.run(DaysEyeServerApplication.class, args);
    }

    /**
     * 서버 JVM은 UTC로 실행한다. DB 저장 시각(UTC)이 JVM 시간대(예: 개발 PC의 서울)를 거치며 9시간 밀리지 않도록.
     * 서울 시간은 API 응답에서만 명시적으로 바꾼다 (TimeConfig, UtcTime).
     */
    static void useUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }
}
