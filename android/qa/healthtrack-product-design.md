# HealthTrack — hệ giao diện calm health

Chẩn đoán: lỗi đang chiếm vị trí chỉ số; màu đỏ bị dùng quá rộng; AI dài và thiếu
thứ bậc. Thiết kế mới dùng một hero, sáu chỉ số phụ, phản hồi lỗi ở banner phía trên.

## Tokens trước triển khai

| Token | Light | Dark |
| --- | --- | --- |
| Primary / onPrimary | #08685E / #FFFFFF | #81DCCB / #00382F |
| Background | #F5F7F4 | #111917 |
| Surface / elevated | #FFFFFF / #EAF2ED | #1B2723 / #26372F |
| Text / secondary | #152F27 / #50645B | #EDF5F0 / #B2C6BA |
| Accent | #71568C | #D0B9E7 |
| Activity / sleep | #326C58 / #655581 | #9BD5B7 / #CCB8EA |
| Water / heart | #31647E / #8B5063 | #A2D5ED / #EBB5C5 |
| Mood / energy | #71602D / #795635 | #DDCF93 / #EDC397 |
| Warning / error | #73551E / #AF302E | #F2D191 / #FFB4AB |

Spacing: 4, 8, 16, 24, 32dp. Radius: 12/20/24/28dp; pill 50%.
Shadow: tonal border + 1dp elevation; hero 3dp. Touch target >=48dp.
Typography: bundled Inter variable, display32/40 bold, title20/28 semibold,
body15/24, caption12/18; all numbers tabular (tnum). Font scale follows Android.
Motion: 200ms feedback/fade, 280ms tab and progress, FastOutSlowIn; system duration scale respected.
Icons: one local outline vector set following Lucide's 24×24, 2px round-stroke convention; no emoji or new icon dependency.

## Components

ProductButton, ProductIconButton, ProductCard, MetricCard, ProgressRing, TrendChart,
ProductChip, SegmentedControl, ProductListItem, AddRecordSheet, SnackbarHost toast,
HealthSkeletonCard, ProductEmptyState, ProductBottomBar, primary FAB.

## State and ownership

New presentation uses ViewModel + immutable UiState/events; mock fixtures in one
file. It makes no network or Health Connect calls. The mock switch opens the
existing connected application with its accepted ViewModels untouched. Demonstration
consent is local and distinct from server AI consent. Score is a fixture, not an
algorithm or inferred clinical score. Chat replies are local examples, never a claim
that a provider returned them. New records stay in demo memory and reset on process restart.

Loading: skeleton. Empty: neutral icon, explanation, action. Offline/error: small
banner, retry and cached timestamp; existing observations remain visible. The
interface never substitutes zero for an absent measurement.
