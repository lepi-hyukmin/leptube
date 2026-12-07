# 유튜브 앱 재생 위임 시험(스파이크) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 갤럭시 S10+(안드로이드 12)에서 "공식 유튜브 앱이 재생하고 우리 앱이 뒤에서 지켜보다 다음 곡을 넘기는" B 방식이 실제로 되는지 판정한다.

**Architecture:** 서버 없이 혼자 도는 작은 네이티브 안드로이드 앱. 대기열은 앱 메모리에 두고, 서버가 보낼 명령(곡 추가, 일시정지 등)은 `adb` 브로드캐스트로 흉내 낸다. "다음 곡을 언제 열지" 판단은 안드로이드에 의존하지 않는 순수 Kotlin 클래스로 떼어 JUnit으로 시험하고, 나머지는 실기기에서 체크리스트로 확인한다. 시험이 통과하면 이 Kotlin 클래스들을 3번 계획(client-play)의 Capacitor 플러그인으로 옮긴다.

**Tech Stack:** Kotlin, Android Gradle Plugin 9.0.1(내장 Kotlin), Gradle 9.1.0 wrapper, JUnit 4.13.2. healing-heart `apps/client-app/android`와 같은 버전.

**Spec:** `docs/superpowers/specs/2026-12-07-leptube-design.md` (9장 "가장 큰 기술 위험: 먼저 시험한다")

## Global Constraints

- 대상 기기: 갤럭시 S10+, 안드로이드 12 (API 31). `minSdk 26`, `compileSdk 36`, `targetSdk 36`.
- 재생은 공식 유튜브 앱(`com.google.android.youtube`)만 한다. 광고 차단, 플레이어 변조 금지.
- 광고가 나오는 방식(임베드 플레이어)으로 물러서지 않는다. 시험이 실패하면 구현을 멈추고 사용자와 다시 논의한다.
- 코드 주석, 테스트 이름, 커밋 메시지는 한국어. 커밋은 `feat|fix|refactor|test|docs|chore: 한국어 설명` 형식.
- 작업 브랜치: `feat/youtube-bridge-spike` (main에 직접 커밋하지 않음).
- 이 시험 앱은 버리는 코드다. 테스트는 `AdvanceDecider`, `PositionEstimator`만 둔다.
- 빌드 환경(Windows): `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`, SDK `C:/Users/mosae/AppData/Local/Android/Sdk`, adb는 SDK의 `platform-tools/adb.exe`.

## Review Focus

1. **끝나기 1초 전 판단을 같은 곡에 여러 번 내림** → 250ms마다 검사하므로 남은 시간 1초 구간에서 4번 연속 "다음 곡 열기"가 나와 대기열이 한 번에 여러 곡 소진될 수 있다. 곡마다 한 번만 열어야 한다. → Task 2 `같은_곡에서는_다음_곡을_한_번만_연다`.
2. **우리가 연 곡이 아직 미디어 세션에 반영되기 전** → 유튜브 앱을 연 직후 몇 백 ms 동안은 이전 곡 정보가 남아 있어, "모르는 곡 = 자동재생"으로 오판해 또 다음 곡을 열 수 있다. 연 뒤 일정 시간(3초)은 판단을 보류한다. → Task 2 `곡을_연_직후에는_판단을_보류한다`.
3. **일시정지 상태에서 곡이 추가됨** → 설계상 저절로 재생하면 안 된다. → Task 2 `일시정지_중에는_곡이_추가돼도_열지_않는다`.
4. **길이를 모르는 영상(라이브, duration 0 또는 -1)** → 남은 시간 계산이 음수가 되어 즉시 다음 곡을 열면 안 된다. → Task 2 `길이를_모르면_끝나기_전_판단을_하지_않는다`.
5. **유튜브 앱이 미디어 세션을 아직 안 만든 상태(앱 꺼짐)** → 스냅샷이 없을 때 대기열에 곡이 있으면 첫 곡을 연다. → Task 2 `재생_중인_곡이_없고_대기열이_있으면_첫_곡을_연다`.

---

## 파일 구조

```
spikes/youtube-bridge-spike/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradlew, gradlew.bat, gradle/wrapper/*        # healing-heart에서 복사
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/team/lepisode/leptube/spike/
│       │   │   ├── PlayerSnapshot.kt          # 유튜브 앱 상태 한 장 (순수)
│       │   │   ├── PositionEstimator.kt       # 재생 위치 추정 (순수)
│       │   │   ├── AdvanceDecider.kt          # 다음 곡을 열지 판단 (순수)
│       │   │   ├── YoutubeWatcher.kt          # 미디어 세션 읽기, 일시정지/재개/다음
│       │   │   ├── YoutubeLauncher.kt         # 영상 ID로 유튜브 앱 열기
│       │   │   ├── YoutubeListenerService.kt  # 알림 접근 권한용 NotificationListenerService
│       │   │   ├── SpikeService.kt            # 포그라운드 서비스: 대기열, 250ms 루프, adb 명령 수신
│       │   │   ├── SpikeLog.kt                # logcat + 화면 로그
│       │   │   └── MainActivity.kt            # 권한 버튼, 시작/중지, 로그 보기
│       │   └── res/layout/activity_main.xml
│       └── test/java/team/lepisode/leptube/spike/
│           ├── PositionEstimatorTest.kt
│           └── AdvanceDeciderTest.kt
docs/superpowers/spikes/2026-12-07-youtube-bridge-result.md   # 실기기 결과 기록
```

---

### Task 1: 시험 앱 뼈대와 빌드

**Files:**
- Create: `spikes/youtube-bridge-spike/` 아래 Gradle 파일 전부, `app/src/main/AndroidManifest.xml`, `MainActivity.kt`(빈 화면), `res/layout/activity_main.xml`
- Copy: `C:/workspace/healing-heart/apps/client-app/android/gradlew`, `gradlew.bat`, `gradle/wrapper/` → `spikes/youtube-bridge-spike/`
- Modify: `.gitignore`

**Interfaces:**
- Produces: 패키지 `team.lepisode.leptube.spike`, 빌드 명령 `./gradlew assembleDebug testDebugUnitTest`

- [ ] **Step 1: 브랜치를 만들고 설계 문서와 `.gitignore`를 먼저 커밋**

```bash
git checkout -b feat/youtube-bridge-spike
git add .gitignore docs/superpowers/specs/2026-12-07-leptube-design.md docs/superpowers/plans/2026-12-07-youtube-bridge-spike.md
git commit -m "docs: leptube 설계 문서와 재생 시험 계획 추가"
```

- [ ] **Step 2: `.gitignore`에 안드로이드 빌드 산출물 추가**

추가할 줄: `build/`, `.gradle/`, `local.properties`, `*.apk`, `.idea/`, `node_modules/`, `dist/`.

- [ ] **Step 3: Gradle 프로젝트 작성**

- 루트 `build.gradle.kts`: `com.android.application` 9.0.1 플러그인 선언(`apply false`). AGP 9는 Kotlin을 내장하므로 `org.jetbrains.kotlin.android` 플러그인을 쓰지 않는다.
- `app/build.gradle.kts`: `namespace = "team.lepisode.leptube.spike"`, `applicationId` 동일, minSdk 26 / compileSdk 36 / targetSdk 36, `testImplementation("junit:junit:4.13.2")`, `implementation("androidx.core:core-ktx:1.17.0")`, `implementation("androidx.appcompat:appcompat:1.7.1")`.
- `local.properties`: `sdk.dir=C\:/Users/mosae/AppData/Local/Android/Sdk` (gitignore 대상).

- [ ] **Step 4: AndroidManifest 작성**

- 권한: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `SYSTEM_ALERT_WINDOW`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `WAKE_LOCK`.
- `<queries><package android:name="com.google.android.youtube"/></queries>` (안드로이드 11+ 패키지 가시성).
- `YoutubeListenerService`: `android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"`, intent-filter `android.service.notification.NotificationListenerService`.
- `SpikeService`: `android:foregroundServiceType="specialUse"`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` 속성 값 `"youtube playback bridge spike"`, `android:exported="false"`.
- `MainActivity`: launcher.
- Task 1에서는 서비스 클래스를 빈 껍데기로 만들어 빌드가 통과하게 한다.

- [ ] **Step 5: 빌드 확인**

Run (Git Bash, `spikes/youtube-bridge-spike`에서):
`JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew assembleDebug`
Expected: `BUILD SUCCESSFUL`, `app/build/outputs/apk/debug/app-debug.apk` 생성

- [ ] **Step 6: Commit**

```bash
git add .gitignore spikes/youtube-bridge-spike
git commit -m "chore: 유튜브 재생 시험 앱 뼈대 추가"
```

---

### Task 2: 다음 곡 판단 로직 (순수 Kotlin, TDD)

**Files:**
- Create: `PlayerSnapshot.kt`, `PositionEstimator.kt`, `AdvanceDecider.kt`
- Test: `PositionEstimatorTest.kt`, `AdvanceDeciderTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class PlayerSnapshot(
      val trackKey: String,      // 곡 구분용: mediaId가 있으면 mediaId, 없으면 "제목|길이"
      val title: String,
      val mediaId: String?,      // 미디어 세션이 주는 ID (영상 ID인지는 시험으로 확인)
      val durationMs: Long,      // 모르면 0 이하
      val positionMs: Long,      // PositionEstimator로 보정한 값
      val isPlaying: Boolean,
  )

  object PositionEstimator {
      // isPlaying이면 position + (nowElapsedMs - lastUpdateElapsedMs) * speed, 아니면 position. 0 미만이면 0.
      fun estimate(position: Long, lastUpdateElapsedMs: Long, speed: Float, isPlaying: Boolean, nowElapsedMs: Long): Long
  }

  sealed interface AdvanceAction {
      data object None : AdvanceAction
      data class Launch(val videoId: String) : AdvanceAction
  }

  class AdvanceDecider(
      private val nearEndMs: Long = 1_000,
      private val settleMs: Long = 3_000,
  ) {
      // 호출 측이 Launch를 실행했으면 반드시 이걸 불러 "연 곡"과 시각을 기록한다.
      fun onLaunched(videoId: String, nowElapsedMs: Long)
      // paused: 사용자가 일시정지를 눌러 둔 상태(서버의 재생 상태). snapshot은 유튜브 앱 상태(없으면 null).
      fun decide(snapshot: PlayerSnapshot?, queue: List<String>, paused: Boolean, nowElapsedMs: Long): AdvanceAction
  }
  ```

판단 규칙 (위에서부터 처음 맞는 것):
1. `queue`가 비었거나 `paused`면 `None`.
2. 마지막 `onLaunched` 후 `settleMs`가 안 지났으면 `None`.
3. `snapshot == null`이면 `Launch(queue.first())`.
4. 지금 곡이 **우리가 연 곡이 아니면**(= 유튜브 자동재생 곡) `Launch(queue.first())`. "우리가 연 곡"은 `onLaunched` 후 처음 관찰된 `trackKey`로 기억한다(연 직후 settle 시간이 지난 첫 스냅샷의 trackKey를 우리 곡으로 등록).
5. 지금 곡이 우리 곡이고, `isPlaying`이고, `durationMs > 0`이고, `durationMs - positionMs <= nearEndMs`이며, 이 곡에서 아직 다음 곡을 안 열었으면 `Launch(queue.first())`.
6. 그 외 `None`.

- [ ] **Step 1: 실패하는 테스트 작성**

`PositionEstimatorTest`:
- `재생_중이면_경과_시간만큼_위치를_더한다`: `estimate(10_000, 1_000, 1f, true, 3_500) == 12_500`
- `일시정지면_위치를_그대로_둔다`: `estimate(10_000, 1_000, 1f, false, 3_500) == 10_000`
- `음수가_되면_0으로_한다`: `estimate(-5, 0, 1f, false, 0) == 0`

`AdvanceDeciderTest` (헬퍼 `snap(key, durationMs, positionMs, playing = true)`; 기본 `nearEndMs=1_000`, `settleMs=3_000`):
- `대기열이_비면_아무것도_하지_않는다`: `decide(snap("a", 200_000, 199_500), emptyList(), false, 0) == None`
- `재생_중인_곡이_없고_대기열이_있으면_첫_곡을_연다`: `decide(null, listOf("v1","v2"), false, 0) == Launch("v1")`
- `곡을_연_직후에는_판단을_보류한다`: `onLaunched("v1", 10_000)` 후 `decide(snap("old", 200_000, 199_900), listOf("v2"), false, 12_000) == None`
- `끝나기_1초_전이면_다음_곡을_연다`: `onLaunched("v1", 0)`, `decide(snap("k1", 200_000, 100_000), listOf("v2"), false, 5_000)` (우리 곡 등록, `None`) → `decide(snap("k1", 200_000, 199_000), listOf("v2"), false, 6_000) == Launch("v2")`
- `끝나기_1초_전보다_이르면_열지_않는다`: 위와 같은 준비 후 position `198_999` → `None`
- `같은_곡에서는_다음_곡을_한_번만_연다`: 위에서 `Launch("v2")`를 받은 뒤 `onLaunched`를 부르지 않고 같은 스냅샷(position `199_250`)으로 다시 `decide` → `None`
- `자동재생_곡이면_바로_다음_곡을_연다`: `onLaunched("v1", 0)`, `decide(snap("k1", ...), listOf(), false, 5_000)` (우리 곡 등록) → `decide(snap("autoplay", 300_000, 5_000), listOf("v2"), false, 400_000) == Launch("v2")`
- `일시정지_중에는_곡이_추가돼도_열지_않는다`: `decide(snap("autoplay", 300_000, 5_000, playing = false), listOf("v2"), true, 0) == None`
- `길이를_모르면_끝나기_전_판단을_하지_않는다`: 우리 곡 `snap("k1", 0, 50_000)` 등록 후 같은 스냅샷 → `None`

- [ ] **Step 2: 테스트 실패 확인**

Run: `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew testDebugUnitTest`
Expected: 컴파일 실패 또는 FAIL (클래스 없음)

- [ ] **Step 3: `PlayerSnapshot`, `PositionEstimator`, `AdvanceDecider`를 위 Interfaces대로 구현**

`AdvanceDecider`는 `launchedVideoId`, `launchedAtMs`, `ourTrackKey: String?`, `advancedFromTrackKey: String?`를 상태로 가진다.

- [ ] **Step 4: 테스트 통과 확인**

Run: `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, 12개 테스트 통과

- [ ] **Step 5: Commit**

```bash
git add spikes/youtube-bridge-spike/app/src
git commit -m "feat: 다음 곡 판단 로직과 재생 위치 추정 추가"
```

---

### Task 3: 유튜브 앱 지켜보기·열기·조종 + 시험 앱 화면

**Files:**
- Create: `YoutubeListenerService.kt`, `YoutubeWatcher.kt`, `YoutubeLauncher.kt`, `SpikeService.kt`, `SpikeLog.kt`
- Modify: `MainActivity.kt`, `res/layout/activity_main.xml`

**Interfaces:**
- Consumes: Task 2의 `PlayerSnapshot`, `PositionEstimator.estimate`, `AdvanceDecider`, `AdvanceAction`
- Produces (3번 계획에서 Capacitor 플러그인으로 옮길 것):
  ```kotlin
  class YoutubeWatcher(context: Context) {
      fun start(onChange: (PlayerSnapshot?) -> Unit)   // 세션 변경/메타데이터/상태 변경 때 호출
      fun stop()
      fun current(nowElapsedMs: Long): PlayerSnapshot?  // 위치를 추정해 지금 상태 반환
      fun pause(); fun play(); fun skipToNext()
      fun dumpMetadata(): String                        // 메타데이터의 모든 키와 값 (영상 ID 찾기용)
  }
  object YoutubeLauncher { fun launch(context: Context, videoId: String) }
  object SpikeLog { fun log(message: String); val lines: List<String> }   // 태그 "LEPTUBE_SPIKE", 화면용 최근 300줄
  ```

동작 정리:
- `YoutubeWatcher`: `MediaSessionManager.getActiveSessions(ComponentName(context, YoutubeListenerService::class.java))`에서 `packageName == "com.google.android.youtube"`인 컨트롤러를 잡는다. `addOnActiveSessionsChangedListener`로 세션 교체를 따라가고, `MediaController.Callback`(`onMetadataChanged`, `onPlaybackStateChanged`)으로 변경을 받는다. `trackKey`는 `METADATA_KEY_MEDIA_ID`가 있으면 그것, 없으면 `"$title|$durationMs"`.
- `YoutubeLauncher`: `Intent(ACTION_VIEW, Uri.parse("vnd.youtube:$videoId"))`, `setPackage("com.google.android.youtube")`, `FLAG_ACTIVITY_NEW_TASK`. 실패(예외)도 로그로 남긴다.
- `SpikeService`: 포그라운드 서비스(상시 알림 1개). 메모리 대기열 `ArrayDeque<String>`, `paused` 플래그. 메인 스레드 `Handler`로 250ms마다 `AdvanceDecider.decide` → `Launch`면 대기열에서 꺼내 `YoutubeLauncher.launch` 후 `onLaunched`. 곡이 바뀔 때마다 제목·trackKey·`dumpMetadata()`를 로그로 남긴다. `WakeLock(PARTIAL_WAKE_LOCK)`을 잡는다.
- `SpikeService`는 adb로 보낼 명령을 동적 등록 `BroadcastReceiver`(`RECEIVER_EXPORTED`)로 받는다. 액션 문자열과 extra:

  | 액션 | extra | 동작 |
  |---|---|---|
  | `team.lepisode.leptube.spike.ADD` | `id` (영상 ID) | 대기열 맨 뒤에 추가 |
  | `team.lepisode.leptube.spike.ADD_FIRST` | `id` | 맨 앞에 추가 (우선예약) |
  | `team.lepisode.leptube.spike.PAUSE` | | `paused=true`, `watcher.pause()` |
  | `team.lepisode.leptube.spike.RESUME` | | `paused=false`, `watcher.play()` |
  | `team.lepisode.leptube.spike.SKIP` | | 대기열이 있으면 첫 곡 열기, 없으면 `watcher.skipToNext()` |
  | `team.lepisode.leptube.spike.VOLUME` | `level` (0~100 정수) | `AudioManager.STREAM_MUSIC`을 최대값 비율로 설정 |

- `MainActivity` 화면(위에서부터): 버튼 "알림 접근 설정"(`Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`), "다른 앱 위에 표시 설정"(`Settings.ACTION_MANAGE_OVERLAY_PERMISSION`), "배터리 최적화 예외"(`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), 각 권한 상태 텍스트; 여러 줄 입력칸(줄마다 영상 ID) + "대기열로 시작" 버튼(서비스 시작); "서비스 중지"; "30초 뒤 대기열에 추가" 버튼(입력칸 첫 줄 ID를 30초 뒤 ADD — 화면을 끄거나 다른 앱으로 간 상태 시험용); 로그 보기(1초마다 `SpikeLog.lines` 갱신).

- [ ] **Step 1: 위 클래스들 구현**

- [ ] **Step 2: 빌드와 단위 테스트 확인**

Run: `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" ./gradlew assembleDebug testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: 연결된 기기가 있으면 설치해서 실행되는지 확인**

Run: `C:/Users/mosae/AppData/Local/Android/Sdk/platform-tools/adb.exe devices` → 기기가 보이면
`adb install -r app/build/outputs/apk/debug/app-debug.apk`
Expected: `Success`. 기기가 없으면 APK 경로를 사용자에게 알리고 Task 4로 넘어간다.

- [ ] **Step 4: Commit**

```bash
git add spikes/youtube-bridge-spike
git commit -m "feat: 유튜브 앱 감시·실행·조종과 시험 화면 추가"
```

---

### Task 4: 실기기 시험과 판정 (사용자와 함께)

**Files:**
- Create: `docs/superpowers/spikes/2026-12-07-youtube-bridge-result.md`

이 Task는 갤럭시 S10+가 PC에 USB 디버깅으로 연결돼 있어야 한다. 사용자가 폰을 조작하고, 결과는 logcat(`adb logcat -s LEPTUBE_SPIKE`)과 사용자의 귀로 판정한다.

사전 세팅: 유튜브 앱에 Premium 계정 로그인, 유튜브 자동재생 켜기, 시험 앱의 알림 접근 허용, 배터리 최적화 예외. **처음에는 "다른 앱 위에 표시"를 끈 상태**로 시작한다.

시험용 영상 ID: 사용자가 평소 듣는 곡 3~4개(길이 3~4분). 2번 시험만 짧은 영상(1분 안팎) 2개를 쓴다.

- [ ] **Step 1: 시험 항목을 순서대로 실행하고 결과 문서에 기록**

| # | 시험 | 방법 | 통과 기준 |
|---|---|---|---|
| T1 | 곡 정보 읽기 | 대기열로 시작 후 로그 확인 | 제목, 길이, 위치가 맞게 찍힌다 |
| T2 | 뒤에서 다음 곡 열기 (오버레이 권한 없음) | 짧은 영상 2개, 유튜브 앱이 앞에 있는 상태 | 결과만 기록 (실패 예상) |
| T3 | 뒤에서 다음 곡 열기 (오버레이 권한 켬) | T2 반복 | 두 번째 곡이 자동으로 나온다 |
| T4 | 끊김 없이 이어짐 | 3곡 연속 | 곡이 잘리거나 추천 곡이 끼지 않는다 |
| T5 | 대기열이 비면 자동재생 | 마지막 곡 이후 | 추천 곡이 이어지고 제목이 로그에 찍힌다 |
| T6 | 자동재생 중 곡 추가 | 추천 곡 재생 중 `adb shell am broadcast -a team.lepisode.leptube.spike.ADD --es id <ID>` | 추천 곡이 바로 끊기고 추가한 곡이 나온다 |
| T7 | 조종 | PAUSE, RESUME, SKIP(대기열 있음/없음), VOLUME 30·70 브로드캐스트 | 모두 의도대로 동작 |
| T8 | 화면 꺼짐 | 전원 버튼으로 화면 끄고 T4·T6 반복 (잠금 화면 없음 설정) | 화면이 꺼진 채로 다음 곡이 이어진다 |
| T9 | 추천 곡 영상 ID | T5 로그의 `dumpMetadata()` 확인 | 영상 ID를 얻을 수 있는지 여부만 기록 |
| T10 | 장시간 | 화면 끈 채 대기열 + 자동재생으로 2시간 | 멈추지 않고, 광고가 한 번도 안 나온다 |

T8이 실패하면 "화면 항상 켜두기(어둡게)"로 다시 시험해 결과를 같이 적는다.

- [ ] **Step 2: 판정**

- **통과**: T1, T3~T8, T10이 모두 통과(화면 항상 켜두기 조건 포함 허용). → 2번(서버+웹), 3번(client-play) 계획으로 넘어간다. 결과 문서에 "3번 계획에서 쓸 권한·폰 세팅 목록"과 T9 결과(추천 곡 담기 버튼 가능 여부)를 적는다.
- **실패**: 하나라도 해결책 없이 실패. → 구현을 멈추고, 무엇이 왜 안 되는지와 남은 후보(접근성 서비스 등)를 정리해 사용자와 논의한다.

- [ ] **Step 3: Commit**

```bash
git add docs/superpowers/spikes/2026-12-07-youtube-bridge-result.md
git commit -m "docs: 유튜브 재생 위임 시험 결과 기록"
```
