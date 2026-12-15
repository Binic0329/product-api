package com.example.product_api;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;

// 통합 테스트용 MySQL을 Docker 컨테이너로 띄운다. 실제 서버·compose.yaml과 같은 mysql:8.4
// @ServiceConnection이 컨테이너의 주소·계정을 spring.datasource.*로 넣어 주므로 테스트 설정 파일에 DB 주소가 없다
// 컨테이너는 static 하나라서, 설정이 달라 Spring 컨텍스트가 여러 개 생겨도 테스트 실행 전체에서 한 번만 뜬다
// Docker가 꺼져 있으면 테스트가 실패할 뿐, 로컬 MySQL(localhost:3306)에는 접속하지 않는다
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return MYSQL;
    }
}
