import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.environ["ADB"]
SERIAL = os.environ.get("ANDROID_SERIAL", "941a4943")
DUMP_PATH = "/sdcard/securemessenger-ui.xml"


def adb(*args):
    return subprocess.run(
        [ADB, "-s", SERIAL, *args],
        check=True,
        encoding="utf-8",
        errors="replace",
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    ).stdout


def hierarchy():
    for _ in range(6):
        try:
            xml = adb("shell", f"uiautomator dump {DUMP_PATH} >/dev/null && cat {DUMP_PATH}")
            root = ET.fromstring(xml)
        except (ET.ParseError, subprocess.CalledProcessError):
            time.sleep(0.5)
            continue
        all_nodes = list(root.iter("node"))
        autofill = next((node for node in all_nodes if node.get("resource-id") == "android:id/autofill_save_no"), None)
        if autofill is None:
            return root
        tap_node(autofill)
        time.sleep(0.5)
    raise RuntimeError("UI hierarchy is temporarily unavailable")


def nodes():
    return list(hierarchy().iter("node"))


def bounds(node):
    match = re.fullmatch(r"\[(\d+),(\d+)]\[(\d+),(\d+)]", node.get("bounds", ""))
    if not match:
        raise RuntimeError("Invalid node bounds")
    left, top, right, bottom = map(int, match.groups())
    return (left + right) // 2, (top + bottom) // 2


def tap_node(node):
    x, y = bounds(node)
    adb("shell", "input", "tap", str(x), str(y))


def find(text, contains=False, desc=False, last=False):
    matches = []
    for node in nodes():
        value = node.get("content-desc" if desc else "text", "")
        if (contains and text in value) or (not contains and value == text):
            matches.append(node)
    return matches[-1] if last and matches else (matches[0] if matches else None)


def tap(text, contains=False, desc=False, last=False):
    node = find(text, contains=contains, desc=desc, last=last)
    if node is None:
        raise RuntimeError(f"UI element not found: {text}")
    tap_node(node)


def wait_text(text, timeout=30, desc=False, last=False):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if find(text, desc=desc, last=last) is not None:
            return
        time.sleep(0.5)
    raise RuntimeError(f"Timed out waiting for: {text}")


def edit_field(label):
    root = hierarchy()
    all_nodes = list(root.iter("node"))
    labels = [node for node in all_nodes if node.get("text") == label]
    if labels:
        parent_map = {id(child): parent for parent in root.iter() for child in parent}
        field = labels[-1]
        while field is not None and field.get("class") != "android.widget.EditText":
            field = parent_map.get(id(field))
        if field is not None:
            return field
    fields = [node for node in all_nodes if node.get("class") == "android.widget.EditText"]
    if label == "Черновик сообщения" and fields and any(node.get("content-desc") == "Отправить" for node in all_nodes):
        return fields[-1]
    if label == "Поиск по @username" and len(fields) == 1:
        return fields[0]
    raise RuntimeError(f"Edit field not found: {label}")


def wait_composer(timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            edit_field("Черновик сообщения")
            return
        except RuntimeError:
            time.sleep(0.5)
    raise RuntimeError("Timed out waiting for message composer")


def draft_contains(message):
    field = edit_field("Черновик сообщения")
    return any(node.get("text") == message for node in field.iter("node"))


def wait_draft_clear(message, timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not draft_contains(message):
            return
        time.sleep(0.5)
    raise RuntimeError("Message draft was not cleared after sending")


def wait_any(texts, timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        current = nodes()
        for text in texts:
            if any(node.get("text") == text or node.get("content-desc") == text for node in current):
                return text
        time.sleep(0.5)
    raise RuntimeError(f"Timed out waiting for any of: {texts}")


def input_text(value):
    value = value.replace("%", "%25").replace(" ", "%s")
    adb("shell", "input", "text", value)


def input_field(label, value):
    tap_node(edit_field(label))
    adb("shell", "input keyevent KEYCODE_MOVE_HOME; " + "; ".join(["input keyevent KEYCODE_FORWARD_DEL"] * 100))
    input_text(value)
    time.sleep(0.5)


def hide_keyboard():
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(0.5)


def start(package):
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "cmd", "statusbar", "collapse")
    adb("shell", "am", "start", "-n", f"{package}/dev.securemessenger.MainActivity")


def wait_package(package, timeout=30):
    deadline = time.monotonic() + timeout
    while not any(node.get("package") == package for node in nodes()):
        if time.monotonic() >= deadline:
            raise RuntimeError(f"Timed out waiting for application: {package}")
        time.sleep(0.5)


def login(package, email, username, password):
    adb("shell", "am", "force-stop", package)
    start(package)
    wait_any(["Войти", "Чаты", "Черновик сообщения", "Отправить"], timeout=60)
    if find("Выйти") is not None:
        if find(f"@{username}") is not None:
            return
        tap("Выйти")
        wait_text("Войти")
    if find("Назад") is not None and find("Чаты") is None:
        tap("Назад")
        wait_text("Чаты")
    if find("Выйти") is not None:
        if find(f"@{username}") is not None:
            return
        tap("Выйти")
        wait_text("Войти")
    if find("Войти") is not None:
        input_field("Электронная почта", email)
        input_field("Пароль", password)
        hide_keyboard()
        tap("Войти")
    wait_any(["Чаты", "Черновик сообщения", "Отправить"], timeout=60)
    if find("Назад") is not None and find("Чаты") is None:
        tap("Назад")
        wait_text("Чаты")
    if find(f"@{username}") is None:
        raise RuntimeError(f"Logged in account does not match: {username}")


def check_server(package):
    start(package)
    wait_text("Войти", timeout=60)
    tap("Проверить доступность сервера")
    wait_text("Сервер доступен", timeout=60)


def start_recovery(package, email):
    start(package)
    wait_text("Войти", timeout=60)
    tap("Восстановить доступ")
    input_field("Электронная почта", email)
    hide_keyboard()
    tap("Продолжить")
    wait_text("Новый пароль", timeout=60)


def finish_recovery(code, new_password):
    input_field("Код из письма", code)
    input_field("Новый пароль", new_password)
    hide_keyboard()
    tap("Сменить пароль")
    wait_text("Войти", timeout=60)


def open_chat(package, peer):
    start(package)
    wait_package(package)
    if find("Назад") is not None and find("Чаты") is None:
        tap("Назад")
    wait_text("Чаты")
    input_field("Поиск по @username", peer)
    tap("Найти пользователя")
    hide_keyboard()
    wait_text(f"@{peer}", last=True)
    tap(f"@{peer}", last=True)
    wait_composer()


def send_message(message):
    input_field("Черновик сообщения", message)
    hide_keyboard()
    print("Draft is visible:", draft_contains(message), flush=True)
    send_node = find("Отправить", desc=True)
    if send_node is not None:
        print("Send icon enabled/clickable:", send_node.get("enabled"), send_node.get("clickable"), flush=True)
    tap("Отправить", desc=True)
    print("Send icon clicked", flush=True)
    try:
        wait_draft_clear(message)
        wait_text(message)
        wait_composer()
    except RuntimeError:
        for node in nodes():
            text = node.get("text", "")
            if text.startswith("SEND_") or "не удалось" in text.lower() or "недоступ" in text.lower() or "ключ изменился" in text.lower():
                print("UI error:", text, flush=True)
        raise


def safety_number():
    tap("Проверить safety number")
    wait_text("Проверка безопасности")
    wait_text("QR-код safety number", desc=True)
    if not any(len(re.sub(r"\D", "", node.get("text", ""))) == 60 for node in nodes()):
        raise RuntimeError("Safety number does not contain 60 digits")
    tap("Подтвердить совпадение")
    wait_composer()


def begin_call():
    tap("Видеозвонок", desc=True)
    try:
        result = wait_any(["Отмена", "Звонок не удался"], timeout=15)
    except RuntimeError:
        packages = sorted({node.get("package", "") for node in nodes()})
        raise RuntimeError(f"Call screen did not appear; foreground packages: {packages}")
    if result == "Звонок не удался":
        raise RuntimeError("WebRTC call initialization failed")


def accept_call(package, peer):
    dump = adb("shell", "dumpsys", "notification")
    if f"pkg={package}" in dump and "id=7004" in dump:
        if peer in dump:
            raise RuntimeError("Incoming call notification contains sender")
    start(package)
    wait_text("Входящий видеозвонок", timeout=45)
    tap("Принять")


def wait_call_active():
    wait_any(["Выключить микрофон", "Включить микрофон"], timeout=60)


def toggle_call_controls():
    tap("Выключить микрофон", desc=True)
    wait_text("Включить микрофон", desc=True)
    tap("Включить микрофон", desc=True)
    wait_text("Выключить микрофон", desc=True)
    tap("Выключить камеру", desc=True)
    wait_text("Включить камеру", desc=True)
    tap("Включить камеру", desc=True)
    wait_text("Выключить камеру", desc=True)
    tap("Выключить громкую связь", desc=True)
    wait_text("Включить громкую связь", desc=True)
    tap("Включить громкую связь", desc=True)
    wait_text("Выключить громкую связь", desc=True)


def end_call():
    tap("Завершить звонок", desc=True)
    wait_composer()


def open_notification(package, peer, message):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        dump = adb("shell", "dumpsys", "notification")
        if f"pkg={package}" in dump and "id=7002" in dump and "channel=protected_messages" in dump:
            break
        time.sleep(0.5)
    else:
        raise RuntimeError(f"Message notification not found for: {package}")
    if message in dump or peer in dump:
        raise RuntimeError("Notification contains message text or sender")
    adb("shell", "cmd", "statusbar", "expand-notifications")
    wait_text("Новые зашифрованные сообщения", last=True)
    tap("Новые зашифрованные сообщения", last=True)
    expanded = False
    try:
        wait_text("Скрыть", timeout=2, desc=True)
        expanded = True
    except RuntimeError:
        pass
    if expanded:
        tap("Новые зашифрованные сообщения", last=True)
    wait_package(package)
    wait_composer()
    wait_text(message)


def show_chat_list(package):
    start(package)
    wait_package(package)
    if find("Назад") is not None and find("Чаты") is None:
        tap("Назад")
    wait_text("Чаты")


def show_conversation(package, peer, message, unread):
    show_chat_list(package)
    wait_text(f"@{peer}", last=True)
    wait_text(message)
    wait_text(str(unread))


def open_conversation(package, peer, message, unread):
    show_conversation(package, peer, message, unread)
    tap(f"@{peer}", last=True)
    wait_composer()
    wait_text(message)


def main():
    command = sys.argv[1]
    if command == "login":
        login(sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5])
    elif command == "check_server":
        check_server(sys.argv[2])
    elif command == "recover":
        start_recovery(sys.argv[2], sys.argv[3])
    elif command == "reset":
        finish_recovery(sys.argv[2], sys.argv[3])
    elif command == "open_chat":
        open_chat(sys.argv[2], sys.argv[3])
    elif command == "send":
        send_message(sys.argv[2])
    elif command == "expect":
        wait_text(sys.argv[2], timeout=60)
    elif command == "safety":
        safety_number()
    elif command == "call":
        begin_call()
    elif command == "accept_call":
        accept_call(sys.argv[2], sys.argv[3])
    elif command == "call_active":
        wait_call_active()
    elif command == "call_controls":
        toggle_call_controls()
    elif command == "end_call":
        end_call()
    elif command == "start":
        start(sys.argv[2])
    elif command == "stop":
        adb("shell", "am", "force-stop", sys.argv[2])
    elif command == "kill":
        adb("shell", "am", "kill", sys.argv[2])
    elif command == "notification":
        open_notification(sys.argv[2], sys.argv[3], sys.argv[4])
    elif command == "list":
        show_chat_list(sys.argv[2])
    elif command == "show_conversation":
        show_conversation(sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5]))
    elif command == "open_conversation":
        open_conversation(sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5]))
    else:
        raise RuntimeError(f"Unknown command: {command}")


if __name__ == "__main__":
    main()
