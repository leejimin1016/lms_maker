# LMS Plug-in (Multi-School)

> **출처 안내**: 이 프로젝트는 기존 `LMSAlert`(`com.together.lmsalert`) 앱의 구조와 화면 구성을 기반으로 멀티 학교 지원 기능을 추가해 **수정한 버전**입니다.

한양대학교(`https://learning.hanyang.ac.kr/`) 기본 설정에 더해, **학교 이름**만 입력해 다른 Canvas/LearningX 계열 학교도 쿠키 기반으로 연동할 수 있도록 구성한 Android (Kotlin + Jetpack Compose) 프로젝트입니다.

## 주요 구조
- `app/src/main/java/com/together/lmsalert/lms/LmsConfig.kt`: 학교 프로필 및 동적 `baseUrl` / `loginUrl` 관리
- `app/src/main/java/com/together/lmsalert/AppPreferences.kt`: 선택한 학교 이름, URL, 마지막 아이디 저장
- `app/src/main/java/com/together/lmsalert/lms/auth/PersistentCookieStore.kt`: 학교 도메인별 WebView 쿠키 영속 저장
- `app/src/main/java/com/together/lmsalert/lms/auth/WebViewCookieJar.kt`: OkHttp 요청에 WebView 쿠키 자동 주입
- `app/src/main/java/com/together/lmsalert/lms/auth/LmsSessionManager.kt`: 세션 확인 및 학교 변경 시 쿠키 초기화
- `app/src/main/java/com/together/lmsalert/lms/api/LmsApiClient.kt`: 동적 `LmsConfig.baseUrl` 기반 Canvas API 호출
- `app/src/main/java/com/together/lmsalert/lms/auth/LmsLoginScreen.kt`: 기존 번호(아이디) 입력 칸 위에 **학교 이름** · **LMS 주소** 입력 칸 배치

## 빌드 및 실행
Android Studio에서 `D:\lms_app\app_lms` 폴더를 열어 Gradle Sync 후 실행하거나 APK로 빌드할 수 있습니다.
