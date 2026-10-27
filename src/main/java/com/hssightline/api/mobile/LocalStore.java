package com.hssightline.api.mobile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.springframework.stereotype.Component;

/**
 * 명세서의 숫자 문자열 ID와 AI 서비스 내부 ID(UUID·hex)의 대응, 감지별 조치 version을
 * data/mobile-api.properties에 저장한다. 사건 기록·조치 저장을 이 서비스의 DB로 옮기기 전까지 쓰는
 * 작은 영속 저장소다.
 */
@Component
public class LocalStore {

	/** ID 종류와 첫 번호. 카메라는 명세서 예시처럼 1001부터 시작한다. */
	public enum Kind {

		CAMERA("camera", 1001), SESSION("session", 1), EVENT("event", 1);

		final String prefix;

		final long first;

		Kind(String prefix, long first) {
			this.prefix = prefix;
			this.first = first;
		}

	}

	private final Path file;

	private final Properties props = new Properties();

	private final Map<String, String> reverse = new HashMap<>();

	public LocalStore(MobileProperties properties) {
		this.file = properties.dataDir().resolve("mobile-api.properties");
		if (Files.isRegularFile(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				props.load(in);
			}
			catch (IOException ex) {
				throw new UncheckedIOException("Cannot read " + file, ex);
			}
		}
		for (String key : props.stringPropertyNames()) {
			if (key.startsWith("id.")) {
				String rest = key.substring(3);
				int colon = rest.indexOf(':');
				reverse.put(rest.substring(0, colon) + ":" + props.getProperty(key), rest.substring(colon + 1));
			}
		}
	}

	/** 내부 ID에 대응하는 공개 숫자 ID. 처음 보는 ID면 새 번호를 준다. */
	public synchronized String publicId(Kind kind, String internalId) {
		String key = "id." + kind.prefix + ":" + internalId;
		String existing = props.getProperty(key);
		if (existing != null) {
			return existing;
		}
		String nextKey = "next." + kind.prefix;
		long next = Long.parseLong(props.getProperty(nextKey, Long.toString(kind.first)));
		String id = Long.toString(next);
		props.setProperty(key, id);
		props.setProperty(nextKey, Long.toString(next + 1));
		reverse.put(kind.prefix + ":" + id, internalId);
		save();
		return id;
	}

	/** 공개 숫자 ID로 내부 ID를 찾는다. 숫자가 아니거나 모르는 ID면 비어 있다. */
	public synchronized Optional<String> internalId(Kind kind, String publicId) {
		if (publicId == null || !publicId.matches("\\d{1,18}")) {
			return Optional.empty();
		}
		return Optional.ofNullable(reverse.get(kind.prefix + ":" + publicId));
	}

	/** 감지의 조치 version. 저장한 적이 없으면 null. */
	public synchronized Integer actionVersion(String eventInternalId) {
		String value = props.getProperty("action." + eventInternalId);
		return value == null ? null : Integer.valueOf(value);
	}

	public synchronized void saveActionVersion(String eventInternalId, int version) {
		props.setProperty("action." + eventInternalId, Integer.toString(version));
		save();
	}

	private void save() {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			try (OutputStream out = Files.newOutputStream(temp)) {
				props.store(out, "Sightline API: public ID mapping and action versions");
			}
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Cannot write " + file, ex);
		}
	}

}
