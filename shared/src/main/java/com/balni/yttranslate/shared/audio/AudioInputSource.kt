package com.balni.yttranslate.shared.audio

/**
 * v1.1 — 소리를 어디서 읽을지 정하는 **입력 소스**.
 *
 * · [INTERNAL] **내부 소리** — `MediaProjection` + `AudioPlaybackCapture`. Chrome 브라우저 등에서는
 *   잘 되지만, 유튜브 앱처럼 `AudioPlaybackCapture` 를 막아 둔 앱은 0 샘플만 들어온다.
 * · [MIC] **마이크 듣기** — `AudioRecord(MediaRecorder.AudioSource.MIC)` 로 스피커에서 나오는 소리와
 *   주변 소리를 직접 듣는다. MediaProjection 동의 창 없이 바로 시작하고, 유튜브 앱·TV 소리도 읽는다.
 *   (이어폰·블루투스로만 들으면 마이크에 소리가 들어오지 않는다.)
 */
enum class AudioInputSource(
    val key: String,
    /** 설정 화면의 이름 — `내부 소리` / `마이크 듣기` */
    val label: String,
    /** 메인 화면의 작은 세그먼트 칩 글자 — `내부 소리` / `마이크` */
    val chipLabel: String,
    /** 번역 중 상태 줄에 붙는 설명 */
    val listeningText: String
) {
    INTERNAL(
        key = "internal",
        label = "내부 소리",
        chipLabel = "내부 소리",
        listeningText = "유튜브를 재생하면 안경 상단에 한글 자막이 뜹니다"
    ),
    MIC(
        key = "mic",
        label = "마이크 듣기",
        chipLabel = "마이크",
        listeningText = "유튜브 앱 소리를 스피커로 재생하면 안경 상단에 한글 자막이 뜹니다 (정상 음량 유지)"
    );

    companion object {
        const val KEY_INTERNAL = "internal"
        const val KEY_MIC = "mic"

        /** 저장된 문자열 → 입력 소스. 모르는 값·빈 값은 기본값 [INTERNAL] */
        fun fromKey(key: String?): AudioInputSource =
            values().firstOrNull { it.key == key?.trim()?.lowercase() } ?: INTERNAL

        fun keyOf(source: AudioInputSource): String = source.key

        fun allKeys(): List<String> = values().map { it.key }
    }
}
