# TetherFree — 테더링 해방기

통신사 게이트웨이를 속이는 테더링 무제한 해방기.

폰의 테더링(APN 타입의 `dun`)이 통신사 게이트웨이(PGW/UPF)에서 잡혀서
공유데이터 통이 비면 핫스팟 자체가 막힙니다. TetherFree는 통 상태를 읽어
`dun`을 자동으로 넣었다 뺐다 전환합니다.

- 공유데이터 통에 데이터 남음 → `dun` ON (핫스팟 = DUN 베어러, 풀속도)
- 공유데이터 통 0 → `dun` OFF (핫스팟 = 본체 베어러, 속도제한이지만 살아남)

## DunUnlocker와의 차이

| | DunUnlocker | TetherFree |
|---|---|---|
| APN 타입 | `dun`만 추가 | `dun` 넣었다 빼기 (양방향) |
| 통신사 | 프리셋 선택 | 자동 감지 (SKT/KT/LG U+) |
| 통 상태 | 모름 | 공유데이터/본체 통 읽어서 자동 전환 |
| SKT | TTL 트릭 없음 | TTL 64→63 트릭 지원 (v2) |

## 구성

- Shizuku로 루트 없이 시스템 APN(`carrier_apns`) 직접 편집
- 통신사 자동 감지: operator numeric (SKT 450-05, KT 450-08, LG U+ 450-06)
- v1: 수동 `dun` 토글 + 통신사 감지
- v2: 통 상태 자동 감지 + 자동 전환, SKT TTL 트릭
- v3: Tailscale exit node 연동 (핫스팟 클라이언트가 폰 본체 통으로 우회)

## 빌드

```sh
./gradlew :app:assembleDebug
```

## 라이선스

MIT
