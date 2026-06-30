어떠한 분석 과정에서도 자의적으로 코드를 수정하지 않을 것이며, 수정이 필요한 상황이 판단되면 반드시 사용자님께 먼저 **'소스코드의 수정을 진행할까요?'**라고 여쭤보고 승인을 얻은 후에만 작업을 시작한다.

# TSnackBar 프로젝트 상세 지도 (Project Map)

## 1. 프로젝트 개요
* **프로젝트명**: TSnackBar
* **기술 스택**: Java, Android SDK (View System), Material Design (구버전)
* **아키텍처 요약**: 안드로이드 기본 `Snackbar`의 동작 원리를 모방하여, 하단이 아닌 화면 **상단**에서 알림창이 나타나도록 구현한 커스텀 UI 라이브러리. `TSnackbar`가 UI와 애니메이션 제어를 담당하고, `SnackbarManager`가 표시 상태와 큐(Queue)를 관리하는 전형적인 Manager/Controller 패턴 구조.

---

## 2. 파일 맵 및 상세 역할 (File Map & Responsibilities)

### 📁 `:topsnackbar` (라이브러리 모듈)
실제 Top Snackbar 로직이 구현된 핵심 모듈입니다.

#### 📄 소스 코드 (`src/main/java/com/androidadvance/topsnackbar/`)
* **`TSnackbar.java`**
  * **역할 (Responsibility)**: 라이브러리의 진입점이자 핵심 UI 컨트롤러.
  * **핵심 로직**:
    * `make()`, `setAction()`, `show()` 등 Builder 패턴 제공.
    * 호출된 View의 트리 구조를 탐색하여 적절한 부모 레이아웃(`CoordinatorLayout`, `FrameLayout` 등)을 찾는 로직 내장.
    * 내부 정적 클래스로 `SnackbarLayout`을 정의하여 커스텀 레이아웃의 측정(Measure) 및 레이아웃 배치 처리.
    * Swipe-to-dismiss(밀어서 닫기) 동작을 위한 `SwipeDismissBehavior` 바인딩.
* **`SnackbarManager.java`**
  * **역할 (Responsibility)**: 여러 개의 스낵바 호출을 관리하는 큐(Queue) 및 상태 관리자 (Singleton).
  * **핵심 로직**:
    * 핸들러(Handler)를 이용한 타임아웃 이벤트 제어.
    * 현재 표시 중인 스낵바(`mCurrentSnackbar`)와 대기 중인 스낵바(`mNextSnackbar`)의 표시/숨김 라이프사이클 동기화 관리.
* **`AnimationUtils.java`**
  * **역할 (Responsibility)**: 애니메이션 효과 처리를 위한 유틸리티 클래스.
  * **핵심 로직**: 스낵바가 상하로 슬라이드될 때 부드러운 움직임을 위해 `FastOutSlowInInterpolator` 등의 보간기를 제공하고 선형 보간(lerp) 함수 처리.

#### 📄 리소스 파일 (`src/main/res/`)
* **`layout/tsnackbar_layout.xml` & `tsnackbar_layout_include.xml`**: 스낵바 전체 프레임과 내부의 텍스트(메시지), 버튼(액션) UI의 배치를 정의합니다.
* **`anim/top_in.xml` & `top_out.xml`**: 화면 위에서 아래로 내려오고(top_in), 다시 위로 올라가는(top_out) 트랜지션 애니메이션 정의.

---

### 📁 `:app` (데모 애플리케이션 모듈)
`topsnackbar` 라이브러리의 다양한 기능을 테스트하고 시연하는 모듈입니다.

#### 📄 소스 코드 (`src/main/java/com/androidadvance/tsnackbar/`)
* **`MainActivity.java`**
  * **역할 (Responsibility)**: 기본적인 TSnackbar 호출 예제들을 보여주는 데모 액티비티.
  * **핵심 로직**: 기본 메시지 표시, 아이콘 추가, 텍스트 색상 및 배경색 변경, 커스텀 지속시간 설정 등 다양한 설정값을 적용한 스낵바를 버튼 클릭 이벤트에 바인딩하여 테스트함.
* **`ToolbarActivityExample.java`**
  * **역할 (Responsibility)**: 앱바(Toolbar)가 존재하는 화면에서의 TSnackbar 동작을 보여주는 데모 액티비티.
  * **핵심 로직**: 툴바가 상단에 고정된 경우 스낵바가 어떻게 화면에 오버레이되거나 툴바 바로 아래에서 자연스럽게 나타나는지 테스트 환경을 제공.

#### 📄 리소스 파일 (`src/main/res/`)
* **`layout/activity_main.xml` & `activity_toolbar.xml`**: 데모 화면의 버튼 목록 및 툴바 구조가 정의된 레이아웃 파일.
