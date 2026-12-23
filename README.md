# Пачка сигарет

Android-приложение для дыхательных упражнений и перерывов между перекурами.
Пакет `app.breath`, Android 8.0+ (API 26+), без интернета, рекламы и аккаунтов.

- **Скачать APK:** https://github.com/ja11foreve/pachka-sigaret/releases/latest
- **Политика конфиденциальности:** https://ja11foreve.github.io/pachka-sigaret/
- **Репозиторий для Droid-ify:** https://ja11foreve.github.io/pachka-sigaret/fdroid/

## Что внутри

- **Свободный режим:** 8 ритмов дыхания (4-4-6, 4-4-8, «Коробка» 4-4-4-4, сон 4-7-8, когерентное 5-0-5-0, выдох длиннее 4-0-6-0 и 4-0-8-0, «Бодрое утро» 2-0-2-0) и свой ритм с любыми четырьмя фазами.
- **Курильщик:** сессия из нескольких циклов с паузой, перерыв после неё, точные напоминания «Перекур», кнопка «Ещё одна» (+25 минут).
- Звук дыхания на реальных записях (прибой, лес) или синтез; медиаплеер из выбранной папки; статистика дня; круг с дымом на выдохе.
- Все настройки, статистика и музыка остаются на телефоне. Разрешения: уведомления, точные будильники (по желанию), фоновая служба для звука.

## Сборка

Нужны JDK 17+ и Android SDK с `platforms;android-36` и `build-tools;36.0.0`.

```bash
./gradlew assembleDebug
```

Release-сборка подписывается, только если рядом лежит `keystore.properties` (в репозиторий не входит):

```bash
./gradlew assembleRelease   # без keystore.properties получится неподписанный APK
```

Так же собирает F-Droid — из исходников, своим ключом.

## Структура

- `app/src/main/java/app/breath/` — код приложения (Java).
- `app/src/main/assets/` — PCM-записи звуков; лицензии и авторы — в [CREDITS.md](CREDITS.md).
- `app/src/main/res/` — интерфейс и строки.
- `fastlane/metadata/android/` — описание, иконка и скриншоты для F-Droid и магазинов.
- `app/src/main/assets/privacy.html` — политика конфиденциальности.

## Лицензия

GPL-3.0-or-later (см. [LICENSE](LICENSE)). Звуковые записи распространяются под лицензиями, указанными в [CREDITS.md](CREDITS.md).

---

*English:* "Pachka Sigaret" is an Android app for breathing exercises and smoke-break tracking. It works offline, has no ads, no accounts, and collects no data. Source code is licensed under GPL-3.0-or-later.
