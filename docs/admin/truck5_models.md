# 5세대 대형 트럭 모델 수치 (트럭 헤드 5 + 세미트레일러 8)

기획: `docs/plans/5세대_최종안.md` 4.0 – 4.2. 그림: `tools/assetgen/models/vehicles_truck5.py`, 아이콘
`tools/assetgen/vehicle_icons_truck5.py`, 이것만 쓰기 · 미리보기 `tools/assetgen/truck5_assets.py` (build.py 에도 등록됨).
연결: `content/stsv/items/vehicles_truck5.yml` (`vehicle.semi`, 코어 `SemiSpec` · `SemiView` · `SemiSway`), 경제 `contract/TruckModule` · `ContractModule`.

## 좌표 약속

- 모델(그린 좌표): 16 px = 1칸, 앞 = -z, +x = 차의 오른쪽, 운전석 왼쪽(-x). **body-scale 4** (버스와 같음: 몸체·부품 모델은 4배 작게 그려짐).
- 아래 표의 `[오른쪽, 위, 앞]` 은 **item yml 의 vehicle 좌표 (칸)** = `[x/16, y/16, -z/16]`.
- 헤드 원점 = 땅 위 가운데 (모델 (8,8,8)). 트레일러 원점 = 트레일러 발자국(길이)의 가운데 땅 위.
- 바퀴 · 경광등 모델은 크기 그대로 (scale 1), 붙는 점 = 모델 (8,8,8). 바퀴는 x 축으로 굴림 (다른 탈것과 같음).
- 부품(cab, tarp, wing_l/r, tank) 은 Kit: **몸체와 같은 좌표 · 같은 body-scale** 로 그려짐 (몸체와 같은 자리에 두고 피벗만 돌리면 됨).

## 공통

| 항목 | 값 |
|---|---|
| 앞바퀴 모델 | `wheel_truck5` (지름 1칸 = 16 px, 폭 5 px, wheel-radius **0.5**) |
| 뒤 구동축 · 트레일러 바퀴 | `wheel_truck5_dual` (쌍바퀴 한 모델, 지름 1칸, 폭 11 px, wheel-radius **0.5**) |
| 앞바퀴 x | ±1.09375 (17.5 px) |
| 쌍바퀴 x | ±0.90625 (14.5 px) |
| 오륜(5th wheel) 윗면 높이 = 트레일러 킹핀 판 높이 | **1.1875** (19 px), 모든 헤드 · 트레일러 같음 |
| 몸체 폭 (거울 빼고) | 2.5625 칸 (41 px); 거울 포함 최대 3.31 |

## 헤드 (트럭 5종)

모델: `truck5_<brand>` (차대 = 몸체), `truck5_<brand>_cab` (캡 = 부품, 흔들림용). 도색: `truck5_<brand>_p_<paint>` +
`truck5_<brand>_p_<paint>_cab` (vehicle_paints, 13색 전부: 브랜드 색은 자체 램프라 빠지는 색 없음).

| id | 길이 · 폭 · 높이 (칸) | 모델 z 범위 (px) | 앞바퀴 [±x, y, 앞] | 뒤 2축 앞 | 뒤축 가운데 (rear-axle) | 오륜 [0, 1.1875, 앞] | 오륜 - 뒤축 가운데 (fifth-wheel 의 앞) | 좌석 높이 | 캡 z 범위 · 바닥 y (px) |
|---|---|---|---|---|---|---|---|---|---|
| truck5_hangang | 5.63 · 2.56 · 3.44 | -48 .. 42 | ±1.09375, 0.5, **1.9375** | -0.625, -1.875 | -1.25 | -1.0625 | 0.1875 | 1.8125 | -46 .. -17 · 9 |
| truck5_baekdu | 6.06 · 2.56 · 4.44 (작업등 포함) | -51 .. 46 | ±1.09375, 0.5, **1.875** | -0.875, -2.125 | -1.5 | -1.3125 | 0.1875 | 2.0625 | -46 .. -10 · 10 |
| truck5_eunha | 5.94 · 2.56 · 4.50 (공기 날개 포함) | -48 .. 47 | ±1.09375, 0.5, **1.875** | -0.9375, -2.1875 | -1.5625 | -1.375 | 0.1875 | 1.9375 | -46 .. -8 · 9 (옆 날개 -2 까지) |
| truck5_taeyang | 6.50 · 2.56 · 4.31 (배기통 포함) | -57 .. 47 | ±1.09375, 0.5, **2.5625** | -0.9375, -2.1875 | -1.5625 | -1.5 | 0.0625 | 1.875 | -55 .. -4 · 16 (보닛 포함; 배기통 0.5 까지) |
| truck5_baram | 5.94 · 2.56 · 3.28 | -49 .. 46 | ±1.09375, 0.5, **1.9375** | -0.875, -2.125 | -1.5 | -1.3125 | 0.1875 | 1.625 | -46 .. -12 · 8 |

- 앞바퀴 2개는 steer: true, 뒤 4개 (2축 × 좌우) 는 구동축. 오륜 킹핀 구멍 = 위 표의 [0, 1.1875, 앞].
- `size` 제안 (길이, 폭, 높이): hangang [5.6, 2.6, 3.5] · baekdu [6.1, 2.6, 4.0] · eunha [6.0, 2.6, 4.0] · taeyang [6.5, 2.6, 3.6] · baram [6.0, 2.6, 3.0].
  모델 원점은 땅 가운데지만 앞·뒤 끝이 대칭이 아님 (위 z 범위): 발자국 가운데 = (z0+z1)/2.
- 캡 흔들림 피벗 제안: 캡 바닥 뒤쪽 [0, 캡 바닥 y/16, -cb/16] (예: hangang [0, 0.5625, 1.0625]) — 앞으로 숙이고 뒤로 젖힘.
- 운전석 (-x): x = -0.53 (8.5 px), 좌석 높이 위 표.

## 트레일러 (8종, 한 틀)

모두 길이 11칸 (z -88 .. 88 px; 뒤 범퍼 88.5), 폭 2.56 (보호대 · 자물쇠판 포함 최대 2.63).

| 공통 틀 | 값 (yml 칸, 트레일러 원점 기준) |
|---|---|
| 킹핀 | **[0, 1.1875, 4.5]** (z = -72 px; 핀 끝은 아래로 2 px) |
| 3축 (앞) | **-1.875, -3.0, -4.125** (z 30, 48, 66 px); 바퀴 [±0.90625, 0.5, 축] × 6 |
| 축 가운데 → 킹핀 (tongue) | **7.5** |
| overhang [앞, 뒤] (원점에서) | **[5.5, 5.5]** |
| 받침 다리 | [±0.875, 0, 2.5] (z -40 px), 발판 바닥 y 0 → 떼어 놓아도 수평 |
| 바닥(데크) 윗면 | 1.375 (22 px) |
| step-height 제안 | 0.5 |

| id | 높이 (칸) | 부품 (모델) · 움직임 | 경광등 (`truck5_beacon`, 붙는 점 [오른쪽, 위, 앞]) |
|---|---|---|---|
| truck5_box_cargo_flat | 3.0 | `truck5_box_cargo_flat_tarp` 방수포 (펄럭임: 피벗 제안 앞끝 [0, 1.375, 5.3], x 축) | – |
| truck5_box_cargo_container | 4.06 | – (스켈레탈 틀, 컨테이너 램프 `t5_box`) | – |
| truck5_box_cold_box | 4.0 | – (앞 냉동기: 김 파티클 자리 [0, 2.9, 5.5] 앞면) | – |
| truck5_box_cold_wing | 4.06 | `..._wing_l`, `..._wing_r` 날개: 경첩 = 지붕 능선 **x 0, y 4.0 (64 px)** 의 z 축. 열림 = wing_r 은 z 축 +각, wing_l 은 -각 (미리보기 67.5°) | – |
| truck5_box_vault_armor | 3.94 | 경광등 1 | [0, 3.9375, 4.6875] |
| truck5_box_vault_cash | 3.75 | 경광등 2 | [-0.8125, 3.75, 3.25], [0.8125, 3.75, 3.25] |
| truck5_box_tank_round | 3.91 | `..._tank` 탱크 (출렁임 기울기 피벗 [0, 2.5625, 0.0625], x 축) | – |
| truck5_box_tank_iso | 4.0 | `..._tank` 탱크 (피벗 [0, 2.625, 0.0625], x 축) | – |

`truck5_beacon`: 크기 그대로, 밑면 가운데 = 모델 (8,8,8), y 축으로 돎 (앞쪽 면에 밝은 반사판 줄).

## 디스플레이 엔티티 수 (예산 그대로, 새 한도 없음)

| 단위 | 엔티티 |
|---|---|
| 헤드 | 몸체 1 + 캡 1 + 바퀴 6 = **8** |
| cargo_flat | 몸체 1 + 방수포 1 + 바퀴 6 = **8** |
| cargo_container · cold_box | 1 + 6 = **7** |
| cold_wing | 1 + 날개 2 + 6 = **9** |
| vault_armor | 1 + 경광등 1 + 6 = **8** |
| vault_cash | 1 + 경광등 2 + 6 = **9** |
| tank_round · tank_iso | 1 + 탱크 1 + 6 = **8** |
| 헤드 + 트레일러 최대 | **17** |

## 면 수 (팩 FaceReducer 뒤, `truck5_assets.py` 와 같은 모델 · 2026-12-01 디테일 보강 후)

| 모델 | 면 | 예산 |
|---|---|---|
| 헤드 몸체 (차대) hangang · baekdu · eunha · taeyang · baram | 314 · 338 · 322 · 435 · 319 | VEHICLE 600 |
| 캡 (semi.cab) hangang · baekdu · eunha · taeyang · baram | 179 · 209 · 201 · 162 · 158 | VEHICLE_PART 240 |
| 몸체 + 캡 | 493 · 547 · 523 · 597 · 477 | 600 |
| 트레일러 몸체 cargo_flat · container · cold_box · cold_wing · vault_armor · vault_cash · tank_round · tank_iso | 314 · 358 · 274 · 299 · 373 · 300 · 239 · 388 | VEHICLE_TRAILER 400 |
| 부품 tarp · wing_l/r · tank_round_tank · tank_iso_tank · truck5_beacon | 33 · 15 · 81 · 55 · 17 | VEHICLE_PART 240 |
| wheel_truck5 · wheel_truck5_dual | 36 · 36 | VEHICLE_WHEEL 80 |

빛나는 모델 (PackPipelineTest GLOWING): 다섯 캡 (LED 주간등 · 지붕 표시등), 트레일러 8종 (옆 표시등), truck5_beacon.
태양의 보닛 · 그릴 · 펜더 · 전조등과 모든 헤드의 발판은 차대(몸체) 에 있음 (캡과 같이 흔들리지 않음). 위치 · 크기 · 피벗 수치는 그대로.

## 아이콘 (textures/<id>.png)

| 아이템 (기획) | 아이콘 |
|---|---|
| stsv:truck5_hangang / _baekdu / _eunha / _taeyang / _baram | `truck5_hangang_icon` … `truck5_baram_icon` |
| cargo_kit_cargo_flat · cargo_kit_cargo_container · cargo_kit_cold_box · cargo_kit_cold_wing · cargo_kit_vault_armor · cargo_kit_vault_cash · cargo_kit_tank_round · cargo_kit_tank_iso | `cargo_kit_<종류>_icon` (예 `cargo_kit_cold_box_icon`) |
