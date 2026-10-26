package com.hssightline.api.ai;

import java.net.http.HttpClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiClientConfig {

	@Bean
	HttpClient aiHttpClient(AiServiceProperties properties) {
		// uvicorn은 HTTP/2 업그레이드를 받지 않으므로 HTTP/1.1로 고정한다.
		return HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(properties.connectTimeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

}
