> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 유튜브영상번역 (balni-yt-translate) v1.1

유튜브 등 폰에서 재생되는 **소리만 읽어** 자동으로 언어를 감지하고, **안경 화면 위쪽에만 한국어 자막**을 띄우는 폰·로키드 안경 두 APK 앱입니다.
**한국어 더빙(TTS) 없음** — 소리가 겹치지 않게 번역 자막만 안경 상단에 1~2줄로 보여 줍니다.

- 폰 APK: `BalniYtTranslate-Phone-v1.1.apk` (`com.balni.yttranslate.phone`, versionCode 2, versionName 1.1)
- 안경 APK: `BalniYtTranslate-Glasses-v1.1.apk` (`com.balni.yttranslate.glasses`, versionCode 2, versionName 1.1)
- 최신 테스트 빌드: Release [`apk-latest`](https://github.com/ssil247-boop/balni-yt-translate/releases/tag/apk-latest)
- `minSdk 29` (Android 10+ · `AudioPlaybackCapture` 필수) · `targetSdk 36`

## 예상화면

| 폰 메인 — 입력 소스 칩 · 마이크 듣기 · 1탭 전환 (v1.1) | 🔑 API 입력 — API 키 보기/숨기기 · 복사 (v1.1) |
| --- | --- |
| ![폰 메인 v1.1](screenshots/preview_phone_v1_1_main.png) | ![API 키 v1.1](screenshots/preview_phone_v1_1_api.png) |

| 폰 앱 — 심플 메인 (v1.0) | ⚙ 드롭다운 4줄 · 자막 · 번역 설정 (v1.0) | 로키드 안경 — 상단 자막 (v1.0) |
| --- | --- | --- |
| ![폰 메인](screenshots/preview_phone_v1_0_main.png) | ![설정](screenshots/preview_phone_v1_0_settings.png) | ![안경](screenshots/preview_glasses_v1_0.png) |

- **폰 메인** — ① 헤더: `Balni 유튜브영상번역` + 한 줄 상태(`● 대기 중 · ROKID 미연결` 등) + **`ROKID 연결` 토글 칩** + 우측 상단 **⚙**, ② 큰 **`▶ 번역 시작` / `■ 번역 중지`** 버튼 + 요약 1줄(`감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초`) + 상태 1줄, ③ **최근 번역 자막 미리보기**(감지 언어 뱃지 + 1~2줄 한글 + 원문). `targetSdk 36` edge-to-edge 상태바·내비게이션 바·컷아웃 인셋 패딩 적용.
- **v1.1 추가** — 메인 카드에 작은 세그먼트 칩 **`내부 소리` / `마이크`**, 내부 소리에서 0 샘플(캡처 차단)이 이어지면 **`🎤 마이크 모드로 1탭 전환`** 버튼. `🔑 API 입력`의 API 키 필드 아래 **`👁️ 보기/숨기기` · `📋 복사`** 버튼.
- **⚙ 를 누르면** 그 바로 아래에 **둥근 흰색 드롭다운 팝업 4줄** — **⚙️ 자막 · 번역 설정** / **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**.
- **안경 화면** — 480×640 검정 바탕에 **#00FF66 단색 녹색** 3단계(BRIGHT/NORMAL/DIM). **화면 위쪽 30%(192px) 안에만** 감지 언어 뱃지(`[EN]`) + 한국어 자막 1~2줄 + (옵션) 원문 작게. **중앙·하단은 시야 확보를 위해 완전히 비웁니다.**

## 핵심 기능

### 0. v1.1 입력 소스 — `내부 소리` ↔ `마이크 듣기`
- **내부 소리** — `MediaProjection` + `AudioPlaybackCapture`. Chrome 브라우저 유튜브 등에서는 잘 되지만 **유튜브 앱처럼 `AudioPlaybackCapture` 를 막아 둔 앱은 0 샘플만** 들어옵니다.
- **마이크 듣기** — `RECORD_AUDIO` 권한만으로 **MediaProjection 동의 창 없이** `AudioRecord(MediaRecorder.AudioSource.MIC, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT, …)` 로 스피커·TV 주변 소리를 직접 듣습니다. 전경 서비스 `foregroundServiceType="mediaProjection|microphone"` + `FOREGROUND_SERVICE_MICROPHONE`. 마이크 VAD 임계값 520 RMS(주변 소음 스킵). 중지·오류·`onTimeout()`·`onDestroy` 시 **`AudioRecord` 즉시 해제**.
- **내부 소리 0 샘플 10초** → `Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요` + **`🎤 마이크 모드로 1탭 전환`** 버튼. 마이크 모드의 0 샘플은 DRM 이 아니라 **마이크 무음(음량·마이크 확인)** 안내.
- 번역 중 안경이 없으면 상태 줄에 `ROKID 연결을 켜야 안경에 자막이 떠요` / `안경을 기다리는 중 (ROKID 연결 대기)` 안내.

### 1. 유튜브 내부 오디오 캡처 (`MediaProjection` + `AudioPlaybackCapture`)
- `▶ 번역 시작` → 화면·오디오 캡처 권한 동의 → 전경 서비스 `AudioCaptureService`(`foregroundServiceType="mediaProjection"`)가 **폰 내부 재생 소리**(`USAGE_MEDIA` · `USAGE_GAME` · `USAGE_UNKNOWN`)를 16kHz 모노 16-bit PCM 으로 읽습니다.
- `AudioRecord.read` 조각을 **청크 간격**(1.5 / 2.0 / 3.0초, 기본 2.0초)으로 이어 붙이고, **VAD(RMS)** 로 무음 청크는 번역 API 를 부르지 않고 건너뜁니다.
- **연속 0 샘플(무음)이 10초** 이어지면 **⚠ 캡처 차단 — 0 샘플이 계속돼요. DRM 영상은 자막을 읽을 수 없어요. Chrome 브라우저에서 재생하거나 '마이크' 모드로 전환하세요** 배지를 폰·안경에 표시합니다(유튜브 앱의 캡처 차단 · DRM 보호 영상 · 재생 중 소리 없음). 말소리가 다시 들리면 자동 복구.
- **Android 15/16 `onTimeout()`** 안전 종료 · 중지/오류 시 **`AudioRecord` · `MediaProjection` 세션 즉시 반납**(다른 앱 영상 소리가 끊기지 않게).
- 소리 읽기 스레드와 번역 스레드를 분리 — 번역이 느려도 캡처가 멈추지 않게 큐가 차면 오래된 조각부터 버립니다.

### 2. 번역 엔진 — 사용자 본인 API 키로만 동작 (키 하드코딩 · 비공식 크롤링 없음)
| 엔진 | 방식 | 무료/과금 |
| --- | --- | --- |
| **Gemini Audio (기본)** | 오디오(WAV) → 자동 언어 감지 → 한국어 자막을 **한 번에** | 무료 티어(분당 요청 한도) 안에서 무료 |
| **OpenAI Whisper + GPT** | Whisper(`whisper-1`) 받아쓰기 → GPT(`gpt-4o-mini`) 한국어 번역 (두 단계) | 사용량 과금 |
| **Groq Whisper + Llama** | Whisper(`whisper-large-v3-turbo`) 받아쓰기 → Llama(`llama-3.3-70b-versatile`) 한국어 번역 (두 단계) | 무료 티어(하루 요청 한도) |

- 응답은 JSON `{"lang":"EN","orig":"…","ko":"…"}` — 감지 언어(ISO 639-1) · 원문 · 한국어 자막.
- 401/403(키 오류) · 429(한도 초과) · 413(조각 큼) · 네트워크 오류를 **사용자 안내 문구**로 바꿔 화면·안경에 보여 줍니다.
- API 키는 **이 휴대폰 `SharedPreferences` 에만** 저장되고 요청 헤더로만 나갑니다. 소스·APK·저장소에 들어가지 않습니다.
- 키 발급처: Gemini — `https://aistudio.google.com/apikey` · OpenAI — `https://platform.openai.com/api-keys` · Groq — `https://console.groq.com/keys`

### 3. 안경 상단 자막 (`glasses`)
- **#00FF66 단색 녹색** — `BRIGHT #00FF66`(한국어 자막) · `NORMAL #00CC52`(뱃지·원문) · `DIM #007A33`(구분선).
- 표시 옵션: 글자 크기 **소(24px) / 중(30px, 기본) / 대(36px)** · 줄 수 **1 / 2줄** · 유지 시간 **3 / 5 / 8초** · **원문 작게 함께 보기** ON/OFF · **감지 언어 뱃지 `[EN]`** ON/OFF.
- 블루투스 SPP(JSON 한 줄) — 폰이 서버, 안경이 클라이언트. `subtitle` · `status` · `clear` · `apk_start/apk_chunk/apk_end`(무선 펌업).

### 4. 설정 (⚙ 드롭다운 4줄)
- **⚙️ 자막 · 번역 설정** — 글자 크기 · 줄 수 · 유지 시간 · 원문 보기 · 언어 뱃지 · **청크 간격** · **자동 펌업 스위치(기본 ON)** · **자가 크래시 기록**(`CrashRecorder`, `filesDir/crash_log.txt` 보기/지우기)
- **🔑 API 입력** — 엔진 선택 · API 키 입력(기본 `••••` 마스킹) · **`👁️ 보기/숨기기` + `📋 복사`**(클립보드 + `복사됐어요` 토스트 · 엔진 전환 시 숨김 복귀) · 무료 한도/과금 안내
- **🔄 펌업 (업데이트)** — 현재 `v1.1 (versionCode 2)` · 업데이트 확인 · **폰 업데이트** · **안경 펌업** · **자동 펌업 ON/OFF 스위치(기본 ON)**
- **☕ 후원하기** — 카카오페이 커피 한 잔 후원 `https://qr.kakaopay.com/281006011000037244641399` · **1,000원 / 2,000원** · 후원 링크 변경

### 5. 펌업 · 보안
- **자동 펌업 기본 ON** — 안경이 연결되면(`hello` · `version_info`) 이미 받아 둔 안경 APK 를 스스로 안경으로 보냅니다. 🔄 펌업 화면의 `자동 펌업` 스위치로 끌 수 있습니다.
- **펌업 다운로드 비밀번호 게이트** — 폰·안경 APK **새 내려받기**는 4자리 숫자 비밀번호를 입력해야 시작합니다(매번 완전 공란 · `numberPassword` 마스킹 · 자동 채우기/저장 없음). 비밀번호 원문은 저장소·APK 어디에도 없고 **솔트 + SHA-256 해시**로만 검증합니다.
- 릴리스의 `sha256.txt` 와 내려받은 APK 의 SHA-256 이 같을 때만 설치합니다(`Accept-Encoding: identity`, `FileProvider` URI).
- 자가 크래시 기록기 · edge-to-edge 인셋 · 예외 방어.

## 구조

```
shared/   순수 Kotlin/JVM — 오디오 입력 소스(내부 소리/마이크) · 청크 분할 · VAD · 캡처 차단 감지 · 번역 엔진 프로토콜 · 자막 줄바꿈 · HUD 레이아웃 · SPP 프로토콜 · 릴리스/업데이트 정책
phone/    com.balni.yttranslate.phone — MainActivity · SettingsActivity · AudioCaptureService · TranslationClients · TranslateRuntime · GlassesLink · UpdateManager · UpdatePasswordGate · ApiKeyFieldPolicy · CrashRecorder · EdgeInsetPolicy · DonationPolicy
glasses/  com.balni.yttranslate.glasses — HudActivity · HudView · HudState · BluetoothClient
tools/    render_preview.py — 예상화면 렌더러 (HudLayoutEngine 좌표 JSON 그대로 그림)
docs/     릴리스 노트 · 아키텍처 · 워크플로 문서
```

## 빌드 · 테스트

```bash
# JDK 17 · Android SDK (compileSdk 36) 필요
./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest
./gradlew :phone:assembleRelease :glasses:assembleRelease
# 결과: phone/build/outputs/apk/release/phone-release.apk · glasses/build/outputs/apk/release/glasses-release.apk
```
- 단위·시뮬레이션 테스트 **121개** (shared 73 · phone 42 · glasses 6) — `ManifestContractTest` 가 모든 Activity·Service 등록, `mediaProjection|microphone` FGS 타입, 설정 클릭 경로의 예외 방어를 검사합니다.
- release 빌드는 기존 Balni 앱과 같은 debug 키(`e1044484…7a8462`)로 서명됩니다.

## 개인정보

- 폰 내부 소리(또는 마이크로 들은 소리)는 **번역을 위해 고른 엔진(사용자 본인 키)** 으로만 오디오 조각이 전송됩니다. 그 외 서버는 없습니다.
- 마이크 듣기는 번역 중에만, 사용자가 마이크 모드를 고른 동안에만 동작하며 중지·오류·타임아웃 시 즉시 해제됩니다. `📋 복사` 는 이 휴대폰 클립보드로만 복사합니다.
- API 키 · 설정 · 최근 자막은 이 휴대폰에만 저장됩니다.
- 비공식 크롤링·스크래핑 없음 · 키 하드코딩 없음 · 개인 개발·테스트용 빌드.
