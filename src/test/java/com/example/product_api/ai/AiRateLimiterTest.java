package com.example.product_api.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

// 시간을 직접 정하는 가짜 Clock을 넣어, 1분을 기다리지 않고 호출 제한을 검증한다
class AiRateLimiterTest {

    private final Clock clock = mock(Clock.class);

    @Test
    void allowsUpToLimitAndRejectsNext() {
        AiRateLimiter limiter = new AiRateLimiter(10, clock);

        for (int i = 1; i <= 10; i++) {
            assertThat(limiter.tryAcquire()).as("%d번째 호출", i).isTrue();
        }
        assertThat(limiter.tryAcquire()).as("11번째 호출").isFalse();
    }

    // 59.999초까지는 같은 칸, 60초부터 다음 칸
    @Test
    void allowsAgainWhenNextMinuteStarts() {
        AiRateLimiter limiter = new AiRateLimiter(1, clock);
        assertThat(limiter.tryAcquire()).isTrue();

        when(clock.millis()).thenReturn(59_999L);
        assertThat(limiter.tryAcquire()).isFalse();

        when(clock.millis()).thenReturn(60_000L);
        assertThat(limiter.tryAcquire()).isTrue();
        assertThat(limiter.tryAcquire()).isFalse();
    }

    @Test
    void zeroLimitRejectsEveryCall() {
        assertThat(new AiRateLimiter(0, clock).tryAcquire()).isFalse();
    }

    // 음수는 설정 실수이므로 조용히 전부 거부하지 않고 시작할 때 알린다
    @Test
    void negativeLimitFailsAtStartup() {
        assertThatThrownBy(() -> new AiRateLimiter(-1, clock))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("ai.rate-limit.max-requests-per-minute must be 0 or greater");
    }

    @Test
    void concurrentCallsNeverExceedLimit() {
        AiRateLimiter limiter = new AiRateLimiter(10, clock);

        long allowed = IntStream.range(0, 1000).parallel().filter(i -> limiter.tryAcquire()).count();

        assertThat(allowed).isEqualTo(10);
    }
}
