# TetherFree — 테더링 해방기

통신사 게이트웨이를 속이는 테더링 무제한 해방기.

폰의 테더링(APN 타입의 `dun`)이 통신사 게이트웨이(PGW/UPF)에서 잡혀서
공유데이터가 다 쓰이면 핫스팟 자체가 막힙니다. TetherFree는 남은 데이터를 읽어
`dun`을 자동으로 넣었다 뺐다 전환합니다.

## 다운로드 / 설치

1. [Releases](https://github.com/JungHoonGhae/tetherfree/releases)에서 `app-debug.apk` 다운로드
2. 폰에 APK 설치 (알 수 없는 출처 허용)
3. [Shizuku](https://github.com/RikkaApps/Shizuku/releases) 설치 → 무선 디버깅에서 페어링 코드 입력 → Shizuku 시작
4. TetherFree 열기 → **"Shizuku 연결 + APN 새로고침"** 누르기
5. APN 목록에서 `dun` 스위치 켜기/끄기
   - 공유데이터 남아있을 때 → **ON** (핫스팟 = DUN 베어러, 풀속도)
   - 공유데이터 다 쓰였을 때 → **OFF** (핫스팟 = 본체 데이터로, 속도제한이지만 살아남)
6. 변경 후 핫스팟을 껐다 켜거나 폰을 재부팅

- 공유데이터 통에 데이터 남음 → `dun` ON (핫스팟 = DUN 베어러, 풀속도)
- 공유데이터 통 0 → `dun` OFF (핫스팟 = 본체 베어러, 속도제한이지만 살아남)

## DunUnlocker와의 차이

| | DunUnlocker | TetherFree |
|---|---|---|
| APN 타입 | `dun`만 추가 | `dun` 넣었다 빼기 (양방향) |
| 통신사 | 프리셋 선택 | 자동 감지 (SKT/KT/LG U+) |
| 남은 데이터 | 모름 | 공유데이터/본체 데이터 읽어서 자동 전환 |
| SKT | TTL 트릭 없음 | TTL 64→63 트릭 지원 (v2) |

## 구성

- Shizuku로 루트 없이 시스템 APN(`Telephony.Carriers`) 직접 편집
- 통신사 자동 감지: operator numeric (SKT 450-05, KT 450-08, LG U+ 450-06)
- v1: 수동 `dun` 토글 + 통신사 감지
- v2: 남은 데이터 자동 감지 + 자동 전환, SKT TTL 트릭
- v3: Tailscale exit node 연동 (핫스팟 클라이언트가 폰 본체 통으로 우회)

## 빌드

```sh
./gradlew :app:assembleDebug
```

## 라이선스

MIT
