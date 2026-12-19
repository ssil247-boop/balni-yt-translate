> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**

VERSION_CODE=1
VERSION_NAME=1.0

# Balni 유튜브영상번역 v1.0 (versionCode 1)

유튜브 등 폰에서 재생되는 **소리만 읽어** 자동으로 언어를 감지하고, **로키드 AI 글래스 화면 위쪽에만 한국어 자막**을 띄우는 폰·안경 두 APK 앱입니다.
**한국어 더빙(TTS) 없음** — 소리가 겹치지 않게 번역 자막만 안경 상단에 1~2줄로 보여 줍니다. 비공식 크롤링·서버 없음(사용자 본인 API 키).

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `BalniYtTranslate-Phone-v1.0.apk` | 폰 앱 — `com.balni.yttranslate.phone`, versionCode 1, versionName 1.0 |
| `BalniYtTranslate-Glasses-v1.0.apk` | 로키드 안경 앱 — `com.balni.yttranslate.glasses`, versionCode 1, versionName 1.0 |
| `sha256.txt` | 두 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

- `BalniYtTranslate-Phone-v1.0.apk` — `37dd571fa1a80c855dcfd325904b40f852c2774abe7a4fb7751c1a60e3600f83`
- `BalniYtTranslate-Glasses-v1.0.apk` — `1353f08401e412e7c63ded676a7f5bd2be4fa617c3cbcb0fe1d59a8e3bedd220`

## v1.0 기능

### 1. 유튜브 내부 오디오 캡처 + 다국어 자동 감지 + 안경 상단 한글 자막
- `MediaProjection` + `AudioPlaybackCapture` — 폰 내부 재생 소리(`USAGE_MEDIA` · `USAGE_GAME` · `USAGE_UNKNOWN`)를 16kHz 모노 16-bit PCM 으로 캡처.
- 청크 간격 1.5 / 2.0 / 3.0초(기본 2.0초) · VAD(RMS) 무음 건너뛰기로 API 호출 절약.
- 전경 서비스 `AudioCaptureService` — `foregroundServiceType="mediaProjection"` 정확히 선언 · Android 15/16 `onTimeout()` 안전 종료 · 중지/오류 시 `AudioRecord`·`MediaProjection` 세션 즉시 반납.
- **연속 0 샘플(무음) 10초 → ⚠ 캡처 차단 배지** (DRM 보호 영상은 자막을 읽을 수 없음 안내 · 말소리가 들리면 자동 복구).
- **한국어 더빙(TTS) 없음.**

### 2. 번역 엔진 (사용자 본인 API 키 입력 — 무료 한도 우선 안내)
- **기본: Gemini Audio** — 오디오(WAV) → 언어 자동 감지 → 한국어 자막 JSON `{"lang":"EN","orig":"…","ko":"…"}` 한 번에 (무료 티어).
- 선택: **OpenAI Whisper + GPT** (`whisper-1` → `gpt-4o-mini`, 사용량 과금) · **Groq Whisper + Llama** (`whisper-large-v3-turbo` → `llama-3.3-70b-versatile`, 무료 티어).
- 키는 이 휴대폰 `SharedPreferences` 에만 저장 · 요청 헤더로만 전송 · 화면·소스·APK·저장소에 원문 비노출.
- 401/403 · 429(한도) · 413 · 5xx · 네트워크 오류를 사용자 안내 문구로 표시.

### 3. 로키드 안경 상단 자막 (`glasses`)
- 480×640 · **#00FF66 단색 녹색** 3단계 · **화면 위쪽 30%(192px) 안에만** 감지 언어 뱃지(`[EN]`) + 한국어 1~2줄 + (옵션) 원문 작게 · **중앙·하단 비움**.
- 옵션: 글자 크기 소(24px)/중(30px)/대(36px) · 줄 수 1/2 · 유지 시간 3/5/8초 · 원문 보기 ON/OFF · 언어 뱃지 ON/OFF.
- 블루투스 SPP JSON 한 줄 프로토콜 (`subtitle` · `status` · `clear` · `apk_start/apk_chunk/apk_end` · `version_info`).

### 4. 심플 메인 + ⚙ 둥근 흰색 드롭다운 팝업 4줄
- 헤더: `Balni 유튜브영상번역` + 한 줄 상태(`● 대기 중 · ROKID 미연결` 등) + `ROKID 연결` 토글 칩 + 우측 상단 ⚙ (edge-to-edge 인셋 패딩).
- 메인: 큰 `▶ 번역 시작 / ■ 번역 중지` 버튼 · 요약 1줄(`감지: 자동 · 안경 상단 자막 · 지연 약 1.5~3초`) · 상태 1줄 · 최근 번역 자막 미리보기(언어 뱃지 + 한글 1~2줄 + 원문).
- ⚙ 팝업: **⚙️ 자막 · 번역 설정** / **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**
  - 자막 · 번역 설정: 글자 크기 · 줄 수 · 유지 시간 · 원문 보기 · 언어 뱃지 · 청크 간격 · 자동 펌업 스위치(기본 ON) · 자가 크래시 기록 보기/지우기
  - API 입력: 엔진 선택 · API 키 입력 · 무료 한도/과금 안내
  - 펌업: 현재 `v1.0 (versionCode 1)` · 업데이트 확인 · 폰 업데이트 · 안경 펌업 · **자동 펌업 ON/OFF 스위치(기본 ON)**
  - 후원하기: 카카오페이 커피 한 잔 후원(1,000원 / 2,000원) · 후원 링크 변경

### 5. 펌업 · 안전장치
- **자동 펌업 기본 ON** — 안경이 연결되면 이미 받아 둔 안경 APK 를 자동으로 보냅니다(스위치로 끌 수 있음).
- **펌업 다운로드 비밀번호 게이트** — 폰·안경 APK 새 내려받기 전 4자리 숫자 비밀번호 입력(완전 공란 · `numberPassword` 마스킹 · 자동 채우기/저장 없음 · 솔트+SHA-256 해시 검증). 비밀번호 원문은 코드·문서·릴리스 노트·APK 어디에도 없습니다.
- `CrashRecorder`(filesDir/crash_log.txt) · `EdgeInsetPolicy` · 모든 Activity·Service 매니페스트 등록 계약 테스트 포함.

## 검증
- 단위·시뮬레이션 테스트 **103개 통과, 실패 0** — shared 67 · phone 30 · glasses 6
- APK: `versionCode='1' versionName='1.0'`, `targetSdkVersion:'36'`, `apksigner` 인증서 SHA-256 `e1044484…7a8462`
- 원격 재다운로드 `sha256sum -c sha256.txt` OK
- 실기기(폰·로키드 안경) 동작은 확인 전 — 테스트·빌드·서명·배포까지 검증했습니다.
