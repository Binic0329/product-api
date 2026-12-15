package com.example.product_api.ai;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// AI 호출 횟수를 서버 전체에서 1분 단위로 제한한다 (고정 윈도우)
@Component
public class AiRateLimiter {

    private final int maxRequestsPerMinute;
    private final Clock clock;
    private long currentMinute;
    private int count;

    // shortcut: 서버 메모리에만 세고 칸 경계에서는 짧은 시간에 한도의 2배까지 통과함.
    // 서버가 여러 대가 되거나 더 고른 제한이 필요하면 공유 저장소·토큰 버킷으로 바꾼다
    public AiRateLimiter(@Value("${ai.rate-limit.max-requests-per-minute}") int maxRequestsPerMinute, Clock clock) {
        // 0은 전부 차단 용도로 허용하고, 음수는 설정 실수이므로 시작을 실패시킨다
        if (maxRequestsPerMinute < 0) {
            throw new IllegalStateException("ai.rate-limit.max-requests-per-minute must be 0 or greater");
        }
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.clock = clock;
    }

    // 호출해도 되면 1회를 차감하고 true. synchronized: 동시 요청에도 카운터가 꼬이지 않게 한다
    public synchronized boolean tryAcquire() {
        long minute = clock.millis() / 60_000;
        if (minute != currentMinute) {
            currentMinute = minute;
            count = 0;
        }
        if (count >= maxRequestsPerMinute) {
            return false;
        }
        count++;
        return true;
    }
}
