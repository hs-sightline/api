package com.hssightline.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Sightline 공개 API. 모바일 앱과 웹 화면은 이 서비스에만 접속한다.
 * 분석·음성·LLM 요청은 FastAPI AI 서비스로 전달하고, 사용자·시설·사건 기록·인증 API는
 * 이 서비스로 차례로 옮겨 온다.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SightlineApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(SightlineApiApplication.class, args);
	}

}
