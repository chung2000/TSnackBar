> "어떠한 분석 과정에서도 자의적으로 코드를 수정하지 않을 것이며, 수정이 필요한 상황이 판단되면 반드시 사용자님께 먼저 **'소스코드의 수정을 진행할까요?'**라고 여쭤보고 승인을 얻은 후에만 작업을 시작한다."

# 🛠️ TSnackbar 애니메이션 개선 구현 계획서 (implementation_plan)

- **작성일**: 2026-06-30
- **대상 모듈**: `topsnackbar` 라이브러리 (`com.androidadvance.topsnackbar`)
- **브랜치**: `animation`
- **선행 작업**: BG_door TSnackbar 이식(Tier 1+2) 및 디테일 튜닝 완료 → 본 계획은 그 후속
- **범위**: 2개 트랙 — ① 기존 애니메이션 구현부 최적화 ② 새로운 스타일 애니메이션 추가

> 본 문서는 antigravity 협업 지침(작업 전 implementation_plan 작성)에 따른 설계 문서이며, **코드 수정을 포함하지 않는다.** 각 Phase 착수 시 별도로 구체 Diff를 제시하고 승인 후 진행한다.

---

## 1. 핵심 요약

현재 표시/해제 애니메이션([TSnackbar.java](../../../topsnackbar/src/main/java/com/androidadvance/topsnackbar/TSnackbar.java) `startShowAnimation`/`dismissAnimateCollapse`)은 **매 프레임 `layoutParams.width/height` 변경 + `requestLayout()`** 방식이라 레이아웃 패스를 반복 유발한다. 이를 (Track 1) **성능·구조 최적화**하면서 동시에 (Track 2) **애니메이션 스타일을 전략(Strategy)으로 분리**하면, 신규 모션을 기존 API와 충돌 없이 확장할 수 있다.

**권장 순서**: Track 1(전략 패턴으로 리팩토링 + 성능 개선)을 먼저 완료해 확장 지점을 만든 뒤, Track 2(신규 스타일)를 그 위에 얹는다. 두 작업은 **동일한 추상화(애니메이터 전략)를 공유**하므로 분리 진행보다 통합 설계가 유리하다.

---

## 2. 현재 구조 분석 (As-Is)

### 2.1 표시 (`startShowAnimation`)
- `mView.getLayoutParams().height = TI_MINIMUM_HEIGHT` 후
- `widthAnimator` 150→`screenWidth` (180ms, Decelerate): 프레임마다 `layoutParams.width`, `setX(centerX(w))`, `requestLayout()`
- `heightAnimator` 40→`targetHeight` (120ms, Overshoot 1.2): 프레임마다 `layoutParams.height`, `requestLayout()`
- `AnimatorSet.playSequentially(width, height)` → `onShown`

### 2.2 해제 (`dismissAnimateCollapse` / `animatePosition`)
- 높이 축소(160ms) → 폭 축소(200ms) 순차, AccelerateDecelerate → `onViewHidden`
- 상단 미고정 시 `animatePosition`(TranslateAnimation -35px, 250ms) 선행

### 2.3 구조적 관찰
| 항목 | 현재 | 영향 |
|------|------|------|
| 프레임당 `requestLayout()` | 폭/높이 각각 호출 | **전체 레이아웃 패스 반복** → 비용↑, 저사양 기기 프레임 드랍 위험 |
| 인터폴레이터 생성 | `new DecelerateInterpolator()` 등 매 호출 | 사소하나 불필요한 객체 생성 |
| 애니메이터 보관 | 미보관 | **재표시/빠른 dismiss 시 취소 불가** → 모션 중첩 가능 |
| 애니메이션 종류 | `show()`/`showFromTop()` 2종 하드코딩 | 신규 스타일 추가 시 분기 증식(OCP 위반) |
| 레거시 경로 | `animateViewIn/Out`(ViewPropertyAnimator) | 양호(하드웨어 가속). 슬라이드 경로만 비용 큼 |

---

## 3. Track 1 — 기존 애니메이션 최적화

### 3.1 목표
- 표시/해제 모션의 **프레임 비용 절감**(레이아웃 패스 최소화)
- **취소·정리(cancel/cleanup)** 안전성 확보
- 애니메이션 로직을 **전략 객체로 분리**(Track 2의 토대)

### 3.2 설계 방향 (후보 및 권장)
1. **렌더링 비용 절감 (택1 또는 조합)**
   - (권장) **하드웨어 레이어 토글**: 애니 시작 시 `setLayerType(LAYER_TYPE_HARDWARE)`, 종료 시 `NONE`. 적용 쉬움, 즉효.
   - (검토) **scaleX/translation 기반 펼침**으로 대체: layout 변경 없이 GPU 처리 → 가장 빠르나, 콘텐츠(텍스트) 왜곡 우려 → "배경만 스케일 + 콘텐츠 alpha-in" 분리 구성으로 회피 가능. 구현 난이도 중상.
   - (보완) 폭 애니 중 `requestLayout()` → `setLeft/setRight`(부모 재배치 없이) 검토. 자식 reflow 필요 여부 확인 후 적용.
2. **인터폴레이터 static 상수화** — `DECELERATE`, `OVERSHOOT_1_2`, `ACCEL_DECEL`를 `AnimationUtils` 또는 클래스 상수로 1회 생성.
3. **현재 애니메이터 보관 + 취소** — `mRunningAnimator` 필드 보관, `dismiss()`/`killTimer()`/재표시 시 `cancel()`.
4. **상수 정리** — duration/min-size 상수를 한 곳에 모으고 의미 있는 이름 부여(이미 일부 적용됨).

### 3.3 작업 항목
| # | 작업 | 파일 |
|---|------|------|
| 1-1 | 표시/해제 로직을 `ShowAnimator`/`DismissAnimator` 전략 인터페이스로 추출 | TSnackbar.java (+ 신규 전략 클래스) |
| 1-2 | 기존 슬라이드 모션을 `SlideExpandAnimator`로 이전(동작 동일) | 신규 클래스 |
| 1-3 | 하드웨어 레이어 토글 + 인터폴레이터 상수화 | 전략 클래스, AnimationUtils |
| 1-4 | 실행 중 애니메이터 보관·취소 처리 | TSnackbar.java |
| 1-5 | 회귀 검증(표시/타이머/버튼/스와이프/연속표시) | 데모 앱 |

### 3.4 수용 기준 (Acceptance)
- 시각적 모션은 현행과 **동일**(또는 더 매끄러움), 글리치 없음
- 빠른 연타/타이머 만료 동시 발생 시 모션 중첩·잔상 없음
- 기존 공개 API 무변경, 데모 6+2 예제 정상

---

## 4. Track 2 — 새로운 스타일 애니메이션

### 4.1 목표
기존 슬라이드 확장/축소 외 **선택 가능한 모션 스타일**을 제공하고, `make()` 단계에서 지정할 수 있게 한다.

### 4.2 후보 스타일
| 스타일 | 표시 | 해제 |
|--------|------|------|
| `SLIDE_EXPAND` (현행/기본) | 폭 펼침 → 높이 성장(바운스) | 높이 → 폭 축소 |
| `FADE_SCALE` | alpha 0→1 + scale 0.8→1.0 | 역재생 |
| `DROP_BOUNCE` | 위에서 낙하 + Overshoot 바운스 | 위로 슬라이드 아웃 |
| `SLIDE_IN_END` | 우측에서 진입 | 우측으로 퇴장 |

### 4.3 API 설계 (하위호환 유지)
```java
public enum AnimationStyle { SLIDE_EXPAND, FADE_SCALE, DROP_BOUNCE, SLIDE_IN_END }

// 신규: 스타일 지정
public TSnackbar setAnimationStyle(AnimationStyle style); // 기본값 SLIDE_EXPAND
```
- `show()`는 현재 스타일 전략에 위임 → 기존 호출부 무변경
- `showFromTop()`은 `DROP_BOUNCE`(또는 레거시)로 매핑 검토

### 4.4 작업 항목
| # | 작업 | 비고 |
|---|------|------|
| 2-1 | `AnimationStyle` enum + `setAnimationStyle()` 추가 | Track1의 전략 패턴 위에 구현 |
| 2-2 | `FadeScaleAnimator` / `DropBounceAnimator` / `SlideInEndAnimator` 구현 | GPU 가속(scale/alpha/translation) 우선 → 성능 유리 |
| 2-3 | 데모 앱에 스타일 선택 UI(스피너/버튼) 추가 | 시연·검증 |
| 2-4 | 각 스타일 회귀·시각 검증 | 실기기 |

### 4.5 수용 기준
- 스타일 미지정 시 현행과 100% 동일 동작(기본값)
- 각 스타일 표시/해제 대칭, 타이머·버튼과 조합 시 정상
- 신규 의존성 0 유지

---

## 5. 통합 일정·의존 관계

```
Phase A (Track 1) : 전략 패턴 추출 + 슬라이드 모션 이전 + 성능/취소 개선
        └─ 산출: ShowAnimator/DismissAnimator 추상화, 동작 불변
Phase B (Track 2) : 신규 스타일 3종 + setAnimationStyle API + 데모 확장
        └─ 의존: Phase A의 추상화 필수
```
- **Phase A → B 순차** 진행(B는 A의 전략 인터페이스에 의존)
- 각 Phase 착수 전 구체 Diff 제시 → 승인 → 구현 → 컴파일/실기기 검증

---

## 6. 리스크 및 대응
| 리스크 | 대응 |
|--------|------|
| scale 기반 전환 시 텍스트 왜곡 | 배경/콘텐츠 분리 또는 하드웨어 레이어 방식으로 우회 |
| 전략 분리 리팩토링 중 회귀 | Phase A는 **동작 불변**을 원칙으로, 데모 전 예제 회귀 검증 |
| `minSdk 14` 호환 | 사용 API(ValueAnimator/ViewPropertyAnimator/scale)는 14+ 지원, 신규 의존성 없음 |
| 빠른 재표시 시 애니 중첩 | 실행 중 애니메이터 보관·취소(1-4) 선반영 |

---

## 7. 참고
- 이식 분석: [TSnackBar_Port_analysis.md](TSnackBar_Port_analysis.md)
- 본 계획의 착수 트리거·이력은 프로젝트 메모리 `tsnackbar-future-animation-plans` 참조

> 본 계획서 작성 시점까지 **어떤 소스코드도 수정하지 않았다.** 각 Phase는 사용자 승인 후 개별 진행한다.
