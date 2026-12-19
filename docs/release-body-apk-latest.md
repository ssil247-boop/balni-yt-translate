> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**

VERSION_CODE=2
VERSION_NAME=1.1

# Balni 유튜브영상번역 v1.1 (versionCode 2)

유튜브 등 폰에서 재생되는 **소리**를 자동으로 감지해 **로키드 AI 글래스 화면 위쪽에만 한국어 자막**을 띄우는 폰·안경 두 APK 앱입니다.
**한국어 더빙(TTS) 없음** · 비공식 크롤링·서버 없음(사용자 본인 API 키).

v1.1 은 실기기에서 **유튜브 앱이 다른 앱의 `AudioPlaybackCapture` 를 0 샘플로 막는 것**이 확인되어
**`마이크 듣기` 모드**, **API 키 `👁️ 보기/숨기기` · `📋 복사`**, **ROKID 연결·DRM 안내 개선**을 더한 업데이트입니다.

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `BalniYtTranslate-Phone-v1.1.apk` | 폰 앱 — `com.balni.yttranslate.phone`, versionCode 2, versionName 1.1 |
| `BalniYtTranslate-Glasses-v1.1.apk` | 로키드 안경 앱 — `com.balni.yttranslate.glasses`, versionCode 2, versionName 1.1 |
| `sha256.txt` | 두 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

- `BalniYtTranslate-Phone-v1.1.apk` — `ebf449793c37ab8f5da0a48df2e303c21ad1aa476776a7814140d819cada73b5` (6,379,520 bytes)
- `BalniYtTranslate-Glasses-v1.1.apk` — `bcf6a23c9d93d758f83e885b2e38b7b1786613ea0eec112ad82b871f012be657` (6,232,276 bytes)

## v1.1 새 기능

### 1. 입력 소스 전환 — `내부 소리` ↔ `마이크 듣기` (v1.1 핵심)
- 메인 카드에 작은 **세그먼트 칩 `내부 소리` / `마이크`** — 1탭으로 입력 소스를 바꿉니다. 요약 1줄·헤더 상태에도 소스가 표시됩니다 (`● 번역 중 · 🎤 마이크 듣기 · ROKID 연결됨`).
- **마이크 듣기(MIC) 모드**
  - `RECORD_AUDIO` 권한만으로 **MediaProjection 동의 창 없이 바로 시작**.
  - `AudioRecord(MediaRecorder.AudioSource.MIC, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, …)` 로 스피커·TV 주변 소리를 16kHz 모노 PCM 으로 읽습니다 → 유튜브 앱·넷플릭스·TV 소리도 번역.
  - 전경 서비스 `AudioCaptureService` `foregroundServiceType="mediaProjection|microphone"` + `FOREGROUND_SERVICE_MICROPHONE` 권한.
  - 마이크 VAD 임계값 별도(`520 RMS` — 내부 소리 `220`) — 방 바닥 소음은 건너뛰고 말소리·스피커 소리만 번역합니다.
  - 중지·읽기 오류·`onTimeout()`·`onDestroy` 시 **`AudioRecord` 즉시 해제** — 다른 앱 영상·통화·블루투스 오디오를 방해하지 않습니다.
  - 마이크 모드의 0 샘플은 DRM 이 아니라 **"⚠ 마이크에 소리가 들어오지 않아요 — 스피커 볼륨을 올리고 마이크를 가리지 않았는지 확인해 주세요"** 안내(정상 음량 유지 안내 포함).
- **내부 소리 모드 DRM·차단 안내 개선**
  - 연속 0 샘플 10초 → `⚠ 캡처 차단 — 0 샘플이 계속돼요. DRM 영상은 자막을 읽을 수 없어요. Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요`.
  - 차단 상태에서만 메인에 **`🎤 마이크 모드로 1탭 전환`** 버튼 — 누르면 현재 캡처를 멈추고 마이크로 바로 다시 시작합니다.
- **ROKID 연결 상태 안내 개선** — 번역 중인데 안경이 없으면 상태 줄에 `ROKID 연결을 켜야 안경에 자막이 떠요` / `안경을 기다리는 중 (ROKID 연결 대기)` 를 함께 보여 줍니다.
- `⚙️ 자막 · 번역 설정` → "소리 캡처 · 번역" 카드에 입력 소스 선택 칩 + 소스별 설명.

### 2. API 키 `👁️ 보기/숨기기` + `📋 복사` (`⚙ → 🔑 API 입력`)
- API 키 입력 칸 바로 아래에 **`👁️ 보기`**(누르면 `🙈 숨기기`) · **`📋 복사`** 버튼.
  - 기본은 숨김(`••••` 마스킹). `👁️ 보기` 를 누르면 이 화면에서만 잠깐 평문으로 펼쳐 확인.
  - `📋 복사` → 이 휴대폰 클립보드로 복사 + **`복사됐어요`** 토스트 (빈 값이면 "복사할 API 키가 없어요" 안내).
  - Gemini · OpenAI · Groq 모든 엔진 키에 같은 정책 · **다른 엔진을 고르면 항상 숨김으로 돌아갑니다.**
- **펌업 비밀번호는 그대로** — `numberPassword` 마스킹 · 공란 시작 · 자동 채우기/저장 없음 · **보기/복사 기능 없음**(평문 비노출, 테스트로 강제).

### 3. v1.0 기능 그대로 유지
- 앱 이름 `Balni 유튜브영상번역` / `Balni 유튜브영상번역 안경` · `ROKID 연결` 토글 칩 · ⚙ 둥근 흰색 드롭다운 4줄(⚙️ 자막 · 번역 설정 / 🔑 API 입력 / 🔄 펌업 (업데이트) / ☕ 후원하기).
- 안경 480×640 **#00FF66 단색 녹색** · **화면 위쪽 30%(192px) 안에만** 한글 자막 1~2줄 · 중앙·하단 비움 · **TTS 없음**.
- 번역 엔진: Gemini Audio(기본, 무료 티어) · OpenAI Whisper+GPT · Groq Whisper+Llama — 사용자 본인 키만 사용.
- **자동 펌업 ON/OFF 스위치(기본 ON)** · 펌업 다운로드 비밀번호 게이트 · `CrashRecorder` · `EdgeInsetPolicy` · 후원(카카오페이 1,000원 / 2,000원).

## 검증
- 단위·시뮬레이션 테스트 **121개 통과, 실패 0** — shared 73 · phone 42 · glasses 6
  - v1.1 추가: 입력 소스 기본값·키 매핑, 마이크 VAD 임계값, 마이크 0 샘플=무음 안내(DRM 아님), 내부 소리 차단 안내(Chrome+마이크), 마이크 세션 즉시 반납(중지·오류·onTimeout·onDestroy), 동의 창 없는 마이크 시작 경로, API 키 보기/숨기기·복사 정책, 엔진 전환 시 숨김 복귀, **펌업 비밀번호에 보기·복사·클립보드·평문 타입 없음**
  - `ManifestContractTest`: `foregroundServiceType="mediaProjection|microphone"`, `FOREGROUND_SERVICE_MICROPHONE`, `MediaRecorder.AudioSource.MIC`, `SettingsActivity` 등록 검증
- APK: `versionCode='2' versionName='1.1'`, `targetSdkVersion:'36'`, `apksigner` 인증서 SHA-256 `e1044484…7a8462` (v1.0 과 같은 키 → 덮어쓰기 업데이트 가능)
- 원격 재다운로드 `sha256sum -c sha256.txt` OK
- 실기기(폰·로키드 안경) 동작은 확인 전 — 테스트·빌드·서명·배포까지 검증했습니다.
