# Balni 유튜브영상번역 — 구조

## 모듈
- `shared` — 순수 Kotlin/JVM. 단위 테스트가 안드로이드 없이 돈다.
  - `audio/AudioSpec.kt` — 16kHz · 모노 · PCM_16BIT, 청크 간격 옵션 1.5/2.0/3.0초
  - `audio/AudioChunkSplitter.kt` — `AudioRecord.read` 조각 → 청크 덩어리(PcmChunk)
  - `audio/AudioInputSource.kt` — v1.1 입력 소스 `INTERNAL`(내부 소리) / `MIC`(마이크 듣기) · 키(`internal`/`mic`) · 칩 글자
  - `audio/VadGate.kt` — RMS VAD(무음 건너뛰기 · 내부 220 / 마이크 520), 디지털 무음 판정, `CaptureWatch`(연속 0 샘플 10초 → CAPTURE_BLOCKED)
  - `engine/TranslationEngine.kt` · `EngineModels.kt` · `EngineProtocol.kt` — Gemini Audio / OpenAI / Groq 요청 본문·응답 파서·WAV·멀티파트·오류 안내
  - `text/LanguageBadge.kt` — `[EN] [JA] [ZH] [KO] …` 뱃지
  - `text/SubtitleFormatter.kt` · `caption/SubtitlePolicy.kt` — 줄바꿈·길이 제한·말줄임·표시 정책
  - `caption/SubtitlePipeline.kt` — 입력 소스별 분할 → VAD → 캡처 차단(내부=DRM/Chrome 안내, 마이크=무음 안내) → 번역 → 자막 줄바꿈
  - `hud/HudLayoutEngine.kt` — 480×640 상단 30% 전용 레이아웃 + 겹침/영역 검사
  - `protocol/YtTranslateCodec.kt` — 블루투스 SPP JSON 한 줄 프로토콜
  - `update/` — ReleaseManifest · UpdatePolicy · ApkTransfer (저장소 `ssil247-boop/balni-yt-translate`, `apk-latest`)
- `phone` (`com.balni.yttranslate.phone`)
  - `MainActivity` — 심플 메인 · ⚙ `PopupWindow` 4줄 · 입력 소스 세그먼트 칩(`내부 소리` / `마이크`) · 내부 소리=MediaProjection 동의 → `AudioCaptureService.start`, 마이크=`startMic`(동의 창 없음) · 0 샘플 차단 시 `🎤 마이크 모드로 1탭 전환`
  - `SettingsActivity` — 4 패널(자막 · 번역 설정 / API 입력 / 펌업 / 후원). API 키 `👁️ 보기/숨기기` · `📋 복사`(`ApiKeyFieldPolicy`) · 입력 소스 선택. AndroidManifest 에 등록(계약 테스트)
  - `AudioCaptureService` — 전경 서비스 `mediaProjection|microphone` · 내부 소리 `AudioPlaybackCapture` / 마이크 `AudioRecord(MediaRecorder.AudioSource.MIC)` · 읽기/번역 스레드 분리 · `onTimeout` · 세션 즉시 반납
  - `TranslationClients` — `RemoteTranslator` (HttpURLConnection, 키는 헤더로만)
  - `TranslateRuntime` — 상태·SPP 서버·업데이트·자동 펌업 오케스트레이션
  - `GlassesLink` / `GlassesLinkService` — 블루투스 SPP 서버(폰)
  - `UpdateManager` / `UpdatePasswordPolicy` / `UpdatePasswordGate` — 릴리스 확인·SHA-256 대조·비밀번호 게이트
  - `Prefs` / `PrefsCodec` · `CrashRecorder` · `EdgeInsetPolicy` · `DonationPolicy` · `UiPolicy` · `SettingsPolicy` · `ApiKeyFieldPolicy`
- `glasses` (`com.balni.yttranslate.glasses`)
  - `HudActivity` · `HudView` · `HudState` · `BluetoothClient` — #00FF66 상단 자막 · SPP 클라이언트 · 무선 펌업 수신 · TTS 없음

## 소리 → 자막 흐름
```
유튜브 재생
  → [내부 소리] AudioPlaybackCapture(USAGE_MEDIA)  |  [마이크 듣기] AudioRecord(AudioSource.MIC)  16kHz mono PCM
  → AudioChunkSplitter (청크 간격)
  → VadGate: 무음이면 스킵 (API 절약)
  → CaptureWatch: 연속 0 샘플 10초 → 내부 소리=CaptureBlocked(DRM·Chrome/마이크 안내) / 마이크=마이크 무음 안내 / 말소리 → 복구
  → RemoteTranslator: Gemini(오디오 1회) 또는 Whisper→채팅(2회)
  → SubtitleFormatter: 설정(글자 크기·줄 수)에 맞춰 줄바꿈·말줄임
  → YtTranslateCodec.encodeSubtitle → GlassesLink SPP
  → 안경 HudView: 화면 위쪽 30% 안에만 #00FF66 자막 (durationMs 후 사라짐)
```

## 펌업 정책
- 릴리스: `https://api.github.com/repos/ssil247-boop/balni-yt-translate/releases/tags/apk-latest`
  본문 `VERSION_CODE` / `VERSION_NAME`, 자산 `BalniYtTranslate-Phone-vX.Y.apk` · `BalniYtTranslate-Glasses-vX.Y.apk` · `sha256.txt`
- 자동 펌업(기본 ON · 🔄 펌업 화면 스위치로 끌 수 있음): 안경 연결 시 **이미 받아 둔** 안경 APK 만 전송
- 새 내려받기: `UpdatePasswordGate` (4자리 숫자 · 공란 시작 · numberPassword · 자동채우기/저장 차단 · 솔트+SHA-256 해시)
- 내려받은 파일은 SHA-256 이 `sha256.txt` 와 같을 때만 설치/전송
