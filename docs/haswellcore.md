# Совместимость с HaswellCore (Minecraft 1.7.10)

[HaswellCore](https://github.com/Max-Haswell/HaswellCore) — серверное ядро 1.7.10,
форк Crucible (линия Thermos/Cauldron): грузит моды Forge и плагины Bukkit одновременно.
LWC собирается под Spigot API **1.8.8**, поэтому совместимость с 1.7.10 проверяется отдельно.

## Итог проверки

| Что проверялось | Результат |
|---|---|
| 60 импортируемых классов `org.bukkit.*` | все есть в `bukkit/src/main/java` ядра |
| 26 классов bukkit-событий | все есть |
| Материалы (`Material.*`, всего 26 в коде) | все есть, включая `HOPPER`, `TRAPPED_CHEST`, `ENDER_CHEST` |
| `getTypeId()`, `getData()`, `setData(byte)` | есть (1.7.10 API) |
| `ItemStack#getDurability()`, `getItemMeta()` | есть |
| `effect.DOOR_TOGGLE` | есть |
| `getOnlinePlayers()` → `Collection` | есть |
| NMS/`org.bukkit.craftbukkit` импорты | отсутствуют — плагин чистый API |
| Java-байткод | target 1.7 (major 51), запускается на Java 8 ядра |
| `class-loader-of: LWC` (LWC-Economy) | ядро читает ключ (`PluginDescriptionFile#getClassLoaderOf`), общий реестр классов Cauldron один на всех |

## Что было исправлено

### 1. Фикс ориентации сундука ломал data-байт на 1.7.10
`LWC#adjustChestDirection()` — обходной путь для бага 1.8, где `MaterialData` перестала
хранить направление сундука. В 1.7.10 data-байт сундука **уже** правильный, а младшие
два бита — это не направление (`1 = NORTH, 2 = SOUTH, 3 = WEST, 4 = EAST`), поэтому
процедура записывала в блок недопустимое значение.

Администратор мог вызвать это командой `/lwc fix` на сундуке.
Теперь правка выполняется только при `LWC.getApiVersion() >= 8`.

```java
public static int getApiVersion() {
    String version = Bukkit.getBukkitVersion();   // "1.7.10-R0.1-SNAPSHOT"
    ...
    return Integer.parseInt(parts[1].replaceAll("\\D.*$", ""));  // 7
}
```

### 2. Предупреждение драйвера MySQL в логе
Connector/J 8.0.33 содержит шим `com.mysql.jdbc.Driver`, который при загрузке пишет в stderr:

```
Loading class `com.mysql.jdbc.Driver'. This is deprecated. The new driver class is `com.mysql.cj.jdbc.Driver'.
```

Плагин загружал именно шим. Теперь сначала пробуется `com.mysql.cj.jdbc.Driver`
(его конструктор объявляет `throws SQLException`, поэтому вместо `newInstance()`
используется откат на `DriverManager.getDriver(...)`), затем старый класс.

### 3. Проверка артефакта в CI
В `.github/workflows/release.yml` добавлено:

* major-версия байткода `LWCPlugin.class` должна быть **52** (Java 8) — релиз не соберётся,
  если кто-то поднимет `<source>`/`<target>` выше;
* в jar не должно быть классов `org/bukkit/.../BlockData` (появились в 1.8);
* локали `en`, `ru`, `hu` проверяются `iconv` на валидный UTF-8.

## Проверено на живом сервере (Crucible 1.7.10-5.4)

Первый запуск LWC 4.5.8 на рабочем сервере дал три замечания. Два оказались
дефектами плагина, одно — непониманием того, что происходит, но и его стоит
сделать очевидным в логе.

### `NoSuchMethodError: org.mcstats.Metrics.start()V` — конфликт классов, а не «битый» jar

Класс `org/mcstats/Metrics` лежал внутри jar LWC **под своим оригинальным
именем**. Cauldron/Crucible отдаёт классы плагинов через общий реестр
(`PluginClassLoader.findClass` сначала спрашивает `JavaPluginLoader.getClassByName`),
поэтому если другой плагин регистрировал свой `org.mcstats.Metrics` первым, LWC
получал **чужой** класс. Вызов `metrics.start()` по байткоду привязан к
сигнатуре `()V`, а в чужой версии метода `start()` нет — отсюда
`NoSuchMethodError`, вылетевший из `LWC.load()` и замаскированный сервером под
`Error occurred while enabling LWC (Is it up to date?)`.

Воспроизведено отдельным тестом с двумя загрузчиками классов: при коллизии
получается ровно такое же сообщение.

Исправлено: библиотека метрик удалена целиком (mcstats.org не работает с 2016
года, отправлять данные некуда), вместе с ключом `optional.optOut`. В CI добавлен
запрет класть в jar `org/mcstats/*`. Плюс сбой при включении больше не всплывает
«голым» исключением: LWC пишет причину с префиксом `[LWC]`, объясняет, что это
конфликт классов, и штатно отключается.

### `LWC is up to date (vX)` в каждом запуске

Проверка обновлений теперь молчит, когда обновления нет, и молчит, когда сервер
без интернета. Строка появляется только в случае реальной новой версии.
Статус по-прежнему доступен по `/lwc admin version`.

### `Connecting to SQLite`

Это и есть локальный файл — SQLite не работает по сети. Лог был просто
неинформативным. Теперь пишется `Connecting to SQLite (local file: <абсолютный
путь>)`, а каталог `plugins/LWC/` создаётся до подключения: на чистом сервере
SQLite не создаёт папку сам, и подключение к несуществующему каталогу могло
упасть. Никакой конфигурации не нужно, MySQL/MariaDB включаются только явным
`database.adapter: mysql|mariadb`.

## Незаконченный переход на UUID (апстрим)

Апстрим LWC начинал переход на UUID (issue #811) и не довёл его: в 2016 году
коммит `e1967ff` «Use UUID. Fix /cremoveall, /climits, /lwc admin purge» был
откачен (`71811e6`), а сами защиты с 2015 года **создаются уже с UUID**
(`player.getUniqueId().toString()` в `CreateModule`, `LWCBlockListener`,
`registerProtection`). Числитель и знаменатель разошлись:

| Что | Ключ записи | Ключ поиска до 4.5.10 |
|---|---|---|
| `protections.owner` | UUID | имя игрока |
| `history.player` | имя игрока | имя игрока |
| `/climits`, `LimitsV2` | — | `getProtectionCount(player.getName())` → всегда 0 |
| `/lwc admin find <игрок>` | — | пагинация падала с `NullPointerException` на офлайн-игроке |

Практический результат: `/climits` показывал `0 / <лимит>` владельцу с
защитами, `/lwc admin find` и `/lwc admin purge` по имени не находили ничего и
при этом сообщали об успехе — то есть лимиты и админ-команды фактически не
работали.

Что сделано в 4.5.10:

1. `UUIDRegistry.toStorageKey()` / `storageKeys()` — единая точка разрешения:
   любой запрос ищет и по UUID, и по имени, поэтому старые и новые строки
   находятся одинаково.
2. `PhysDB` строит условие через `playerClause()`/`bindPlayers()` — 10 запросов
   (счётчики, `loadProtectionsByPlayer`, `loadHistory`, `invalidateHistory`)
   используют один и тот же разбор вместо скопированных вручную условий.
3. `isValidUUID` понимает UUID без дефисов и не падает на `null`; `getUUID`
   приводит строку к каноническому виду перед `UUID.fromString` (иначе
   недефисный UUID ронял разбор).
4. Миграция схемы версии 6 переписывает существующие имена в UUID — построчно,
   идемпотентно, неразрешимые имена остаются как есть и работают через поиск по
   имени.
5. Новая история пишется UUID — `/lwc history` и `/lwc admin purge` согласованы.

Проверено на SQLite с базой, где одновременно лежат `Notch`, `notch` и UUID:
счётчик находит 3, пагинация возвращает 3, `UPDATE` истории задевает 2 строки
(порядок параметров в `UPDATE ... SET status = ? WHERE ...` — отдельная ловушка,
покрыта проверкой).

## Открытые пул-реквесты апстрима: что из них у нас

В [Hidendra/LWC/pulls](https://github.com/Hidendra/LWC/pulls) висят 12 PR, часть
с 2013 года. Проверены все: перенесено то, что чинит реальные дефекты, остальное
либо уже есть, либо относится к 1.8+.

| PR | Что делает | У нас |
|---|---|---|
| [#946](https://github.com/Hidendra/LWC/pull/946) | очистка действий при выключении persist | **перенесено** (4.5.11) |
| [#938](https://github.com/Hidendra/LWC/pull/938) | `plrY >= plrY` → `plrY >= minY` | **перенесено** (4.5.11), это был живой баг |
| [#913](https://github.com/Hidendra/LWC/pull/913) | UUID при поиске защит (скидки) | **уже было** в 4.5.10; остаток про `getBukkitOwner` перенесён в 4.5.11 |
| [#721](https://github.com/Hidendra/LWC/pull/721) | путь к плагинам из Bukkit | **перенесено** (4.5.11), без него ломается переименованная папка |
| [#784](https://github.com/Hidendra/LWC/pull/784) | `brewing_stand`, `enchantment_table` в en | **перенесено** (4.5.11) |
| [#679](https://github.com/Hidendra/LWC/pull/679) | «Spelling» в `normalizeMaterialName` | перенесено в исправленном виде: в PR сравнение с `"Sign"` по строке в нижнем регистре, то есть ветка не срабатывала |
| [#942](https://github.com/Hidendra/LWC/pull/942) | событие `LWCMagnetPullEvent` | нет: расширение API, а не исправление; можно добавить по запросу |
| [#810](https://github.com/Hidendra/LWC/pull/810) | отдельный слушатель хопперов | нет: у нас уже есть `optional.denyHoppers` и блокировка в `LWCPlayerListener` |
| [#804](https://github.com/Hidendra/LWC/pull/804) | поддержка H2 | нет: третий движок БД без запроса, тянет новую зависимость |
| [#862](https://github.com/Hidendra/LWC/pull/862) | весь проект под Spigot 1.8 | нет: несовместимо с задачей держать 1.7.10 |
| [#890](https://github.com/Hidendra/LWC/pull/890) | слизни не двигают таблички | нет для 1.7.10: `SLIME_BLOCK` появился в 1.8, использовать нечего; пригодится, если появится 1.8-ветка |
| [#697](https://github.com/Hidendra/LWC/pull/697) | полная французская локаль | нет: в нашей `fr` 190 ключей против 229 в `en` (не хватает 40), перенос требует сверки перевода, отдельная задача |

## Чего в ядре нет и почему это не проблема

* `org.bukkit.entity.HangingBreakEvent` в API 1.7.10 отсутствует, но LWC его и не использует.
  Рамки и картины плагин не защищает — это поведение upstream LWC, к версии ядра не относится.
* `CreeperHeal` (`com.nitnelave.CreeperHeal.*`) — необязательная зависимость времени компиляции.
  Классы CreeperHeal читаются только внутри `isCreeperHealActive()` после проверки
  `getPlugin("CreeperHeal") != null`, поэтому без плагина загрузка LWC не падает.

## Как это проверить самому (воспроизводимо)

Совместимость не проверяется «на глаз» — есть два инструмента:

```bash
# 1. Собрать API ядра и скомпилировать против него весь LWC, затем
#    проверить каждую ссылку на org.bukkit.* по байткоду
tools/verify-haswellcore.sh                       # склонирует ядро само
tools/verify-haswellcore.sh /path/to/HaswellCore  # или возьмёт локальную копию

# 2. Только байткод-проверка уже собранных классов
tools/check-api-compat.py core/target/classes /path/to/haswellcore-classes

# 3. Рантайм-загрузка классов (сигнатуры, дженерики, аннотации, обработчики)
JAVA_HOME=... JDT_JAR=... tools/check-runtime.py core/target/classes /path/to/haswellcore-classes
```

Отсутствие необязательного плагина (WorldGuard, Towny, iConomy и т.п.)
рантайм-проверка печатает как `OPTIONAL`, а не `FAIL`: на живом сервере такой
класс не грузится вообще, пока плагина нет — ровно поэтому вызовы интеграций и
переведены на «проверить `getPlugin(...) != null`, потом работать» (и поэтому
CreeperHeal в 4.5.14 переведён на рефлексию, #672).

Что делает `verify-haswellcore.sh`:

1. компилирует `bukkit/src/main/java` ядра (Eclipse JDT, достаточно JRE);
2. компилирует `core/src/main/java` LWC **против API ядра**, а не против spigot-api 1.8.8;
3. читает константный пул всех классов LWC и разрешает каждый метод/поле
   `org.bukkit.*` по иерархии классов ядра (`check-api-compat.py`).

Последний прогон (2026-12-13, ядро `arena/26aeb1cc-crucible-haswell`, v167): **247 классов LWC,
973 ссылки — 0 расхождений, 26 обработчиков событий — все привязаны.**
Проверка покрывает весь API ядра: `BoundingBox.java` и `RayTraceResult.java` больше не исключаются —
`NumberConversions.checkFinite()` реализован в ядре (коммит `1014ca5`, релиз v167).
Числа классов API в прогоне считать после следующего запуска (в песочнице без JDK не считается).

Минимальные стабы (`Guava`, `commons-lang`, `snakeyaml`, `Ebean`, `Vault`, `json-simple`)
генерируются скриптом во временном каталоге: нужны только сигнатуры.

## Глубже компиляции: рантайм и интеграции

Компиляция доказывает только, что символы совпали. Дополнительно проверено, что
код LWC реально **загружается и связывается** с API ядра:

| Проверка | Инструмент | Результат |
|---|---|---|
| Загрузка всех 247 классов LWC в JVM с API ядра | `tools/check-runtime.py` (шаг `verify-haswellcore.sh`): ECJ собирает раннер, тот грузит каждый класс, обходит поля/конструкторы/методы/дженерики/аннотации и инициализирует константные классы | 246 из 247; единственный провал — модуль Towny, см. ниже |
| 26 `@EventHandler` из LWC | тот же `check-runtime.py`: параметр каждого обработчика обязан быть подклассом `Event` и существовать в API | 26 из 26, нераспознанных 0 |
| Главные классы 14 плагинов из `core/lib/plugins` | `tools/check-integrations.py` | 10 грузятся, 4 нет — причины ниже |

Найденные при загрузке (единственный проблемный класс — модуль интеграции с Towny,
не имеют): старый Towny 0.74 собран в 2011 под Bukkit 1.3 и переопределяет
`JavaPlugin#getLogger()`, ставший `final` в апстриме ещё в 2012 году
(коммит `5bc7c5ad`, «Make some JavaPlugin methods final. Fixes BUKKIT-2916»).
Набор `final`-методов в ядре при этом **строка в строку** совпадает с
upstream `1.7.9-R0.2`, то есть ядро здесь ничего не ломало. Разбор — в
`docs/haswellcore-request.md`, раздел «Снято с ядра».

Провалы интеграций (все — плагины 2011 года, собранные под Bukkit ≤ 1.3):

| Плагин | Чего не хватает |
|---|---|
| Towny 0.74 | ограничение плагина (см. выше), правкой ядра не лечится |
| BOSEconomy 0.7.2 | `org.bukkit.event.player.PlayerListener` |
| Essentials 2.5.7 | `PlayerListener`, `ServerListener`, `org.bukkit.util.config.Configuration` |
| PermissionsBukkit 1.1 | `PlayerListener`, `util.config.Configuration`/`ConfigurationNode` |

Эти классы удалены из Bukkit до 1.4.7 — в апстрим их не вернуть. Возвращать ли их
в ядро ради совместимости со старыми плагинами — решение владельца ядра
(варианты A/B в задании, пункт 1). **На код LWC это не влияет:** LWC этих
плагинов не требует, а там, где использует (Towny, WorldGuard), берёт их
опционально и только после `getPlugin(...) != null`.

## Сборка LWC

`pom.xml` собирает `mvn -B -Dmaven.javadoc.skip=true clean package` на JDK 8
(`actions/setup-java`, `java-version: '8'`). Классы, которых нет в 1.7.10, в плагине
не используются — это проверено по импортам, а не «на глаз».

## Проверка на сервере

1. Положите `LWC-v<версия>.jar` в `plugins/`.
2. Запустите HaswellCore и убедитесь, что в логе нет `NoClassDefFoundError`/`NoSuchMethodError`.
3. Проверьте `core.locale: ru` в `plugins/LWC/config/core.yml` — русские строки
   должны отображаться без «кракозябр» (файлы в UTF-8, читаются через
   `new InputStreamReader(..., "UTF-8")`).
4. Для MariaDB: `database.adapter: mariadb` (или `mysql`), драйвер вшит в jar.
