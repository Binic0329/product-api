package com.example.product_api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// 배포 플랫폼이 부르는 health check는 키 없이 열리고, 다른 Actuator 엔드포인트는 노출되지 않는지 검증한다 (Story 15)
// 플랫폼은 X-API-Key를 보내지 않으므로 기본 헤더 없는 MockMvc를 쓴다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class HealthCheckIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void healthIsOpenWithoutKeyAndHidesDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            // DB 종류·디스크 용량 같은 내부 정보는 응답에 넣지 않는다
            .andExpect(jsonPath("$.components").doesNotExist())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        // /actuator는 노출된 엔드포인트 목록(discovery) 페이지라서 함께 닫는다
        for (String path : new String[] {"/actuator", "/actuator/env", "/actuator/beans",
                "/actuator/configprops", "/actuator/mappings", "/actuator/info"}) {
            mockMvc.perform(get(path))
                .andExpect(status().isNotFound());
        }
    }
}
