# 변경 기록

## v1.1 (versionCode 2) — 2026-12-19

실기기에서 유튜브 앱의 `AudioPlaybackCapture` 차단(`0 샘플` 경고)이 확인되어 **마이크 듣기 모드**와 **API 키 보기/복사**를 더한 업데이트.

### 새 기능
- **입력 소스 `내부 소리` ↔ `마이크 듣기`** — 메인 카드의 작은 세그먼트 칩(`내부 소리` / `마이크`)으로 1탭 전환 · 요약 1줄·헤더 상태에 소스 표시 · 설정 화면에 입력 소스 선택 칸 추가
- **마이크 듣기(MIC)**: `RECORD_AUDIO` 권한만으로 **MediaProjection 동의 창 없이** `AudioRecord(MediaRecorder.AudioSource.MIC, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, …)` 시작 · `foregroundServiceType="mediaProjection|microphone"` + `FOREGROUND_SERVICE_MICROPHONE` · 마이크 VAD 임계값 520 RMS(내부 소리 220) · 중지·오류·`onTimeout()`·`onDestroy` 시 `AudioRecord` 즉시 해제 · 0 샘플은 DRM 이 아니라 **마이크 무음(음량·마이크 확인)** 안내
- **내부 소리 DRM 안내 개선**: 연속 0 샘플 10초 → `Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요` + 메인에 **`🎤 마이크 모드로 1탭 전환`** 버튼(차단일 때만 표시, 누르면 멈추고 마이크로 재시작)
- **ROKID 연결 상태 안내**: 번역 중 연결 전·대기 중이면 상태 줄에 `ROKID 연결을 켜야 안경에 자막이 떠요` / `안경을 기다리는 중 (ROKID 연결 대기)`
- **API 키 `👁️ 보기/숨기기` + `📋 복사`** — `⚙ → 🔑 API 입력`의 API 키 필드 아래 · 기본 숨김(`••••`) · `👁️ 보기` → `🙈 숨기기` · `📋 복사` → 클립보드 + `복사됐어요` 토스트 · Gemini/OpenAI/Groq 공통 · 엔진 전환 시 숨김 복귀 (`ApiKeyFieldPolicy`)
- **펌업 비밀번호는 그대로** — `numberPassword` 마스킹 · 공란 · 자동 채우기/저장 차단 · 보기/복사 없음(테스트로 강제)
- 버전 `versionCode 2` · `versionName 1.1` (폰·안경), 자산 `BalniYtTranslate-Phone-v1.1.apk` · `BalniYtTranslate-Glasses-v1.1.apk`

### 검증
- 단위·시뮬레이션 테스트 **121개 통과, 실패 0** (shared 73 · phone 42 · glasses 6)
- `ManifestContractTest` — `foregroundServiceType="mediaProjection|microphone"`, `FOREGROUND_SERVICE_MICROPHONE`, `MediaRecorder.AudioSource.MIC`, `SettingsActivity` 등록 검증
- APK: `versionCode='2' versionName='1.1'` · `targetSdkVersion:'36'` · `apksigner` 인증서 SHA-256 `e1044484…7a8462`
- 원격 `sha256sum -c sha256.txt` OK

## v1.0 (versionCode 1) — 2026-12-19

첫 배포. **Balni 유튜브영상번역** — 유튜브 소리를 안경 상단 한글 자막으로.

### 앱
- 앱 표시 이름 **`Balni 유튜브영상번역`** (폰) · **`Balni 유튜브영상번역 안경`** (안경)
- 패키지 `com.balni.yttranslate.phone` / `com.balni.yttranslate.glasses` · `versionCode 1` · `versionName 1.0` · `minSdk 29` · `targetSdk 36`

### 소리 캡처 · 번역
- `MediaProjection` + `AudioPlaybackCapture`(USAGE_MEDIA · USAGE_GAME · USAGE_UNKNOWN) → 16kHz 모노 16-bit PCM
- 청크 간격 1.5 / 2.0 / 3.0초(기본 2.0초) · VAD(RMS) 무음 건너뛰기 · **연속 0 샘플 10초 → DRM·캡처 차단 배지**
- 전경 서비스 `AudioCaptureService` (`foregroundServiceType="mediaProjection"`) · Android 15/16 `onTimeout()` 안전 종료 · 중지/오류 시 `AudioRecord`·`MediaProjection` 즉시 반납
- 번역 엔진 어댑터: **Gemini Audio(기본, 무료 티어)** · OpenAI Whisper+GPT · Groq Whisper+Llama — 사용자 본인 API 키만 사용
- HTTP 401/403 · 429 · 413 · 5xx · 네트워크 오류를 사용자 안내 문구로 변환
- **한국어 더빙(TTS) 없음**

### 안경 상단 자막
- 480×640 · **#00FF66 단색 녹색** 3단계 · **화면 위쪽 30%(192px) 안에만** 표시 · 중앙·하단 비움
- 감지 언어 뱃지 `[EN]` · 글자 크기 소/중/대 · 줄 수 1/2 · 유지 시간 3/5/8초 · 원문 작게 ON/OFF
- 블루투스 SPP JSON 프로토콜(`subtitle` · `status` · `clear` · 펌업 조각)

### 화면
- 심플 메인: 헤더(`Balni 유튜브영상번역` + 상태 + `ROKID 연결` 토글 칩 + ⚙) · `▶ 번역 시작 / ■ 번역 중지` · 요약 1줄 · 최근 번역 자막 미리보기
- ⚙ 둥근 흰색 드롭다운 팝업 4줄: **⚙️ 자막 · 번역 설정 / 🔑 API 입력 / 🔄 펌업 (업데이트) / ☕ 후원하기**
- `SettingsActivity` 4패널 · edge-to-edge 인셋(`EdgeInsetPolicy`) · `CrashRecorder`(`filesDir/crash_log.txt`)

### 펌업 · 후원
- **자동 펌업 기본 ON** — 🔄 펌업 화면에 `자동 펌업` ON/OFF 스위치
- **펌업 다운로드 비밀번호 게이트** — 4자리 숫자 마스킹 입력 · 완전 공란 · 자동 채우기/저장 없음 · 솔트+SHA-256 해시 검증(평문 비노출)
- 자동 펌업은 이미 받아 둔 APK 만 전송 · 새 내려받기는 비밀번호 게이트를 거친 수동 경로만
- ☕ 후원하기 — 카카오페이 `https://qr.kakaopay.com/281006011000037244641399` · 1,000원 / 2,000원 · 후원 링크 변경

### 검증
- 단위·시뮬레이션 테스트 **103개 통과, 실패 0** (shared 67 · phone 30 · glasses 6)
- `ManifestContractTest` — MainActivity·SettingsActivity 등록, mediaProjection·connectedDevice 서비스 타입, 테마·문구·팝업 4줄·설정 클릭 예외 방어 검사
- APK: `versionCode='1' versionName='1.0'` · `targetSdkVersion:'36'` · `apksigner` 인증서 SHA-256 `e1044484…7a8462`
- 원격 `sha256sum -c sha256.txt` OK
