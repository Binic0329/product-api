package com.example.product_api.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// app.api-key가 없으면 서버(컨텍스트) 시작이 실패해야 한다. 배포할 때 설정을 빼먹어도 무방비로 열리지 않게 하기 위함
class ApiKeyStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ApiKeyInterceptor.class);

    @Test
    void startsWhenKeyIsSet() {
        runner.withPropertyValues("app.api-key=some-key").run(context ->
            assertThat(context).hasSingleBean(ApiKeyInterceptor.class));
    }

    @Test
    void failsToStartWhenKeyIsMissing() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessage("API_KEY is not set");
        });
    }

    @Test
    void failsToStartWhenKeyIsBlank() {
        runner.withPropertyValues("app.api-key=   ").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessage("API_KEY is not set");
        });
    }
}
