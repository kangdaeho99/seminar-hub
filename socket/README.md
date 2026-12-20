# Socket 실습

Spring, Lombok, 외부 라이브러리 없이 JDK 21만 사용하는 순수 Java 모듈입니다.
`SocketHttpClient.main()`에서 TCP 소켓을 열고 HTTP 요청을 직접 작성한 뒤 응답을 콘솔에 출력합니다.

## 실행

먼저 HTTP 서버를 실행하세요. 기본 접속 대상은 `127.0.0.1:8080`이고 요청 경로는 `/index.jsp`입니다.
이 모듈은 클라이언트만 제공하며, JSP 파일이나 JSP 실행 서버는 포함하지 않습니다.
대상 서버에 해당 경로가 없으면 `404` 응답도 그대로 출력합니다.

프로젝트 루트의 PowerShell에서:

```powershell
.\gradlew.bat :socket:run
```

호스트, 포트, 경로를 변경할 수도 있습니다.

```powershell
.\gradlew.bat :socket:run --args="127.0.0.1 8080 /"
```

IDE에서는 `com.seminarhub.socket.SocketHttpClient`의 `main()`을 실행하세요.

## 코드에서 확인할 내용

- 소켓의 포트는 문자열 `"8080"`이 아닌 정수 `8080`을 사용합니다.
- HTTP 요청의 각 줄은 `\r\n`으로 구분하고, 마지막 빈 줄을 보낸 뒤 `flush()`합니다.
- `Connection: close`를 요청하고 서버가 연결을 닫아 `read()`가 `-1`을 반환할 때까지 읽습니다.
- `ready()`로 데이터 준비 여부를 확인하고, 외부 반복문에서 `Thread.sleep(50)`으로 대기하는 원본 흐름을 유지합니다.
- 데이터가 준비되면 내부 반복문에서 EOF까지 읽으며, EOF 값은 응답 문자열에 추가하지 않습니다.
- `StrongBuffer` 오타를 `StringBuffer`로 수정합니다.
- `main()`은 `IOException`과 `InterruptedException`을 선언합니다.
- 연결 및 읽기 타임아웃은 각각 5초이고, `try-with-resources`로 소켓과 스트림을 닫습니다.

텍스트 응답은 UTF-8로 읽습니다. HTTP 상태 줄과 헤더까지 출력하는 학습용 예제로,
HTTPS, 바이너리 응답, 압축 해제, chunked 본문 디코딩은 구현하지 않습니다.
읽기 타임아웃은 전체 실행 시간이 아니라 개별 읽기의 대기 시간에 적용됩니다.
`ready()`가 계속 `false`이면 `read()`를 호출하지 않으므로 읽기 타임아웃 없이 대기 루프가 지속될 수 있습니다.
