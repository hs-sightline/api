package com.hssightline.api.common;

import org.springframework.http.HttpStatus;

/**
 * API 명세서의 커스텀 결과 코드. 앱은 메시지 문구가 아닌 이 code로 분기한다.
 * 메시지는 사용자에게 그대로 보여 줄 문구이며 내부 예외·파일 경로·RTSP 자격증명을 담지 않는다.
 */
public enum ResultCode {

	// 성공
	STATE_FETCHED(HttpStatus.OK, "서버와 관제 상태를 조회했어요."),
	CAMERAS_FETCHED(HttpStatus.OK, "카메라 목록을 조회했어요."),
	CAMERA_CREATED(HttpStatus.CREATED, "카메라를 등록했어요."),
	CAMERA_DELETED(HttpStatus.NO_CONTENT, ""),
	SESSION_STARTED(HttpStatus.CREATED, "분석 시작 요청을 접수했어요."),
	SESSION_PAUSED(HttpStatus.OK, "분석을 일시정지했어요."),
	SESSION_RESUMED(HttpStatus.OK, "분석을 재개했어요."),
	SESSION_STOPPED(HttpStatus.OK, "관제를 종료했어요."),
	FRAME_FETCHED(HttpStatus.OK, ""),
	FRAME_PENDING(HttpStatus.NO_CONTENT, ""),
	DETECTIONS_FETCHED(HttpStatus.OK, "감지 기록을 조회했어요."),
	DETECTION_FETCHED(HttpStatus.OK, "감지 상세를 조회했어요."),
	ACTION_SAVED(HttpStatus.OK, "조치 기록을 저장했어요."),
	SCENE_IMAGE_FETCHED(HttpStatus.OK, ""),
	CONVERSATION_CREATED(HttpStatus.CREATED, "대화를 시작했어요."),
	ASSISTANT_TURN_CREATED(HttpStatus.CREATED, "질문 처리 결과를 저장했어요."),
	ASSISTANT_TURN_FETCHED(HttpStatus.OK, "질문 처리 결과를 조회했어요."),
	SPEECH_TRANSCRIBED(HttpStatus.OK, "음성을 텍스트로 변환했어요."),

	// 공통 오류
	VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요."),
	INVALID_ROI(HttpStatus.BAD_REQUEST, "관심 구역의 범위와 경계 순서를 확인해 주세요."),
	INVALID_CURSOR(HttpStatus.BAD_REQUEST, "목록을 처음부터 다시 불러와 주세요."),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요."),
	SERVER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "분석 서버 상태를 확인해 주세요."),

	// 카메라
	CAMERA_NOT_FOUND(HttpStatus.NOT_FOUND, "카메라를 찾을 수 없어요."),
	DEMO_CAMERA_DELETE_FORBIDDEN(HttpStatus.FORBIDDEN, "시연 카메라는 삭제할 수 없어요."),
	CAMERA_HOST_NOT_ALLOWED(HttpStatus.FORBIDDEN, "허용된 카메라 주소를 입력해 주세요."),
	CAMERA_CONNECTION_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "영상을 연결할 수 없습니다. 카메라 주소와 네트워크를 확인해 주세요."),
	CAMERA_IN_USE(HttpStatus.CONFLICT, "관제를 종료한 뒤 카메라를 삭제해 주세요."),

	// 관제 및 영상
	SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "관제 세션을 찾을 수 없어요."),
	WEB_CONTROL_ACTIVE(HttpStatus.CONFLICT, "브라우저 관제를 먼저 종료해 주세요."),
	SESSION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "이미 해당 카메라를 관제하고 있어요."),
	SESSION_BUSY(HttpStatus.CONFLICT, "관제 전환이 진행 중이에요. 잠시 후 다시 시도해 주세요."),
	INVALID_SESSION_STATE(HttpStatus.CONFLICT, "관제 상태가 변경되었어요. 다시 확인해 주세요."),
	SESSION_ENDED(HttpStatus.CONFLICT, "종료된 관제예요. 분석을 다시 시작해 주세요."),
	ANALYSIS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "영상 분석 기능을 사용할 수 없어요."),
	FRAME_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "현재 영상 장면을 불러오지 못했어요."),

	// 감지 기록 및 조치
	DETECTION_NOT_FOUND(HttpStatus.NOT_FOUND, "감지 기록을 찾을 수 없어요."),
	SCENE_NOT_FOUND(HttpStatus.NOT_FOUND, "근거 장면을 찾을 수 없어요."),
	IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "저장된 이미지를 찾을 수 없어요."),
	ACTION_VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 변경사항이 있어요. 최신 조치 기록을 확인해 주세요."),
	MEDIA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "장면을 불러오지 못했어요. 잠시 후 다시 시도해 주세요."),

	// 도우미
	CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "대화를 찾을 수 없어요. 새 대화를 시작해 주세요."),
	TURN_NOT_FOUND(HttpStatus.NOT_FOUND, "질문 처리 결과를 찾을 수 없어요."),
	TURN_ID_CONFLICT(HttpStatus.CONFLICT, "기존 질문과 요청 내용이 달라요."),
	CONVERSATION_BUSY(HttpStatus.CONFLICT, "이전 질문의 답변을 기다려 주세요."),
	ASSISTANT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "도우미 기능을 사용할 수 없어요."),

	// 음성
	EMPTY_AUDIO(HttpStatus.BAD_REQUEST, "녹음된 음성이 없어요. 다시 녹음해 주세요."),
	AUDIO_DURATION_EXCEEDED(HttpStatus.BAD_REQUEST, "음성은 20초 이내로 녹음해 주세요."),
	AUDIO_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "음성 파일 용량이 너무 커요. 다시 녹음해 주세요."),
	UNSUPPORTED_AUDIO(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 음성 형식이에요."),
	SPEECH_NOT_RECOGNIZED(HttpStatus.UNPROCESSABLE_ENTITY, "말씀하신 내용을 인식하지 못했어요. 다시 말해 주세요."),
	STT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "음성 인식 기능을 사용할 수 없어요. 직접 입력해 주세요.");

	private final HttpStatus status;

	private final String message;

	ResultCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	public HttpStatus status() {
		return status;
	}

	public String message() {
		return message;
	}

}
