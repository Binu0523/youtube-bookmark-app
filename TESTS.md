# 영상보관함 1.0 검증 기록

## 빌드와 패키징

- Linux, Corretto JDK 17, Gradle 8.9, Android SDK 35, Build Tools 34.0.0을 사용했습니다. assembleDebug와 assembleRelease가 완료됐습니다. 릴리스 빌드 시 lintVitalRelease는 제외했습니다.
- apksigner verify로 APK v2 서명과 단일 RSA 3072 서명자를 확인했습니다. zipalign 검사도 통과했습니다.
- aapt로 패키지 kr.local.vault, 버전 1.0(1), minSdk 26, targetSdk 35를 확인했습니다. 병합 매니페스트에서 ACTION_SEND, text/plain, WorkManager 초기화와 재부팅 권한을 확인했습니다.

## 제약과 실기기 검수

- Galaxy S23+와 하드웨어 가속 에뮬레이터가 없었습니다. 실제 APK 설치, 삼성 공유 시트의 표시와 유튜브 복귀, 앱 실행 중 재공유, 유튜브 미설치 시 브라우저 연결을 확인해야 합니다.
- 공개 영상 jNQXAC9IVRw의 YouTube oEmbed와 i.ytimg.com 요청은 이 환경에서 HTTP 403으로 차단됐습니다. 실제 기기에서 URL 붙여넣기 → 제목·채널·썸네일 확인 → 저장 → 비행기 모드 → 앱 재실행 후 썸네일 확인을 권장합니다. 비공개나 삭제 영상은 자동 조회를 보장할 수 없습니다.
- 네트워크 응답 전 저장한 영상은 수정 화면에서 다시 조회해야 합니다. 오프라인 재생이나 자동 시청 판정은 제공하지 않습니다. 수동 정렬은 화면에 보이는 같은 고정 상태의 영상 사이에서 작동하며, 가장자리 자동 스크롤은 없습니다.
- 실제 드래그 동작, 대형 폰트와 가로 화면의 잘림, 다크 모드 색상, 카테고리 이름·순서 편집, Android 파일 선택기에서 ZIP 백업과 복원은 실기기 검수가 남았습니다.
- 실제 알림 권한 허용·거부, 예약 시각과 요일 변경, 재부팅, 앱 종료와 절전 상태에서의 발송 및 하루 중복 방지는 실기기 검수가 남았습니다. 테스트 알림은 예약에서 독립적입니다.
- DB v1은 최초 버전입니다. 이전 배포 버전에서의 실제 마이그레이션 시험은 아직 대상이 없습니다. 별도 화면 스케치는 전달되지 않아 요청서의 텍스트 배치를 따랐습니다.

## 자동 검사

JUnit과 Robolectric(Android 14, API 34)에서 검증했습니다. UI 검사는 360 × 780dp 화면의 Compose 노드와 동작을 검사합니다. 이미지 픽셀이나 삼성 기기 전체 화면을 비교하지 않았습니다.

| 검사 | 확인한 동작 |
|---|---|
| CoreTest 3건 | watch, youtu.be, Shorts, live, 추가 파라미터와 잘못된 링크, 제목·메모·채널 검색, 정렬 4종과 고정 우선, 미시청 경계와 요일 계산 |
| ScreenTest | 보관함에서 추가 화면 진입, 잘못된 입력 경고, 설정 화면의 알림 및 복원 버튼 노출 |
| SaveTest | 공유 Intent 수신, 정규 URL 표시, 직접 제목 입력, 저장 후 Activity 종료와 DB 조회 |
| VaultTest 3건 | 카테고리 생성과 삭제 시 미분류 이동, 중복 방지, 완료와 해제, DB 재개방, 테스트 이미지 유지, ZIP 병합과 설정 복원, 손상 파일 롤백, 공유 대상 등록, 대상 없는 일반 알림 억제 및 테스트 알림의 이동 Intent |
| WorkerTest | 미시청 영상으로 Worker를 실행한 뒤 알림을 지우고 같은 날 다시 실행해 중복 발송이 없는지 검사 |
| ShareScreenTest | 알림 이동 액션으로 시작한 리마인더 화면에서 오래된 영상만 표시하고 새 영상은 제외 |

10건 모두 통과했습니다. 첫 빌드의 일부 소스·테스트 의존성 누락을 해결했습니다. Robolectric에서 WorkManager를 초기화하고 테스트를 격리했습니다. 공유 저장 후 백그라운드 스레드에서 Toast를 띄우려던 오류는 메인 스레드에서 후속 작업을 실행하도록 수정했습니다. 리마인더 목록은 화면 진입과 DB 변경 시 대상을 다시 계산합니다.

### 실행 기록

```
CoreTest > sorting PASSED
CoreTest > links PASSED
CoreTest > reminders PASSED
ScreenTest > libraryEditorAndSettings PASSED
SaveTest > shareAndSave PASSED
VaultTest > persistenceAndMerge PASSED
VaultTest > shareTarget PASSED
VaultTest > notification PASSED
ShareScreenTest > openReminderList PASSED
WorkerTest > onceADay PASSED
BUILD SUCCESSFUL in 3m 5s
```
