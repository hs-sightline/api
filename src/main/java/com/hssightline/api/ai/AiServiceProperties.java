package com.hssightline.api.ai;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** FastAPI AI 서비스 연결 설정 (application.yml의 sightline.ai). */
@ConfigurationProperties("sightline.ai")
public record AiServiceProperties(
		@DefaultValue("http://127.0.0.1:8770") URI url,
		@DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("180s") Duration readTimeout) {

	/** "/api/health?x=1" 같은 경로를 AI 서비스 주소에 붙인다. */
	public URI resolve(String pathAndQuery) {
		String base = url.toString().replaceAll("/+$", "");
		return URI.create(base + pathAndQuery);
	}

}
