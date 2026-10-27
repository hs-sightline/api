package com.hssightline.api.mobile;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 모바일 API 설정 (application.yml의 sightline.mobile).
 *
 * @param dataDir 숫자 ID 매핑·조치 버전을 저장할 폴더
 * @param allowedCameraHosts 등록을 허용할 카메라 호스트(또는 host:port). 비어 있으면 모두 허용
 * @param assistantWait 질문 등록 요청이 답변을 기다리는 최대 시간. 넘으면 PROCESSING으로 응답한다
 * @param assistantTimeout 이 시간이 지나도 끝나지 않은 질문은 FAILED로 정리한다
 * @param cacheTtl 상태 폴링(0.45초)마다 AI 기록 목록을 다시 읽지 않도록 두는 짧은 캐시
 */
@ConfigurationProperties("sightline.mobile")
public record MobileProperties(
		@DefaultValue("data") Path dataDir,
		@DefaultValue List<String> allowedCameraHosts,
		@DefaultValue("25s") Duration assistantWait,
		@DefaultValue("60s") Duration assistantTimeout,
		@DefaultValue("400ms") Duration cacheTtl) {
}
