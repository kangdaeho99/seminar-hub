# 세미나 실시간 시청 현황

Netty 클라이언트가 시청자마다 TCP 연결 하나를 유지하며 모니터링 서버에 시청 신호를 보냅니다. 모바일 서버는 하나의 TCP 연결로 전체 현황을 구독하고, 세미나별 시청자 수를 HTTP와 SSE로 제공합니다.

## Netty 서버의 처리 흐름

```text
NettyServerApplication.main()          127.0.0.1:8080에서 TCP 연결 수락
    ↓
ChannelInitializer.initChannel()       길이 헤더와 Protobuf 코덱, 수신 핸들러 등록
    ↓
tcp/ViewerSignalHandler                시청 신호 기록 또는 구독 채널 등록
    ↓
model/ViewerSignalStore                세미나와 회원별 마지막 수신 시각 보관
```

[Netty 서버](netty-server/src/main/java/com/seminarhub/monitoring/NettyServerApplication.java)와 [모바일 서버](mobile/src/main/java/com/seminarhub/monitoring/mobile/MonitoringSubscriber.java)는 각각 파이프라인을 구성합니다. 두 서버 모두 4바이트 빅엔디언 헤더에 [Protobuf 본문](protocol/src/main/proto/monitoring.proto)의 길이를 기록합니다. Netty 서버는 요청 본문을 최대 64 KiB까지 받습니다. 헤더를 포함한 최대 프레임 크기는 65,540바이트입니다. 모바일 서버는 최대 16 MiB의 목록을 받습니다.

Netty 서버는 I/O 이벤트 루프 12개 중 하나에서 시청 신호 기록과 스냅샷 생성을 순서대로 처리합니다. 모바일 서버는 I/O 이벤트 루프 6개 중 하나에서 구독 연결을 처리합니다.

- 클라이언트는 `ViewerSignal`에 `seminar_id`와 `member_id`를 담아 보냅니다. 같은 회원이 같은 세미나에서 신호를 다시 보내면 마지막 수신 시각만 갱신합니다.
- 모바일 서버는 연결 직후 `Subscribe`를 한 번 보냅니다.
- Netty 서버는 매초 10초 이상 신호가 없는 시청자를 제거하고, 모든 세미나의 현황을 `ViewerSignalList` 한 건으로 구독 채널에 보냅니다. 각 세미나는 `SeminarViewers` 한 건에 `seminar_id`와 해당 세미나의 `member_ids` 목록을 담습니다.
- 모바일 서버는 각 세미나의 `member_ids` 개수를 시청자 수로 사용합니다. 목록에서 빠진 세미나의 시청자 수는 0명입니다.

## 로컬 실행

저장소 루트에서 각 단계를 별도 PowerShell 터미널로 실행합니다. 서버는 Ctrl+C로 종료합니다.

**1. Netty 서버 시작**

```powershell
.\gradlew.bat :live-monitoring:netty-server:run
```

**2. 모바일 서버 시작** (`127.0.0.1:8081`)

```powershell
.\gradlew.bat :live-monitoring:mobile:bootRun
```

**3. 세미나 1의 SSE 스트림 열기**

```powershell
curl.exe -N http://127.0.0.1:8081/api/seminars/1/events
```

**4. 시청 신호 전송**

```powershell
.\gradlew.bat :live-monitoring:client:run
```

[ViewerClient](client/src/main/java/com/seminarhub/monitoring/client/ViewerClient.java)는 가상 시청자 10,000명을 위해 `127.0.0.1:8080`에 시청자당 TCP 연결을 하나씩 엽니다. 모든 연결이 완료되면 Ctrl+C로 종료할 때까지 100ms마다 각 연결에 시청 신호를 하나씩 보냅니다. 목표 전송량은 초당 100,000건입니다.

**5. 다른 터미널에서 현재 인원 조회**

```powershell
curl.exe http://127.0.0.1:8081/api/seminars/1/viewers
```

SSE는 연결 직후와 인원 또는 연결 상태가 바뀔 때 `viewers` 이벤트를 보냅니다. 조회 API는 같은 내용을 JSON으로 반환합니다.

```text
event:viewers
data:{"seminarId":1,"available":true,"viewerCount":10000}
```

시청 신호가 모두 만료되면 인원은 0명이 됩니다. 첫 현황을 받기 전이나 TCP 연결이 끊긴 동안 조회 API는 HTTP 503을 반환하고 SSE는 `available: false`, `viewerCount: null`을 알립니다. 모바일 서버는 연결이 복구되면 자동으로 다시 구독합니다.

Netty 서버는 `127.0.0.1:8080`에서만 연결을 받습니다. 테스트 전에 로컬 서버를 종료해 8080 포트를 비워 주세요. 세 모듈을 함께 테스트하면 Gradle이 클라이언트, Netty 서버, 모바일 순으로 테스트를 실행합니다.
