어떠한 분석 과정에서도 자의적으로 코드를 수정하지 않을 것이며, 수정이 필요한 상황이 판단되면 반드시 사용자님께 먼저 **'소스코드의 수정을 진행할까요?'**라고 여쭤보고 승인을 얻은 후에만 작업을 시작한다.

# TSnackBar 프로젝트 기술 분석 보고서 (시니어 개발자 관점)

## 1. 프로젝트 개요 및 구조
* **프로젝트 성격**: 화면 상단에 띄우는 스낵바(Top Snackbar) 기능을 제공하는 안드로이드 UI 라이브러리 및 데모 앱.
* **모듈 구성**:
  * `:topsnackbar`: 실제 로직이 구현된 안드로이드 라이브러리(Library) 모듈.
  * `:app`: 해당 라이브러리를 테스트하고 시연하기 위한 애플리케이션(Application) 모듈.
* **환경**: 구형 View 시스템 기반 프로젝트 (Jetpack Compose 미적용).

## 2. 주요 기술 스택 및 의존성 파악
* **Android SDK 버전**: `compileSdkVersion 30`, `minSdkVersion 14`, `targetSdkVersion 30`으로 상당히 오래된(Legacy) 설정입니다.
* **UI 프레임워크**: `androidx.appcompat` (1.2.0) 및 `com.google.android.material` (1.2.1) 등 구버전 AndroidX 라이브러리를 사용 중입니다.
* **의존성 배포 서비스 종료 (Critical)**:
  * 루트 및 라이브러리의 `build.gradle`에 `jcenter()` 및 Bintray(`com.jfrog.bintray.gradle:gradle-bintray-plugin`)가 포함되어 있습니다.
  * JCenter와 Bintray는 이미 서비스가 완전히 종료되었으므로, 초기 빌드 실패 또는 새로운 라이브러리 배포가 불가능한 심각한 상태입니다.
* **AGP 버전**: Android Gradle Plugin 버전이 `4.1.0`으로 현시점 기준 매우 낮습니다.

## 3. 아키텍처 및 설계 분석
* **UI 컴포넌트 특화**: 일반적인 앱(App)처럼 MVVM, Clean Architecture 등의 복잡한 레이어 분리 패턴이 적용되어 있지 않습니다. 대신 안드로이드의 기본 `Snackbar` 클래스를 래핑하거나 Custom View를 구현하여 확장하는 형태의 설계로 추정됩니다.
* **비동기 및 상태 관리**: `Coroutines`나 `Flow` 같은 최신 비동기 기술은 도입되지 않았으며, UI 스레드 위주의 애니메이션 처리가 주를 이룰 것으로 보입니다.

## 4. 시니어 개발자 관점의 시급한 개선 포인트 (Action Items)
1. **빌드 환경 최신화 및 배포 파이프라인 복구 (가장 시급)**
   * `JCenter()`를 `mavenCentral()`로 마이그레이션.
   * 무의미해진 Bintray 배포 스크립트를 제거하고, Maven Central(Sonatype) 혹은 Github Packages, JitPack 등으로 배포 방식을 전환해야 합니다.
   * AGP(Android Gradle Plugin) 및 Gradle 버전을 최신 안정화 버전으로 업그레이드합니다.
2. **SDK 타겟 상향**
   * 구글 플레이 최신 요구 사항을 맞추기 위해 `targetSdkVersion`을 최소 34 이상으로 상향해야 합니다.
3. **AndroidX 및 Material 라이브러리 업데이트**
   * 의존성 버전을 최신화하여 최신 안드로이드 OS 및 디바이스(노치, 폴더블 등)에서의 Window Inset 대응과 호환성을 확보해야 합니다.
4. **Jetpack Compose 지원 검토**
   * 최신 안드로이드 생태계는 Compose가 표준이므로, Compose 환경에서도 원활히 사용할 수 있도록 `Composable` 래퍼(Wrapper) 함수를 추가 제공하는 구조 개선이 필요합니다.
