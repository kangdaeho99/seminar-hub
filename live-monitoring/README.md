# 세미나 시청 신호 수집과 Netty 수신 부하 측정

Java 21 가상 클라이언트가 시청자마다 TCP 연결 하나를 유지하며 Netty 서버에 시청 신호를 보냅니다. 모바일 서버는 별도 TCP 연결 하나로 전체 현황을 받아 세미나별 시청자 수를 HTTP와 SSE로 제공합니다. 모든 서버는 기본적으로 로컬에서 실행하며 DB와 로그인은 사용하지 않습니다.

## 서버 구조

```text
[client] 가상 시청자 1 … N
    │  TCP  [본문 길이 4바이트][MonitoringMessage]
    ▼
[netty-server] 127.0.0.1:8080
    │  Boss가 연결 수락 → Worker가 소켓 읽기
    ▼
LengthFieldBasedFrameDecoder → InboundMetrics       ① frame   수신 건수
    │
    ▼
ProtobufDecoder → MonitoringRequestHandler         ② decode  유효한 신호 수
    │
    ▼
ViewerRegistry.report(seminarId, memberId, 시각)   ③ track   상태 갱신 건수
    │
    └─ 매초 만료 처리 → TCP 구독자가 있을 때만 전체 현황 전송
```

[공유 규격](protocol/src/main/proto/monitoring.proto)은 `protocol` 모듈에서 Java 클래스로 생성합니다. [클라이언트](client/src/main/java/com/seminarhub/monitoring/client/ViewerClient.java)와 [서버](netty-server/src/main/java/com/seminarhub/monitoring/MonitoringApplication.java)가 같은 클래스를 사용합니다. [채널 초기화 코드](netty-server/src/main/java/com/seminarhub/monitoring/tcp/MonitoringChannelInitializer.java)에서 모드별 처리 단계를 확인할 수 있습니다.

## 모바일 서버에서 시청 현황 확인

```mermaid
sequenceDiagram
    participant App as 세미나 시청자 앱
    participant Mobile as 모바일 서버 (HTTP 8081)
    participant Netty as 모니터링 서버 (TCP 8080)
    Mobile->>Netty: SubscribeActiveViewers (연결당 한 번)
    App->>Netty: ViewerSignal (시청자별 기본 1초 간격)
    Netty-->>Mobile: ViewerSnapshot (매초 전체 현황)
    App->>Mobile: GET /api/seminars/1/viewers
    Mobile-->>App: 세미나 1의 시청자 수
    App->>Mobile: GET /api/seminars/1/events
    Mobile-->>App: SSE viewers (최초 상태와 이후 변경 사항)
```

이 예제에서 앱의 신호 전송은 `client`가 담당하고 조회와 SSE 수신은 `curl.exe`로 확인합니다.

저장소 루트에서 PowerShell 터미널을 나눠 실행합니다. 두 서버는 Ctrl+C로 종료합니다.

1. 모니터링 서버를 기본 모드인 `track`으로 시작합니다. `frame`과 `decode`는 구독을 지원하지 않습니다.

   ```powershell
   .\gradlew.bat :live-monitoring:netty-server:run
   ```

2. [모바일 서버](mobile/src/main/java/com/seminarhub/monitoring/mobile/MobileApplication.java)를 시작합니다.

   ```powershell
   .\gradlew.bat :live-monitoring:mobile:bootRun
   ```

3. 세미나 1의 SSE 스트림을 열어 둡니다.

   ```powershell
   curl.exe -N http://127.0.0.1:8081/api/seminars/1/events
   ```

4. 가상 시청자 100명이 1초 간격으로 10초간 보고하게 한 뒤, 같은 세미나의 현재 상태를 조회합니다.

   ```powershell
   .\gradlew.bat :live-monitoring:client:run --args="100 1000 10 8080"
   curl.exe http://127.0.0.1:8081/api/seminars/1/viewers
   ```

두 엔드포인트의 `seminarId`에는 양수를 사용합니다. 시청자가 100명일 때 SSE 예시는 다음과 같습니다. 조회 API는 `data`의 JSON을 그대로 반환합니다.

```text
event:viewers
data:{"seminarId":1,"available":true,"viewerCount":100}
```

- 처음 연결하면 현재 상태를 전송합니다. 이후 해당 세미나의 인원이나 연결 상태가 변할 때만 `viewers` 이벤트를 보냅니다. 같은 회원의 반복 보고는 인원수에 중복 반영되지 않습니다.
- 전체 현황에서 세미나가 사라지면 0명으로 갱신합니다. 서버는 마지막 신호를 받은 지 30초가 지난 회원을 매초 정리합니다.
- 첫 전체 현황을 받기 전이거나 TCP 연결이 끊기면 조회는 HTTP 503을 반환합니다. SSE는 연결을 유지하고 `available: false`, `viewerCount: null`을 알립니다. [TCP 구독자](mobile/src/main/java/com/seminarhub/monitoring/mobile/MonitoringSubscriber.java)는 10초간 완성된 프레임이 오지 않으면 연결을 닫고 1초 후 다시 연결해 구독합니다.
- [SSE 전송부](mobile/src/main/java/com/seminarhub/monitoring/mobile/ViewerStream.java)는 15초간 변경이 없으면 `:heartbeat` 주석을 보냅니다. 구독별로 가상 스레드 하나를 사용하며, 전송 대기열이 32건을 넘거나 30분이 지나면 스트림을 종료합니다. 첫 이벤트에서 재접속 간격 3초를 안내합니다.
- 포트는 [application.yml](mobile/src/main/resources/application.yml)의 `server.port`와 `monitoring.tcp.port`에서 설정합니다. 예를 들어 Netty를 9100에서 실행했다면 모바일 서버 실행 명령에 `--args="--monitoring.tcp.port=9100"`을 추가합니다.

## Netty 수신 부하만 측정하기

저장소 루트에서 PowerShell 터미널 두 개를 엽니다. `settlement-api`와 `batch`도 8080을 쓰므로 같은 주소에서 동시에 실행할 때는 포트를 분리합니다.

**터미널 1**에서 수신만 측정하는 서버를 실행합니다.

```powershell
.\gradlew.bat :live-monitoring:netty-server:run --args="8080 frame"
```

| 서버 모드 | 처리하는 단계 | 측정 범위 |
| --- | --- | --- |
| `frame` | ① | 길이 검사 후 완성된 프레임을 세고 버립니다. 본문의 유효성은 검사하지 않습니다. |
| `decode` | ① + ② | Protobuf를 해석하고 두 ID가 모두 양수인지 검사합니다. |
| `track` (기본) | ① + ② + ③ | 마지막 수신 시각을 저장하고 30초간 새 신호가 없는 회원을 매초 정리합니다. TCP 구독도 지원합니다. |

**터미널 2**에서 서버가 준비되면 클라이언트를 실행합니다.

```powershell
.\gradlew.bat :live-monitoring:client:run --args="1000 100 6 8080"
```

인수 순서는 시청자 수, 전송 간격(ms), 실행 시간(초), 포트입니다. 포트를 생략하면 8080을 사용하고 인수를 전부 생략하면 `100 1000 10 8080`으로 실행합니다. 예시에서는 1,000명이 100ms마다 6초간 전송하므로 목표는 초당 10,000건, 총 60,000건입니다.

클라이언트는 모든 연결을 연 뒤 첫 전송 시각을 한 주기 안에 분산합니다. 전송이 밀리면 놓친 주기를 건너뜁니다. `sent`는 클라이언트에서 소켓 쓰기에 성공한 실제 건수입니다. 시청 신호마다 응답을 보내지는 않습니다.

## 결과 읽기

서버는 약 1초마다 현재 연결 수, 직전 구간의 초당 수신량, 시작 이후의 누적 건수를 출력합니다.

```text
connections=1000 frames/s=9997.1 frames=32761 signals=32761 updates=32761 errors=0
```

- `frames`는 헤더를 제거한 뒤 완성된 프레임 수입니다. TCP 구독 요청도 여기에 포함됩니다.
- `signals`는 ID 검증을 통과한 시청 신호 수입니다. `updates`는 저장소 갱신 횟수로, 같은 회원의 반복 보고도 셉니다.
- `errors`는 입력이나 수신 처리 오류로 연결을 닫은 횟수입니다.
- 모드마다 Ctrl+C로 서버를 종료하고 다시 시작합니다. 구독자 없이 같은 클라이언트 설정으로 실행하고 연결이 모두 닫힌 후 `sent`와 `frames`를 비교합니다. 서버를 계속 실행했다면 테스트 전후의 누적값 차이를 사용합니다.

### 로컬 실행 예시

2026-12-20에 Windows와 Java 21 환경에서 위 설정으로 각 모드를 한 번씩 실행했습니다. 서버와 클라이언트는 같은 PC의 별도 JVM에서 실행했고 구독자는 없었습니다.

| 모드 | 클라이언트 전송 | 수신 프레임 | 정상 신호 | 상태 갱신 | 오류 |
| --- | ---: | ---: | ---: | ---: | ---: |
| `frame` | 60,000 | 60,000 | 0 | 0 | 0 |
| `decode` | 60,000 | 60,000 | 60,000 | 0 | 0 |
| `track` | 60,000 | 60,000 | 60,000 | 60,000 | 0 |

이 결과는 지정한 부하에서 최종 건수가 일치하는지 확인한 것입니다. 최대 처리량과 장시간 안정성은 별도로 측정해야 합니다.

## TCP 메시지 규격

각 메시지는 본문 바이트 수를 나타내는 빅엔디언 4바이트와 Protobuf `MonitoringMessage` 본문으로 구성됩니다. 길이에는 헤더가 포함되지 않습니다. 기존 JSON 클라이언트는 새 규격으로 바꿔야 합니다.

| 용도 | Protobuf 필드 | 내용 |
| --- | --- | --- |
| 시청 보고 | `signal` | `ViewerSignal`의 `seminar_id`와 `member_id`를 양수로 전송합니다. 부하 클라이언트는 세미나 1과 회원 1부터 N까지를 사용합니다. |
| 구독 요청 | `subscribe` | `track`에서 빈 `SubscribeActiveViewers`를 한 번 보내고 연결을 유지합니다. |
| 전체 현황 | `snapshot` | `ViewerSnapshot`에 세미나별 회원 ID와 마지막 서버 수신 시각을 담습니다. 첫 응답은 다음 발행 시점에 옵니다. |

서버 요청 본문은 1~16,384바이트입니다. 길이가 범위를 벗어나거나 해석 단계에서 잘못된 요청이 확인되면 해당 연결만 닫습니다. 전체 현황 응답은 16,384바이트를 넘을 수 있으므로 구독자는 응답 헤더에 표시된 길이만큼 읽습니다. 쓰기 버퍼가 가득 찬 구독자는 해당 회차를 건너뜁니다. 상태는 메모리에만 보관합니다.

## 빌드와 테스트

```powershell
.\gradlew.bat -p live-monitoring build
```

실제 TCP 소켓으로 분할 수신, 연속 프레임, 잘못된 입력과 구독 응답, 모드별 처리 건수, 가상 시청자별 연결 유지를 검사합니다. 모바일 테스트는 실제 Tomcat과 Netty에서 HTTP 조회와 SSE, 세미나별 분리, 연결 단절 및 재구독을 확인합니다.
