package com.example.product_api;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ProductApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(ProductApiApplication.class, args);
	}

	// 시간을 주입받게 해서 테스트에서는 원하는 시각을 넣는다 (AiRateLimiter)
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
