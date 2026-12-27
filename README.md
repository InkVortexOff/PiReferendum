# PiReferendum

[![Paper](https://img.shields.io/badge/Paper-26.2-2f6fb3?style=flat-square)](https://papermc.io/)
![Minecraft](https://img.shields.io/badge/Minecraft-26.2-3fa34d?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square)
![Version](https://img.shields.io/badge/version-2.3.0-blue?style=flat-square)

Плагин выборов и голосований для Paper. Голоса и активное голосование сохраняются в SQLite и переживают перезапуск сервера; есть защита от мультиаккаунтов, меню на Dialog API, боссбар с таймером, история и объявления.

[Скачать последний релиз](https://github.com/InkVortexOff/PiReferendum/releases/latest) · [Все релизы](https://github.com/InkVortexOff/PiReferendum/releases) · [Сообщить о проблеме](https://github.com/InkVortexOff/PiReferendum/issues)

## Возможности

- **Выборы и голосования** — запуск, голосование, остановка и завершение.
- **Сохранение в БД** — голоса, история и активное голосование не теряются после перезапуска.
- **Анти-мультиаккаунт** — не больше одного голоса с IP (настраивается `anti-alt`).
- **Меню на Dialog API** — современное окно выбора кандидата с подтверждением.
- **Боссбар** — оставшееся время голосования.
- **История** — последние выборы (`history-size`, 15).
- **Объявления и тайтлы** — оповещения о старте, конце и результатах.
- **Права и подкоманды** — гибкое разграничение доступа.

## Команды

| Команда | Описание |
| --- | --- |
| `/referendum start` | Запустить выборы (алиасы: `vote`, `elections`, `pireferendum`) |
| `/referendum menu` | Открыть меню голосования |
| `/referendum time` | Оставшееся время |
| `/referendum info` | Информация о голосовании (алиас: `inf`) |
| `/referendum stop` | Остановить голосование |
| `/referendum end` | Завершить голосование |
| `/referendum reload` | Перезагрузить конфигурацию |
| `/referendum history` | История выборов |

## Права

| Право | Назначение |
| --- | --- |
| `pireferendum.start` | Запуск выборов |
| `pireferendum.menu` | Меню голосования |
| `pireferendum.time` | Просмотр времени |
| `pireferendum.info` | Информация |
| `pireferendum.stop` | Остановка |
| `pireferendum.end` | Завершение |
| `pireferendum.reload` | Перезагрузка |
| `pireferendum.history` | История |
| `pireferendum.*` | Все права PiReferendum |

## Установка

1. Скачайте `PiReferendum-2.3.0.jar` со страницы релизов.
2. Положите jar в папку `plugins/` сервера Paper.
3. Установите библиотеку [PiLib](https://github.com/InkVortexOff/PiLib).
4. Запустите сервер и настройте `plugins/PiReferendum/config.yml`.

## Конфигурация

```yaml
menu-mode: "dialog-api"
anti-alt: true
history-size: 15

bossbar:
  enabled: true
  color: "PURPLE"
  style: "SOLID"
  title: "&6&lВЫБОРЫ &7| До конца: &f%time%"
```

## Сборка из исходников

```bash
mvn clean package
```

Готовый jar появится в `target/PiReferendum.jar`. Перед сборкой установите `pi-lib` (`mvn install`).

## Автор

Разработано студией **InkVortexOff** — автор **f1xal**.

## Лицензия

MIT — см. файл [LICENSE](LICENSE).
