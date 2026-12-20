package com.seminarhub.socket;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** JDK Socket으로 HTTP 요청과 응답을 직접 주고받는 실습 예제. */
public class SocketHttpClient {

    public static void main(String[] args) throws IOException, InterruptedException {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
        String path = args.length > 2 ? args[2] : "/index.jsp";
        int timeoutMillis = 5_000;

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);

            try (PrintWriter out = new PrintWriter(socket.getOutputStream(), false,
                    StandardCharsets.UTF_8);
                 BufferedReader in = new BufferedReader(new InputStreamReader(
                         socket.getInputStream(), StandardCharsets.UTF_8))) {

                // HTTP 헤더는 CRLF로 구분하고, 빈 줄로 헤더의 끝을 알린다.
                out.print("GET " + path + " HTTP/1.1\r\n");
                out.print("Host: " + host + ":" + port + "\r\n");
                out.print("Connection: close\r\n");
                out.print("\r\n");
                out.flush();
                if (out.checkError()) {
                    throw new IOException("HTTP 요청 전송에 실패했습니다.");
                }

                // 읽을 데이터가 준비될 때까지 ready()/sleep()으로 기다린다.
                boolean loop = true;
                StringBuffer response = new StringBuffer(8096);
                while (loop) {
                    if (in.ready()) {
                        int value;
                        // EOF(-1)는 응답에 추가하지 않는다.
                        while ((value = in.read()) != -1) {
                            response.append((char) value);
                        }
                        loop = false;
                    }
                    Thread.sleep(50);
                }

                // 상태 줄, 응답 헤더, 본문을 함께 출력한다.
                System.out.print(response);
            }
        }
    }
}
