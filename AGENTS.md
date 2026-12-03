# Ami — правила и состояние проекта

## Назначение

Ami — закрытый Android-мессенджер с E2EE на Signal, Kotlin/Jetpack Compose и сервером Ktor/PostgreSQL. Название — **Ami**. Основные устройства: POCO X5 Pro; Flip 4 физически недоступен. Ветка Git: `ui-polish`.

Пользователю нужен реально работающий APK и сервер, а не демонстрация. Не выдавать непроверенную функциональность за готовую. Не имитировать сеть, SMS, FCM, звонки или тесты. Не использовать заглушки без явного предупреждения.

## Обязательные правила

- Рабочая ОС: Windows + Git Bash. `JAVA_HOME=/c/Program Files/Android/Android Studio/jbr`, добавлять `$JAVA_HOME/bin` в `PATH`.
- ADB: `/c/Users/aleks/AppData/Local/Android/Sdk/platform-tools/adb.exe`, POCO serial `941a4943`.
- Не читать, не печатать и не копировать приватные ключи, пароли, `server.env`, `.local/production-smtp.env`, `.local/release-signing.sh`, `.local/deploy-key`, backup-секреты и TLS private keys. `.local/` не коммитить.
- На сервере допустимо применять `load_env` для операции, не выводя секреты. В журнал выводить только несекретные статусы/счётчики.
- Не выполнять `git reset --hard`, `rm -rf`, drop/очистку БД или очистку пользовательских приложений без явного разрешения. Не удалять старые test fixtures автоматически.
- Тестовые аккаунты после сценариев блокировать через `deploy/lock-test-account.sh`, не оставлять тестовый доступ.
- Не перезаписывать незакоммиченные чужие изменения. Перед правками смотреть `git status`.
- Не включать видеозвонки в release, пока не пройдена реальная двусторонняя WebRTC/TURN проверка.
- Код и документация должны соответствовать фактическому состоянию. Не заявлять о независимом security audit — его не было.

## Текущий production

Основной сервер: `root@87.247.142.137`, Ubuntu 26.04, JDK 21, PostgreSQL 18, Nginx, Ktor, systemd.

- Основной endpoint: `https://ami.87.247.142.137.sslip.io/`.
- Резервный вход на том же сервере: `https://ami.87.247.142.137.sslip.io:8443/`.
- SSH host key: `.local/server-87-247-142-137-known-hosts`.
- Deploy key: `.local/deploy-key` (не читать содержимое).
- Активная БД: `secure_messenger_import`. Вспомогательные скрипты используют `load_active_database` из `deploy/load-env.sh`.
- Миграция со старого сервера совпала на момент снимка: 59 accounts, 26 invites, 108 queued messages, 2 media.
- `deploy/import-migration.sh` восстанавливает в отдельную пустую БД и отказывается перезаписывать непустую.
- Nginx проксирует `443` в локальный Ktor `8443`, включая WebSocket и TLS verification.
- `/etc/secure-messenger/database.env` выбирает import DB; `/etc/secure-messenger/smtp-override.env` задаёт прямой `smtp.yandex.ru:587` с STARTTLS. Полный email registration/recovery прошёл напрямую; `ami-mail-tunnel.service` отключён.

Прежний сервер `103.146.119.52`:

- Ktor **намеренно остановлен**, чтобы не было расхождения данных после миграции. Не запускать его как второй production без отдельной схемы синхронизации.
- SSH и restricted `ami-mail-relay` больше не нужны для текущей почты, но могут остаться как резерв. Не запускать старый Ktor.
- Прямой SMTP `smtp.yandex.ru:587` на новом сервере проверен. SSH tunnel отключён; не включать без необходимости.

## Готовые APK и файлы для пользователя

Каталог `build/deliverables/` (игнорируется Git, но существует на диске):

- `Ami-A.apk` — `dev.securemessenger.usera`, версия `0.2.0` (`versionCode=2`), SHA-256 `a84f8461da4aa10dd7ae5e80c88827eb4366c8ac6717d2c36998b03a93063d0d`.
- `Ami-B.apk` — `dev.securemessenger.userb`, версия `0.2.0` (`versionCode=2`), SHA-256 `19a86ed2f748f8649ff6131856570949ca6d66b9168c42b019416429b5a39850`.
- `INSTALL.md`, `SHA256SUMS.txt`, `keys-5` (5 новых invites с нового сервера), `keys` (старые invites, перенесённые в новую БД).
- Release подписан RSA-3072/v2, размер около 91,5 МБ, Android `arm64-v8a`. `CALLS_ENABLED=true`: реальные WebRTC-видеозвонки включены; SDP передаётся внутри Signal E2EE, media идёт через TURN relay.
- Приглашения не привязаны к A/B и действуют один раз. Для существующих аккаунтов invite не нужен.

Аккаунты `art_acc`, `kikimora_shishirovna`, `alexkad` существуют, email подтверждён. После полной переустановки используется email recovery: reset отзывает старое устройство, создаётся новая Signal identity; локальная история и старые E2EE-сообщения не переносятся.

## Что уже проверено

- Полный SMTP/IMAP сценарий на новом сервере: invite → register → настоящее письмо → login → recovery → reset → login.
- Production release E2EE на новом сервере: первый входящий чат после offline, системное уведомление и deep link, двусторонние сообщения, safety number, process death, ciphertext/logcat checks.
- `SyncService` делает sync при запуске и после каждого WebSocket reconnect.
- Приглашения с пробелами по краям принимаются: trim на клиенте и сервере.
- Через мобильного оператора браузер получил `{"status":"ok"}` по домену и IP.
- Android OkHttp instrumentation `ProductionNetworkTest` прошёл через мобильную сеть: health и ожидаемый `INVALID_INVITE` на `/v1/auth/register`.
- Unit/lint suites проходили после соответствующих изменений; release R8 собирается и подписывается.
- Debug и release/R8 WebRTC-звонки прошли: remote audio/video, relay-only ICE, mute/camera/speaker, hangup, privacy/logcat checks. Двойное освобождение remote track исправлено.
- TURN UDP и TURN over TLS/TCP проверены `turnutils_uclient`, 0 packet loss. coturn использует `relay-ip` на публичном VPS, verbose/native diagnostics отключены.
- R8 JNI rules включают `org.webrtc.**`, `org.jni_zero.**` и отдельный `dontwarn` для отсутствующего generated `JniZeroJni`.
- На экране входа есть настоящая кнопка `GET /v1/health` с unit-тестами.
- Исправлены IME-insets: `adjustNothing` + Compose `imePadding` сохраняют положение плашки и composer до/после ввода, без чёрного блока и обрезания. На POCO проверены portrait и landscape, открытая/закрытая клавиатура; «Назад», имя и видеозвонок остаются видимыми. Фото и видео открываются в полноэкранном viewer; реальные E2EE image/video отправлены через production, видео воспроизведено и закрыто, крэшей в logcat нет.

## Что ещё не завершено

1. Полный UI-сценарий `scripts/mobile-recovery.sh`: первая попытка входа через мобильную сеть была временно неуспешной, последующие browser и OkHttp проверки уже прошли. Полный вход → recovery email → reset → второй вход **ещё не подтверждён**. Не выдавать его за выполненный.
2. На новом сервере нужен свежий зашифрованный backup и off-host копия. Backup-секреты не читать.
3. WebRTC проверен на двух изолированных клиентах одного POCO. Одновременная работа двух камер на разных физических устройствах не проверялась: Android переключает камеру между приложениями, но звонок продолжается и удалённые tracks приходят.
4. Flip 4 Flex Mode проверен только instrumentation, не на физическом устройстве.
5. Автоматическая проверка и скачивание обновлений пока не реализованы. Ручное обновление поверх установки сохраняет данные: одинаковые applicationId и сертификат, `versionCode=2`; не удалять приложение и не очищать данные.
6. Следующий функциональный этап после отдельного сокращения контекста: полноценный профиль, смена аватара и настройки чатов. Конкретный состав настроек и UX сначала согласовать с пользователем; текущие UI-исправления уже завершены.

## Рабочая версия

Актуальная ветка — `ui-polish`; не делать reset. Ранее отсутствовавшие deployment-скрипты восстановлены из `/opt/secure-messenger/deploy/` нового сервера. Не удалять их повторно. Не коммитить секреты, build-артефакты или `.local/`.

## Основные команды

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew :shared:test :server:test :app:testDebugUnitTest :app:lintDebug

CLIENT_SUFFIX=.usera \
API_BASE_URL=https://ami.87.247.142.137.sslip.io/ \
API_FALLBACK_URL=https://ami.87.247.142.137.sslip.io:8443/ \
CALLS_ENABLED=true bash scripts/build-release.sh

bash scripts/mobile-recovery.sh
bash scripts/security-scan.sh
```

`mobile-recovery.sh` использует отдельные release application IDs и тестовый аккаунт, переключает POCO на mobile data и восстанавливает Wi-Fi/mobile settings в trap. Не запускать параллельно с другими ADB UI-тестами.
