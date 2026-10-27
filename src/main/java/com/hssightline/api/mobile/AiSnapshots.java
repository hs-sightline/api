package com.hssightline.api.mobile;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.hssightline.api.ai.AiClient;
import com.hssightline.api.common.ApiException;
import com.hssightline.api.common.ResultCode;

import org.springframework.stereotype.Component;

/**
 * AI 서비스의 관제 상태·카메라·감지 기록을 읽는다. 앱이 0.45초마다 상태를 조회하므로
 * 기록과 카메라 목록은 짧게 캐시하고, 이 서비스가 바꾼 직후에는 캐시를 비운다.
 */
@Component
public class AiSnapshots {

	private final AiClient ai;

	private final Clock clock;

	private final Cache<List<Map<String, Object>>> records;

	private final Cache<List<Map<String, Object>>> cameras;

	public AiSnapshots(AiClient ai, MobileProperties properties) {
		this.ai = ai;
		this.clock = Clock.systemUTC();
		this.records = new Cache<>(properties.cacheTtl().toMillis(), () -> Json.list(require(ai.get("/api/analyses")), "items"));
		this.cameras = new Cache<>(properties.cacheTtl().toMillis(), () -> Json.list(require(ai.get("/api/mobile/cameras")), "items"));
	}

	/** AI 서비스의 모바일 관제 상태(camera_id·session_id·running·paused·ended·error·frame_seq·result). */
	public Map<String, Object> liveState() {
		return require(ai.get("/api/mobile/state"));
	}

	/** 모든 감지·분석 기록. 최근순. */
	public List<Map<String, Object>> records() {
		return records.get();
	}

	public List<Map<String, Object>> cameras() {
		return cameras.get();
	}

	public void recordsChanged() {
		records.clear();
	}

	public void camerasChanged() {
		cameras.clear();
	}

	private static Map<String, Object> require(AiClient.Reply reply) {
		if (!reply.ok()) {
			throw new ApiException(ResultCode.SERVER_UNAVAILABLE);
		}
		return reply.body();
	}

	private final class Cache<T> {

		private final long ttlMillis;

		private final Supplier<T> loader;

		private T value;

		private Instant loadedAt = Instant.EPOCH;

		Cache(long ttlMillis, Supplier<T> loader) {
			this.ttlMillis = ttlMillis;
			this.loader = loader;
		}

		synchronized T get() {
			Instant now = clock.instant();
			if (value == null || now.toEpochMilli() - loadedAt.toEpochMilli() >= ttlMillis) {
				value = loader.get();
				loadedAt = now;
			}
			return value;
		}

		synchronized void clear() {
			value = null;
		}

	}

}
