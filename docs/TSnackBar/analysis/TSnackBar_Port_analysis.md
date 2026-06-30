> "어떠한 분석 과정에서도 자의적으로 코드를 수정하지 않을 것이며, 수정이 필요한 상황이 판단되면 반드시 사용자님께 먼저 **'소스코드의 수정을 진행할까요?'**라고 여쭤보고 승인을 얻은 후에만 작업을 시작한다."

# 📊 TSnackbar 이식(Port) 검토·분석 보고서

- **작성일**: 2026-06-30
- **대상(원본 라이브러리)**: `d:\workspace\GITHUB\TSnackBar` — 현재 작업 프로젝트 (브랜치 `animation`)
- **이식 소스(개조본)**: `D:\workspace\etc\BG_door_20241128_ti\HRIPackageDelivery` — LG 로봇 배달 앱(BG_door)
- **목표**: BG_door에 구현된 TSnackbar(특히 **TI 슬라이드 확장/축소 애니메이션**)를 현재 프로젝트로 이식

---

## 1. 핵심 요약

원본(현재 프로젝트)은 오픈소스 **AndroidAdvance TSnackBar** 라이브러리(`com.androidadvance.topsnackbar`)이고, BG_door 버전은 이를 LG 로봇 키오스크용으로 포크하여 **"TI 슬라이드 확장/축소 애니메이션"**을 핵심으로 대폭 개조한 버전이다. 현재 작업 브랜치명이 `animation`인 점으로 보아, 이식 핵심 대상은 이 **슬라이드 애니메이션**으로 판단된다.

**결론: BG_door의 TSnackbar는 통째 복사가 불가능하다.** LG 내부 모듈·RxJava·전용 리소스·디바이스 하드코딩에 깊게 얽혀 있어, **계층을 나눠 "애니메이션 코어만" 선별 이식**하는 전략이 정석이다.

---

## 2. 대상 파일 인벤토리

### 2.1 현재 프로젝트 (원본)
| 파일 | 역할 |
|------|------|
| `topsnackbar/.../TSnackbar.java` (790줄) | 스낵바 본체 (fluent 빌더) |
| `topsnackbar/.../SnackbarManager.java` (238줄) | 표시/큐 관리 싱글턴 |
| `topsnackbar/.../AnimationUtils.java` | 인터폴레이터 유틸 |
| `res/layout/tsnackbar_layout.xml` | SnackbarLayout 래퍼 |
| `res/layout/tsnackbar_layout_include.xml` | `<merge>` TextView + Action 버튼 |
| `res/anim/top_in.xml`, `top_out.xml` | 진입/이탈 애니 |

### 2.2 BG_door (개조본)
| 파일 | 역할 |
|------|------|
| `widget/topsnackbar/TSnackbar.java` (**1,777줄**) | 애니메이션·타이머·접근성·버튼 혼재 |
| `widget/topsnackbar/SnackbarManager.java` (294줄) | `show(…, event)` 오버로드 추가 |
| `widget/topsnackbar/AnimationUtils.java` | 인터폴레이터 유틸 |
| `widget/TSnackbarUtils.java` (**908줄**) | 앱 전용 싱글턴 래퍼 (이식 비대상) |
| `widget/fronttopsnackbar/*` | 전면 디스플레이용 변형 (이식 비대상) |
| `res/layout/tsnackbar_layout.xml` | 배경·마진 추가된 래퍼 |
| `res/layout/ti_snackbar_layout_include_button.xml` | `<layout>`(DataBinding) 4섹션 구조 |
| `res/drawable/tsnackbar_background.xml`, `ti_snackbar_button.xml` 등 | 전용 드로어블 |

---

## 3. 두 버전의 상세 차이

### 3.1 패키지/네임스페이스
| | 현재(원본) | BG_door |
|---|---|---|
| 패키지 | `com.androidadvance.topsnackbar` | `com.lge.robot.basic.ui.widget.topsnackbar` |
| R 클래스 | 모듈 자체 R | `com.lge.robot.basic.ui.R` (앱 전체 R) |
| 모듈 형태 | 독립 라이브러리 모듈(`topsnackbar/`) | 앱 모듈에 통합 |

### 3.2 추가된 기능 (BG_door에만 존재)
1. **🎯 TI 슬라이드 애니메이션 (핵심)** — `TSnackbar.java:937-1414`
   - 표시: `show(event)` → `showView(event)` → `dummyAnimation`(폭 150→1200) → `showAnimateExpand`(폭→높이 순차, `OvershootInterpolator`)
   - 숨김: `hideView` → `animatePosition`(위로 35px) → `dismissAnimateCollapse`(높이→폭 역순) → 트리거 노출
2. **타이머 스낵바** `setTimer(ms)` — 카운트다운 이미지(`btn_pin_0~10_n`) + 자동 dismiss + `OnTimerListener` (`L536-727`)
3. **하단 버튼 레이어** 취소/즉시출발 버튼 `setButtonLayout()` (`L729-765`)
4. **접근성 발화 이미지뷰** `setImageViewForAccessbility()` — `TimeTickManager` 기반 프레임 애니 (`L204-284`)
5. **bringToFront** — RxJava `intervalRange`로 3회 최상단 끌어올림 (`L823-845`)

### 3.3 SnackbarManager 변경
- `show(duration, callback, **event**)` 오버로드 + `Callback.show(int event)` + `showNextSnackbarLocked(event)` 추가 (`SnackbarManager.java:108-139, 237-250`).
- 기존 시그니처는 유지(하위호환) → **이식 난이도 낮음**.

### 3.4 레이아웃 변경
- 원본 `tsnackbar_layout_include.xml`은 `<merge>` (TextView + Action 버튼) 단순 구조.
- BG_door `ti_snackbar_layout_include_button.xml`은 `<layout>`(DataBinding) + 세로 LinearLayout에 **발화/타이머/텍스트/버튼** 4개 섹션. 배경 드로어블·`LGSmartUITextStyle`·`36px` 등 하드코딩.

---

## 4. 🚨 시니어 리뷰 — 이식 시 걸림돌

### 🔴 차단 요소 (그대로 가져오면 컴파일 불가)
| 의존 항목 | 현재 프로젝트 보유 | 비고 |
|---|---|---|
| `BasicApp`, `Logger`, `ResourceUtil`, `TimeTickManager` | ❌ | LG 내부 클래스 |
| **`TSnackbarUtils`** (908줄) | ❌ | TTS·EventBus·STT·바인딩 관리 등 **앱 인프라에 완전 종속 → 이식 비대상** |
| RxJava2 (`io.reactivex.*`) | ❌ | `bringToFront`, 접근성에서 사용 |
| DataBinding | ❌ | include 레이아웃이 `<layout>` 태그 |
| 드로어블 `tsnackbar_background`, `ti_snackbar_button`, `btn_pin_*_n`, `answering_*`, `analyzing_start_*`, `btn_trigger`, `progressbar` | ❌ | 전부 누락 |
| 스타일 `LGSmartUITextStyle`, `@color/white`, string `leaving_cancel/immediately` | ❌ | 누락 |

### 🟡 설계 결함 (이식 후 반드시 보정 필요)
1. **디바이스 하드코딩** — `SCREEN_WIDTH = 1280-80 = 1200`, 좌우 `40px` 마진, `TI_MINIMUM_WIDTH=150` (`L125-127`). 1280px 가로 고정 로봇 화면 전용 → **일반 폰/태블릿에서 애니메이션이 화면 밖으로 튀거나 중앙 정렬이 깨짐**. 애니메이션 `x = (SCREEN_WIDTH - width)/2 + 40` 계산이 전부 이 상수에 묶여 있음.
2. **라이브러리 순수성 훼손** — 원본은 fluent 빌더(재사용 라이브러리)인데, BG_door는 `mView`를 `INVISIBLE`로 시작시키고 싱글턴 트리거(`TSnackbarUtils`)와 강결합. 이식 시 **라이브러리 재사용성을 되살리려면 SCREEN_WIDTH/마진을 외부 주입(setter/생성자)으로** 빼야 함.
3. **God Object 징후** — TSnackbar.java가 **1,777줄**. 애니메이션·타이머·접근성·버튼이 한 클래스에 혼재(SRP 위반). 이식 기회에 책임 분리 권장.

---

## 5. 💡 이식 제안 — 3단계 계층 전략

> 무엇을 어디까지 가져올지에 따라 작업량이 크게 달라진다. **권장은 Tier 1**.

### ✅ Tier 1 — 애니메이션 코어만 (권장, 신규 의존성 0)
브랜치명 `animation`에 부합하는 최소 이식. 가져올 것:
- `SnackbarManager`에 `show(…, event)` 오버로드 + `Callback.show(int)` 추가
- `TSnackbar`에 `show(event)`/`showView(event)`/`dummyAnimation`/`showAnimateExpand`/`dismissAnimateCollapse`/`animatePosition` 이식
- 제거/대체: `Logger`→삭제 or `android.util.Log`, `BasicApp.getContext()`→`mContext`, RxJava `bringToFront`→제거, 타이머/발화/버튼 블록 제외
- **핵심 보정**: `SCREEN_WIDTH`를 `DisplayMetrics`에서 동적 산출(또는 `setMaxWidth`처럼 setter화)
- 레이아웃: 배경 드로어블 1개(`tsnackbar_background`)만 단순 버전으로 신규 작성

### 🟡 Tier 2 — 타이머/버튼 옵션 기능
타이머 카운트 이미지 11종, 버튼 배경, string 리소스를 함께 이식해야 함. 디자인 에셋 확보 필요.

### ⛔ Tier 3 — 이식 제외 권장
`TSnackbarUtils` 전체, 접근성 발화, TTS/STT/EventBus 연동 → 현재 샘플 앱과 무관하며 LG 앱 전용. 가져오면 컴파일 불가 + 무의미.

---

## 6. 다음 단계

1. **이식 범위 결정** — Tier 1(애니메이션만) / Tier 1+2(타이머·버튼 포함) / 전체 중 선택.
2. 범위 확정 후, 실제 코드 수정 전 **변경 원칙과 구체적 Diff**를 먼저 제시하고 승인을 받은 뒤 이식 진행.

> 본 보고서 작성 시점까지 **어떤 소스코드도 수정하지 않았다.**
