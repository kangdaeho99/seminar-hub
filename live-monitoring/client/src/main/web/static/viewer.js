const form = document.querySelector("#subscription");
const input = document.querySelector("#seminarId");
const statusLabel = document.querySelector("#status");
const action = document.querySelector("#action");
const disconnect = document.querySelector("#disconnect");
const log = document.querySelector("#log");
const received = document.querySelector("#received");
let source;
let count = 0;

document.querySelector("#host").textContent = location.host;
input.value = new URLSearchParams(location.search).get("seminarId") ?? "1";

function record(kind, label, text) {
    const entry = document.createElement("div");
    entry.className = "entry " + kind;
    const time = document.createElement("time");
    const now = new Date();
    time.textContent = now.toTimeString().slice(0, 8) + "." + String(now.getMilliseconds()).padStart(3, "0");
    const title = document.createElement("strong");
    title.textContent = label;
    const message = document.createElement("span");
    message.textContent = text;
    entry.append(time, title, message);
    log.append(entry);
    if (log.childElementCount > 100) log.firstElementChild.remove();
    log.scrollTop = log.scrollHeight;
}

function updateStatus(state, text) {
    statusLabel.dataset.state = state;
    statusLabel.textContent = text;
    disconnect.disabled = !source;
    action.textContent = source ? "다시 구독" : "구독하기";
}

function receive(event) {
    received.textContent = "수신 " + (++count) + "건";
    record("data", "수신", "id: " + event.lastEventId + "\nevent: " + event.type + "\ndata: " + event.data);
}

function subscribe() {
    if (!form.reportValidity()) return;
    const id = input.value;
    if (BigInt(id) > 9223372036854775807n) {
        input.setCustomValidity("세미나 ID가 너무 큽니다.");
        input.reportValidity();
        return;
    }

    source?.close();
    const url = "/api/seminars/" + id + "/events";
    history.replaceState(null, "", "?seminarId=" + id);
    source = new EventSource(url);
    updateStatus("pending", "연결 중");
    record("request", "요청", "GET " + url);
    source.onopen = function () {
        updateStatus("open", "연결됨");
        record("open", "연결", "text/event-stream");
    };
    source.addEventListener("connected", receive);
    source.onmessage = receive;
    source.onerror = function () {
        if (source.readyState === EventSource.CONNECTING) {
            updateStatus("pending", "재연결 중");
            record("error", "재시도", "연결이 끊겨 다시 연결합니다.");
        } else {
            source = null;
            updateStatus("error", "연결 실패");
            record("error", "오류", "구독 요청에 실패했습니다. 세미나 ID와 서버 상태를 확인하세요.");
        }
    };
}

form.onsubmit = function (event) {
    event.preventDefault();
    subscribe();
};
input.oninput = function () {
    input.setCustomValidity("");
    action.textContent = "구독하기";
};
disconnect.onclick = function () {
    source.close();
    source = null;
    updateStatus("closed", "연결 종료");
    record("closed", "종료", "브라우저에서 구독을 종료했습니다.");
};
document.querySelector("#clear").onclick = function () {
    log.replaceChildren();
    count = 0;
    received.textContent = "수신 0건";
};
window.onpagehide = function () { source?.close(); };
window.onpageshow = subscribe;
