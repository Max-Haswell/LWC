### 4.6.42
Аудит завершён: все 153 файла в `core/src/main/java` просмотрены, новые дефекты не найдены.

* **Аудит** (`cache/`, `integration/`, `io/`, `listeners/`, `migration/`, `model/`, `modules/`, `scripting/`, `sql/`, `util/`, `lwc/`): все файлы проверены построчно; интеграции (все 5 currency- и 5 permission-адаптеров), все модули (admin, confirm, create, credits, debug, destroy, entities, fix, flag, free, history, info, limits, modes, modify, owners, pluginsupport, redstone, setup, unlock, doors), все классы событий `scripting/`, миграции, модели, бэкапы и ядро `LWC.java` (`canAccessProtection`, `sendLocale`, `depositItems`, `removeModes`). Новых дефектов не найдено — только ранее исправленные паттерны (null-guard'ы относительных блоков, `finally`-закрытие ResultSet, pagination и т.п.).
* **Решение** (`modules/limits/LimitsV2.java`, `modules/setup/LimitsSetup.java`): «кандидат (d)» закрыт — ключи игроков оставлены по имени. Секция `players` в `limitsv2.yml` — человекочитаемый и документированный формат, а путь подсчёта уже резолвит имя/UUID в storage-ключи через `UUIDRegistry.storageKeys()` (`LOWER(owner) = LOWER(?)` для обеих записей), поэтому UUID-ключи в конфиге не нужны.

### 4.6.41
Аудит — вторая волна: null-относительные блоки в матчерах, дверных модулях и piston-обработчиках.

* **FIX** (`util/matchers/GravityMatcher.java`, `util/matchers/DoorMatcher.java`, `modules/doors/DoorsModule.java`): **`getRelative()` может вернуть null на границе мира — такие блоки больше не ловятся в NPE.** `GravityMatcher`: null-блок над пост/рейкой — «ничего не совпало». `DoorMatcher`: null-guard'ы на блоке над базой и над ним, на относительных блоках в цикле pressure-plate и в `findPressurePlate`, а также на части, добавляемой в finder (modded-door ветка и top-half-ветка). `DoorsModule`: null-guard при переходе «верхняя половина → нижняя»; null-guard на блоке над дверью (нижняя половина переключается всегда, верхняя пропускается); null-guardы в `getDoubleDoor` (modded и vanilla ветки).
* **FIX** (`listeners/LWCBlockListener.java`): **поршень-ветки.** `moved` (блок, который вытолкнул поршень), `below`/`opposite` (поддерживающая дверь-support) и блоки в цикле проверки могут быть null на таком краю мира: теперь поршень, вытолкнувший блок за край, просто возвращается без отмены, цикл проверок прерывается на null, а ветки поршень-extend/retract больше не падают о `.getLocation()`/`.getType()` без проверки.
* **FIX** (`lwc/LWC.java`, `findAdjacentBlock`, `findAdjacentBlockOnAllSides`, `findAdjacentProtectionsOnAllSides`): **те же guard'ы** для относительных блоков по шести сторонам — игрок, ставящий блок у края мира, больше не получает NPE из поиска соседних блоков/защит.
* **Тесты:** не менялись — правки без новых тестовых сценариев, сборка и весь набор проходят в CI. Сборка и весь набор — CI

### 4.6.40
Аудит — финальная волна: защита счётчиков лимитов от случайной чистки, закрытие ResultSet на каждом пути, лишние условия и null-guard'ы относительных блоков.

* **FIX** (`modules/limits/ProtectionCountCache.java`, `get()`): **запись, которую читают, не должна считаться «давно не использованной».** Время жизни записи в кэше лимитов обновлялось только при её записи (`put()`/`adjust()`): сама проверка лимита — читала `get()` — ничего не меняла, поэтому запись, которую игрок только читает тысячами раз при размещении блоков, через час тихой работы выглядела «неиспользованной», и при превышении 2000 записей её выбрасывала `expireIdle()`. Запись исчезала — и следующая же проверка лимита снова делала `COUNT(*)`. Теперь `get()` обновляет `writtenAt` для возвращённой записи: чтение — это использование, и запись живёт так долго, как используется.
* **FIX** (`sql/PhysDB.java`, `fetch()`, `getProtectionCount(String)`, `getHistoryCount(String)`, `getProtectionCount(String, int)`): **ResultSet закрывается в `finally`, а не только на счастливой ветке.** Чтение строки `set.getInt("count")` или `fetch()`'ы `set.getObject(column)` бросали `SQLException` внутри блока, а закрытие стояло после — исключение вылетало, ResultSet оставался открытым, и соединение в пуле страдалось. Теперь закрытие идёт из `finally`, и исключение из `set.<>` не обходит его.
* **FIX** (`modules/limits/LimitsV2.java`, `onCommand`): **удалено вложенное `if (args.length == 0)`**, которое было бессмысленно внутри того же условия — при входе в ветку `args.length == 0` оно всегда истинно. Условие стало единственным.
* **FIX** (`util/UUIDFetcher.java`, `call()`): **подборка профилей по размеру пакета больше не зависит от магического `100`.** Было `i * 100` и `(i + 1) * 100` — константа `PROFILES_PER_REQUEST` в файле уже была, но не использовалась; при её изменении пагинация осталась бы на 100. Теперь и границы, и размер пакета идут из константы.
* **FIX** (`util/matchers/DoubleChestMatcher.java`, `listeners/LWCBlockListener.java`): **`getRelative()` может вернуть null на границе мира** — проверка `relative.getType()` (в матчере сундуков) и `face.getType()` (при авторегистрации сундука рядом с уже зарегистрированным) терялись в NPE. Теперь оба места пропускают null-относительные блоки, как это уже делал `WallMatcher`.
* **Тесты:** новые `PhysDBCountFinallyTest` (скан: все четыре метода, открывающие `ResultSet`, закрывают его в `finally`) и `ProtectionCountCacheRefreshTest` (чтение записи обновляет её timestamp, промах — нет). Сборка и весь набор — CI

### 4.6.39
Одна строка лога движка SQLite перестала печатать путь к jar'у с проценкодированными escape-последовательностями.

* **FIX** (`sql/Database.java` — `describeSQLiteEngine()`, `versionFromJarName()`): **строка с движком печатала `%d0%90%d0%bc…` вместо пути.** В 1.7.10 сервер может положить свой старый `org.sqlite.JDBC` перед бандловым, и тогда `CodeSource.getLocation()` отдаёт jar под кириллической папкой (`C:/Users/Администратор/Desktop/TEST/libraries/.../sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class`) — raw-путь от URL-класса хранит её байты проценкодированными, и одна строка, которую печатают, чтобы админ увидел, какой же драйвер реально загружен, показывала «%d0%90%d0%bc%d0%b8%d0%bd%d0%b8%d1%81%d1%82%d1%80%d0%b0%d1%82%d0%be%d1%80». Теперь escape-последовательности декодируются byte-за-byte (`decodePath()`) в обеих точках, которые печатают/читают пути: кириллица печатается как есть, разделители и `jar!/class` entry не трогаются, а литеральный `+` в имени папки не ломается.
* **Тесты:** `StartupDiagnosticsTest` — два новых кейса для `versionFromJarPath()` с кириллической папкой в декодированном формате (plain и entry-форма). Сборка и весь набор — CI

### 4.6.38
Удалены адаптеры и вендорные jar'ы iConomy 5 / iConomy 6, оставлен один рефлексивный адаптер для нашего форка iConomy.

* **УДАЛЕНО** (`core/lib/plugins/iConomy5.jar`, `iConomy6.jar`, `pom.xml`): оба jar'а и их зависимости в `core/pom.xml` больше не используются. iConomy 5 и iConomy 6 — устаревшие upstream-сборки, которые почти нигде не найти и ими никто практически не пользуется; наши серверы запускают только собственный форк (Max-Haswell/iConomy). Вендоренные snapshot'ы в любом случае расходились с бинарным контрактом форка: `Holdings.getBalance()` у них вернул `java.lang.Double` (у обёртки — примитивный `double`), а `Constants.Nodes.Major` — enum-константа (у обёртки — `Entry`).
* **FIX** (`integration/currency/iConomyCurrency.java` — новый, замена `iConomy5Currency.java` и `iConomy6Currency.java`): **один адаптер вместо двух, и он идёт через рефлексию.** Все обращения к плагину — через `Class.forName` и reflection, а не через прямые импорты `com.iConomy.*` / `com.iCo6.*`: LWC больше не требует compile-time зависимости на iConomy, ничего не перекрывает и не ссылается на чужой байткод. Контракт — обёртка `com.iCo6.*`, которая идёт в форке iConomy (`format(double)`, `Accounts()/get(name)`, `getHoldings()`, `Holdings.add/subtract/hasEnough/getBalance`, `Constants.Nodes.Major.getStringList()`); рефлексия работает и для прежних форм контракта. Поведение денег сохранено: конструктор не трогает iConomy, счёт читается при каждом вызове, `iConomyUsable()` гасит `isActive()` и все методы денег, все методы ловят `Throwable`, порядок вызовов и порядок `hasEnough` до кредитования банка не изменены.
* **FIX** (`lwc/LWC.java`): **выбор адаптера больше не различает 5 и 6** — любая плагинная запись «iConomy» даёт `new iConomyCurrency()` вместо классификации по имени класса main. Удалены импорты устаревших классов и разбор `className.startsWith("com.iConomy")`.
* **Тесты:** удалены `iConomy5CurrencySourceTest` и `iConomy6CurrencySourceTest`, вместо них один `iConomyCurrencySourceTest` (7 тестов): конструктор не трогает iConomy; `isActive()` отражает включённость плагина; банковский счёт читается при каждом вызове; все методы денег защищены `iConomyUsable()` и ловят `Throwable`; адаптер говорит с форком через рефлексию (нет импортов API, только имена строковых литералов); порядок вызовов (искать счёт игрока до центрального банка; `hasEnough` до кредитования банка); `format`/`getMoneyName` отвечают при падении iConomy. Сборка и весь набор — CI

### 4.6.37
Адаптация экосистемных адаптеров экономики к реальному iConomy: адаптер больше не обращался к iConomy до его включения, а неверные сигнатуры вызова заменены рефлексией.

* **FIX** (`integration/currency/iConomy5Currency.java`, `iConomy6Currency.java`): **конструктор обращался к iConomy до его включения.** LWC стартует `load: startup`, поэтому `onEnable()` выполняется раньше, чем iConomy включён: статическое состояние iConomy (`iConomy.Server`, `iConomy.Database`) ещё null, и каждый вызов `com.iConomy.*` / `com.iCo6.*` из конструктора убивал плагин до раздела базы — сервер с настроенной центральной банковской учётной записью не стартовал, хотя это и есть суть фичи. Конструктор теперь только комментирует: никаких обращений, никакой конфигурации и никакой привязки банковского счёта к полю.
* **FIX** (оба адаптера): **`isActive()` всегда отвечал `true`** — iConomy, не дошедший до включения или выключенный, выглядел готовым к зарядке, и первая же покупка падала на null-базе. Теперь хелпер `iConomyUsable()` (плагин присутствует и включён) гасит `isActive()` и все методы денег.
* **FIX** (оба адаптера): **центральный банковский счёт кэшировался в поле при создании адаптера** — `/lwc admin reload` не мог его сменить. Теперь счёт читается из живой конфигурации при каждом вызове (`serverAccount()`); конфигурация — `final`, нет кэширования поля.
* **FIX** (оба адаптера): **каждый метод денег ловит все ошибки (`catch (Throwable e)`)** — ни один сбой не может вылететь из обработчика события; `format`/`getMoneyName` отвечают, даже когда iConomy упал (путь истории `/lwc history` вызывает их без `isActive()`).
* **FIX** (`iConomy6Currency.java`): **рассинхронизированные сигнатуры вызова.** Вендоренный `iConomy6.jar` возвращает `java.lang.Double` из `getBalance()`, а iConomy, которого на самом деле использует этот плагин, шлёт совместимый wrapper — `getBalance()` возвращает примитивный `double`; `Constants.Nodes.Major` в jar — enum-константа, в wrapper — `Entry`. Прямые вызовы падали с `NoSuchMethodError`/`NoSuchFieldError`. Баланс и имя курса теперь читаются через рефлексию, работающую для обеих форм.
* **Тесты:** новые `iConomy5CurrencySourceTest` (6) и `iConomy6CurrencySourceTest` (6) — исходные сканеры: конструктор не трогает iConomy; `isActive()` отражает включённость плагина, а не `return true;`; банковский счёт читается при каждом вызове, а не кэшируется; все методы денег защищены `iConomyUsable()` и ловят `Throwable`; порядок вызовов (поиск аккаунта игрока до центрального банка; `hasEnough` до кредитования центрального банка); reflection-сигнатуры вместо прямых обращений в 6-м адаптере; `format`/`getMoneyName` отвечают, когда iConomy падает. Сборка и весь набор — CI

### 4.6.36
Синхронизация с ядром HaswellCore v167: полная проверка API и статус пунктов обновлены.

* **ИНФРАСТРУКТУРА** (`tools/verify-haswellcore.sh`): **исключение `BoundingBox`/`RayTraceResult` удалено.** Ядро (v167, коммит `1014ca5`) реализовало `NumberConversions.checkFinite(double/float, String)` — оба класса теперь компилируются, и проверка совместимости собирает и байткод-проверяет весь API ядра (раньше проверяла 759 классов вместо полных). `org.jetbrains.annotations.*` и `lang3.Validate` уже покрыты существующими стабами — дополнительная правка стабов не нужна
* **ДОКУМЕНТАЦИЯ** (`docs/haswellcore-request.md`, `docs/haswellcore.md`): статус выполненных пунктов ядра обновлён — оба пункта (`checkFinite`, `class-loader-of`) выполнены в ядре v167 (`1014ca5`, `2296924`); запись о том, что классы исключаются из сборки, больше не актуальна
* **Установлена зависимость:** `class-loader-of: LWC` в `modules/economy/plugin.yml` теперь реально читается ядром (`JavaPluginLoader` использует загрузчик LWC как родителя LWC-Economy) — это поведение, которое требовалась от ядра, а не LWC. Общего реестра Cauldron больше не нужно
* **Тесты:** не менялись — в коде плагина ничего не менялось. Сборка — CI

### 4.6.35
Аудит кода, четвёртая волна по хвостам деревьев. Дефектов, требующих фикса, не найдено.

* **АУДИТ** (весь дерево `core/src/main/java` и `modules/economy/src`, заново): `LWC.java` (весь: `canAccessProtection`/`canAdminProtection`/`depositItems`/`fastRemoveProtections`/purge-путь `fullRemoveProtections`/`reloadDatabase`/`processRightsModifications`/`findProtection`/`resolveProtectionConfiguration`/`getVersion`/`isLoginMissing`), `sql/Database` (`connect`/`reconnect`/`openNewConnection`/`dispose`/`prepare`/`executeUpdateForStep`/`describeSQLiteEngine`/`versionFromJarPath`/`scalar`, `prepareSQLiteFile`, `describeHost`), `sql/Table`/`Column` (`toSQL` — база одной строкой, `execute` — явный сбой с сообщением, `addColumn`/`dropColumn` идёт через `executeUpdateForStep`), `cache/ProtectionCache` (weak-cache инварианты, `clear`/`removeProtection`/`increaseIfNecessary`), `util/ProtectionFinder` (`reset` чистя `matchedProtection`, `fullMatchBlocks` без baseBlock, `tryLoadProtection` null-guards), `scripting/ModuleLoader` (снимок очереди, единственный `ModuleException` наружу, `dispatchTo` от 1–3 и 2-arg формы), `StringUtil`, `DoorsModule`, `Backup`/`BackupManager` (revision-layout, gzip-close, имплантибельные длины), `AdminCleanup` (батчи, `isFullBatch >=`, `push()` — batching по `count`, не по одной строке), `AdminRebuild` (порядок `saveNow()` → `remove()` истории, guard «handle gone mid-rebuild»), `AdminFind` (page/offset — long arithmetic), `AdminForceOwner` (action null-guard), `EntityModule` (`lwc.isLoginMissing`, потерянная сущность, регистрация через событие), `FixModule` (action/null protection/null block), `DropTransferModule` (`isPlayerDropTransferring` с modes, `protection` null-guards, `getPlayerDropTransferTarget`), `History` (tail `save()`/`saveNow()`/`sync()`), `LimitsV2` (`findLimits`/`getEffectiveLimit`/`orderLimits`/`loadLimits`/`keysOrEmpty`), `NameFetcher`/`UUIDFetcher` (таймауты, hex-guard), `UUIDRegistry` (`getName`/`getUUID`/`updateCache`), `AuthGate` (volatile самодержцы, clear при сбое), `TimeUtil`/`SetUtil`/`Version`/`NameFetcher`/`UUIDFetcher`, `NoSpamModule`/`PersistModule`/`BaseModeModule`/`AdminReport`/`AdminVersion` (`hasChecked`)/`BaseAdminModule`, `RedstoneModule` (plate world), `MagnetModule` (throttle/queue), `LWCServerListener`/`LWCMCPCSupport`, `Configuration` (`load` catch RuntimeException), `DatabaseSetupModule`/`BaseSetupModule`/`SetupSkel`, `InfoModule`/`OwnersModule` (page-guards), `HistoryModule` (`parsePage`, `filterByWorld`, `isHistoryOwner`), `ConfirmModule` (action gone before callback), `FreeModule` (readonly/free/notowner paths), economy `EconomyModule` (fee/priceCache/findPlayer). Всё проверено: null-guard'ы, dispatch-контракты, `isLoginMissing`, порядок `remove()`/`markClean()`, invariants кэшей, безопасные SQL-фрагменты (`isSafePlayerName`, `fastRemoveProtectionsByPlayer`), отказы удалённых world-ссылок — дефектов нет.
* **Тесты:** не менялись — кода не менялось. Сборка и весь набор (javalang по разбору AST плюс `check-locales.py`/`check-release.sh`) — CI

### 4.6.34
Аудит кода, третья волна по хвостам обработчиков. Одна ошибка.

* **FIX** (`listeners/LWCEntityListener.java`, `entityInteract`): **пустой блок не рвёт обработчик.** `EntityInteractEvent` может приходить без блока (взаимодействие вне блока, или сборка, стреляющая событием без основания) — обработчик возвращал NPE из `block.getLocation()` прямо из обработчика события, то есть «внутренние ошибки» на обычном пинке. Каждый другой обработчик в этом классе и в `LWCBlockListener` уже гасит `null`-блок и просто отступает. Теперь `entityInteract()` проверяет `block == null` **до** любого обращения и возвращается, оставляя взаимодействие нетронутым
* **Тесты:** новый `EntityInteractNullBlockTest` — скан: `entityInteract()` читает блок из события и отказывается от `null`-блока **до** первого обращения к нему (brace-depth метод). Сборка и весь набор — CI
* **Проверено, но не менялось** (и почему): `modules/modes/Credits.java` (`catch (Exception) {}` после `InterruptedException` в daemon-цикле credits — намеренно тупая ветка, остановка по `interrupt()` уже работает; смена поведения сделала бы модуль шумнее, а не безопаснее); `integration/currency/VaultCurrency` (`usingCentralBank()`/`canCentralBankAfford()` всегда ложь — это осознанная заглушка: Vault API не знает «серверного счёта», а вызывающий код идёт по `usingCentralBank()` — `EconomyModule.onDestroyProtection` возвращает раной, если центральный банк не используется, то есть ветка проверок не доходит до вызываемого метода); `model/History.removeMetaData()` (production-call site отсутствует — удаляется из базы только в тестах; оставлена как публичный API, рефакторинг не нужен); `listeners/LWCPlayerListener.onPlayerInteract` (контракт dispatch: `LWCProtectionInteractEvent` создаётся только при `protection != null`, проверено в цикле `protection != null ? dispatch(protectionInteract) : dispatch(blockInteract)` — модулям Info/Owners/History null-guard не нужен)

### 4.6.33
Аудит второй волны: Vault-мост разрешений и родные guard'ы — одна ошибка.

* **FIX** (`integration/permissions/VaultPermissions.java`, `getGroups`): **не успевший Vault мог запереть у владельца его же сундук.** `getGroups()` ловил только `UnsupportedOperationException` (то, что Vault бросает при SuperPerms-мосте). Всё остальное — `null`-провайдер от `getProvider()` (не успевший мост), NPE при оборвавшемся mid-reload Vault, любое исключение бэкенда — вылетало из `canAccessProtection()` и отвечало отказом вместо обычной группы SuperPerms. Братья (`BukkitPermissions`, `PEXPermissions`) уже ловили всё с тем же контрактом. Теперь: проверка `null`-провайдера до вызова, `catch (Throwable)` с ответом суперкласса, вместо прежней узкой ветки. Пара Guard'ов: `perm == null` — отказ с `super.getGroups(player)`
* **Тесты:** новый `VaultPermissionsSourceTest` — скан: `catch (Throwable)` вместо `UnsupportedOperationException`, guard на null-провайдера, ответ с `super.getGroups(player)`. Сборка и весь набор — CI

### 4.6.32
Аудит всего кода: полный проход по всему дереву `core/src/main/java` (154 исходных файла) — дефектов, требующих фикса, не найдено. Код не менялся; 4.6.32 поднимается честно — как запись о прохождении аудита, а не как фиксы.

* **АУДИТ** (весь `core/src/main/java`): второй полный проход по дереву после 4.6.31 — заново прочитаны `LWCPlugin` (`onCommand`/`onEnable`/`loadLocales`/`registerEvents`), `DoorsModule` (`onProtectionInteract`/`getDoubleDoor`/`changeDoorStates` — ванильная и модовая ветки, double-door lookup только через `isDoubleDoorPartner`, гашение `openAndClose`), `LWCPlayerListener`, `LWCEntityListener`-хвост, `DoubleChestMatcher`/`GravityMatcher`/`WallMatcher`/`DoorMatcher`, `BaseSetupModule`/`SetupSkel`, `JavaModule`/`ModuleLoader`/`Module`/`ModuleException` (снимок очереди, один единственный `ModuleException` наружу, `dispatchTo`), `Configuration` (хвосты `read`/`extractFile`), `ConfigurationNode`, `ConfigLocale`/`ConfigUpdater` (сохранение `locale:` в шаблоне, референсные конфиги из jar), `AuthGate` (fail-open, сброс состояния при неотключаемом хуке), `MethodCounter` (`deltaMethod` под блокировкой), `ProtectionConfigurationCache`, `BaseFlagModule`/`BaseModeModule`/`MagnetModule`/`BaseLockModule`, админ-модули, хвосты `sql/PhysDB` и `lwc/LWC`. Всё проверено: null-guard'ы (`args`, `wrapPlayer`, `block`, `protection`, `event`, `action`, `strAction`), `Event.isCancelled()`, порядок `remove()`/`markClean()`, порядок `load()`/`onEnable()`, потокобезопасность конфига и кэшей — дефектов нет. Ни одного фикса не внесено, и менять доведённые до конца места было бы только ради количества
* **Тесты:** не менялись — кода не менялось. Сборка и весь набор (304 файла исходников, `javalang`-парсинг, `check-locales.py ru` — 236/236, `check-release.sh`) — CI

### 4.6.31
Пустая запись о защите после чтения, удаление защиты под отказным модулем. Две ошибки.

* **FIX** (`model/Protection.java`, `Protection.remove()` и `markClean()`; `sql/PhysDB.java`, `resolveProtection()`): **модуль, который кидает исключение на событии удаления, оставлял защиту живой в базе и в кэше.** `remove()` выставлял флаг `removing` и шлёт событие `LWCProtectionRemovePostEvent` через `dispatchEvent()`, который собирает исключения модулей в `ModuleException` и пробрасывает его наружу. До входа в `try/catch` это исключение вылетало из метода **до всего, что останавливает защиту**: разбор истории (пометка транзакций `INACTIVE`), `removed = true`, удаление из базы и из кэша не выполнялись — защита оставалась гостем, и `/lwc find`/всякий блоковый поиск продолжали её находить; транзакции истории молча оставались `ACTIVE`. Всё это случалось даже тогда, когда удаление «прошло успешно»: разрушение блока снаружи ловило `ModuleException` как ошибку модуля и молчало дальше. Теперь вызов события обернут `try/catch (ModuleException)`: ошибка всё равно логируется событийным слушателем (модуль сообщает свою причину), а удаление всегда проходит до конца — истории помечаются `INACTIVE`, `removed = true`, запись снимается из базы и кэша. Кроме того, `Protection` получает `markClean()` и `resolveProtection()` вызывает его на **каждом** пути `return protection;`: все сеттеры ставят `modified = true`, поэтому защита, просто прочитанная из базы при открытии сундука, на первом же `save()` перезаписывала строку с теми же значениями, что и на диске. Чтение — это не изменение; `History` уже делал так (`History.markClean()`), теперь то же самое для защит
* **Проверено, но не менялось** (и почему): `modules/admin/AdminPurge`/`AdminExpire`/`AdminPurgeBanned`/`AdminQuery` (`precache()` — полный обход по таблице после bulk-удаления, но он уже идёт с обходом `clearCacheSafely()`/`fillCacheSafely()`, который ставит работу на главный поток — асинхронная ветка бэкапа не загрязняет кэш); `cache/LRUCache`/`WeakLRUCache` (plain `LinkedHashMap` в access-order, инвариант «только главный поток» задокументирован и обеспечивается двумя хоп-хелперами; шумная смена на synchronized-вариант затормозила бы горячий путь); `modules/flag/MagnetModule` (`items`/`taskId` читают только главный поток: шедулер и `onReload` выполняются в одном потоке, а `taskId` снимается перед созданием новой задачи); `modules/modes/*` (`args.length == 0`, `wrapPlayer == null`, `mode` — проверено), `modules/destroy/DestroyModule` (`protection == null` после разрушения, `isOwner()`, `isEntityProtection()`), `modules/limits/LimitsModule` (`adjustCounts` вызывается только из регистрации/удаления, `onPostRemoval` при `Event != null`), `listeners/LWCBlockListener`/`LWCEntityListener` (обработчики под `LWC.ENABLED`, `isLoginMissing`, рефлексия CreeperHeal)
* **Тесты:** новый `ProtectionRemovalTest` — один поведёнительный (`markClean()` сбрасывает `modified`) и два исходных сканера (`remove()` обернут `try/catch (ModuleException)` и весь хвост метода — история, база, кэш — стоит **снаружи** блока; каждый путь `return protection;` в `resolveProtection(ResultSet)` вызывает `markClean()`). Сборка и весь набор — CI

### 4.6.30
Сплошной аудит кода: порядок записи при пересборке базы и гонка кэша конфигурации. Две ошибки.

* **FIX** (`modules/admin/AdminRebuild.java`, `rebuildDatabase`): **`/lwc admin rebuild` удалял запись истории раньше, чем записывал защиту.** `registerProtection()` только вставляет строку и помечает объект изменённым, то есть защита попадает в базу в `protection.saveNow()`. А `history.remove()` вызывался **до** него, и это не одна транзакция: если запись падала (обрыв соединения или таймаут блокировки посреди пересборки тысяч строк), исключение гасилось на уровне SQL, цикл шёл дальше, и админ получал «rebuild complete … 5000 success» — при этом части защит не было ни в базе, ни в кэше, а **восстанавливать их на следующем старте было не из чего**, потому что история уже удалена. Теперь порядок обратный: `protection.saveNow()`, затем `history.remove()`. Сбой записи теряет максимум одну отметку о строке, а сама история остаётся, и пересборку можно повторить. Строка-отчёт больше не обещает успех, которого нет
* **FIX** (`util/config/ConfigurationNode.java`, `util/config/Configuration.java`, `read`): **кэш конфигурации читался и чистился из нескольких потоков сразу.** `getProperty()` кладёт найденные значения в `cache`, а `setProperty()`/`removeProperty()` этот кэш чистят; при этом конфигурацию читает не только главный поток: поток сброса настроек раз в секунду читает `core.flushInterval`, асинхронный `/lwc admin cleanup` читает настройки базы, а `ServerLanguage` берёт `core.locale` из того же `core.yml`, пока форматируется строка консоли. `cache` был обычным `HashMap`, а `root` — обычным полем: чтение во время чужого resize или очистки отдаёт `null` для существующего ключа, теряет запись или зацикливается в resize, а `/lwc admin reload` мог оставить читателя с деревом и закэшированными значениями **до** перезагрузки — то есть «сохранил и не применил» в одном флаконе. Теперь `root` объявлен `volatile`, подмена дерева и очистка кэша в `read()` идут под блокировкой экземпляра, `getProperty`/`getKeys`/`setProperty`/`removeProperty` синхронизированы, а сам кэш — `ConcurrentHashMap`
* **Тесты:** сборка и весь набор — CI (JDK в песочнице недоступен, проверка — `javalang` по разбору AST плюс `check-locales.py`/`check-release.sh`)

### 4.6.29
Версия драйвера в стартовой строке SQLite: путь к коду оказался URL вложенной записи. Одна ошибка.

* **FIX** (`sql/Database.java`, `versionFromJarPath`): **«драйвер unknown» остался и после 4.6.28, хотя имя jar печаталось рядом.** Причина — форма `CodeSource`: у драйвера, который сервер подставил из `libraries/`, локация приходит не путём к jar, а URL **вложенной записи** — `file:/…/libraries/org/xerial/sqlite-jdbc/3.7.2/sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class`. Разбор брал последний сегмент пути, то есть `JDBC.class`, в нём не было ни одного `-<цифра>`, и версия честно считалась неизвестной. Теперь от URL сначала отрезается часть после `!/`, и только потом имя файла: `…/sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class` → `3.7.2`. Строка в логе 4.6.28 это и показывала: `Движок SQLite 3.7.2 (драйвер unknown, загружен из …sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class)`
* **Тесты:** в `StartupDiagnosticsTest` добавлен ровно этот случай — путь из лога (`…/3.7.2/sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class`) обязан давать `3.7.2`, а не `null`; прежние случаи (обычный путь к jar, `LWC-v4.6.28.jar`, `LWC.jar`, `null`) остались. Сборка и весь набор — CI

### 4.6.28
Стартовая диагностика SQLite по логу 4.6.27: движок печатался до подключения, «локальный файл» у MySQL и число шагов вместо версии. Три ошибки.

* **FIX** (`lwc/LWC.java`, `sql/Database.java`, `describeSQLiteEngine`/`scalar`): **строка о движке SQLite всегда говорила «unknown».** Версию движка даёт `SELECT sqlite_version()` — то есть **запрос к базе**, а `describeSQLiteEngine()` вызывался до `physicalDatabase.connect()`. Соединения ещё нет, `connection.createStatement()` — не `SQLException`, а `NullPointerException`, ловится верхним `catch (Throwable)` в `load()` — и в лог уходит «Движок SQLite unknown (драйвер unknown, …)». Ровно та строка, которая заведена, чтобы показать, подставил ли сервер старый `org.sqlite.JDBC` вместо встроенного, не показывала ничего. Теперь движок описывается **после** успешного `connect()` и **до** `load()`, а `scalar()` при отсутствии соединения отвечает `null` (а не падает), так что метод честно говорит «unknown» и в этом случае. Заодно в той же строке перестала пропадать версия драйвера: `getImplementationVersion()` читается из манифеста, а у подставленного сервером jar его нет — при том что имя `sqlite-jdbc-3.7.2.jar` печаталось тут же, рядом с «driver unknown». Теперь при пустом манифесте версия берётся из имени jar (`versionFromJarName`/`versionFromJarPath`, «sqlite-jdbc-3.36.0.3.jar» → «3.36.0.3»); имя без версии (`LWC-v4.6.28.jar`, `LWC.jar`) не угадывается
* **FIX** (`lwc/LWC.java`, `sql/Database.java`, `console_*.properties`): **строка подключения к MySQL/MariaDB называла сервер «локальным файлом».** `startup.database.path.server` печатался с `getDatabasePath()`, который для MySQL отдаёт JDBC-суффикс `//host/database`, и сам текст был «Подключение к %1% (локальный файл: %2%)» — то есть админ MySQL читал, что работает с локальным файлом с именем `//host/db`. Появился `getServerPath()` (`host/database`, порт берётся из `database.host` — отдельного ключа нет, так и задокументировано в core.yml), текст обеих локалей — «(сервер %2%)»
* **FIX** (`sql/PhysDB.java`, `performDatabaseUpdates`): **«выполнено шагов — 7» считалось из версии схемы, а не из числа шагов.** В `%1%` передавался `databaseVersion` — версия, на которой схема оказалась, а не сколько шагов выполнилось. На свежей установке обе величины равны 7, поэтому строка выглядела верной; на базе, которой нужен один шаг, то же сообщение говорило «выполнено шагов — 3». Теперь это `databaseVersion - startingVersion`, и при нуле печатается обычное «схема в актуальном состоянии»
* **Тесты:** новый `StartupDiagnosticsTest` — реальный `:memory:`-SQLite: движок с открытым соединением не «unknown» и содержит номер версии; без соединения метод отвечает (и не бросает) и упоминает SQLite; скан исходника: `describeSQLiteEngine()` стоит после `connect()`; строка о миграции получает `databaseVersion - startingVersion` и больше не получает `databaseVersion`; текст `path.server` в en и ru не содержит «local file»/«локальный файл», а вызов не передаёт `getDatabasePath()`; `versionFromJarPath` разбирает реальный путь подставленного драйвера из лога (`…/3.7.2/sqlite-jdbc-3.7.2.jar` → `3.7.2`) и не выдумывает версию из `LWC-v4.6.28.jar`. Сборка и весь набор — CI

### 4.6.27
Инверсия в русской паре сообщений режима `persist`. Одна ошибка.

* **FIX** (`lang/lwc_ru.properties`): **`/lwc mode persist` отвечал ровно наоборот.** `PersistModule` шлёт `protection.modes.persist.finalize`, когда режим **включается**, и `protection.modes.persist.off`, когда **выключается**; английские тексты это и говорят («Your commands will now persist» / «… will no longer persist»). В русской локали пара была перепутана местами: на включение игрок получал «Ваши команды не будут сохраняться», а на выключение — «Режим сохранения команд выключен», то есть ровно то, что ему следовало бы услышать при включении. Игрок, поверивший ответу, гонял режим туда-обратно и всякий раз получал противоположное тому, что просил. Причина: вторая строка когда-то была подписана как «выключение», поэтому «выключено» уехало в `.off`, а отрицание осталось в `.finalize`. Теперь `.finalize` говорит «Ваши команды снова будут сохраняться», `.off` — «… больше не будут сохраняться»
* **FIX** (`lang/lwc_ru.properties`): **подсказка по выходу из режима называла команду, которой нет.** `.finalize` предлагал набрать `/lwc` «что бы убрать режим» — голая `/lwc` открывает справку и режим не снимает; снимает его `/lwc remove modes` (единственная реализация — `FreeModule`, ветка `type.equals("modes")`). В остальных десяти локалях (de, fr, pl, nl, sv, es, cz) стоит именно `/lwc remove modes`. Заодно «что бы» → «чтобы»
* **Тесты:** новый `PersistModeLocaleTest` (русское `finalize` не содержит «не будут сохраняться», но содержит «сохраняться»; русское `off` содержит «не будут сохраняться»; английская пара проверяется как эталон формы; подсказка называет `/lwc remove modes` и не называет голую `/lwc`). Сборка и весь набор — CI

### 4.6.26
Аудит хвоста волны: бинды сообщений, конвертация базы в непустую цель, пакетное удаление защит, локальные локали. Восемь ошибок.

* **FIX** (`modules/history/HistoryModule.java`): **строка экономики в `/lwc details` печатала `%currencyname%` буквально.** Текст `lwc.history.details.econcharge` во всех локалях содержит `%currencyname%`, а вызов привязывал `"moneyname"` — подстановки не было, и вместо названия валюты игрок видел сам плейсхолдер (включая переводы, где он стоит в другом месте). Привязка переименована в `currencyname`. Новый тест `LocaleBindMatchSourceTest` сверяет **все** 211 вызовов `sendLocale()` с плейсхолдерами английской локали, так что такая рассинхронизация больше не пройдёт молча (все прочие 210 вызовов согласованы)
* **FIX** (`migration/DatabaseMigrator.java`): **конвертация SQLite → MySQL перезаписывала защиты, уже лежащие в цели.** `Protection.saveNow()` пишет через `saveProtection()` — `REPLACE INTO protections (id, ...)`, а `REPLACE` удаляет строку с тем же `id`. При конвертации в базу, где защиты уже есть, каждый совпавший id затирал **чужую** защиту (её владельца, права, флаги), и в логе не было ни строки: проверка после конвертации сравнивает количество строк, а после `REPLACE` количество совпадает. Теперь `migrate()` отказывается работать с непустой целью и объясняет в логе, что делать (очистить цель или указать новую) — админ остаётся с теми данными, что у него были, вместо тихой потери
* **FIX** (`lwc/LWC.java`, `fullRemoveProtections`): **пакетное удаление сначала удаляло защиты, а потом помечало историю.** `DELETE` и `UPDATE history … SET status = INACTIVE` — не одна транзакция: если `UPDATE` падал (обрыв соединения, блокировка), защиты были уже удалены безвозвратно, а их записи истории оставались активными, хотя команда сообщала об ошибке. Порядок обратный: сначала история, затем удаление. Счётчик в отчёте теперь считает **удалённые строки**, а не поданные id (id, которых уже нет — параллельная admin-команда, повторный purge, — больше не выдаются за удалённые), а последний пакет определяется по числу обработанных id (`processed`), а не по сбрасываемому `count`. Заново проверена и сама сборка пакетов: `IN (...)` переоткрывается каждые 10000 id (в прошлом проходе форма цикла выглядела так, будто за крышку списка не отвечает)
* **FIX** (`lwc/LWC.java`, `fastRemoveProtections`): **прогресс `/lwc admin purge` считался от всей таблицы.** `totalProtections` читался до применения условия `where`, поэтому `purge owner Notch` показывал «N / <все защиты в базе>» и собственного итога не достигал никогда. Сколько строк отберёт фильтр, до конца чтения потока неизвестно, поэтому строка отчёта теперь говорит ровно то, что известно: сколько защит просмотрено
* **FIX** (`listeners/LWCPlayerListener.java`): **`onInventoryClick` спрашивал инвентарь события дважды.** `holder` заполнялся через `event.getInventory().getHolder()` при том, что инвентарь уже лежал в локальной переменной, а ветка восстановления после `AbstractMethodError` описывает именно `holder`. Теперь используется `inventory.getHolder()`
* **FIX** (`util/AuthGate.java`): **три статических поля хука логина не были `volatile`.** `resolve()` пишет `active`/`check`/`pluginName` под блокировкой класса, а читают их `isActive()`, `isAuthenticated()` и `getPluginName()` без неё; `isAuthenticated()` ещё и обнуляет их из потока сервера, когда API плагина бросает исключение. Без `volatile` читатель мог увидеть новый `active` со старым `check` или старым `pluginName` — а именно эту пару печатает `/lwc admin debug` — и продолжать отвечать по уже отключённому хуку
* **FIX** (`util/Updater.java`): **флаг `checked` не был `volatile`.** Его ставит стартовая асинхронная задача и асинхронная половина `/lwc admin version`, а читает `hasChecked()` на главном потоке та же команда. Устаревшее `false` запускало **новый** HTTP-запрос (5 с на соединение + 5 с на чтение) при каждом вызове команды
* **FIX** (`sql/Database.java`): **`connect()` разыменовывал конфигурацию без проверки.** `connect()` — публичный API, а его конструктор уже терпит отсутствие конфигурации (уничтоженный или ещё собираемый экземпляр `LWC`); в MySQL-ветке `lwc.getConfiguration().getString(...)` превращал попытку соединения в `NullPointerException`
* **FIX** (`lang/lwc_*.properties`): **в переводах не хватало плейсхолдеров, и часть из них была искажена.** `protection.general.notice.protected` (cz, pl) и `protection.interact.remove.finalize` (cz, de) не содержали `%block%`, `protection.unregistered`/`...error.notregistered`/`...alreadyregistered`/`...notowner`/`...locked.password` (cz) — того же `%block%`, `protection.getlimits.player` (da) — `%name%` (стояло `name` без процентов); `lwc.job.waiting` (nl) писал `%naam%`, `protection.interact.flag.remove` (sv) — `blue%` без открывающего процента, `protection.admin.limit.global` (da) — `%guld%` вместо `%gold%`, `...create.password` (da) — `%Blue%` вместо `%blue%`; `lwc.job.setarguments` в десяти локалях закрывал `%arguments` без второго процента. `%type%` в уведомлении о защите (cz, pl) добавлен и в текст — без него тип защиты в этой локали не показывался вовсе
* **Проверено, но не менялось** (и почему): `fullRemoveProtections`/`fastRemoveProtections` (закрытие курсора до `DELETE`, `closeQuietly` в `finally`, счётчик по пакетам не уходит в минус), `DatabaseMigrator` (`setAutoCommit(true)` в `finally` и закрытие исходного соединения намеренны; `expectedProtections` считается по цели), `StopWatch` (не вызывается ниоткуда), `EconomyModule` (кэш цен с TTL и `sortHighest`, отрицательные значения), `LimitsModule`/`ProtectionCountCache` (synchronized + TTL), `DoorsModule`, `sql/Table`, `RestorableBlock`/`RestorableProtection`, `LWCResourceBundle`, `LWCPlayer.actions`, `SimpleMessageParser`, `sendLocale`, `listeners/LWCBlockListener` (перенос защиты двойного сундука, `isKnownNull`, поршни и опора защищённого блока, `autoRegister` с проверкой базы и права `lwc.noprotect`), `listeners/LWCEntityListener` (все обработчики под `LWC.ENABLED`, `mayBreak` с `isLoginMissing`, рефлексия CreeperHeal), `listeners/LWCServerListener` (`removeModules` + `AuthGate.reset()`), `modules/history/HistoryModule` (`parsePage`, `filterByWorld`, `isHistoryOwner`, `moneyName`, разбор `destroyerTime`), `modules/credits/CreditsModule` (демон-поток, `current`, `shutdown`), `modules/confirm/ConfirmModule` и `model/ConfirmAction` (действие снимается до колбэка, `catch` вокруг колбэка), `modules/modes/*`, `modules/pluginsupport/WorldGuard`/`Towny`, `integration/currency/*` (все шесть: проверка банка до списания, `null`-хэндлы), `integration/permissions/*` (SuperPerms с `groupPrefix` на каждый вызов, откаты PEX/Vault), `cache/MethodCounter` (synchronized `deltaMethod`, снимок в `sortByValue`), `model/Protection.save()/saveNow()/remove()`, `util/Version` (`hashCode` согласован с `equals`), `util/SetUtil`/`Tuple`/`Statistics` — дефектов нет
* **Тесты:** новые `LocaleBindMatchSourceTest` (каждый `sendLocale()` обязан привязать все плейсхолдеры своего сообщения; цветовые маркеры и алиасы команд не считаются привязками; отдельно проверяется, что сканер действительно находит вызовы), `PurgeBatchTest` (история помечается раньше удаления, короткий список — один `IN (...)`, 25000 id делятся на пакеты по ≤10000 и список закрыт, счётчик считается по строкам и последний пакет ловится по `processed`, прогресс сканирования больше не ссылается на размер таблицы) и `MigrationOverwriteGuardTest` (пустая цель конвертируется, непустая — нет, `REPLACE` по совпавшему id теряет прежнюю строку — модель того, что защищает новая проверка; проверка стоит в исходнике до первой записи), `SharedStateVisibilityTest` (`AuthGate.active`/`check`/`pluginName` и `Updater.checked` объявлены `volatile`). Сборка и весь набор — CI

### 4.6.25
Аудит остатка волны: флаг `saving` у записи истории, геттеры `ConfigurationNode` с умолчаниями и регистрация модуля в `ModuleLoader`. Три ошибки.

* **FIX** (`model/History.java`): **запись истории, которую некуда было поставить в очередь, больше не считается «уже сохраняется».** `save()` ставил `saving = true` и передавал строку в `protection.save()`, а тот только кладёт защиту в очередь `DatabaseThread`. Потока нет между `LWC.destruct()` и следующим `load()` и после старта, который до создания потока не дошёл, — тогда `saving` оставался `true` навсегда, и все последующие `save()` этой записи выходили на первой строке (`if (!modified || saving) return;`). Строка не записывалась уже никогда, даже когда база возвращалась. Проверка `getDatabaseThread() == null` теперь стоит до установки флага, `modified` не трогается — следующий `save()` просто попробует снова. В `saveNow()` при `PhysicalDatabase == null` флаг сбрасывается перед `return`: он тоже оставлял строку «в очереди» навсегда
* **FIX** (`util/config/ConfigurationNode.java`): **чтение настройки с умолчанием записывало это умолчание в конфиг.** `getString/getInt/getDouble/getBoolean(path, def)` при отсутствующем ключе вызывали `setProperty(path, def)`: мутировало дерево, которое пишет `save()`, и на каждом промахе целиком очищался кэш значений. То есть обычное `getBoolean("optional.foo", false)` добавляло ключ в `core.yml` (а `ConfigUpdater` затем сохранял файл, теряя все комментарии над ключами), и это чтение шло из чужих потоков — из локали консоли и асинхронных задач бэкапа. Геттеры стали геттерами и просто возвращают `def`; ключи в конфиг добавляет `ConfigUpdater`, который и сохраняет файл только когда действительно что-то добавил или убрал
* **FIX** (`scripting/ModuleLoader.java`): **регистрация модуля падала, если список быстрого кэша пропал.** `registerFastCache()` делал `fastModuleCache.get(event).add(module)`, а `shutdown()` очищает эти списки (это и есть то, что останавливает рассылку событий). Загрузчик, который после `shutdown()` используется снова, отвечал `null`: `NullPointerException` вылетал из `registerModule()`, то есть из `onEnable()` регистрирующего плагина, и модуль вообще не получал событий. Отсутствующий список теперь создаётся
* **Проверено, но не менялось** (и почему): `modules/admin/AdminExpire`, `AdminPurge`, `AdminFind`, `AdminView`, `AdminRemove`, `AdminClear`, `AdminCache`, `AdminFlush`, `AdminQuery` (проверки `getPhysicalDatabase()`/`getDatabaseThread()`, `StringUtil.indexOfFlag`, отрицательное время, `long`-порог, асинхронные ветки с ответом на главном потоке), `modules/entities/EntityModule` (событие регистрации до записи в базу, проверки базы и владельца), `modules/destroy/DestroyModule`, `modules/history/HistoryModule` (`parsePage`, «страница за концом списка», фильтр по миру), `util/TimeUtil.parseTime`, `util/config/ConfigLocale` (`findKeyLine`/`insertAfterKey`/`appendToKey` на реальных шаблонах и CRLF), `io/BackupManager` (порции записи и `writeProtection` под null-проверкой), `model/Protection.save()/saveNow()/remove()`, `lwc/LWC.reload()`/`reloadDatabase()` — дефектов нет
* **Тесты:** новые `HistorySavingFlagSourceTest` (скан `History.save()`/`saveNow()`: флаг ставится только после проверки потока, ранний выход сбрасывает `saving`), `ConfigurationDefaultReadTest` (умолчания возвращаются, но не попадают ни в дерево, ни в ключи родительской секции; явная запись по-прежнему видна) и `ModuleLoaderRegisterTest` (регистрация после `shutdown()` и для события без списка; старый путь воспроизводит NPE). Сборка и весь набор — CI

### 4.6.24
Аудит остатка волны: мёртвый резерв подготовленных выражений в `sql/Database`, выбор второй половины двойной двери в `modules/doors`, регистр имени в `/lwc setup limits`, пустой `catch` вокруг цены блока в `economy` и дочитанные `modules/flag/MagnetModule`, `modules/pluginsupport/*`, `modules/modes/BaseModeModule`, `modules/setup/*Skel`. Четыре ошибки.

* **FIX** (`modules/doors/DoorsModule.java`): **двойная дверь открывалась вместе с соседней чужой дверью.** Вторая половина искалась через `lwc.findAdjacentBlock(block, material)`, а он сравнивает только `Material`: под правило попадала любая дверь рядом — верхняя половина двери в углу (бит `0x8`), дверь с другим `FACING`, дверь другой породы, если она есть в наборе. `changeDoorStates()` затем переключал `0x4` у обеих, то есть открывал или закрывал дверь, по которой никто не кликал. Ветка модовых дверей (`#879`) уже сверяла id, обе нижние половины и направление — теперь ванильная использует то же правило `DoorMatcher.isDoubleDoorPartner()`. Проверено, что остальные вызовы `findAdjacentBlock` (двойные сундуки, `LWC:412/458/614/1643`) сравнивают `Material` намеренно и не менялись
* **FIX** (`modules/setup/LimitsSetup.java`): **`/lwc setup limits <игрок> ...` писал лимит под именем как набрано.** `LimitsV2.loadLimits()` кладёт `playerLimits` по `name.toLowerCase()`, а новый раздел создавался с исходным регистром: `players.Notch` рядом с `players.notch`, который читает плагин. Файл сохранялся, админ получал «Set the limits for "Notch" successfully», а игрок продолжал жить на `defaults`. Для групп это уже было исправлено (`getCaseCorrectGroupName`), теперь правило общее и вынесено в `resolvePlayerSectionName()`: существующий раздел сохраняет своё написание, новый пишется в нижнем регистре. Заодно `getKeys("players")`, отвечающий `null` при отсутствующей секции, больше не ловится `catch (NullPointerException)`
* **FIX** (`modules/economy/EconomyModule.java`): **нечисловая цена блока молча давала бесплатную защиту.** `charge` для блока читается из `protections.yml` (`charge: 5 dollars`) и разбирается `Double.parseDouble()` с пустым `catch (NumberFormatException)`: `charge` оставался `0D`, игрок получал «This one's on us!», и в лог не попадало ни строки — при том что все прочие кривые цены сообщаются через `warnOnce()`. Теперь причина пишется один раз на значение (`charge-override:<value>`), а ответ по-прежнему `0` — числа нет, значит и цены нет
* **FIX** (`sql/Database.java`): **резерв подготовленного выражения был мёртвым кодом.** `lockStatement()`/`releaseStatement()`/`reservedStatement` не вызывались ниоткуда: полный обход таблицы идёт через `prepareUncached()` (`PhysDB.loadProtections()`), а не через кэш. Из-за этого в `prepare(String, boolean)` условие `cached != null && reservedStatement != cached` было всегда истинным, и ветка «приватная копия + `statementCache.put`» была недостижима. Три члена и мёртвая ветка удалены, `prepare()` возвращает кэшированное выражение как есть; javadoc в `Database` и `PhysDB.doUpdate400_2()` теперь ссылается на реальный механизм (`prepareUncached()`)
* **Проверено, но не менялось** (и почему): `modules/flag/MagnetModule` (проверка `getPhysicalDatabase()` до обхода миров, `null`-блок у защиты в невыгруженном мире, `isShowcaseItem` с `null`-предметом, порог `perSweep` до обработки с возвратом узла в очередь, `remaining`/`item.remove()`/выброс остатков, `onReload` со снятием старого `taskId` и очисткой очереди); `modules/pluginsupport/WorldGuard` (`instanceof WorldGuardPlugin` вместо слепого каста, `regionManager == null` для неуправляемого мира, проверка базы перед `purgeregion`/`protectregion`, `registerProtection(...) != null`, `wrapPlayer == null`, защита без блока, разбор `region:world`); `modules/pluginsupport/Towny`; `modules/modes/BaseModeModule` (проверка whitelist/`isModeEnabled` до `setCancelled(false)`); `modules/setup/SetupSkel`/`BaseSetupModule` — дефектов нет
* **Тесты:** новый `LimitPlayerSectionTest` (существующий раздел сохраняет написание, новый пишется в нижнем регистре — регрессия `players.Notch`, `null`/пустая секция, `null`-ключ, `null`-имя), `DoubleDoorLookupSourceTest` (скан: `getDoubleDoor()` не использует `findAdjacentBlock()`, обе ветки — модовая и ванильная — идут через `isDoubleDoorPartner()`), дополнены `StatementCacheKeyTest` (`lockStatement`/`releaseStatement`/`reservedStatement` не вернулись) и `EconomyHookSourceTest` (нечисловой `charge` блока сообщается через `warnOnce()`). Сборка и весь набор — CI

### 4.6.23
Аудит `cache/*` (счётчики и очередь слабых ссылок), `model/Protection.removeFlag`, `util/Tuple`, `util/config/Configuration.loaded`, `lwc/LWCPlugin.loadLocales` и повторная сверка остатка волны (`sql/PhysDB` 1900–3200, `lwc/LWC` 2249–2960, `io/Backup*`, `integration/permissions|currency`, `scripting/ModuleLoader`, листенеры). Шесть ошибок.

* **FIX** (`cache/WeakLRUCache.java`): **сборка мусора выбрасывала из кэша защиту, которую уже заменили.** `processQueue()` разбирал `ReferenceQueue` и делал `weakCache.remove(weakValue.key)`. Но между сборкой мусора и `poll()` тот же ключ мог получить новое значение (`put()` кладёт новую `WeakValue` для того же ключа), и удаление по одному ключу стирало **живое** значение. Для кэша защит это означает: защита пропадает из `byCacheKey`/`byId`/`byKnownBlock`, следующий клик по сундуку идёт в базу, а если база в этот момент переподключается — блок, который всё ещё заперт, отвечает «защиты нет». Теперь удаление условное: `evictIfStale(key, reference)` сверяет, что под ключом лежит именно собранная ссылка (руководство `Map.remove(k, v)` — метод Java 8, а LWC ещё живёт на 1.7.10, поэтому сравнение и `remove()`)
* **FIX** (`cache/WeakLRUCache.java`, `cache/LRUCache.java`): **счётчики чтений/записей кэша теряли накопления, а `maxCapacity` не гарантировал видимость.** Оба кэша читаются с главного потока и из асинхронных задач (`/lwc admin cleanup`, восстановление бэкапа обходят каждую защиту), а `reads++`/`writes++` — обычный инкремент `long`: два потока читают одно значение и оба пишут `+1`, на 32-битной JVM возможна и частично записанная `long`. `/lwc admin report` показывал заниженные числа. Заменено на `AtomicLong`. Рядом `maxCapacity` объявлен `volatile`: его поднимает `ProtectionCache.increaseIfNecessary()` (адаптивный рост на главном потоке), а читает правило вытеснения в потоке, который вставляет запись; без `volatile` поднятый лимит мог не стать видимым и адаптивный рост игнорировался
* **FIX** (`model/Protection.java`): **`removeFlag(null)` бросал `NullPointerException`.** `addFlag()` `null` отсекает и отвечает `false`, а парный `removeFlag()` разыменовывал его через `flag.getType()` — прямо в обработчике `/lwc flag <name> off` после того, как событие уже отменили. Пара входит в публичный API модулей, так что проверка добавлена (плюс `getType() == null`). Там же: удаление флага, которого нет, больше не помечает защиту изменённой — иначе команда ставила в очередь запись в базу, которая ничего не меняла
* **FIX** (`util/Tuple.java`): **`Tuple` не был типом-значением.** `equals()` сравнивал половины через `==`, поэтому две пары из равных, но разных объектов (две `String`, два `Integer` выше кэша автоупаковки `127`) не считались равными — как ключ словаря `Tuple` не находился никогда. `hashCode()` при этом разыменовывал половины и бросал `NullPointerException` на `new Tuple<String, String>(null, "x")` прямо из обычного `put()`. Теперь сравнение через `equals()` с учётом `null`, хэш — 17/31 без разыменования, есть проверка `this == object`
* **FIX** (`util/config/Configuration.java`): **`loaded` был обычным `HashMap`.** Карта заполняется с главного потока, а читается откуда угодно: `ServerLanguage` смотрит `core.yml` при форматировании каждого сообщения консоли, в том числе из асинхронной чистки и задач бэкапа. Чтение во время `resize()` даёт `null` или зацикливание, а цена ошибки здесь — язык серверных сообщений и падение задачи. Объявлена `final` и заменена на `ConcurrentHashMap`
* **FIX** (`lwc/LWCPlugin.java`): **`loadLocales()` не закрывал потоки локальных файлов.** Оба `new PropertyResourceBundle(new InputStreamReader(openLocaleEntry(...)))` отдавали поток только ридеру, а ридер после конструктора недоступен: `/lwc admin reload` вызывал метод заново и каждый раз оставлял открытым вход в jar — на Windows открытый дескриптор мешает заменить jar, на Linux это утечка. Чтение вынесено в `readLocaleBundle(jar, path)` с `finally { stream.close() }`; откат на бандл из class loader уже закрывался и остался как был
* **Проверено, но не менялось** (и почему): `sql/PhysDB` 1900–3200 (`registerProtection` с `resolveType` и null-проверкой обратного чтения, `saveProtection`/`removeProtection` с `decrementProtectionCount`, `removeAllProtections` с закрытием `Statement` в `finally`, `clearAllRights` постранично без открытого курсора, `collectRightsPage`/`flushRights`, `renameIfExists`/`isTableMissing`, `doUpdate301`/`doUpdate302` с откатом в `false` вместо исключения); `lwc/LWC` 2249–2960 (`load()` с `markStarted()` до `connect()` и `ModuleException` наружу, `registerCoreModules`, `reload()`/`reloadDatabase()` с `dispose()` старого хэндла, `processRightsModifications` (снятие префиксов `id:`/`-`/`@`/`p:`/`g:`/`t:`/`town:`/`item:`/`r:`/`region:` с проверкой пустоты), `getVersion()`/`getApiVersion()` с откатом на 0, `mergeInventories`/`depositItems`/`depositIntoOtherHalf`, `copyStacks`); `io/Backup` (ревизии 1/2, `MAX_DATA_LENGTH`/`MAX_ITEMS_PER_BLOCK`, пропуск битого `ItemStack`, `readHeader` через `readFully`) и `io/BackupManager` (ревизия новее текущей, закрытие файла в `finally`, `inProgress`, `nextFreeFile`, `deletePartialBackup`); `integration/permissions/*` (все четыре с откатом на SuperPerms, `instanceof` у PermissionsBukkit, `IncompatibleClassChangeError` не здесь); `integration/currency/*` (все шесть: `handle == null`-guard'ы, проверка центрального банка **до** списания/зачисления, `format`/`getMoneyName` с `Throwable`); `scripting/ModuleLoader` (снимок списка в `dispatchEvent`, `dispatchTo` без `default`, `reportedFailures`, обход иерархии в `doesObjectOverrideMethod`, `loadAll`/`getModule`/`registerModule`/`removeModules` под null-проверками, `shutdown` чистит `fastModuleCache`); листенеры `LWCEntityListener` (все обработчики под `LWC.ENABLED`, `mayBreak` с `isLoginMissing`, рефлексия CreeperHeal) и `LWCPlayerListener` 60–440 (`handleMoveItemEvent` с `AbstractMethodError`, `isKnownNull`, `onInventoryOpen` для тележек и блоков) — дефектов нет
* **Тесты:** новые `CacheCountersTest` (последовательный подсчёт обоих кэшей, скан исходников на отсутствие `reads++`/`writes++` и наличие `AtomicLong`, поднятие `maxCapacity` во время работы, «устаревшая ссылка не выбрасывает заменённое значение и не трогает чужой ключ»), `ProtectionFlagsTest` (`removeFlag(null)` не бросает, удаление существующего флага, удаление отсутствующего ничего не меняет), `TupleTest` (равные половины из разных объектов, `hashCode` при `null`-половинах, `equals` с самим собой/`null`/посторонним, `Tuple` как ключ словаря) и `LocaleStreamSourceTest` (скан: `loadLocales()` не отдаёт поток прямо в `InputStreamReader`, `readLocaleBundle()` закрывает поток в `finally`, `loaded` объявлена `final` и `ConcurrentHashMap`). Сборка и весь набор — CI

### 4.6.22
Аудит `modules/history`, `modules/admin` (логика повторной сборки), `io/RestorableProtection`, `util/Updater`, `util/config/*` и `listeners/LWCBlockListener`. Две ошибки в обработчиках, которые игрок вызывает кликом.

* **FIX** (`modules/history/HistoryModule.java`): **отрицательная страница истории роняла обработчик клика.** Номер страницы хранится текстом в действии `history`, и код разбирал его через `Integer.parseInt()`, ловя только `NumberFormatException`. `"-3"` — совершенно корректное число, поэтому оно проходило разбор, а дальше проверялась только верхняя граница (`page >= relatedHistory.size()`), потому что комментарий утверждал, будто отрицательный случай уже обработан. Его не было: `relatedHistory.get(-3)` бросал `IndexOutOfBoundsException` прямо из обработчика правого клика. Теперь разбор вынесен в `parsePage()`: нечитаемое значение и `null` дают страницу `0`, отрицательное значение тоже приводится к `0`. Там же `filterByWorld()` может вернуть `null` (он отдаёт обратно то, что получил), и `relatedHistory.size()` тогда бросал `NullPointerException` — список нормализуется до работы с ним
* **FIX** (`modules/admin/AdminRebuild.java`): **проверка автора записи истории была мёртвым кодом, и пересборка создавала защиты без владельца.** `History#getString()` возвращает пустую строку для записи без ключа и **никогда** не возвращает `null`, поэтому `if (creator == null)` не срабатывал: запись истории, потерявшая `creator=` (вычищена вручную, записана сборкой без этого поля, обрезанная колонка), пересобиралась в `PRIVATE`-защиту с владельцем `""`. Открыть такой блок не мог никто, включая игрока, который его поставил, а команда при этом отчитывалась об успехе. Проверка вынесена в `hasUsableCreator()` и отсекает пустую строку и строку из пробелов
* **Проверено, но не менялось** (и почему): `util/config/Configuration` (`load(File)` не течёт: `load(InputStream)` закрывает поток в `finally`, а `FileNotFoundException` ловится тем же `catch (IOException)`; `save()` закрывает поток, `extractFile()` — оба потока; `read()` очищает кэш значений до замены `root`), `util/config/ConfigUpdater` (`ZipFile` закрывается в `finally`, откат на class loader, `save()` только при реальном изменении), `util/config/ConfigLocale` (границы строк/CRLF, `insertAfterKey`/`appendToKey`), `util/Updater` (`BufferedReader`/`HttpURLConnection` закрываются в `finally`, разбор `tag_name` без библиотеки, `renderUpdateNotice` с откатом на английский), `lwc/LWCPlugin` (`JarFile` и все три `InputStreamReader` закрываются в `finally`, `openLocaleEntry` как `MissingResourceException`, откат на бандл из class loader), `io/RestorableProtection` (диапазон `Protection.Type.ordinal` из файла бэкапа, `null`-база, entity-защиты, `applyData` по одной записи), `listeners/LWCBlockListener` (перенос защиты двойного сундука при разрушении, `isKnownNull` на размещении), `modules/limits/*` (`parseInt` с откатом, `split("\\.")` по литералу, `LimitsModule.map()` без подстановки master внутри цикла групп), `modules/pluginsupport/WorldGuard` (мир и менеджер регионов, все ветки под проверкой базы, `wrapPlayer == null`), `modules/modes/DropTransferModule` (остатки инвентаря на землю, `InventoryHolder`, отключение режима на каждом отказе) — дефектов нет
* **Тесты:** новые `HistoryPageDataTest` (нормальные страницы, пробелы вокруг числа, отрицательные, `null`/нечитаемые/переполнение, число сравнивается как число) и `RebuildCreatorTest` (реальное имя и UUID проходят, пустая строка и пробелы — нет). Сборка и весь набор — CI

### 4.6.21
Аудит остатка волны после 4.6.20 (`util/ProtectionFinder`, matchers, `ProtectableEntities`, `model/{LWCPlayer,Protection,Permission,Flag}`, `cache/WeakLRUCache`, `util/Statistics`, интеграции прав, `AdminCleanup`, `AdminQuery`, `CreditsModule`, `InfoModule`, `FreeModule`, `DebugModule`, `LWCPlugin`) — новых дефектов не найдено. Закрыт оставшийся кандидат: **83 приведения регистра зависели от локали машины сервера.**

* **FIX** (`35 файлов`): **регистр строки менялся по локали сервера, а не по ASCII.** `String#toLowerCase()`/`toUpperCase()` без аргумента берут локаль JVM, то есть локаль ОС, на которой запущен сервер. На турецкой машине (`tr_TR`) правило пунктирной/непунктирной i превращает `"ITEM"` в `"ıtem"`, а `"private"` в `"PRİVATE"`. Все эти строки в LWC — не текст для человека, а протокол: имена enum'ов, из которых собираются ключи локали (`protection.item.notice.protected`), узлы прав (`lwc.flag.magnet`), ключи конфига (`trapped_chest`, `protections.blocks.<имя>.<узел>`), имена материалов для `Material.getMaterial(key.toUpperCase())`, типы команд (`/lwc -c private`), миры в `protections.disabledWorlds`, ключи кэшей UUID по имени игрока и единицы времени в `/lwc admin expire 2 weeks`. На `tr_TR` всё это перестаёт совпадать: срабатывают не те лимиты, не находятся права `item:`/`group:`, магнит и прочие флаги не включаются, мир не попадает в исключённые. Заменено на `toLowerCase(Locale.ROOT)`/`toUpperCase(Locale.ROOT)` во всех **83** местах (35 файлов: `LWC`, `LWCPlugin`, `PhysDB`, `Database`, `CreateModule`, `LimitsV2`, `LimitsSetup`, `LimitsModule`, `BaseFlagModule`, `InfoModule`, `FreeModule`, `DebugModule`, `DropTransferModule`, `Modes`/`Admin*`-модули, `UUIDRegistry`, `StringUtil`, `TimeUtil`, `LocaleUtil`, `ServerLanguage`, `ProtectableEntities`, `SuperPermsPermissions`, листенеры `LWCBlockListener`/`LWCMCPCSupport`, `ConfigPost300`, `ProtectionCountCache`)
* **Проверено, но не менялось** (и почему): `util/ProtectionFinder` (`reset()` снимает `matchedProtection`, `baseBlock == null` в `fullMatchBlocks`/`getProtectionMatchers`, `null`-база и `null`-мире в `tryLoadProtection`, `noAutoCache`), `util/matchers/*` (`DoorMatcher` — модовые двери по id и биту `0x8`, `doorHeights`; `WallMatcher.matchesAttachment` — сравнение значений с маской `0x3` у trap door; `DoubleChestMatcher`; `GravityMatcher`), `util/ProtectableEntities` (`InventoryHolder`-проверка тележек, конфиг-ключи), `model/LWCPlayer` (все делегирующие методы под `player != null`, `ConcurrentHashMap` для действий/режимов/доступных защит, `storageKey()`, пагинация истории с `long`-смещением), `model/Protection` (все сеттеры и `remove()` под `removed`, `getBukkitWorld` на пустом списке миров, `getBukkitOwner` с UUID, `isBlockInWorld` для модовых блоков и незагруженных миров, `removeFlag` — единственный вызов `BaseFlagModule` передаёт non-null), `model/Permission` (`decodeJSON` с `numberAt`/`typeAt`/`decodeAccess`, сохранённый `0` = `PLAYER`), `model/Flag.decodeJSON` (диапазон `ordinal`), `cache/WeakLRUCache` (очередь ссылок, `removeEldestEntry`), `util/Statistics` (`AtomicLong`, `cachePercentFilled`, `null`-обработчики в отчёте), `integration/permissions/*` (`BukkitPermissions` — проверка `instanceof`, `SuperPermsPermissions` — отрицательные узлы и дедупликация, `VaultPermissions` — `UnsupportedOperationException`, `bPermissions`), `modules/admin/AdminCleanup` (второе соединение под проверкой, хвостовой батч, закрытие курсора до `push()`, `clear()` кэша на главном потоке), `AdminQuery` (обе ветки под `getConnection()`, `closeQuietly`), `CreditsModule` (поток гасится по `running`/`current`), `InfoModule`/`FreeModule` (все выходы снимают действие), `DebugModule` (`null`-парсер), `LWCPlugin.loadLocales` (закрытие `JarFile`, `openLocaleEntry` как `MissingResourceException`) — дефектов нет
* **Тесты:** новый `LocaleSensitiveCaseTest` — (1) под `Locale.setDefault(new Locale("tr","TR"))` показывает сам механизм: `"ITEM".toLowerCase()` даёт не `"item"`, а `toLowerCase(Locale.ROOT)` — `"item"`; (2) скан `core/src/main/java` и `modules` падает на любом `.toLowerCase()`/`.toUpperCase()` без аргумента (комментарии в строке не считаются), чтобы новое место нельзя было написать по-старому. Сборка и весь набор — CI

### 4.6.20
Аудит `modules/admin` (остаток), `util` (`matchers`, `config`, `locale`, `UUIDRegistry`, `ProtectionFinder`), `io`, `scripting/ModuleLoader`, `model/Flag|LWCPlayer`, `cache/{LRU,WeakLRU}` и `Statistics`. Четыре ошибки: массовая чистка базы не проверяла второе соединение, адрес кастомной локали склеивался из строки, `UpdaterFile` нарушал контракт `equals`/`hashCode`, а обработчик клика `/lwc -c` не ловил исключение от неизвестного типа защиты.

* **FIX** (`modules/admin/AdminCleanup.java`): **второе соединение с базой не проверялось.** `/lwc admin cleanup` открывает собственный `PhysDB`, потому что читает таблицу потоком, и делал это так: `database = new PhysDB(); database.load();` — без взгляда на результат `connect()`. А `PhysDB.connect()` отвечает `false` и оставляет `connection == null`, ничего не бросая; следующий `load()` бросал `ModuleException`, три обращения к `getConnection()` ниже — `NullPointerException`, и всё это ловилось общим `catch`, который печатал админу «Exception caught during cleanup: null». То есть по этой строке нельзя было понять, что не открылось **второе** соединение (на MySQL это обычно `max_connections` или ушедший сервер), а команда к этому моменту уже сказала, что чистка началась. Теперь результат проверяется сразу после `new PhysDB()` и отказ сообщается явно («Could not open a second database connection for the cleanup, nothing was cleaned up»), после чего задача выходит; `finally` по-прежнему делает `dispose()`. `BackupManager` в том же месте проверку уже имеет — поведение приведено к нему
* **FIX** (`util/UpdaterFile.java`): **класс нарушал контракт `equals`/`hashCode`.** `hashCode()` не был переопределён вовсе, а `equals()` сравнивал локации **чужого** объекта через `other localLocation.equals(...)` — то есть падал на `null` (а `null` здесь нормальное состояние: конструктор копирует то, что принесла строка списка обновлений) и был несимметричен. Список файлов обновления держится в `HashSet`, поэтому без `hashCode()` один и тот же файл считался двумя: он попадал в список дважды и предлагался к скачиванию повторно. Добавлены приватный `equal(String, String)` и `hashCode()` (по `localLocation`/`remoteLocation`, 17/31)
* **FIX** (`util/locale/LocaleClassLoader.java`): **адрес кастомной локали собирался склейкой строки.** `new URL("file:" + file.getAbsolutePath())` не экранирует ничего, а `#`, `?` и `%` в URL — синтаксис: папка данных вида `plugins/LWC #2` (второй сервер рядом с первым) обрезала путь на `#`, поток открывался на несуществующий файл, и настроенная локаль **молча** не загружалась — сервер оставался на встроенных сообщениях без единой строки в логе. Теперь используется `file.toURI().toURL()`, а если файла нет, ответ — `null` через `super.findResource()`: несуществующий ресурс должен быть честным «не найдено», а не URL в никуда
* **FIX** (`modules/create/CreateModule.java`): **неизвестный тип защиты в заряженном действии вылетал из обработчика клика.** `Protection.Type.matchType()` бросает `IllegalArgumentException` на всё, чего нет в перечислении; в `onCommand()` это исключение всегда ловилось, а в `onBlockInteract()` — нет. Данные действия — обычный объект, записанный одним методом и прочитанный другим (его мог положить сторонний модуль, он мог пережить перезагрузку), так что неизвестный тип давал не «внутреннюю ошибку» один раз, а на **каждом** следующем клике, потому что режим `create` при этом оставался заряженным и снять его было нечем. Теперь тип разбирается один раз в `try`, при отказе режим снимается и клик поглощается — ровно как в `onCommand()`
* **Проверено, но не менялось** (и почему): `modules/admin/*` — `AdminForceOwner` (id-ветка, `saveNow`, `null`-действие, снятие прежних действий), `AdminDump` (потоки открываются до `createNewFile()`, недописанный файл удаляется), `AdminView` (мир защиты, `InventoryHolder`), `AdminQuery` (обе ветки под проверкой `database`/`getConnection()`, `closeQuietly` для statement и ResultSet, `precache()` после UPDATE/DELETE), `AdminPurge`/`AdminPurgeBanned` (`indexOfFlag`, `splitLiteral`, `isSafePlayerName`, оба формата ban-листа, `reader.close()`), `AdminRemove`, `AdminExpire` (порог `long`, `time <= 0`), `AdminCache`, `AdminFlush`, `AdminLocale`, `AdminReload`, `AdminReport`, `BaseAdminModule`, `AdminSkel`; `util/matchers/*` (`DoorMatcher` — модовые двери по id и биту `0x8`, границы `y`, `doorHeights`; `WallMatcher.matchesAttachment` — значения, а не биты, маска `0x3` у trap door; `DoubleChestMatcher`, `GravityMatcher`); `util/ProtectionFinder` (`reset()` чистит `matchedProtection`, `baseBlock == null` в `fullMatchBlocks`/`getProtectionMatchers`, `null`-база в `tryLoadProtection`); `util/UUIDRegistry` (`unresolvedNames`/`unresolvedUUIDs`, отказ сети ≠ «аккаунта нет», `normalizeUUID`, `storageKeys`), `util/NameFetcher`, `util/UUIDFetcher` (таймауты, закрытие потоков, `toUUID`), `util/TimeUtil` (`parseTime`/`durationToString`), `util/ProtectableEntities`, `util/ProtectionConfigurationCache`, `util/Statistics` (`AtomicLong`, `cachePercentFilled`), `cache/LRUCache`, `cache/WeakLRUCache` (очередь ссылок, `removeEldestEntry`); `scripting/ModuleLoader` (снимок списка в `dispatchEvent`, `reportedFailures`, обход всей иерархии в `doesObjectOverrideMethod`, `shutdown`/`removeModules` чистят `fastModuleCache`); `model/LWCPlayer` (все делегирующие методы под проверкой `player != null`, `ConcurrentHashMap` для действий/режимов/доступных защит); `model/Flag.decodeJSON` (диапазон `ordinal`); `util/config/Configuration|ConfigurationNode|ConfigUpdater` (обновлятор пишет файл только при реальном изменении, `getKeys()` на скаляре, `read()` чистит кэш); `migration/DatabaseMigrator` (commit на таблицу, rollback в `catch`, `autoCommit` возвращается в `finally`); `io/BackupManager` (проверка второго соединения) и `io/Backup|Restorable*` — читались ранее
* **Тесты:** новый `UpdaterFileTest` (равные файлы дают равный `hash`; разные локации — разные; `null`-локация не бросает и не «равна» настоящей; посторонний объект и `null` не равны) и `LocaleClassLoaderTest` (локаль находится в папке с `#`, `?` и `%`; отсутствующая локаль — честный `null`); новый `AdminSecondConnectionTest` (скан исходника: `connect()` второго хэндла стоит в `if`, отказ сообщается в `BackupManager` и `AdminCleanup`; в `run()` чистки проверка главного хэндла идёт до чтения счётчика) и `CreateTypeGuardTest` (`matchType` бросает на неизвестном типе, знает `reserved1`/`reserved2`, которые обработчик создания не создаёт). Сборка и весь набор — CI

### 4.6.19
Аудит `modules/pluginsupport`, `modules/economy`, листенеров и перегрузок `LWC`, принимающих блок. Три ошибки: доступ к защите выдавался по порядку обхода `HashSet`, из четырёх `null`-проверок «дай блок» стояли только одна, а предупреждение о скидке печаталось при каждой регистрации.

* **FIX** (`modules/pluginsupport/Towny.java`): **доступ к защите зависел от порядка обхода `HashSet`.** Защиту можно выдать сразу нескольким городам (`/cmodify t:TownA t:TownB`), а `onAccessRequest()` шёл по `protection.getPermissions()` — это `HashSet`, порядок обхода не определён — и записывал ответ **каждого** права прямо в событие: город, жителем которого игрок является, ставил `PLAYER`, а следующий город, где его нет, ставил назад `NONE`. Один и тот же сундук открывался до перезапуска и переставал после, а `/cmodify` на три города отвечал по-разному от запуска к запуску. Теперь уровень собирается в локальную переменную и только повышается (`Towny.raise()`), как это уже делает `WorldGuard`; право может лишь добавить доступ, но не отобрать данный другим. Уровень самой записи ограничивает, что она может выдать (запись `PLAYER` не даёт `ADMIN`, даже если игрок — мэр), а запись без сохранённого уровня читается как обычное разрешение — так же, как её читает `Permission.decodeJSON()`. Пустые имена игрока/города пропускаются вместо исключения внутри `hasResident()`
* **FIX** (`lwc/LWC.java`): **четыре перегрузки «дай блок» проверяли `null` по-разному — в трёх из них не проверяли вовсе.** Bukkit отвечает `null` для блока в выгруженном чанке и для блока из только что выгруженного мира, а вызывающие передают его как есть. `isProtectable(Block)` разыменовывал блок на каждой координате каждой защиты в `/lwc admin rebuild`; `canAdminProtection(Player, Block)` — тоже, хотя соседний `canAccessProtection(Player, Block)` такую проверку имеет; `resolveProtectionConfiguration(BlockState, String)` — тоже, хотя перегрузки `(Block)` и `(Material)` отвечают глобальным значением по умолчанию. Теперь `canAdminProtection` отвечает `false` (он решает, можно ли **менять** замок, а нечитаемый блок — не доказательство права), остальные три отвечают тем же «здесь ничего нет», что и их собратья
* **FIX** (`lwc/LWC.java`): **`isProtectable(BlockState)` не проверял `protections.disabledWorlds`.** Проверка была только в перегрузке `(Block)`, а `BlockState`-вариант — это путь, которым `ProtectionFinder` набирает свои protectables: у сломанного двойного сундука вторая половина в мире, где LWC выключен, всё ещё считалась «защищаемой» и ей предлагался замок
* **FIX** (`modules/economy/EconomyModule.java`): **предупреждение «старше N записей истории не учтено» печаталось всегда.** `countDiscountedProtections()` логировал его в конце каждого вызова — в том числе когда скан дочитал историю до конца. Игрок с тремя записями получал это сообщение за каждый поставленный сундук, а настоящая причина (история усечена) уже сообщается в загрузчике, где она и видна. Из счётчика предупреждение убрано. Там же `loadTransactions()` брал обёртку `lwc.wrapPlayer()` без проверки на `null` (так отвечает консоль и ушедший игрок) и падал на `getRelatedHistory()` посреди обработки регистрации, пока скидка активна; теперь он ещё и уважает свой аргумент `limit`
* **Проверено, но не менялось** (и почему): `modules/pluginsupport/Towny` (`onRegisterProtection`: `townyBorders`, `IncompatibleClassChangeError` → рефлексия `TownyUniverse.getWorld`, `trigger()` на неразборчивом мире, `world.isUsingTowny()`, `Coord.parseCoord`) и `WorldGuard` (`instanceof`-проверка плагина, `#this`/`#index` в ACL, регион с миром через `:` , `regionManager == null`, `canBuild`) — сверены с апстримом, отличаются только уже сделанными правками; `listeners/LWCServerListener` (`removeModules()` на отключении плагина, `AuthGate.reset()`); `listeners/LWCEntityListener` (`onVehicleDestroy`/`onVehicleEnter` через `ProtectableEntities`, `entityInteract`/`entityBreakDoor` с guard'ом на `LWC.ENABLED`, `onEntityExplode`/`onEntityExplodeMonitor`, рефлексия CreeperHeal); `listeners/LWCBlockListener` (авторегистрация: `isLoginMissing`, `autoRegister`, `lwc.create.*`/`lwc.noprotect`, двойной сундук, поршни); `modules/economy/EconomyModule` целиком (снимок `Cache`/`priceCache` под `synchronized`, `sweepPriceCache()`, ключ `cacheKey()` для entity-защит, `isRefundable()`, проверка банка сервера, `resolveDouble()`/`resolveValue()` с сортировкой по группам, `discountType()`, `map()` без записи значения по умолчанию в конфиг); `integration/permissions/*` (`SuperPermsPermissions` — отрицательные узлы, вложенные `group.a.b`, регистр; `VaultPermissions`/`PEXPermissions`/`BukkitPermissions` с откатом на SuperPerms, `bPermissions`); `LWC.sendLocale` (отсутствующий парсер, отменённое событие, `null`/`"null"`-строка), `LWC.removeModes`, `LWC.destruct` (`databaseThread`/`physicalDatabase` null-safe), `LWC.findProtection` ×4, `LWC.reportInternalError`, `LWC.materialToString`
* **Тесты:** новый `TownyAccessLevelTest` (5: город, где игрок не живёт, не отбирает доступ другого; выигрывает наибольший уровень; запись `PLAYER` не выдаёт `ADMIN`, запись `NONE` не выдаёт ничего; запись без уровня читается как `PLAYER`; `null` безопасны) новый `LwcOverloadGuardTest` (скан исходника: все четыре перегрузки отвечают до разыменования параметра, обе `isProtectable` чтят `disabledWorlds`) и две новые проверки в `EconomyHookSourceTest` (счётчик скидки больше не предупреждает о якобы усечённой истории; загрузчик переживает `null`-обёртку и соблюдает `limit`). Сборка и весь набор — CI

### 4.6.18
Аудит `modules/admin` (остаток), `model/Protection`, `cache` и хвост `sql` (`doUpdate301`–`doUpdate400_6`, `removeAllProtections`, `precache`). Две ошибки — обе в `onEnable()`: плагин вставал «загруженным», хотя слушателей не было вовсе, и оставался без единого сообщения, если jar не читался.

* **FIX** (`lwc/LWCPlugin.java`): **сбой регистрации слушателей молчал, а вместе со слушателем пропадала защита сундуков.** `registerEvents()` стоял внутри `try { ... } catch (NoSuchFieldError e) { }`: на сервере, чей Bukkit не совпадает с тем, под который собрана сборка (у `Material`/`EntityType` нет нужного поля, `NoSuchFieldError` летит изнутри обработчиков), исключение проглатывалось без единой строки в логе — и пропадали **все четыре** регистрации сразу, потому что они стояли одним блоком. Плагин отвечал «загружен», база читалась, `/lwc info` работал, а блок-листенера не было: любой игрок открывал любой запертый сундук, и сказать об этом было некому. Теперь каждый слушатель регистрируется отдельно (`registerListener()`), первая ошибка запоминается и печатается с классом и сообщением, остальные листенеры продолжают работать. Если не удалось зарегистрировать **блок-листенер** — тот, что собственно охраняет блок, — LWC отключается с внятным сообщением `startup.listeners.failed` вместо того, чтобы изображать охрану: молчаливо открытые сундуки хуже честно выключенного плагина. Потеря остальных сообщается как `startup.listeners.partial`, и плагин остаётся включённым
* **FIX** (`lwc/LWCPlugin.java`): **нечитаемый jar оставлял плагин вообще без сообщений.** В `loadLocales()` ветка `catch (IOException e)` только писала в лог и делала `return` — `messageParser` оставался `null`, `onEnable()` продолжался, и дальше **каждое** сообщение отвечало «the locale files could not be loaded, see the server log» (а имена типов, `/lwc info`, `/lwc info`-тип, notice'ы падали на сырые значения). При этом английский бандл лежит в том же самом jar, а class loader его уже открыл. Теперь при `IOException` бандл читается через `getResourceAsStream("/lang/lwc_en.properties")` (`loadDefaultFromClassLoader()`), в лог уходит `startup.locale.fallback-default`, и сервер получает нормальные английские сообщения вместо потока заглушек. Если не нашёлся даже этот файл (сборка без `lang/`), парсер остаётся `null` — как и было задокументировано в `hasMessageParser()`, и все вызывающие места его проверяют
* **Проверено, но не менялось** (и почему): `model/Protection.java` целиком (`equals`/`hashCode` по id/x/y/z/owner/world, `historyLoaded`, потокобезопасный `historyCache`, `convertPlayerNamesToUUIDs`, `getRelatedHistory()` возвращает копию, `isBlockInWorld()` отвечает `true` для выгруженного мира и модовых блоков, `remove()`/`save()`/`saveNow()` переживают `null`-хендлы, `getBukkitWorld()` на пустом списке миров, `radiusRemoveCache()`, `toString()`/`typeToString()` с `null`-типом и `durationToString`); `cache/ProtectionCache.java`, `cache/LRUCache.java`, `cache/WeakLRUCache.java` (`removeProtection` чистит `byCacheKey`, `addKnownNull(null)`, `adjustCacheSizes()` не сплющивает `byKnownNulls`/`byEntity`, `processQueue()`); `sql/PhysDB.doUpdate301`–`doUpdate400_6` (`isTableMissing`, `addColumnForStep`/`dropColumnForStep` с сообщением драйвера, `removeLegacyFlagsColumn()` + `isUnsupportedAlter()`, `LEGACY_FLAGS_CONVERTED`, `writeConvertedRights`); `removeAllProtections()` (history → INACTIVE, счётчик, `invalidateLimitCounts`, `null`-connection); `precache()`/`clearCacheSafely()`/`fillCacheSafely()`; `modules/admin/*` — `AdminPurgeBanned` (оба формата ban-листа, `isSafePlayerName` перед конкатенацией SQL), `AdminCleanup` (батчи, последний неполный, `resolveProtection == null`, закрытие курсора до DELETE, чистка кэша на главном потоке), `AdminRebuild` (`conversionRatio` вместо NaN, неоднозначный мир в лог, `null`-хендл в середине), `AdminReport`, `AdminBackup`, `AdminCache`, `AdminClear`, `AdminExpire`, `AdminFind`, `AdminFlush`, `AdminLocale`, `AdminPurge`, `AdminReload`, `AdminRemove`, `AdminDebug`, `AdminVersion`, `AdminView`, `BaseAdminModule`; `util/Statistics.java` (`AtomicLong`, `getAverage` без деления на 0, `cachePercentFilled`)
* **Тесты:** новый `ListenerRegistrationSourceTest` (в `onEnable()` нет пустого `catch` вокруг `registerEvents()`; каждый из четырёх слушателей регистрируется отдельно; без блок-листенера плагин выключается; ветка `IOException` в `loadLocales()` строит парсер из бандла в jar; все четыре новых ключа есть в обоих console-бандлах). Сборка и весь набор — CI

### 4.6.17
Аудит `io` (остаток), `model`, `sql` и `scripting`: нашлась ошибка конверсии базы LWC3 → LWC4 и пять дефектов вокруг неё.

* **FIX** (`sql/PhysDB.java`, `doUpdate400_2`): **конверсия прав LWC3 → LWC4 сдвигала каждое право на уровень ниже, а отказ превращала в разрешение.** Схемы нумерации у двух версий разные: LWC 3 писал `-1`/`0`/`1` (`AccessRight.RIGHT_NOACCESS`/`RIGHT_PLAYER`/`RIGHT_ADMIN`), а enum LWC 4 — это `NONE`/`PLAYER`/`ADMIN`, то есть `0`/`1`/`2`. Колонка копировалась как есть, поэтому конвертированный игрок получал `NONE` (сундук переставал открываться у того, кому право и выдавали — ровно жалоба «converted rights from LWC 3 were not able to access protections»), конвертированный админ — `PLAYER`, а `-1` отозванной строки вообще выходил за диапазон enum'а, где проверка отвечает `PLAYER`: запрет становился разрешением. Добавлен `accessFromLwc3()` (`-1` → строка пропускается, `0` → `PLAYER`, `1` → `ADMIN`, остальное — повреждённая строка, тоже пропускается)
* **FIX** (`scripting/ModuleLoader.java`): **один упавший модуль лишал события всех следующих.** Весь цикл `dispatchEvent()` стоял внутри одного `try`: первое же исключение выходило из рассылки, и модули за упавшим не получали событие вообще — для `ACCESS_REQUEST` это «никакой другой плагин не может дать доступ», для `SEND_LOCALE` — все сообщения после первого сломавшегося. Теперь каждый модуль вызывается отдельно, ошибка логируется (по одному разу на класс и тип события, а не по строке на каждый клик), а `ModuleException` по-прежнему бросается вызывающему после того, как остальные модули отработали. Список модулей копируется перед обходом — модуль может регистрировать/снимать модули прямо в обработчике
* **FIX** (`scripting/ModuleLoader.java`): **`load()` одного модуля срывал загрузку всех остальных.** `loadAll()` шёл по общему списку с тем же `try` вокруг всего цикла: модуль, бросивший исключение в `load()`, оставлял без инициализации все модули после себя, и в логе не было даже имени виновника. Теперь вызов обёрнут по одному модулю, отказ логируется, а модуль помечается загруженным (иначе каждая перезагрузка снова валила бы тот же список)
* **FIX** (`scripting/ModuleLoader.java`): **модуль с промежуточным базовым классом не получал событий.** `registerFastCache()` собирал методы из **непосредственного** суперкласса модуля: у класса-наследника (`class MyModule extends MyBase`, `MyBase extends JavaModule` — и у LWC-шных `BaseFlagModule`/`BaseModeModule` такая же форма) суперкласс объявляет только свои методы, и переопределённые в модуле обработчики не находились — модуль молча не регистрировался ни на одно событие. Теперь список берётся из интерфейса `Module`, а `doesObjectOverrideMethod()` обходит всю иерархию, кроме самого `JavaModule`/`Module`
* **FIX** (`io/Backup.java`): **счётчик предметов и длина `data` читались без проверки диапазона.** `itemCount` — это `readShort()`: отрицательное значение (цикл не выполнится ни разу) восстанавливало блок молча пустым, а большое уводило чтение за конец записи в соседнюю. У длины `data` ограничения не было вовсе — повреждённая запись могла назвать почти 2 ГиБ, `new byte[dataLength]` пытался их выделить, и `OutOfMemoryError` (это `Error`, его не ловят ни `catch (IOException)`, ни `catch (RuntimeException)`) вылетал из середины `/lwc admin restore`. Оба значения теперь проверяются и отвечают `IOException` с внятной причиной
* **FIX** (`util/TimeUtil.java`, `model/Protection.java`, `modules/history/HistoryModule.java`, `util/Statistics.java`): **длительность форматировалась как абсолютная метка времени.** `timeToString(long)` принимал epoch-секунды и сам вычитал их из «сейчас», а все пять вызовов передавали ему уже готовую **длительность** — она вычиталась второй раз и делилась как timestamp. Два года простоя показывались как «729 days», история транзакции — как число дней от 1970-го, а время работы сервера в `/lwc admin report` вообще совпадало с настоящим только случайно. Добавлен `durationToString()` с теми же единицами, что и у `parseTime()` (год = 31556926 с, месяц = 2629743 с), а `timeToString()` оставлен для меток времени; все вызовы разведены
* **FIX** (`util/Version.java`): у `Version` был `equals()` (через `compareTo()`) без `hashCode()` — две равные версии попадали в разные корзины `HashMap`. Добавлен `hashCode()` по тем же полям
* **Проверено, но не менялось** (и почему): **`Permission.decodeJSON()` читает сохранённый `0` как `PLAYER`, и это правильно** — в этой колонке 0 означает «игрок»: строки, пришедшие из LWC3, несут 0 = player / 1 = admin, а сам LWC 4 пишет только 1 и 2. «Исправление» на `NONE` отозвало бы все права конвертированной базы, поэтому логика оставлена, а на неё добавлен тест с объяснением. `io/RestorableProtection` (проверка ordinal'а типа, JSON `data`, сохранение пароля/entity/дат, `parseCreation` с откатом на 0), `io/RestorableBlock` (проверка мира, `InventoryHolder`, границы слотов), `io/BackupManager` (`inProgress`, `nextFreeFile`, `deletePartialBackup`, отказ на ревизии новее текущей), `sql/Table`, `sql/Column`, `migration/DatabaseMigrator` (транзакция, `rollback`, `autoCommit` обратно в `finally`), `migration/MySQLPost200`, `migration/ConfigPost300` (`splitLiteral`, неизвестный материал, отсутствующий WorldGuard), `modules/setup/DatabaseSetupModule`, `modules/pluginsupport/Towny`/`WorldGuard`, `modules/history/HistoryModule`, `modules/owners/OwnersModule`, `model/ConfirmAction`, `util/Version.parseNumber` — проверены, дефектов нет
* **Тесты:** новые `Lwc3RightsConversionTest` (5: -1/0/1 и мусор, плюс скан исходника — конверсия не читает колонку 3.x как ordinal 4.x), `ModuleDispatchIsolationTest` (упавший модуль не отменяет остальные, `ModuleException` всё равно приходит, обработчик из промежуточного класса регистрируется), `TimeUtilTest` (длительность в годах/месяцах, единственное число, метка времени в прошлом и будущем), `BackupCorruptRecordTest` (отрицательный и запредельный `itemCount`, запредельная длина `data`, нормальный блок по-прежнему читается); `RowJsonDecodingTest` дополнен проверкой «сохранённый 0 — это право игрока». Сборка и весь набор — CI

### 4.6.16
Аудит `util` (остаток), `model`, `scripting` и модулей `admin`, `doors`, `flag`, `modes`, `limits`, `info`, `redstone`, `fix`, `destroy`.

* **FIX** (`util/UUIDRegistry.java`): **ответ обратного запроса к Mojang выбрасывался, а не кешировался.** `getName(UUID)` ходил в `NameFetcher` и возвращал имя, никак его не запомнив: следующее `/lwc info`, следующая строка `/lwc history`, колонка владельца следующей защиты — снова сетевой запрос за тот же UUID, **на главном потоке**. Теперь найденное имя попадает в `UUIDToNameCache`
* **FIX** (`util/UUIDRegistry.java`): **UUID, которого нет у Mojang, перезапрашивался бесконечно.** Для обратного направления не было «отрицательного» кеша — а на offline-mode серверах его нет ни у кого, т.е. это был запрос на каждое сообщение. Добавлен `unresolvedUUIDs`, по образцу `unresolvedNames`; `updateCache()` снимает метку, чтобы игрок, которого позже увидели, снова разрешался
* **Проверено, но не менялось** (и почему): `ModuleLoader` (кеш по полному имени класса, `shutdown()`/`removeModules()` чистят `fastModuleCache`, `dispatchEvent` бросает `ModuleException` — его ловят `LWC.load()` и `reloadDatabase()`), `SimpleMessageParser` (кеш ключей ограничен `BIND_CACHE_LIMIT`, `null`-бинды и оборванный список аргументов переживает), `Configuration`/`ConfigurationNode`/`ConfigUpdater`/`ConfigLocale` (`save()` только при реальном изменении, `cache.clear()` на любую запись, битый YAML и сломанная вложенность не валят старт), `DatabaseThread` (`volatile` на `running`/`lastFlush`, переподключение только после `markStarted()`), `Statistics`, `Version`, `Tuple`, `SetUtil`, `ProtectableEntities`, `ProtectionFinder`, все четыре matcher'а (`DoorMatcher.isModdedDoor`/`getBottomHalf`/`isDoorPair`, `WallMatcher.matchesAttachment` сравнивают значения, а не биты), `Protection`/`History`/`LWCPlayer`/`Permission`/`Flag` (`decodeJSON` с range-проверкой, `equals`/`hashCode` согласованы, `getMetadata()` не отдаёт `null`), `AdminCleanup`/`AdminRebuild`/`AdminClear`/`AdminExpire`/`AdminFlush` (все — с проверкой `getPhysicalDatabase() == null`, тяжёлое — в async), `DoorsModule` (задача сверяет `typeId`, trap door не трогает блок сверху), `MagnetModule` (задача снимается по `taskId`, `null`-блок и выгруженный мир переживаются), `DropTransferModule`, `LimitsV2` (regex-разделитель правлен, нечисловые лимиты логируются и пропускаются), `BaseFlagModule`, `InfoModule`, `RedstoneModule`, `FixModule`, `DestroyModule` — дефектов не найдено
* **Тесты:** `UUIDFetcherTimeoutTest` дополнен проверкой, что `getName(UUID)` кеширует найденное имя **до** возврата и что неизвестный UUID запоминается снимаемой меткой. Сборка и весь набор — CI

### 4.6.15
Аудит `create`, `modify`, `entities`, `credits`, `pluginsupport` и обратного разрешения UUID → имя. Четыре дефекта, из них один — того же класса, что и в 4.6.11, но в противоположном направлении.

* **FIX** (`util/NameFetcher.java`): **у обратного запроса к `sessionserver.mojang.com` не было ни одного таймаута.** Ровно тот же дефект, что у `UUIDFetcher` в 4.6.11, только в другую сторону: `UUIDRegistry.getName()` вызывается из `/lwc history`, `/lwc info` и при выводе владельца любой защиты — то есть из **главного потока**. По умолчанию `URLConnection` ждёт бесконечно, так что хост, принявший соединение и переставший отвечать, замораживал весь сервер. Теперь `connectTimeout`/`readTimeout` по 5 с, той же константой, что и в `UUIDFetcher`
* **FIX** (`modules/create/CreateModule.java`): **регистрация падала на `getUniqueId().toString()`.** Здесь `player` — это `LWCPlayer`, а его `getUniqueId()` отвечает `null`, если обёрнутый `Player` уже ушёл (и на серверах без UUID): `toString()` бросал `NullPointerException` из середины регистрации — блок оставался незапертым, и игроку ничего не говорилось. Теперь ключ владельца вычисляется один раз, с откатом на имя; `PhysDB.registerProtection()` всё равно нормализует имя через `UUIDRegistry.toStorageKey()`, так что запись получается та же
* **FIX** (`modules/modify/ModifyModule.java`): **отказ в доступе не снимал действие `/cmodify`.** Все остальные выходы обработчика вызывают `removeModes()`, эта ветка возвращалась с заряженным действием — и следующий клик игрока в любом месте съедался как ещё одна попытка смены прав на тот блок
* **Проверено, но не менялось** (и почему): `LWC.canAdminProtection()`/`canAccessProtection()` и `LWCBlockListener`/`EntityModule` вызывают `getUniqueId().toString()` на настоящем `Player`, где UUID никогда не `null` — варианты «на всякий случай» были написаны, признаны избыточными и откачены до коммита. `CreditsModule` (поток гасится по `running`/`current`, а не по `LWC.ENABLED`), `WorldGuard`/`Towny` (проверки на `null` для плагина, мира, региона, `LocalPlayer`, города и мэра), `ProtectionConfigurationCache` (`ConcurrentHashMap`, отдельный маркер для «не настроено»), `StringUtil` (`encrypt`/`transform`/`capitalizeFirstLetter` переживают `null`), `StopWatch`, `EntityModule` (событие регистрации, лимиты, откат на имя в `registerEntityProtection`) — проверены, дефектов нет
* **Тесты:** новый `RegistrationOwnerKeyTest` (скан исходника: `CreateModule` вычисляет ключ владельца один раз и не вызывает `getUniqueId().toString()` напрямую; отказ в доступе в `ModifyModule` снимает действие рядом с сообщением) и новая проверка в `UUIDFetcherTimeoutTest` — `NameFetcher` ставит оба таймаута **после** `openConnection()`. Сборка и весь набор — CI

### 4.6.14
Аудит `confirm`, `history`, `info`, `owners` и `free`. Нашлось восемь дефектов; самый заметный — инструмент истории показывал чужие миры.

* **FIX** (`model/ConfirmAction.java`): **падение внутри callback'а `/lwc confirm` уходило в лог как внутренняя ошибка, а игрок не получал ничего.** `ConfirmModule` снимает действие **до** запуска callback'а (чтобы повторный `/lwc confirm` не запустил разрушительную команду второй раз) и затем вызывает `onConfirm()`. Всё, что callback бросал, выходило из обработчика команды наружу: игрок ничего не видел, и повторить было нельзя — действие с callback'ом уже удалено. Теперь `onConfirm()` ловит `RuntimeException`, передаёт его в `reportInternalError(...)` и не даёт событию упасть. Заодно `null`-callback больше не падает NPE
* **FIX** (`modules/history/HistoryModule.java`): **инструмент истории показывал транзакции защиты из другого мира.** Таблица `history` не хранит мир — только `x/y/z`, — и поиск шёл строго по координатам. Игрок, кликнувший по незащищённому блоку в одном мире, получал историю защиты, стоящей по тем же координатам в **другом** мире, а проверка владельца ниже честно отвечала «не ваше» — то есть инструмент выглядел сломанным. Теперь `historyTool()` получает мир (из клика или из `protection.getWorld()`) и фильтрует строки: строка, чья защита ещё существует и находится в другом мире, отбрасывается; строка без защиты (её и снесли — за этим инструмент и нужен) остаётся
* **FIX** (`modules/history/HistoryModule.java`): инструмент **писал номер следующей страницы через устаревшую ссылку** на действие. `getAction()` отдаёт живой объект, а игрок может перепечатать `/lwc history` или `/lwc confirm`, пока инструмент работает: запись в старую ссылку возвращала действие, которое только что сняли, и инструмент оставался заряженным со случайным номером страницы. Теперь действие перечитывается через `getAction()` непосредственно перед записью и `null` просто пропускается
* **FIX** (`modules/history/HistoryModule.java`): мёртвая проверка `page < 0` — отрицательное и нечитаемое значение уже приводилось к `0` выше, так что половина условия не могла сработать. Условие сокращено до настоящего (`page >= size`) с комментарием
* **FIX** (`modules/owners/OwnersModule.java`): **каждая страница списка прав перечитывала весь префикс списка.** Цикл шёл `index < max`, где `max = start + RESULTS_PER_PAGE`, то есть на странице 100 он перебирал 1500 элементов, чтобы напечатать 15, и на каждом сравнивал абсолютный индекс с общим числом прав. Теперь обходятся ровно строки текущей страницы: `min(RESULTS_PER_PAGE, numRights - start)`. Заодно `page` нормализуется уже в команде — раньше в действии сохранялось `0` или `-4`, и «исправлялось» это только при клике
* **FIX** (`modules/info/InfoModule.java`): `/lwc -i <что-то ещё>` (в том числе `/lwc info History` с заглавной) **молча ничего не делал**: флаг распознан, команда отменена, ветки нет — ни сообщения, ни подсказки. Теперь в этой ветке печатается `sendSimpleUsage`
* **FIX** (`modules/free/FreeModule.java`): **отказ в доступе не снимал заряженное действие `"free"`.** Все остальные выходы обработчика его снимают, а эта ветка возвращалась с действием в списке — следующий клик игрока в любом месте засчитывался как ещё одна попытка снятия защиты с того, во что он попал
* **FIX** (`modules/free/FreeModule.java`): `/lwc -r allprotections` **удалял защиты из живого результата запроса**: цикл шёл по списку, который вернула `loadProtectionsByPlayer()`, и на каждой итерации делал `DELETE` плюс запись истории. Теперь список копируется в `ArrayList` до цикла, а перебор не зависит от того, что происходит с базой во время удаления (перекрывающийся `/lwc admin purge` того же игрока — ровно этот случай)
* **Проверено, но не менялось:** `fullRemoveProtections()` (батчи по 10000 id) — открытие батча и его сброс согласованы; проверено моделированием на 1, 2, 9999, 10000, 10001, 20000 и 20001 элементах, синтаксически битого `IN (...)` не возникает. Первая версия «исправления» этого места была основана на неверной предпосылке и откачена до коммита. `UnlockModule` (сравнение пустого пароля, `null` из `getAction`), `InfoModule` (парсер локалей, `null`-протекция), `AdminExpire` (порог в `long`, отрицательное время) — проверены, дефектов нет
* **Тесты:** новые `HistoryWorldFilterTest` (мир передаётся из обоих путей клика, `historyTool()` его применяет, строка без защиты не отбрасывается, плюс юнит-проверка фильтра на трёх строках) и `ConfirmActionGuardTest` (callback обёрнут в `try`, ошибка уходит в `reportInternalError`, `null`-callback безопасен, действие снимается **до** запуска). Сборка и весь набор — CI

### 4.6.13
Аудит `limits`, `modes`, `doors`, `flag` и слушателей. Волна дала двадцать две правки; главная — кэш, который читали из двух потоков.

* **FIX** (`modules/limits/ProtectionCountCache.java`): **кэш счётчиков лимитов читался и писался из двух потоков без синхронизации.** Это обычный `HashMap`. Главный поток читает и правит его на каждой постановке блока, а массовые команды (`/lwc admin clear`, `cleanup`, `purge`, восстановление из бэкапа) удаляют строки в **асинхронной** задаче и оттуда же вызывают `precache()` / `refreshProtectionCount()`, то есть чистят эту карту. Два потока на одной карте — это или бесконечный цикл внутри `resize()`, или потерянная запись, а потерянная запись значит, что лимит проверяется по счётчику, которого больше нет. Все методы, трогающие карту, теперь `synchronized`; внутренний обход устаревших записей остался без второго захвата монитора, потому что вызывается только из `put()` под тем же локом
* **FIX** (`modules/limits/LimitsV2.java`): **счётчик читался из базы даже когда лимита нет.** `hasReachedLimit()` сначала выполнял `SELECT COUNT(*)`, а потом сравнивал с лимитом. В поставляемом `limitsv2.yml` ответ по умолчанию — `unlimited`, то есть **на каждый** поставленный блок шло по одному `COUNT(*)` за `default` и ещё одному за конкретный блок, при том что ограничения нет вообще. Теперь проверка `>= UNLIMITED` идёт первой и запрос не выполняется. Именно это — нагрузка из #618/#734/#795, в модуле, который после `LimitsModule` так и остался без кэша
* **FIX** (`modules/limits/LimitsModule.java`): **`master` подставлялся внутрь цикла по группам.** `resolveString()`/`resolveInteger()` ходили по группам игрока через `map()`, а `map()` при отсутствии узла отвечает значением `master.<node>`. Первая же группа без своего лимита завершала поиск значением `master`, и **какая** группа победит, зависело от порядка, в котором плагин прав вернул `getGroups()`: группа, у которой лимит задан, могла быть пропущена целиком. В `resolveInteger()` это ещё и ломало сравнение «лучший из групп»: оно сравнивало группы с `master` в произвольном порядке. Теперь внутри цикла читается только собственный узел группы, а `master` — один раз после цикла, где это и видно
* **FIX** (`modules/limits/LimitsModule.java`): `hasReachedLimit()` **падал на `null`-блоке** — `LimitsV2.sendLimits()` передаёт `null` в качестве материала для строки `Default:`, и разыменование блока вылетало наружу из `/climits` и из `/lwc setup limits`. Теперь `null`-игрок или `null`-блок сразу дают «лимит не достигнут»
* **FIX** (`modules/limits/LimitsV2.java`): **подсекция в `limitsv2.yml` выглядела как лимит.** YAML не типизирован: одна строка с неверным отступом превращает следующий лимит в подсекцию, `getKeys()` перечисляет её как обычный ключ, а `getString()` на карте отдаёт её `toString()` — `{default=unlimited}`. Теперь такая запись пропускается с внятным сообщением про отступы, а не как «expected a number»
* **FIX** (`modules/limits/LimitsV2.java`): **пустые `catch (NullPointerException)` при загрузке.** Два цикла (`players`, `groups`) ловили NPE от `getKeys()` и глушили его. Заодно глушился **любой** NPE из `findLimits()`: сломанная секция игрока или группы пропускалась без единой строки в логе. Теперь `keysOrEmpty()` возвращает пустой список для отсутствующей секции, а настоящие ошибки видны
* **FIX** (`modules/flag/MagnetModule.java`): **магнит не переживал `/lwc admin reload`.** Радиус, чёрный список, `perSweep` и `enabled` копировались в поля ровно один раз, в `load()`, и там же планировалась повторяющаяся задача. Перезагрузка не применяла изменённый радиус, а при `magnet.enabled: false` на старте задача не создавалась вовсе — включить магнит можно было только перезапуском сервера. Теперь настройка перечитывается по `LWCReloadEvent`, а задача перезапускается с отменой прежней (`taskId`), иначе два обхода качали бы одну очередь вдвое быстрее, чем разрешает `perSweep`
* **FIX** (`modules/flag/MagnetModule.java`): обход очереди **вынимал предмет и тут же ронял его обратно**, если блока-магнита уже нет (чанк выгружен: `protection.getBlock()` ответил `null`). `depositItems()` на таком блоке отвечает «не положено», предмет удалялся и снова дропался — цикл удаления/дропа на каждый обход, пока мир не загрузится. Теперь узел проверяется до работы, и при отсутствии блока предмет просто остаётся лежать. Заодно троттлинг `perSweep` проверяется **до** обработки (раньше обрабатывался один лишний предмет), а необработанные узлы возвращаются в очередь, а не теряются
* **FIX** (`modules/doors/DoorsModule.java`): **плита-дверь (trap door) переключала блок над собой.** `changeDoorStates()` после смены данных всегда проверял «верхнюю половину» через `isValid()`, а `isValid()` истинно для всего из наборов дверей: trap door, у которой сверху стоял забор-калитка, переключала эту калитку при каждом открытии. Теперь для trap door верхняя половина не трогается — она у него одна
* **FIX** (`modules/doors/DoorsModule.java`): **отложенное автозакрытие работало по устаревшему блоку.** `Block` — это только координаты, поэтому задача через `interval` секунд переключала `0x4` у того, что стоит на этих координатах сейчас: дверь сломали и поставили обычный блок — он «открывался». Теперь на момент планирования запоминается id блока, и задача выходит, если он изменился. `doors.action` тоже перечитывается по `LWCReloadEvent`; остальные настройки модуля читались на каждом клике, а эта — только в `load()`
* **FIX** (`modules/modes/DropTransferModule.java`): **цель переноса могла перестать быть контейнером.** Игрок выбирает цель кликом по сундуку, но между выбором и дропом сундук могут сломать. `depositItems()` на не-контейнере честно отвечает «всё осталось», поэтому вещи не терялись — но игрок получал «сундук полон» вместо «сундука больше нет», и режим продолжал указывать в пустоту. Теперь проверяется `InventoryHolder`, предметы возвращаются с отдельным сообщением `lwc.dropxfer.notacontainer`, а режим выключается
* **FIX** (`modules/modes/DropTransferModule.java`): **пустые `catch (Exception)` вокруг проверок Heroes и MobArena.** Эти проверки — единственное, что мешает переносить вещи **из боя** и из арены. Проглоченное исключение означало: проверка не работает, перенос идёт, и нигде об этом ни слова. Теперь сбой сообщается один раз на плагин (в `onDropItem` это вызывается на каждый выпавший предмет, поэтому — по одному предупреждению, а не по одному на предмет)
* **FIX** (`listeners/LWCBlockListener.java`): **рост структуры молча пропускался без базы.** При `physicalDatabase == null` цикл проверял `isProtectable` и на каждой итерации получал `null` — то есть дерево, выросшее в защищённый сундук, не отменялось, и в логе не было ни строки. Теперь событие отменяется и пишется одно предупреждение: лучше отказать в росте, чем потерять защиту
* **FIX** (`listeners/LWCBlockListener.java` + `lwc/LWCPlugin.java`): **`optional.blacklistedBlocks` не перечитывался.** Список разбирался один раз в конструкторе слушателя, поэтому правка списка в `core.yml` требовала перезапуска сервера, хотя `/lwc admin reload` перечитывает остальной конфиг. Слушатель теперь хранится в поле (`getBlockListener()`), а `LWC.reload()` вызывает его `loadAndProcessConfig()`
* **FIX** (`modules/debug/DebugModule.java`): в `/lwc debug` вывод читался как `lwc.protect: null`, когда ключа `yes`/`no` нет в локали — то есть выглядело как нерешённое право, а не как отсутствующий перевод. Теперь подставляется слово `yes`/`no`, а сами сообщения перечитываются по `/lwc reload` (раньше они копировались в поля в `load()` и после исправления перевода оставались старыми до перезапуска)
* **FIX** (`modules/flag/BaseFlagModule.java`): два выхода из обработки флага (`!canAdmin()` и неизвестный `type`) **не снимали выставленное действие**. `"flag"` оставался в списке действий игрока, и слушатель продолжал глотать его правые клики как «взаимодействие с флагом» до чего-то ещё, что очистит список. Остальные выходы его очищали — эти два нет
* **FIX** (`modules/fix/FixModule.java`): то же самое у `/lwc fix` — при отсутствии прав администратора или без блока (выгруженный мир) действие `"fix"` оставалось висеть и съедало следующий клик
* **FIX** (`modules/destroy/DestroyModule.java`): `protection.isOwner()` вызывался **до** проверки на `null`, поэтому событие разрушения без защиты (её сняли соседним обработчиком в том же ломании блока) вылетало `NullPointerException` вместо того, чтобы просто не трогать блок. Заодно убраны два мёртвых `protection != null` в тернарниках
* **FIX** (`modules/redstone/RedstoneModule.java`): обход `finder.getBlocks()` не проверял ни `null` у самого списка, ни `null` у элементов, а `getType()` на таком элементе вылетал наружу из события редстоуна — то есть из обновления блока, которое его подняло
* **FIX** (`lwc/LWC.java` + `modules/redstone/RedstoneModule.java`): `findPlayer(x...)` **не учитывал мир**. Он перебирает всех онлайн-игроков и сравнивает «сырые» координаты блоков, поэтому игрок, стоящий по тем же `x/y/z` в другом мире, считался нашедшимся — и **его** права решали, сработает ли нажимная плита в этом мире. Добавлена перегрузка `findPlayer(World, ...)`; старая сохранена и делегирует с `null` (любой мир)
* **FIX** (`modules/setup/LimitsSetup.java`): `/lwc setup limits g:Admins ...` писал секцию **с тем регистром, как набрано**, а `LimitsV2` хранит группы в нижнем регистре. Рядом с существующей `groups.admins` появлялась `groups.Admins`, лимиты применялись, но старая секция оставалась — и следующая правка любой из них выглядела как «не применилось». Теперь имя группы ищется без учёта регистра (как у игроков), а новая секция создаётся в нижнем регистре
* **FIX** (`modules/admin/AdminFind.java`): **проверка переполнения проверяла не то умножение.** `(long)(page - 1) * perPage` приводился к `long` только для проверки, а само смещение считалось в `int` — большая страница заворачивалась в отрицательный `start` уже **после** пройденной проверки. Теперь `start` формируется и хранится в `long`, а `ceil` тоже `long`
* **Проверено, но не менялось:** `LimitsV2` передаёт в `PhysDB.getProtectionCount()` **имя** игрока — это не дефект: `playerClause()` строит условие через `UUIDRegistry.storageKeys()`, то есть ищет и по UUID, и по имени, поэтому строка владельца находится в обеих формах. `LWCPlayerListener.onPlayerInteract()` вызывает `getActionNames()` до проверки `isCancelled()` — тоже не дефект: метод отдаёт дешёвую копию `ConcurrentHashMap`, а не ходит в базу; комментарий про мёртвую ветку `catch (NullPointerException)` вокруг `block.getState()` оставлен как есть, `block` действительно уже проверен на `null`, но `getState()` у сторонних реализаций бросает именно NPE
* **Тесты:** новые `LimitsReloadSourceTest` (скан исходника: группа не читается через `map()` внутри цикла и `master` остаётся доступен; `unlimited` проверяется **до** `getProtectionCount()`), `ProtectionCountCacheThreadSafetyTest` (все методы, трогающие карту, `synchronized`; внутренний обход не стал отдельной точкой входа без лока) и `ModReloadSourceTest` (`MagnetModule` и `DoorsModule` реагируют на reload, обход магнита не удаляет предмет до проверки блока). Сборка и весь набор — CI

### 4.6.12
Аудит админ-команд (`modules/admin`). Три дефекта: два про «команда сказала, что сделала», один про заморозку сервера.

* **FIX** (`modules/admin/AdminForceOwner.java`): **смена владельца сохранялась в очередь, а не в базу.** Ветка `/lwc admin forceowner <Player> <ID>` вызывала `Protection#save()`, а он только ставит `modified` и кладёт объект в `DatabaseThread.updateQueue`: сброс на диск идёт по своему расписанию. Команда отвечала «владелец сменён», а строка в базе ещё какое-то время принадлежала прежнему игроку — и всё, что прочитало её из базы (другой сервер в сети, `/lwc admin query`, перезапуск до сброса), видело старые права. Теперь `saveNow()`, как в остальных админ-командах, которые пишут строку
* **FIX** (`modules/admin/AdminForceOwner.java`): то же самое в режиме клика (`/lwc admin forceowner <Player>`, затем ПКМ по защите) — `setOwner()` + `save()`. Теперь `saveNow()`
* **FIX** (`modules/admin/AdminRebuild.java`): **пересборка могла запереть блок не в том мире.** Мир в истории не хранится (таблица `history` — только `x/y/z`), а старый код возвращал **первый** подходящий блок среди всех миров и создавал защиту именно в нём: пересборка сундука из Нижнего мира запирала блок с теми же координатами в обычном мире, а сам сундук оставался без защиты. Убрать неоднозначность нельзя — данных для этого нет; вместо молчаливого выбора неверного мира команда теперь **пишет в лог** все миры, где по этим координатам есть защищаемый блок, и какой из них выбран
* **FIX** (`modules/admin/AdminClear.java`): **`/lwc admin clear protections` работал в главном потоке.** Команда выполняла `UPDATE` статусов истории и `DELETE` всей таблицы защит прямо в тике, который доставил сообщение: на заполненном сервере это заморозка на секунды, вплоть до срабатывания watchdog. Теперь оба запроса идут в асинхронной задаче, а сообщение об успехе отправляется уже после перестройки кэша
* **FIX** (`modules/admin/AdminClear.java`): **`/lwc admin clear rights` строил объект `Protection` на каждую строку.** Ветка читала **всю** таблицу через `loadProtections()` и писала каждую защиту обратно `saveNow()` (а это `REPLACE`, то есть полная перезапись строки) — полный скан плюс `UPDATE` на строку, в главном потоке. Теперь в `PhysDB` есть `clearAllRights()`: он читает таблицу **страницами по 200 по `id`**, трогает только колонку `data` и только ключ `rights`, сохраняя `flags` и всё остальное, и не пишет строки, у которых прав и так нет. Страницы читаются и пишутся раздельно: MySQL/MariaDB не принимают второй запрос на соединении, которое ещё идёт по `ResultSet`, а SQLite держит таблицу под открытым курсором
* **FIX** (`modules/admin/AdminClear.java`): **кэш защит чистился из асинхронной задачи.** `ProtectionCache` — обычный `LinkedHashMap` в порядке доступа, его читает и пишет главный поток на каждом клике по блоку; `clear()` из чужого потока может испортить карту или бросить `ConcurrentModificationException` посреди клика игрока. Теперь `PhysDB#clearCache()` — публичная обёртка над существующим `clearCacheSafely()`, которая переходит в главный поток и ждёт
* **FIX** (`modules/admin/AdminClear.java`): **ответ команды писался из асинхронной задачи** (`sender.sendMessage` / `sendLocale` — через парсер локалей и систему событий, которыми в это время пользуется главный поток; игрок к этому моменту мог уже выйти). Теперь отправка планируется в главный поток
* **FIX** (`modules/admin/AdminBackup.java`): то же самое у `/lwc admin backup restore` — `Result: ...` писал в чат прямо из задачи восстановления. Теперь через `scheduleSyncDelayedTask`
* **Тесты:** новый `AdminClearOffThreadTest` — скан исходника: `removeAllProtections()` и `clearAllRights()` вызываются **после** планирования асинхронной задачи, `loadProtections()` в обработчике больше нет, ответ уходит в главный поток; `collectRightsPage()` ограничивает страницу и **не** пишет, пока его `ResultSet` открыт, а постраничный обход идёт по `id > ?`, а не `LIMIT/OFFSET` (строки меняются между страницами). Сборка и весь набор — CI

### 4.6.11
Аудит сетевых вызовов. Нашёлся дефект того же класса, что и в 4.6.1, но в ядре и заметно хуже.

* **FIX** (`util/UUIDFetcher.java`): у запроса к `api.mojang.com` **не было ни одного таймаута**. По умолчанию `URLConnection` ждёт **бесконечно**, а `UUIDRegistry.getUUID()` вызывается из **главного потока** сервера: проверка доступа, `/lwc admin find`, лимиты и пересборка «имя → UUID» при старте базы. Хост, принявший соединение и переставший отвечать, замораживал **весь сервер**, а не одну операцию. Теперь `connectTimeout` и `readTimeout` по 5 с — как у `Updater`
* **Тесты:** новый `UUIDFetcherTimeoutTest` — скан исходника: таймауты есть, соединение открывается ровно в одном месте, а таймаут ставится **после** открытия (до него это просто поле объекта)
* **Проверено, но не менялось:** сетевой вызов в `UUIDRegistry` при этом остаётся синхронным. Переносить его в асинхронную задачу — отдельное, более крупное изменение: `getUUID()` вызывается и из миграции БД, и из проверок доступа, и его ответ нужен в том же стеке. Таймаут превращает «вечную заморозку» в «до 5 секунд и отказ», это и было целью
* **Тесты:** сборка и весь набор — CI

### 4.6.10
Аудит разбора чисел в настройках. Все ошибки — про то, что `-1` служил одновременно «значением» и «признаком отсутствия».

* **FIX** (`lwc/EconomyModule.java`): **настройка `0` не работала.** Цена читалась как `Double.parseDouble(getString(..., "-1"))`, а затем сравнивалась с `-1`: настроенный **ноль** не отличался от «не задано» и отбрасывался. Игроку с `players.X.charge: 0` (бесплатно) списывалась цена группы, а потом и общая. Теперь «есть число или нет» решает `parseDouble()`, а `-1` остался только внешним признаком «не настроено» для вызывающего кода
* **FIX** (`lwc/EconomyModule.java`): **отрицательная цена в группе молча игнорировалась.** Строка `if (v < 0) continue;` пропускала `-5` в настройке группы, и игрок платил общую цену — снаружи это неотличимо от «настройку не прочитали». Теперь любое заданное число — это значение; отрицательное превращается в бесплатную защиту уже в `onRegisterProtection()` (4.6.2) и сопровождается предупреждением
* **FIX** (`lwc/EconomyModule.java`): `discount.amount` **обрезался**, а не округлялся: `2.9` становилось `2`, а `0.5` — `0`, то есть скидка выключалась. Теперь `Math.round()`
* **FIX** (`lwc/EconomyModule.java`): предупреждения о некорректной настройке печатались **на каждую покупку**. Теперь — один раз на ключ (`warnOnce`), а `/lwc admin reload` сбрасывает список, чтобы после исправления конфига ошибка снова была видна
* **Тесты:** в `EconomyHookSourceTest` добавлены три проверки: ноль и отрицательное значение считаются числом, `discount.amount` округляется, предупреждение печатается один раз и сбрасывается при перезагрузке. Сборка и весь набор — CI

### 4.6.9
Аудит чтения настроек. Нашлась ошибка, которая объясняет жалобы вида «в конфиге появилось то, чего я не писал».

* **FIX** (`lwc/EconomyModule.java`): `map()` читал настройку через `getString(path, default)`, а этот метод **не только читает**: если узла нет, он **записывает туда значение по умолчанию**. Поэтому каждый запрос вида `groups.SomeGroup.charge` (а он делается для каждой группы игрока при каждой покупке) создавал эту группу с ценой `-1` прямо в загруженном конфиге, а следующий запрос уже находил её и переставал падать на общее значение. Более того, при `save()` эти фиктивные узлы попадают в `iconomy.yml` — и владелец видит группы и цены, которых не задавал. Теперь используется `getString(path)`, который только читает
* **FIX** (`lwc/EconomyModule.java`): `map()` имел второй, неявный фолбэк — при отсутствии узла ещё раз читал `iConomy.<последний сегмент пути>`. Из-за этого запрос `groups.G.charge` мог вернуть **глобальную** цену, хотя вызывающий код уже отбросил её как «не задано», и группа «без своей цены» вела себя как группа с глобальной ценой. Убран: фолбэк остаётся за вызывающим кодом, где он виден
* **FIX** (`lwc/EconomyModule.java`): расчёт лимита скидки загружал строки истории, которые заведомо не могли повлиять на ответ. Теперь обе ветки (лимит и рефанд) идут через один `loadTransactions()`, который читает историю страницами и сразу отбрасывает строки без начисления (`charge <= 0`), неактивные (когда просят только активные) и не-скидочные (когда просят только скидочные). Фильтры те же, что были в циклах, — изменилось только то, сколько строк вообще покидает базу
* **Тесты:** в `EconomyHookSourceTest` добавлены две проверки: чтение настройки не пишет её в конфиг и не делает двойной фолбэк; общий загрузчик истории фильтрует строки, которые не могут повлиять на ответ. Сборка и весь набор — CI

### 4.6.8
Аудит строковых настроек и того, чья скидка записывается в историю.

* **FIX** (`lwc/EconomyModule.java`): **настройка группы зависела от порядка групп.** В `resolveValue()` перебор групп прекращался на первой, которая ответила, а порядок `getGroups()` у Vault/PEX/bPermissions не определён. Это та же ошибка, которую получил `resolveDouble()` в 4.6.6, но в строковом варианте: `discount.active: true` в «дорогой» группе и `false` в дешёвой давали разный результат от запроса к запросу. Теперь группы ранжируются явно: для `discount.*` берётся самое выгодное значение (наибольшее числовое), для остальных настроек — первая группа в порядке плагина прав (это его собственный ранг, обычно основная группа)
* **FIX** (`lwc/EconomyModule.java`): **скидка записывалась не тому игроку.** `discountId` в истории брался из настроек `protection.getBukkitOwner()`. У защиты, купленной для другого игрока (`/cmodify add`, донат-сундук), владелец — не покупатель, и строка попадала в чужую акцию. Хуже: `getBukkitOwner()` резолвит только **онлайн**-игрока, а `resolveValue(null, …)` возвращает серверное значение по умолчанию — то есть в записи о покупке мог оказаться id акции, к которой игрок отношения не имеет. Теперь берётся покупатель: автор строки истории (`findPlayer(history.getPlayer())`)
* **Тесты:** в `EconomyHookSourceTest` добавлены две проверки: ранжирование групп для строковых настроек и покупатель вместо владельца в `discountId`. Сборка и весь набор — CI

### 4.6.7
Аудит `discount.id` и платы за открытие. Обе ошибки про одну и ту же вещь: `-1` и пустая строка — это не значения, а «не задано», и они уходили в расчёт как настоящие.

* **FIX** (`lwc/EconomyModule.java`): **скидка никогда не заканчивалась**. `discount.id` по умолчанию пуст, а пустой id передавался в счётчик как `null`, что означает «считай **любую** скидочную покупку». При этом сама скидка записывалась в историю с `discountId` только если id задан: без него строка не имела метки вообще, и счётчик её пропускал. Итог: `EXACT`/`IN_USE` без `discount.id` давали скидку **бесконечно**. Теперь пустой id — это `default`, метка пишется всегда, а строки, созданные до этой версии (без метки), считаются покупками со скидкой по умолчанию — то есть старые данные продолжают работать
* **FIX** (`lwc/EconomyModule.java`): **две разные акции с одинаковым `newCharge` делили один лимит**. Раз пустой id означал «любая», покупки по акции для персонала съедали лимит стартовой акции. Теперь у каждой акции свой id, а не заданный считается отдельной акцией «default»
* **FIX** (`lwc/EconomyModule.java`): `usageFee` без значения в конфиге. `resolveDouble()` возвращает `-1`, и это проверялось только как `<= 0` с выходом — то есть **не списывалось**, что правильно; но `iconomy.yml` документирует `usageFee: 0.00`, и разница между «не задано» и «бесплатно» здесь ничего не меняет. Проверено и оставлено сознательно; в комментарии к коду теперь написано почему, чтобы следующая правка не превратила это в списание
* **Проверено, но не менялось:** плата за открытие не применяется к скидке (это не покупка) — `usageFee = resolveDouble(...)` не пересекается с блоком скидок
* **Тесты:** в `EconomyHookSourceTest` добавлены две проверки: id по умолчанию с учётом старых строк и отсутствие скидки на плату за открытие. Сборка и весь набор — CI

### 4.6.6
Аудит расчёта цены LWC-Economy: три ошибки, из которых одна замораживала сервер.

* **FIX** (`lwc/EconomyModule.java`): **цена зависела от порядка вызовов**. Кэш `resolveDouble()` был ключом `resolve-<игрок><ключ>` и **без флага сортировки**, хотя флаг меняет ответ для игрока в нескольких группах: `charge` берёт **наименьшую** цену групп, `discount.amount` — **наибольшее** количество. Первый вызов заносил в кэш одно значение, второй получал его же. Теперь флаг — часть ключа
* **FIX** (`lwc/EconomyModule.java`): **«наименьшая цена группы» наименьшей не была**. Перебор групп выполнялся только пока значение равно `-1`, поэтому побеждала **первая** группа, которую вернул плагин прав (`Vault`, `PEX`, `bPermissions` — порядок не определён и может меняться при каждом запросе). Игрок в дешёвой и дорогой группе платил ту цену, которая пришла первой. Теперь перебираются все группы, затем берётся минимум или максимум
* **FIX** (`lwc/EconomyModule.java`): **история игрока вычитывалась целиком на каждую регистрацию**. `countDiscountedProtections()` вызывал `getRelatedHistory()` без страницы — это `SELECT * … WHERE player = ? ORDER BY id DESC` **без LIMIT**, то есть одна строка на каждую защиту, когда-либо купленную игроком, на главном потоке, при каждом поставленном сундуке. При 50 000 строк на игрока это секунды заморозки тика. Теперь чтение идёт страницами (`getRelatedHistory(page)`, по 15), перебор прекращается, как только ответ получен (`counted >= amount`), а общий предел — 10 страниц, дальше предупреждение в консоль. Ограничивать «самые новые N» нельзя: старые записи — именно те, что учитывает `IN_USE`
* **FIX** (`lwc/EconomyModule.java`): кэш разрешённых цен читался, но **никогда не истекал** (`/lwc admin reload` его только очищает). Запись, сделанная старой копией класса — а перезагрузка плагина классы не выгружает — оставалась в силе навсегда. Теперь `get()` забирает запись (pop), так что старая копия не может вернуть своё значение
* **Тесты:** в `EconomyHookSourceTest` добавлены три проверки: флаг сортировки в ключе и pop-семантика кэша, перебор всех групп, страничное чтение истории с ранним выходом и пределом. Сборка и весь набор — CI

### 4.6.5
Аудит рефандов и кэша цен LWC-Economy.

* **FIX** (`lwc/EconomyModule.java`): кэш цен хранил запись **без срока жизни**. Запись создаётся в `REGISTER_PROTECTION` и удаляется в `POST_REGISTRATION`; если второе событие не приходило (регистрация упала, другой плагин отменил и пересоздал защиту, строка не записалась), запись оставалась навсегда. Теперь у записи есть метка времени и срок 5 минут (регистрация асинхронной БД укладывается с запасом), а после каждых 256 вставок кэш подметается под своим замком — на случай путей, которые никто не предусмотрел. Метка формата `<millis>:<price>`, поэтому запись, оставшаяся от старой копии класса (после `/lwc reload` классы не выгружаются), читается как свежая, а не отбрасывается
* **FIX** (`lwc/EconomyModule.java`): проверка «хватит ли денег в банке сервера» и сам рефанд решали, **какие** строки истории возвращать, по-разному. Проверка смотрела на все активные строки с `charge > 0`, а `onPostRemoval()` платил только те, чей владелец сейчас в сети. Защита, купленная в том числе игроком, который с тех пор не заходит, навсегда оставалась неотвязываемой с сообщением «в банке сервера недостаточно средств» — при том что этих денег никто бы и не выплатил. Теперь правило одно — `isRefundable(History)`, и им пользуются обе стороны
* **FIX** (`lwc/EconomyModule.java`): одна покупка могла быть возвращена дважды. Строки истории одной защиты перебирались независимо, поэтому дубликат строки (например, защита, зарегистрированная дважды, или добавленный совладелец) оплачивался второй раз. Теперь в пределах одного снятия каждая покупка оплачивается один раз (по `id` строки, а если его ещё нет — по владельцу, времени и сумме), о повторе пишется предупреждение
* **Тесты:** в `EconomyHookSourceTest` добавлены две проверки: срок жизни кэша цен (метка при записи, проверка при чтении, подметание под замком) и единое правило рефанда с защитой от двойной выплаты. Сборка и весь набор — CI

### 4.6.4
Продолжение аудита LWC-Economy — на этот раз скидки и защита сущностей (`/centity`).

* **FIX** (`lwc/EconomyModule.java`): активная скидка без `discount.newCharge`. `resolveDouble()` для незаданного ключа возвращает `-1`, и это значение присваивалось цене как есть: игроку, у которого скидка активна, списывалась **одна единица вместо обычной цены**, а в историю писалось `-1`. Теперь такая скидка игнорируется с предупреждением в консоль, и списывается обычная цена. Важная деталь: «просто не применить скидку» недостаточно — если записать покупку как «скидочную» (`usedDiscount`), то типы `EXACT` и `IN_USE` посчитают её в лимите и **отнимут скидку у игрока навсегда**, хотя он заплатил полную цену
* **FIX** (`lwc/EconomyModule.java`): защита сущности (`/centity`, «честный сундук в вагонетке», защита рамок) **списывала деньги и не записывала покупку**. Цена кладётся в кэш под ключом блока, а в `POST_REGISTRATION` читается через `protection.getBlock().getLocation()`. У защиты сущности блока нет вообще — `getBlock()` всегда `null`, поэтому чтение не находило запись и выходило: деньги списаны, строка истории осталась с `charge = 0`. То же самое означало, что при снятии защиты возвращать было нечего. Теперь ключ вычисляется одной функцией `cacheKey()`: для блока — как раньше (тем же объектом `Location`, что бы ни делал `Block.getLocation()`), для сущности — мир/координаты самой защиты, то есть ровно те, что записал `registerEntityProtection()`
* **Тесты:** в `EconomyHookSourceTest` добавлены две проверки на эти дефекты. Сборка и весь набор — CI

### 4.6.3
Продолжение аудита LWC-Economy: обратная сторона того же хука.

* **FIX** (`bukkit/LWCEconomyPlugin.java`): `onDisable()` был пустым. LWC на `PluginDisableEvent` снимает модули выключенного плагина (`removeModules()`), но экономический плагин продолжал считать, что зарегистрирован. Если включить его обратно, не трогая LWC (`PlugMan`, `reload plugin LWC-Economy`, любой менеджер плагинов), проверка «уже зацеплены» отвечала «да», регистрация не выполнялась — и магазин выглядел включённым, но **не списывал ничего**. Теперь `onDisable()` сбрасывает ссылку на LWC
* **Тесты:** в `EconomyHookSourceTest` добавлена шестая проверка на этот сброс. Сборка и весь набор — CI

### 4.6.2
Аудит `modules/economy` (LWC-Economy). Модуль не входит в релизный jar — он собирается отдельно и ставится в `plugins/` рядом с LWC — поэтому его ошибки не видны ни в одном логе основного плагина: они тихо меняют то, сколько денег списывается.

* **FIX** (`bukkit/LWCEconomyPlugin.java`): `init()` не был идемпотентным, а `ModuleLoader.registerModule()` дубликаты не отсеивает (просто `add` в список). Экономический модуль регистрировался повторно, и каждое событие доходило до N его копий: цена списывалась N раз, скидка применялась N раз, и в чате это выглядело как одна операция. Регистрация теперь отслеживается **по конкретному объекту LWC**, а не флагом «уже инициализированы»: LWC при `onDisable()` очищает свой список модулей целиком (`ModuleLoader.shutdown()`), поэтому после `/reload` или перезагрузки LWC плагином модуль обязан зарегистрироваться заново — флаг бы это запретил, и магазин молча перестал бы работать до перезапуска сервера. Доступ сериализован `ReentrantLock`, чтобы `onEnable()` и слушатель `PluginEnableEvent` не добавили две копии
* **FIX** (`bukkit/LWCEconomyPlugin.java`): слушатель `PluginEnableEvent` регистрировался **только** в ветке «LWC ещё нет». Если первый хук удавался, при повторном включении LWC модуль уже никто не возвращал. Теперь слушатель регистрируется всегда
* **FIX** (`bukkit/LWCEconomyPlugin.java`): метод назывался `isInitialized()` — это имя уже занято в `JavaPlugin` (`public final`, отвечает «плагин включён»), и слушатель получал именно ответ Bukkit: `true` всегда, поэтому поздний хук не срабатывал вообще. Метод переименован в `isHooked()`
* **FIX** (`bukkit/LWCEconomyPlugin.java`): `onEnable()` проверял только `lwc != null`, но не `lwc.isEnabled()`: во время старта сервер отдаёт объект плагина до того, как `onEnable()` самого LWC выполнится, и модуль мог зацепиться за недостроенный LWC
* **FIX** (`lwc/EconomyModule.java`): цена `-1` — это не цена. `resolveDouble()` возвращает `-1` как «нигде не задано», и именно эта `-1` уходила в списание. Все валютные мосты LWC переворачивают знак отрицательной суммы (у Vault `withdrawPlayer()` с минусом — это депозит), поэтому на `iconomy.yml` без `iConomy.charge` сервер **списывал одну единицу по цене, которую никто не задавал**, писал игроку «Charged -1», а в историю — списание `-1`, которое не возвращает ни один рефанд (он платит только за `charge > 0`). То же самое было со скидкой, у которой `discount.active: true`, а `newCharge` не задан. Теперь отрицательная цена превращается в бесплатную защиту и пишет предупреждение в консоль с указанием, какой ключ не задан
* **Тесты:** новый `EconomyHookSourceTest` (5 проверок) — это скан исходников модуля (юнит-теста у него нет: нужен живой сервер). Он падает, если: `init()` снова начнёт регистрировать модуль без проверки конкретного экземпляра LWC или до этой проверки; регистрация выйдет из-под блокировки или блокировка не будет сниматься в `finally`; проверка `lwc == null`/`getModuleLoader() == null` исчезнет или перестанет возвращать управление до записи о хуке; слушатель снова зарегистрируется только в ветке «LWC нет»; слушатель снова начнёт спрашивать `.isInitialized()`; отрицательная цена перестанет превращаться в `0` до кэша цен. Сборка и весь набор — CI

### 4.6.1
Очередная проверка автопроверки обновлений — на этот раз через `/lwc admin version`. Нашёлся дефект, который до сих по не проявлялся: команда обращалась к GitHub **из главного потока сервера**.

* **FIX** (`modules/admin/AdminVersion.java`): `/lwc admin version` вызывал `getLatestVersion()` прямо в обработчике команды, то есть в главном потоке. Это `HttpURLConnection` с таймаутом соединения 5 с **и** таймаутом чтения 5 с: если хост недоступен, DNS висит или провайдер молча роняет пакеты, сервер замирал на срок до десяти секунд, а в логе после этого появлялось предупреждение вотчдога о зависшем тике. Теперь ответ берётся из результата стартовой проверки (`hasChecked()` + `getLastKnownLatest()`), а если проверка ещё не завершилась — запрос уходит в асинхронную задачу, и ответ возвращается в главный поток через `scheduleSyncDelayedTask`, потому что `sendLocale()` обращается к Bukkit API
* **FIX** (`util/Updater.java`): сама проверка вынесена в `fetchNow()` — один метод, который делает запрос, сохраняет ответ в кэш и помечает проверку выполненной. `checkForUpdate()` теперь пользуется им же, так что порядок «сходить в сеть → запомнить → решать, печатать ли» существует в одном месте, а не в двух
* **Проверено:** `/lwc admin debug` (4.5.99) уже отдавал ответ из кэша — он не пострадал; уведомление по-прежнему печатается одной строкой (4.6.0)

**Тесты:** `UpdateCheckStateTest` дополнен проверкой, что `onCommand()` в `AdminVersion` не вызывает `getLatestVersion()` и уводит запрос в async-задачу с возвратом в главный поток. Сборка и весь набор — CI.

### 4.6.0
Уведомление об обновлении печаталось **двумя** отдельными предупреждениями, поэтому ссылка на скачивание оказывалась на своей строке:

```
[ПРЕДУПРЕЖДЕНИЕ] Доступна новая версия LWC: v4.5.99 (у вас v4.5.98).
[ПРЕДУПРЕЖДЕНИЕ] Скачать: https://github.com/Max-Haswell/LWC/releases
```

* **FIX** (`util/Updater.java`): оба текста склеиваются в одно предупреждение — `…(у вас v4.5.98). Скачать: https://…`. В загруженном логе это читается как одна мысль, а не как два не связанных сообщения, и ссылка не теряется среди строк между ними
* **FIX** (`util/Updater.java`): если в локали нет ключа `protection.update.download` (старый или частичный файл перевода), завершающая часть не добавляется вовсе — вместо висящего пробела или пустого «Скачать:» без адреса остаётся только первая фраза
* Сообщение по-прежнему пишется через `warn()`, следует `core.locale` и не печатается, когда обновления нет

**Тесты:** `UpdateNoticeLocaleTest` дополнен проверкой, что `lwc.warn(` в `checkForUpdate()` ровно один (два предупреждения — это и была регрессия), и что оба локализованных текста по-прежнему используются. Сборка и весь набор — CI.

### 4.5.99
Проверка автопроверки обновлений. Сама логика уже была корректна (проверено на живом GitHub API), но проверить её результат на сервере было нечем: если обновления нет, консоль молчит — и отличить "обновлений нет" от "проверка не сработала" невозможно.

* **FIX** (`modules/admin/AdminDebug.java`, `util/Updater.java`): `/lwc admin debug` печатал из настроек только ключ `updateNotifier` (то есть *разрешена* ли проверка), но не её **результат**. Теперь в отчёте есть строка `update check`, которая различает четыре состояния: `disabled`, `not finished yet`, `unreachable` и `up to date` / `update available` с номерами версий. Это превращает молчащую консоль в проверяемый факт. Результат читается из кэша (`Updater.lastKnownLatest`, `volatile`), а не запрашивается заново: команда выполняется в главном потоке, и сетевой вызов с таймаутом 5 с подвесил бы тик сервера — именно поэтому в javadoc класса написано, что команда читает только то, что уже в памяти
* **Проверено на живом API** (чтобы не искали заново): `https://api.github.com/repos/Max-Haswell/LWC/releases/latest` отдаёт `tag_name: v4.5.98`; ручной парсер `parseTagName()` (без JSON-библиотеки) вытаскивает `v4.5.98` и срезает `v`; `Version.calculateWeights()` на `4.5.98`/`4.5.99`/`4.5.100`/`4.6.0` даёт верные веса (сравнение числовое, а не строковое); локальная версия с суффиксом из манифеста (`4.5.99 abc1234`, `4.5.99-git-abc`) даёт те же веса, что и чистая; `renderUpdateNotice()` берёт перевод из `protection.update.available`/`protection.update.download` для `ru` и падает обратно на английский при отсутствии ключа; `checkForUpdate()` пишет через `warn()`, а не `log()`
* **Проверено, что молчание — это норма:** проверка запускается асинхронно в `init()` и выполняется только когда `core.updateNotifier: true`; при недоступной сети, блокировке DNS, лимите GitHub и ответе не-200 она тихо возвращает `null`. На актуальной сборке консоль не печатает **ничего** — так задумано, а не сломано

**Тесты:** новый `UpdateCheckStateTest` (3) — свежий `Updater` не заявляет о завершённой проверке; `describeUpdateCheck()` не вызывает `getLatestVersion()` (иначе тик сервера ждёт сеть) и различает «ещё не проверяли» от «нет ответа»; `checkForUpdate()` сохраняет результат, а поле `volatile`. Плюс `VersionTest` и `UpdateNoticeLocaleTest` из прошлых релизов. Сборка и весь набор — CI.

### 4.5.98
Уточнение к 4.5.97. В прошлом ответе я написал «на вашем сервере SQLite старее 2021 года» — это был **вывод из текста ошибки, а не факт**, и проверить его было нечем: версия загруженного движка нигде не печаталась. Добавлена диагностика.

* **Важно про MariaDB:** если в `core.yml` стоит `database.adapter: sqlite` (значение по умолчанию), LWC работает на локальном файле `plugins/LWC/lwc.db` и MariaDB не касается — это задумано, а не сбой. MariaDB включается только явным `adapter: mariadb` (или `mysql`) плюс `host`/`database`/`username`/`password`. Ошибка `near "DROP": syntax error` относилась к SQLite, к MariaDB отношения не имеет
* **FIX** (`sql/Database.java`, `lwc/LWC.java`): при старте на SQLite теперь печатается, какой движок **реально загружен**: `startup.database.sqlite.engine` — версия движка (`SELECT sqlite_version()`), версия драйвера и путь к jar, из которого взят класс `org.sqlite.JDBC`. Это отвечает на вопрос, который в 4.5.97 приходилось угадывать. Наш jar несёт `sqlite-jdbc 3.36.0.3` (движок 3.36, синтаксис `ALTER ... DROP COLUMN` есть), поэтому более старая версия в логе будет означать, что сервер подставил свою копию драйвера — на 1.7.10 родительский загрузчик классов выигрывает у встроенной
* **Проверено:** `ALTER TABLE ... DROP COLUMN` есть в SQLite с 3.35.0 (2021); если движок окажется старше, LWC это уже переживает с 4.5.97 — шаг 4.0.0_5 не считается провалившимся, мёртвая колонка `flags` просто остаётся, а `startup.schema.legacy.flags.kept` говорит об этом прямо

**Тесты:** набор 4.5.97 без изменений (492). Сборка и весь набор — CI, `BUILD SUCCESS`.

### 4.5.97
Лог 4.5.96 подтвердил, что причина теперь печатается — и назвала настоящую причину:

```
[INFO] Не удалось перенести колонку флагов LWC3: near "DROP": syntax error
[INFO] Шаг миграции базы 4.0.0_5 (flags column) не выполнен
```

`near "DROP": syntax error` — это движок, который **не знает синтаксис `ALTER TABLE ... DROP COLUMN`**. Он появился в SQLite только в 3.35.0 (2021), в MySQL — в 5.6. На более старом движке шаг «не выполнялся» навсегда, и плагин не запускался ни разу. (В 4.5.96 я предполагал первое — индекс на колонке; лог показал второе. Порядок «снять индексы до `DROP COLUMN`» остаётся правильным и нужен на новом движке, но ваша ошибка была не в нём.)

* **FIX** (`sql/PhysDB.java`, новый `removeLegacyFlagsColumn()`): отказ движка по причине «не понимаю синтаксис» больше не считается провалившимся шагом. Отличается от настоящего отказа по тексту ошибки (`isUnsupportedAlter()`: `syntax` + `drop`/`column`), а не по номеру версии — так драйвер новее нашего не будет осуждён ошибочно. Настоящие отказы (заблокированный файл, индекс на колонке, нет прав `ALTER`, нет таблицы) по-прежнему валят шаг и печатают причину
* **FIX** (`sql/PhysDB.java`, `doUpdate400_5()`): оставленная колонка `flags` безвредна — права и флаги с 4.0 лежат в JSON-колонке `data`, все `INSERT` перечисляют колонки поимённо, и `flags` больше никто не читает. Но `SELECT flags` продолжал её находить, поэтому строки конвертировались бы при **каждом** старте. Теперь факт конвертации запоминается в `internal` под ключом `legacy.flags.converted`, и повторный проход не выполняется
* Добавлена консольная строка `startup.schema.legacy.flags.kept` (`en`/`ru`), которая честно говорит, что колонка осталась и почему — вместо «миграция не удалась»

* **FIX** (`sql/PhysDB.java`, `CREATE TABLE`): колонка `flags` объявлялась в **новой** 4.x-схеме, хотя права и флаги с 4.0 лежат в JSON-колонке `data`, а `flags` не читает ни один запрос. Из-за этого шаг 4.0.0_5 находил колонку на базе, которую сам же этот билд только что создал, «конвертировал» пустоту и пытался снять колонку. На движке без `ALTER ... DROP COLUMN` это валило **второй** запуск исправной установки. Колонка из `CREATE TABLE` убрана. Регрессию поймал `FreshSchemaCreationTest.aSecondStartKeepsTheSchema` — он прогоняет настоящий `load()` дважды на одном SQLite
* **Проверено и подтверждено корректным** (чтобы не искали заново): `Table.toSQL()`/`Column`, `DatabaseMigrator`, `MySQLPost200` — как и в 4.5.95; ветка «индекс на колонке» из 4.5.96 остаётся нужной (SQLite новее 3.35 отказывает в `DROP COLUMN` при индексе — воспроизведено на 3.40.1), поэтому снятие `in1/in6/in7/in10` перед `DROP COLUMN` сохранено

**Тесты:** новый `UnsupportedAlterTest` (3) — ответ SQLite (`near "DROP": syntax error`) и MySQL (`You have an error in your SQL syntax ... 'DROP COLUMN flags'`) распознаются, а настоящие отказы (`database is locked`, `error in index in10 ...`, `ALTER command denied`, `no such table`) — нет. `FlagsColumnDropTest` (3) и `TableCreationFailureTest` (2) из предыдущих релизов. Сборка и весь набор — CI.

### 4.5.96
Разбор лога со старта 4.5.92 на чистой установке Windows:

```
[INFO] Подключение к SQLite (локальный файл: ...\TEST\plugins\LWC\lwc.db)
[INFO] Шаг миграции базы 4.0.0_5 (flags column) не выполнен; причина — в сообщении выше
[ERROR] LWC не удалось запустить
```

Сообщение отправляет администратора к «причине в сообщении выше» — **а выше причины нет**. Нашлись две независимые ошибки, из-за которых 4.0.0_5 отклоняется на каждой базе, и третья, из-за которой об этом нельзя было узнать.

* **FIX** (`sql/Database.java`, `executeUpdateNoException`): причина отклонения `ALTER TABLE` уничтожалась в самом низу SQL-слоя — `catch (SQLException e) { exception = true; }`, без логирования. Поэтому все шаги, которые снимают или добавляют колонку, рапортовали «шаг не выполнен» без единой строки о том, почему. Добавлены `executeUpdateForStep()` (возвращает причину вместо boolean) и обёртки `addColumnForStep()`/`dropColumnForStep()`; `executeUpdateNoException()` оставлен как был. Шаги 3.30, 4.0.0_1, 4.0.0_4, 4.0.0_5 и 4.0.0_6 теперь пишут в лог новую строку `startup.schema.column.failed` / `startup.schema.legacy.flags.failed` с именем колонки и текстом от драйвера
* **FIX** (`sql/PhysDB.java`, `doUpdate400_5()`, главная причина): `DROP COLUMN flags` выполнялся **раньше**, чем снимались индексы LWC3, а SQLite отказывается снимать колонку, которую ещё покрывает индекс. Воспроизведено на том же `sqlite-jdbc` 3.36:
  ```
  ALTER TABLE lwc_protections DROP COLUMN flags
  -> error in index in10 after drop column: no such column: flags
  ```
  Снятие индексов `in1`/`in6`/`in7`/`in10` живёт в `performMigrationSteps()`, то есть **после** этого шага и только при `databaseVersion == 0`. На базе, чья версия уже сдвинута (любая 4.x-установка, пережившая обновление), индекс `in10` оставался навсегда: каждый старт валил 4.0.0_5, `load()` бросал `ModuleException`, плагин отключался. Теперь индексы снимаются в начале шага (`DROP INDEX IF EXISTS`, идемпотентно; те же имена снимаются и в `performMigrationSteps()`)
* **FIX** (`sql/PhysDB.java`, шаг 4.0.0_6): три `addColumn()` объединялись через `|=` в один «шаг не выполнен», поэтому какая из колонок `x`/`y`/`z` не добавилась, из лога понять было нельзя. Теперь каждая проверяется отдельно и называет себя

* **Проверено** (`sql/Table.java`, продолжение 4.5.95): `CREATE TABLE` больше не глушится — ответ `execute()` проверяется в `load()`, при отказе пишется `startup.schema.table.failed`. Вместе с этим релизом конец цепочки «молчаливый сбой схемы» закрыт целиком: и создание таблиц, и ALTER-шаги теперь называют таблицу, колонку и текст ошибки драйвера

**Тесты:** новый `FlagsColumnDropTest` (3) — на **настоящем** SQLite: (1) движок действительно отказывает в `DROP COLUMN` на индексированной колонке, то есть порядок из исправления не выдуман; (2) после снятия индексов `DROP COLUMN` проходит и колонки больше нет; (3) сканирование исходника: `dropIndex(...in10)` в `doUpdate400_5()` идёт раньше `dropColumnForStep(`, и причина логируется. `TableCreationFailureTest` (2) из 4.5.95. Сборка и весь набор — CI.

### 4.5.95
Продолжение разбора: дочитаны `util/matchers/DoorMatcher`, `util/ProtectionFinder`, середина `lwc/LWC.java` (`findProtection`, `adjustChestDirection`, `depositItems`, `isProtectable`, `materialToString`), а также `cache/LRUCache`, `sql/Table`, `sql/Column`, `migration/DatabaseMigrator`, `migration/MySQLPost200`, `lwc/SimpleMessageParser`, `util/config/Configuration`/`ConfigUpdater`, `model/Flag`, `model/Action`, `cache/MethodCounter` и валютные интеграции. Найден один дефект — в создании схемы.

* **FIX** (`sql/Table.java`, `sql/PhysDB.java`): `Table.execute()` — единственный оператор, который создаёт таблицы на чистой установке, — выполнялся внутри `catch (SQLException e) { e.printStackTrace(); }`. Ошибка печаталась в консоль и **никому не сообщалась**: `PhysDB.load()` продолжал работу и читал только что несозданную таблицу. Итог: read-only файл базы, таблица, принадлежащая другому пользователю СУБД, или префикс, не являющийся корректным SQL, выглядели как «no such table: lwc_protections» из совершенно другого запроса — со стектрейсом, в котором нет ни одной строки о том, что именно не создалось. Теперь `execute()` возвращает `boolean` (TRUE только если таблица после вызова существует) и пишет в лог новую строку `startup.schema.table.failed` с именем таблицы и причиной, а `load()` при `false` бросает `ModuleException` — с тем же кодом выхода, что и отвергнутый шаг миграции, но уже после осмысленного сообщения. Счётчик запросов `Statistics.addQuery()` теперь учитывает только успешно выполненные `CREATE TABLE`
* **Проверено и подтверждено корректным** (чтобы не искали заново): `DoorMatcher` (пары половин двери, биты `0x8`/`0x4`, маска направления `0x3`, модовые двери без `Material`, двойные двери, нажимные плиты; ветка «под дверью» больше не подставляет блок под дверью в защиту); `ProtectionFinder` (`matchBlocks`/`fullMatchBlocks`/`loadProtection`, `reset()` очищает `matchedProtection`, `calculateProtectables()` пропускает базовый блок, `tryLoadProtection` с `E_ABORT` на редстоуне, кэширование защиты до присваивания `matchedProtection`); `LWC.findProtection(Location/Block/BlockState/World,x,y,z)` (null-локация, мир, которого уже нет, ненулевой `physicalDatabase`, известные-`null` записи); `LWC.depositItems` и `depositIntoOtherHalf` (обход всех остатков, а не первого, отказ печи, не-контейнер возвращает стек целиком); `adjustChestDirection` (только 1.8+, маппинг 2/3/4/5, обе половины двойного сундука); `materialToString` (числовой id для модовых блоков, null-парсер локали); `isProtectable` (исключённые миры, модовые блоки по id); `LRUCache` (`removeEldestEntry` по `size() > maxCapacity`, access-order); `Column`/`Table.toSQL()` (префикс из `database.getPrefix()`, `AUTO_INCREMENT` только для MySQL, запятые между колонками); `DatabaseMigrator.migrate` (сверка с целевой базой, `saveNow()` вместо очереди, rollback, `autoCommit` возвращается всегда); `MySQLPost200` (null-база, закрытие временной SQLite-базы, файл не переименовывается при неудаче); `SimpleMessageParser` (ключ кэша с длинами аргументов, лимит `BIND_CACHE_LIMIT`, null-аргументы, нечётное число binds); `Configuration`/`ConfigUpdater` (закрытие `ZipFile`, чтение шаблонов через class loader, blacklist узлов); `Flag`/`Action`/`MethodCounter`; валютные интеграции Vault/Essentials/BOSE/iConomy (null-экономика, отрицательное снятие)

**Тесты:** новый `TableCreationFailureTest` (2) — `execute()` не рапортует об успехе при отвергнутом `CREATE TABLE` и не ломается при успешном (SQL-объекты подменены прокси, сервер не нужен). `FreshInstallSchemaTest` больше не ищет голый `protections.execute();`, а требует, чтобы `load()` проверял результат. Сборка и весь набор — CI.

### 4.5.94
Продолжение разбора: прочитаны подсистема резервных копий (`io/Backup`, `io/BackupManager`, `RestorableProtection`, `RestorableBlock`), интеграции WorldGuard и Towny, а также открытые кандидаты из прошлого прохода.

* **FIX** (`sql/PhysDB.java`, `loadDatabaseVersion()`): версия схемы читалась одним `catch (Exception)` на всё сразу, поэтому «строки `version` нет» и «база не читается» (заблокированный файл, обрыв соединения, отсутствующая таблица) попадали в один обработчик. Обработчик считал это свежей базой, вставлял новую строку `version` — и **свой** сбой тоже глушил пустым `catch (SQLException) {}`. Итог: при разовом сбое чтения версия в памяти оставалась `0`, и на следующем старте заново прогонялись **все** шаги миграции: удаление и пересоздание индексов, конвертация прав 3.x, правки `core.yml`. Теперь различаются три случая: строки нет — создаётся; строка есть, но не парсится — версия не меняется и дубль не вставляется; база не читается — `ModuleException` с причиной и новой консольной строкой `startup.schema.version.unreadable`. Заодно убран дублирующий javadoc над методом и мёртвое `throw new IllegalStateException("Internal is empty")`, чей `ResultSet` при этом не закрывался
* **FIX** (`io/Backup.java`): `revision` инициализировался `CURRENT_REVISION` ещё в конструкторе и перетирался только `readHeader()`, а от него зависит раскладка **каждой** записи (revision 1 — `writeUTF()`, revision 2 — `int`-длина + сырые байты). Чтение записи до заголовка декодировало старый файл по новому формату — и молча, потому что 16-битная длина `writeUTF()` выглядит как правдоподобная `int`-длина: данные возвращались мусором, права и флаги защиты терялись. Введён `headerRead`: `readRestorable()` без прочитанного заголовка бросает `IOException` с требованием вызвать `readHeader()`. Штатный путь (`restoreBackup`) и все тесты читают заголовок первым, так что поведение не изменилось — изменился только молчаливый неверный путь
* **FIX** (`io/BackupManager.java`): путь к папке бэкапов был `public static` не-final полем `BACKUP_FOLDER`, которое перезаписывал конструктор: состояние на весь процесс, общее для всех экземпляров, при том что половина класса читала статическое поле, а половина — своё экземплярное. Теперь литерал `plugins/LWC/backups/` — приватная константа `DEFAULT_BACKUP_FOLDER` (только запасной вариант до инициализации плагина), а `loadBackup()` и `createBackup()` читают то же экземплярное поле `backupFolder`, что и остальной класс
* **Проверено и подтверждено корректным** (чтобы не искали заново): запись/чтение бэкапа (`writeBatch`, `writeProtection`, `writeRestorable`, гарды на отрицательную длину, `itemId/amount/slot`, неизвестный тип записи); дозапись последней неполной партии и `setFetchSize` для MySQL в `createBackup`; `RestorableProtection.restore()` (ordinal вне диапазона, пароль внутри JSON, `entity`-ветка, null-safe даты); `RestorableBlock.restore()` (`InventoryHolder` вместо слепого каста, отсев слотов); `WorldGuard` (отсутствие региона/менеджера мира, `wrapPlayer() == null`, `getBlock() == null`, права по регионам `#this`/`#index`, `protectregion`/`purgeregion` без БД); `Towny` (ClassCastException при чужой сборке, `getMayor() == null`, переименованный город, рефлексия `TownyUniverse.getWorld()`)

**Тесты:** `VersionReadFailureTest` (3) — нечитаемая версия не пересоздаётся и сообщает причину, отсутствующая строка создаётся, нечисловая строка не даёт дубля; `BackupHeaderOrderTest` (3) — запись до заголовка отвергается, файл revision 1 читается старым форматом, только что записанный файл читается как текущая ревизия. Сборка и весь набор — CI.

### 4.5.93
Продолжение разбора после 4.5.92: проверены остальные подсистемы (схема, история, экономика, лимиты, двери, кэш, бэкапы, команды).

* **FIX** (`modules/entities/EntityModule.java`): `/centity` создавал **две** записи истории на одну защиту. Транзакцию пишет `registerEntityProtection()` сразу после `INSERT` (как `registerProtection()` для блока), а модуль писал ещё одну сверху. Следствия: `/lwc history` показывал рамку/картину/вагонетку дважды, а экономический модуль при подсчёте оплаченных защит игрока (`countDiscountedProtections`) складывал цену дважды — скидка «за N защит» срабатывала раньше, чем должна. Дубль убран, добавлен регрессионный тест `EntityHistoryTest`, который падает на старом коде
* **Проверено и подтверждено корректным** (чтобы не искали заново): шаги схемы 3.01/3.02/3.30/4.0.0_1…6 на пустой и на неполной базе; `playerClause()` — все запросы с именем игрока параметризованы, склейки SQL нет; `resolveProtection()`/`resolveHistory()` — отсутствующие и битые колонки (null-метаданные, ordinals вне диапазона, нечитаемый JSON) обрабатываются; `enforceAccess()` при сбое закрывает доступ, а не открывает; `saveNow()` перезаписывает строку целиком, поэтому `modified = true` от сеттеров при чтении не портит данные; все `Integer.parseInt()` на путях команд обёрнуты в `try`; `createHistoryObject()` — `timestamp` ставится в `saveHistory()`, дублирования нет

**Тесты:** новый `EntityHistoryTest` (2) — модуль не пишет транзакцию сам, `registerEntityProtection()` пишет ровно одну. Сборка и весь набор — CI.

### 4.5.92
На чистой установке (удалённая папка `plugins/LWC`) плагин отказывался запускаться:

```
[INFO] Подключение к SQLite (локальный файл: ...\plugins\LWC\lwc.db)
[INFO] Миграция базы не удалась, поэтому схема оставлена как есть (CREATE TABLE не выполняется)...
[ERROR] LWC не удалось запустить: Не удалось обновить схему базы LWC; в логе указан шаг, который не удался
```

Соединение с базой при этом в порядке: файл создаётся, SQLite открывается. Виновата логика самого `load()`.

* **FIX** (`sql/PhysDB.java`): флаг, который разрешает `CREATE TABLE`, имел **обратную полярность**. Он начинался как `migrated = true` и собирался через `migrated &= reportStep(...)`, а `reportStep()` возвращает «этот шаг не удался». То есть каждый **успешный** шаг обнулял флаг. На чистой базе шаги 3.01 (`limits`) и 3.02 (переименование таблиц LWC3) первыми отвечают «нечего делать» — флаг сразу становился `false`, таблицы не создавались, и `load()` бросал `ModuleException`. Отсюда и сообщение о «неудавшейся миграции» без единой строки «Шаг миграции … не выполнен»: ни один шаг не падал, падал сам подсчёт
* **FIX** (`sql/PhysDB.java`): флаг переименован в `failed` и начинается с `false` (`failed |= reportStep(...)`), так что теперь он означает ровно то, что написано: таблицы не создаются, только если шаг действительно не выполнен. Сообщение «в логе указан шаг, который не удался» теперь правда — когда шаг падает, перед ним печатается его имя
* **Тесты**: старый `MigrationFailureTest` переписывал ту же ошибку в собственном хелпере (`migrated = true; migrated &= !failed;`) — он был зелёным при сломанном `load()`, т.е. проверял сам себя. Хелпер переписан в той же полярности, что и код, добавлена проверка исходника `load()` (никакого `migrated = true`, шаги собираются через `failed |=`), и новый `FreshSchemaCreationTest` прогоняет настоящий `load()` на SQLite в памяти: после него таблицы `lwc_protections` / `lwc_history` / `lwc_internal` существуют и версия схемы сохранена, а второй запуск на готовой схеме не отвергает ни одного шага. Для этого у `Database` появились `setConnection()` / `setPrefix()`
* **FIX** (`sql/PhysDB.java`, шаги 4 и 5): доступ к `lwc.getConfiguration()` без проверки на `null` — на базе, загруженной без плагина (резервная копия, тест, восстановленный дамп с непройденной миграцией), это давало `NullPointerException` посреди шага, что читается как «битая база». Теперь шаг 4/5 пропускает запись в конфиг, если его нет, и продолжает миграцию
* **Диагностика** (`sql/PhysDB.java`): если миграция всё же остановлена, в лог дополнительно пишется, какие шаги отвергнуты, — раньше на чистой базе единственной подсказкой было «исправьте подключение к базе»

**Тесты:** `MigrationFailureTest` (6) — полярность флага, чистая установка не блокирует схему, сторож исходника `load()`; `FreshSchemaCreationTest` (2) — настоящий `load()` на SQLite в памяти; `FreshInstallSchemaTest` — хелпер приведён к той же полярности. Сборка и весь набор — CI.

### 4.5.91
Сценарий «удалить папку LWC, чтобы она создалась заново» на 4.5.89 давал английский вывод: сообщения старта были английскими константами (исправлено в 4.5.90), но при проверке этого сценария нашлись ещё несколько причин, по которым свежая папка всё равно осталась бы английской — и одна из них стирала все комментарии из `core.yml`.

* **FIX** (`lwc/LWCPlugin.java`): ресурс шаблона искался как `getResource("/config/ru/core.yml")` — с ведущим слэшем. `JavaPlugin#getResource()` путь без слэша и ожидает, поэтому поиск молча возвращал `null` и **все** файлы откатывались на английский шаблон. Именно этот баг оставлял свежую папку английской даже после 4.5.90. Теперь запись ищется напрямую в jar по точному имени (`JarFile#getJarEntry`), а не через серверный резолвер
* **FIX** (`lwc/LWCPlugin.java`): даже без переведённого шаблона (например `-Dhaswellcore.language=de`: перевод сообщений есть, шаблона нет) `core.yml` теперь создаётся этой сборкой — с английскими пояснениями, но с `locale: de`. Иначе первый старт снова отвечал игрокам по-английски, хотя сервер просил другой язык. Остальные файлы без перевода по-прежнему достаются `extractFile()`
* **FIX** (`util/config/ConfigUpdater.java`): `core.yml` перезаписывался **на каждом старте** даже когда добавлять/удалять было нечего — а `Configuration.save()` выводит разобранный YAML заново, т.е. **удаляет все комментарии**. Свежесозданный документированный шаблон превращался в голый список ключей после второго запуска сервера. Теперь файл пишется только при реальных изменениях
* **FIX** (`util/config/ConfigUpdater.java`): если jar плагина занят (сервер запущен из IDE, файл сканируется на Windows), `new ZipFile(...)` падал, ссылочные конфиги не загружались и обновление ключей молча не происходило. Добавлен запасной путь через классовloader плагина
* **FIX** (`sql/PhysDB.java`, шаги схемы 4 и 5): «Hoppers» и «Trapped Chests» дописывались в `core.yml` через `Configuration.save()` — то есть при **первом** же старте стирали все пояснения к параметрам (тот самый вывод «Added Hoppers…» из лога). Теперь изменения вносятся в текст файла: `- 154` встаёт в свой список (`optional.blacklistedBlocks`), `trapped_chest` — в начало `protections.blocks`. Новые хелперы `ConfigLocale.appendToKey()` / `insertAfterKey()` не трогают комментарии и корректно работают и с русским шаблоном
* **Сборка** (`tools/check-locales.py`, CI): проверка локалей теперь покрывает и консольные сообщения (`lang/console_*.properties`: ключи, плейсхолдеры, дубликаты), и наличие русского шаблона для каждого английского. Раньше расхождение в консольных строках давало не «сборка упала», а ключ вместо текста в логе сервера. CI дополнительно проверяет, что `config/ru/*.yml` и `console_*.properties` лежат в jar в UTF-8 и что переведённый `core.yml` действительно там, где его ищет плагин
* **FIX** (`sql/PhysDB.java`): строка о версии схемы печатается на языке сервера и называет версию самой сборки (`SCHEMA_VERSION`), а не счётчик `internal` («version 7» ничего не говорил администратору). При обновлении пишется, сколько шагов применено; добавлен сторожевой тест, что константа совпадает с последним шагом миграции

**Тесты:** `ConfigLocaleTest` (12) — сюда добавлены проверки двух новых хелперов на реальных (английском и русском) шаблонах: элемент списка встаёт в список, `trapped_chest` — в `protections.blocks`, число комментариев не меняется, отсутствующий ключ оставляет файл как есть; `RightsConversionTest` (4) — `SCHEMA_VERSION` равен последнему шагу; `ServerLanguageTest` (10) — набор языков совпадает с содержимым jar, а язык без консольного перевода получает английские строки, а не ключи. Сборка и весь набор — CI.

### 4.5.90
# 4.5.90
Чистая установка с `database.prefix: 'lwc_'` не поднималась: LWC не создавал таблицы и отключался с «The LWC database could not be migrated». Причина — шаг миграции 4.0.0_2, который на свежей базе считался провалившимся, а его провал запрещал `CREATE TABLE`. Заодно: сообщения старта и БД были английскими при `core.locale: ru`, а `-Dhaswellcore.language=ru` никак не влиял на создаваемый `core.yml`.

* **FIX** (`sql/PhysDB.java`, `doUpdate400_2`): шаг конверсии таблицы `rights` LWC3 стал обычным шагом миграции — возвращает «был ли шаг отвергнут» и пишет причину в лог. Раньше у него был `void`, все `RuntimeException` глотались, а `performDatabaseUpdates()` увеличивал версию схемы **всегда**: неудачная конверсия не повторялась никогда, зато `doUpdate400_4()` затем удалял только что добавленную колонку `rights`, и база оставалась половинчатой без единой строки в логе. Теперь при отказе версия не двигается, шаг повторяется при следующем старте
* **FIX** (`sql/PhysDB.java`, `doUpdate400_2`): конверсия читала `rights` и на каждой строке звала `loadProtection()`, т.е. те же кэшированные `PreparedStatement` — следующее выполнение закрывает предыдущий `ResultSet`, и вторая половина прав молча терялась. Теперь чтение идёт по собственным statement'ам, а права пишутся `UPDATE ... SET data = ?` в JSON-колонку (флаги защиты сохраняются, правки одной защиты — одним запросом, а не на каждую строку)
* **FIX** (`sql/PhysDB.java`, `precache()`): не работает, пока схема мигрирует (`migrating`) и до её готовности (`schemaReady`). `performDatabaseUpdates()` зовёт `doUpdate400_2()`, та грузит защиты, загрузка наполняет кэш, а кэш в конструкторе вызывает `precache()` — запрос по таблице, у которой в этот момент ещё/уже нет колонок. Исключение из `precache()` обрывало только что выполненную конверсию
* **FIX** (`sql/PhysDB.java`, `load()`): шаги 3.01 (таблица `limits`) и 3.02 (переименование таблиц LWC3 под префикс) выполняются **до** проверки «есть ли уже база», а не за ней. 3.02 — единственное место, которое переименовывает старые таблицы, а проверка спрашивает только имена с префиксом: база LWC3 не переименовывалась, и рядом с ней создавалась пустая схема. `hasExistingTables()` больше не считает «старую» базу существующей по имени без префикса
* **FIX** (`modules/limits/LimitsModule.java`, `sql/PhysDB.java`): отсутствующий `limits.yml` — не провал миграции. Таблица `limits` в этом случае **не** удаляется (иначе лимиты LWC3 терялись бы безвозвратно), шаг отвечает «всё в порядке», и `CREATE TABLE` выполняется. Раньше это был «failed», т.е. отказ от создания схемы на исправной базе
* **FIX** (`sql/Database.java`): `prepare()` больше не выдаёт закэшированный statement, который сейчас открыт (`lockStatement`/`releaseStatement`): повторное выполнение закрывает чужой `ResultSet`. Это и было причиной обрезанных выборок при чтении из двух statement'ов сразу; `useStatementCache` стал `volatile` (его переключает поток записи из другого потока)
* **FIX** (`sql/PhysDB.java`, `loadProtections()`): полный обход таблицы идёт по собственному statement'у и под общим локом — бэкап/очистка больше не получают половину строк, если в это время игрок открывает сундук
* **FIX** (язык консоли): все сообщения LWC в консоли (старт, ошибки подключения к БД, шаги схемы и миграций, бэкапы, очистка) вынесены в новый `lang/console_en.properties` и `lang/console_ru.properties` и печатаются на языке сервера: `-Dhaswellcore.language`, затем `core.locale`, затем `user.language`. Раньше они были английскими константами, поэтому при `core.locale: ru` игроки получали русские сообщения, а администратор — английские ошибки в том же логе. Сообщения о провале шага теперь называют сам шаг («4.0.0_5 (flags column)»), а не только «migration failed»
* **FIX** (`-Dhaswellcore.language`): при **создании** конфигов язык учитывается — `ru` даёт русские шаблоны `config/ru/*.yml` (все 7 файлов) и `locale: ru` в `core.yml`, `en`/без свойства — прежний английский. Уже существующие файлы не перезаписываются, поэтому выбранный администратором язык не меняется. Строка `locale:` правится в файле точечно: `Configuration.save()` перезаписывает YAML без комментариев, т.е. уничтожил бы все пояснения
* **FIX** (комментарии в конфиге): у каждого параметра `core.yml` есть пояснение (что делает, допустимые значения, единицы); русский шаблон подписан по-русски, набор ключей совпадает с английским 1:1 (проверяется тестом). Сама подстановка `locale:` вынесена в `util/config/ConfigLocale.java`: она меняет только значение нужной строки, не трогая комментарии (проверяется на реальных шаблонах, включая CRLF и `locale:` в комментарии)
* **FIX** (`lang/lwc_ru.properties`): добавлен отсутствовавший `lwc.confirm.none` («нечего подтверждать») — `tools/check-locales.py ru` теперь чист

**Тесты:** новый `ServerLanguageTest` (8) — флаг `-Dhaswellcore.language`, регион (`ru_RU` → `ru`), неизвестный язык → английский, подстановка `%1%/%2%`, неизвестный ключ возвращается ключом (лог не падает); новый `RightsConversionTest` (3) — source-скан: отказ 4.0.0_2 не двигает версию схемы, конверсия не ходит через кэш statement'ов, `precache()` не лезет в схему во время миграции; новый `ConfigLocaleTest` (9) — подстановка `locale:` сохраняет комментарии и набор ключей всех 7 шаблонов; `FreshInstallSchemaTest` обновлён под новую развилку (переименование LWC3 идёт до проверки «база уже есть», четыре ALTER-шага вместо восьми). Сборка и весь набор — CI.

### 4.5.89
# 4.5.89
Третий полный обход кода после 4.5.88 — **подтверждённых дефектов 0**, изменений в коде нет. Проверялись именно те места, которые построчный просмотр пропускает: переходы между слоями (кэш → база → модель), поведение после `/lwc admin reload database` и при неудачном старте, а также то, что `null` из одного слоя не превращается в исключение в другом.

* **Проверено** `sql/PhysDB.java` целиком по остаткам: счётчики (`decrementProtectionCount` не уходит ниже нуля, `refreshProtectionCount`, `hasAllProtectionsCached` при недоверенном счётчике отвечает «не всё в кэше»), `fetch`/`decodeCount`, `getProtectionCount*`/`getHistoryCount*` с `playerClause`/`bindPlayers` (UUID и имя, регистронезависимо), `load()` (проверка соединения, `hasExistingTables()` перед миграциями, отказ от `CREATE TABLE` при провалившемся шаге), `convertColumn` (сначала SELECT, потом UPDATE — курсор закрыт до записи), `performDatabaseUpdates` 0→6, `setDatabaseVersion` (UPDATE, при 0 строк — INSERT), `loadDatabaseVersion` (`parseIntOr`, без дублей строки `version`), `resolveProtection`/`resolveProtections` (закрытие `ResultSet`, `entity`, JSON прав и флагов), `precache` (`clearCacheSafely`/`fillCacheSafely` на главном потоке), `loadProtection(s)` (кэш → база, `cacheKey == null`), `registerProtection`/`registerEntityProtection` (проверка после INSERT), `saveProtection`, `removeProtection*`, `removeAllProtections` (history → INACTIVE, `invalidateLimitCounts`), `saveHistory` (RETURN_GENERATED_KEYS, `getSafeMetaData`), все `loadHistory`, `resolveHistory` (`splitLiteral` для `metadata`, неизвестные ordinal'ы, `markClean`), миграции `doUpdate300/301/302/330/400_1/_2/_4/_5/_6`, `createIndex`/`dropIndex`/`hasExistingTables`/`renameIfExists`/`isTableMissing`
* **Проверено** `lwc/LWC.java` — оставшиеся участки: конструктор и порядок инициализации (`SuperPermsPermissions`/`NoCurrency`/`ProtectionConfigurationCache`/`excludedWorlds` до первого чтения), `materialToString`/`configurationNames`/`normalizeMaterialName`, `adjustChestDirection` (не трогает 1.7.10), `findAdjacentDoubleChest`, `canAccessProtection`/`canAdminProtection` и их call-сайты, `depositItems`/`depositIntoOtherHalf`/`unstoredItems` (остаток возвращается, а не теряется), `mergeInventories`/`copyStacks`, `processRightsModifications` (тип, пароль, `@`/`-`/`*` префиксы, `UUIDRegistry`), `fastRemoveProtections*` (`isSafePlayerName`, `where` через `Lower()`), `enforceAccess`, `findProtection`/`findEntityProtection` и все перегрузки, `hasPermission`/`isPermissionExplicitlySet`/`hasPlayerPermission`, `isProtectable*`/`resolveProtectionConfiguration*` (кэш с `NONE`-сентинелом, блоки мода по id), `load`/`reload`/`reloadDatabase`/`destruct`, `getVersion`/`getApiVersion`, `blockEquals`/`removeBlocks`/`removeInventory`, `removeModes`/`notInPersistentMode`
* **Проверено** `model/Protection.java` целиком: `Type`, `equals`/`hashCode` (только поля из `equals`, `id == 0` для ещё не сохранённых), `isOwner`/`isRealOwner` (несжатый UUID, `IllegalArgumentException` → сравнение по имени), `createHistoryObject`/`getRelatedHistory` (однократная загрузка, `historyLoaded`, снимок-копия), `hasFlag`/`addFlag`/`removeFlag`, `getAccess`/`getPermissions`/`removeTemporaryPermissions`, `addPermission`/`removePermissions` (регистронезависимо, `*`), `isBlockInWorld` (entity/выгруженный мир/блок мода — «жив»), сеттеры и сброс `cachedBlock`, `remove`/`removeCache`/`radiusRemoveCache`, `save`/`saveNow`/`checkAndSaveHistory`, `getBukkitWorld`/`getBukkitOwner`/`getBlock`, `toString`/`typeToString`
* **Проверено** `model/{History,LWCPlayer,Permission,Flag,Action,ConfirmAction,Mode}.java`, `util/DatabaseThread.java` (очередь `ConcurrentLinkedQueue`, «снять из очереди только после успешного сохранения», `volatile running`/`lastFlush`, keepalive и `reconnect()` только после `markStarted`), `util/{StringUtil,ProtectionFinder,UUIDRegistry,AuthGate,ProtectionConfigurationCache,Statistics,ProtectableEntities}.java`, `util/{config,locale,matchers}/*`, `cache/*`, `io/*`, `sql/{Database,Table,Column}.java`, `scripting/*` + события, `migration/*`, `integration/*`, `listeners/*` целиком, `modules/*` целиком (включая `admin/*`, `modes/*`, `limits/*`, `setup/*`) и `modules/economy`
* **Заодно** прогнаны сканы: разбор всех 155 `.java` парсером `javalang` (0 ошибок), `split(" "|",")` на данных игрока/конфига, `if (x = y)`, `catch`, возвращающий `true`/`false`, `parseInt/parseLong/parseDouble` без `try`, мутация коллекции внутри `for-each`, число `?` против числа `setX` в `prepare(...)`, ключи `sendLocale`/`parseMessage` против `lang/lwc_en.properties` (123 ключа, все есть)

**Наблюдения без правок** (не дефекты, поведение осознанное либо требует решения владельца): `lwc.allflags` есть в `plugin.yml`, но в `BaseFlagModule` используется как обычный fallback-узел; `version`-строка `internal` пишется через UPDATE→INSERT; `Protection.radiusRemoveCache` обходит 7³ = 343 ключа на каждое удаление (дёшево, но заметно при массовых purge — массовые команды его не вызывают); `LimitsModule.mapProtectionLimit` при отсутствии `limits.yml` отвечает 0, но до него теперь не доходит: `hasReachedLimit` в этом случае возвращает `false`.

**Тесты:** новых нет — правок в коде нет, все затронутые места уже покрыты сторожевыми тестами (`NullGuardSourceTest`, `CacheThreadSafetySourceTest`, `PlayerNameSafetyTest`, `SplitLiteralTest`, `LiteralSplitSourceTest`, `HistoryMetaDataTest`, `Backup*`, `ProtectionCacheSizingTest`, `MethodCounterConcurrencyTest` и др.). Сборка и весь набор — CI этого коммита.

### 4.5.88
# 4.5.88
Аудит вне Java-логики (ресурсы, `plugin.yml`, локали, скрипты) плюс повторная проверка одной категории, которую построчный просмотр пропускает: **`String.split()` — это регэксп**, а в него передаётся то, что набрал игрок. Найдено 2 дефекта, оба исправлены.

* **FIX** (`util/StringUtil.java` и 8 вызовов): пароль, список прав и любой свободный текст шли через `split(" ")`. Пароль вида `a.*b` давал `PatternSyntaxException` прямо из обработчика клика, а `a|b` молча резался на два куска — в базу попадал хеш **части** пароля, и открыть защиту после этого было невозможно. Добавлен `StringUtil.splitLiteral(value, separator)` (разделитель — literal, пустые хвостовые куски сохраняются) и он используется во всех местах, где данные пришли от игрока или из старого конфига: `LWCPlugin.onCommand` (все алиасы: `cpassword`, `cprivate`, `cdonation`, `cmodify`, `cunlock`, `climits`, `cadmin`, флаги, режимы и остаток команды), `CreateModule` (тип + данные действия и список прав), `ModifyModule` (права из действия), `AdminPurge` (имена игроков), `AdminLocale` (bind-значения), `TimeUtil.parseTime` (`/lwc admin expire <время>`), `ConfigPost300` (значения `lwc.properties`: список блоков и регионов), `PhysDB.resolveHistory` (колонка `metadata`)
* **FIX** (`model/History.java`): `getSafeMetaData()` собирал метаданные через `StringUtil.join(...)`, а тот (и `join(String[])` по умолчанию) склеивает пробелом **и делает `trim()` всего результата**. Читатель режет колонку по запятой, поэтому на диск уходила одна «склеенная» запись вида `creator=Alice destroyer=Bob`, а пробел в начале/конце значения терялся при каждом сохранении (`destroyer=Notch of <server>`). Теперь запись — явная склейка через запятую без `trim()`; публичный `StringUtil.join(String[])` оставлен с прежним поведением, потому что менять документированную сигнатуру ради одного вызова нельзя

**Тесты:** новый `SplitLiteralTest` (5) — обычный текст режется как раньше, `a.*b`/`a|b`/`(unclosed`/`50$[]{}\^+\` проходят целиком, разделитель literal, `null`/пустые значения не теряются. Новый `LiteralSplitSourceTest` (3) — source-скан: падает, если `split(" ")` или `split(",")` снова появятся в коде на данных команды/конфига (и проверяет, что все 7 исправленных мест продолжают использовать `splitLiteral`). В `HistoryMetaDataTest` добавлены 2 теста на сохранённую форму метаданных: запятая как разделитель, сохранение пробелов и пустых записей при round-trip.

### 4.5.87
# 4.5.87
Ещё один полный обход всего кода (152 класса ядра + 3 класса модуля экономики) — **подтверждённых дефектов 0**, изменений в коде нет.

* **Проверено** `lwc/LWCPlugin.java` целиком: `onEnable`/`onDisable`, `preload()` (единое вычисление `ModuleLoader.ROOT_PATH` до первого чтения конфига, локали и бэкапа), `loadLocales()` (закрытие `JarFile` в `finally`, `MissingResourceException` из `openLocaleEntry()` вместо NPE из `getInputStream(null)`), `getCurrentLocale()` (пустое значение в `core.locale` не превращается в `lang/lwc_.properties`), `registerEvents()`, `onCommand` (алиасы, `StringUtil.join` для аргументов)
* **Проверено** `lwc/LWC.java` 300–520: `configurationNames()` (id для блоков мода, wildcard'ы последними), `normalizeMaterialName()`, `adjustChestDirection()` (1.7.10 не переписывается — там `data` не содержит направление), `findAdjacentDoubleChest()`, `canAccessProtection(Player, Block)`, `canAdminProtection(Player, Protection)` и все 7 его call-сайтов (каждый проверяет `protection` до вызова либо получает `true` осознанно)
* **Проверено** `listeners/LWCEntityListener.java` целиком: `mayBreak()` (взрыв никогда не снимает защиту), `onVehicleEnter`/`onVehicleDamage`/`onVehicleDestroy` (`ProtectableEntities` — только рамки, картины и вагонетки-хранилища), рефлексия `isCreeperHealActive()` (`Throwable`, а не `NoClassDefFoundError` на сервере без CreeperHeal)
* **Проверено** `listeners/LWCPlayerListener.java` целиком: `onInventoryOpen` (сущность-хранилище и `BlockState`), `onPlayerInteract` (null-блок до `getState()`, `onlyProtectWhenOwnerIsOnline/Offline`), `onInventoryClick` (`getHolder()` под `AbstractMethodError`, `COLLECT_TO_CURSOR`, донат-сундуки), `areEnchantmentsEqual()`
* **Проверено** `modules/doors/DoorsModule.java` целиком: `moddedDoor` по биту `0x8`, `getBottomHalf()`, `isDoubleDoorPartner()`, `changeDoorStates()` (нижняя/верхняя половина, `null`-аргументы), `resolveAction()` для пустого `doors.action`
* **Проверено** `sql/PhysDB.java` — шаги миграции `doUpdate*`, `isTableMissing()`/`renameIfExists()`/`dropColumn()`/`addColumn()` и их ответ «шаг не удался»; **проверено** `util/Version.java` (`calculateWeights()`, `parseNumber()`), `lwc/LWCInfo.java` (`FULL_VERSION` при отсутствии `Implementation-Version`), `util/Updater.java` (`renderUpdateNotice()`, разбор `tag_name`), `util/DatabaseThread.java` (flush, keepalive, `reconnect()` только после старта базы, `volatile`-поля), `modules/credits/CreditsModule.java` (daemon-поток и `current == thread`), `modules/limits/ProtectionCountCache.java` (`expireIdle()`, `adjust()`), `io/*`, `cache/*`, `model/{Flag,History,LWCPlayer,Action,Mode,ConfirmAction}.java`, `util/{ProtectionFinder,matchers/*,config/*,locale/*,ProtectableEntities,StringUtil,TimeUtil,Statistics,UUID*}.java`, `modules/admin/*` целиком, `modules/{free,destroy,owners,info,fix,modify,create,setup}/*`, `modules/pluginsupport/{Towny,WorldGuard}.java`, `integration/*` и `modules/economy/EconomyModule.java` (все ветки цены, скидки, кэша и возврата)
* **Заодно** прогнаны массовые сканы по всем 250 `.java`: синтаксис (парсер `javalang` — 0 ошибок), `if (x = y)` вместо `==`, `catch`, возвращающий `true`/`false` на ошибке (только намеренные ответы миграции), `parseInt/parseLong/parseDouble` без `try`, мутация коллекции внутри `for-each`, число `?` против `setX` в `prepare(...)`, «рискованные геттеры + `.equals/trim`», ключи `sendLocale` против всех `lang/*.properties` — ни одного нового совпадения

**Тесты:** новых тестов нет — правок в коде нет, а все проверенные места уже покрыты существующими сторожевыми тестами (`NullGuardSourceTest`, `PluginCastSourceTest`, `MessageParserGuardSourceTest`, `ProtectionCountCacheTest` и др.). Сборка и весь набор — CI этого коммита.

### 4.5.86
# 4.5.86
Аудит кода, продолжение: необязательные интеграции больше не роняют запуск плагина, а бэкап и конверсия базы не «успешны» при неудачном подключении.

* **FIX** (`integration/currency/EssentialsCurrency.java`, `integration/permissions/BukkitPermissions.java`): `getPlugin("Essentials")` / `getPlugin("PermissionsBukkit")` отвечает тем, что лежит в менеджере плагинов под этим именем, а приведение к ожидаемому классу шло без проверки. Другой плагин с тем же именем (или shaded-сборка) давал `ClassCastException` прямо из `LWC.load()` — LWC полностью отключался вместо работы без необязательной интеграции. Теперь `instanceof`, как уже было у `WorldGuard`/`Towny`/`BOSEconomy`
* **FIX** (`integration/permissions/BukkitPermissions.java`): `handler.getGroups(name)` у PermissionsBukkit отвечает `null` для неизвестного игрока, а код сразу звал `size()` — NPE вылетал из проверки доступа, то есть из открытия сундука. Теперь пустой список, и исключение плагина прав отвечает группами из SuperPerms
* **FIX** (`migration/MySQLPost200.java`): после `reloadDatabase()` конверсия SQLite→MySQL вызывала `migrator.migrate(sqlite, getPhysicalDatabase())` без проверки, что новая база вообще открылась. `migrate()` падал на `null` уже в собственном `catch`, в логе оставалось только «something bad happened», а повторная конверсия при следующем старте не гарантировалась. Теперь сообщение в лог, закрытие SQLite-подключения и файл остаётся на месте
* **FIX** (`io/BackupManager.java`): фоновая задача бэкапа создаёт собственное подключение и не проверяла результат `connect()`. Неудачное подключение (MySQL не даёт второе соединение) приводило к NPE на `getConnection().createStatement()`, и админ видел `Backup exception caught: null`. Теперь проверка с понятным сообщением, файл-обрубок удаляется как и раньше
* **FIX** (`listeners/LWCPlayerListener.java`): `onPlayerInteract` брал `event.getClickedBlock()` и сразу звал `getState()`; `catch (NullPointerException)` для «битого tile entity» сам падал на `block.getLocation()`, поэтому исключение уходило из обработчика. Добавлена проверка `block == null`
* **FIX** (`lwc/LWC.java`): `findProtection(Location)` вызывался с локацией мира, который уже выгружается — `cacheKey()` отвечает `null`, и запасной путь `findProtection(location.getBlock())` падал на отсутствующем мире. Теперь «защиты нет» вместо исключения в обработчике взаимодействия

**Тесты:** новый `PluginCastSourceTest` — сканирует исходники и падает, если приведение `= (SomePlugin) plugin;` появится без проверки `instanceof` выше в том же методе (WorldGuard/Towny/BOSEconomy и две исправленные интеграции проходят).

### 4.5.85
# 4.5.85
Аудит кода, продолжение: убраны обращения к базе, парсеру локалей и конфигам, которые падали после `/lwc admin reload database`, при отсутствии файлов локали или limits.yml.

* **FIX** (`io/BackupManager.java`): `RestorableProtection.wrapProtection()` отвечает `null` для защиты с нечитаемой датой, и этот `null` уходил прямо в `writeRestorable()` — падение ловил `catch` на одну защиту, поэтому защита молча пропускалась из бэкапа, который при этом считался успешным. Добавлен `writeProtection()`: пишет строку журнала и пропускает её; `RestorableBlock.wrapBlock()` больше не передаётся без проверки
* **FIX** (`modules/setup/DatabaseSetupModule.java`): `/lwc setup database <type>` вызывал `migrator.migrate(fromDatabase, null)`, если новый движок не открылся — `migrate()` падал уже в своём `catch`, поэтому админ видел стектрейс и «conversion failed» вместо причины. Теперь проверка цели, сообщение в лог, корректный возврат к прежней базе и закрытие старого подключения
* **FIX** (`modules/modes/DropTransferModule.java`): режим `dropTransfer` переживает релоад базы, и каждый выброшенный предмет шёл через `getPhysicalDatabase().loadProtection()` — без базы падало всё событие drop. Теперь режим выключается с сообщением
* **FIX** (`modules/entities/EntityModule.java`): `/centity`/`/cunlockentity` без базы падали на `registerEntityProtection()` после того, как событие регистрации уже прошло (лимиты, WorldGuard). Теперь проверка до регистрации
* **FIX** (`modules/flag/MagnetModule.java`): задача магнита работает по расписанию всё время жизни сервера и падала каждый проход на `loadProtections()`, если базы нет (после неудачного реконнекта) — очередь предметов при этом не разбиралась. Теперь проход просто пропускается
* **FIX** (`modules/limits/LimitsModule.java`, `modules/limits/LimitsV2.java`): подсчёт защит для лимитов вызывается из события размещения блока; без базы `getProtectionCount()` падал NPE прямо в обработчике размещения. `LimitsModule.countProtections()` отвечает 0 (и не кеширует), три реализации `LimitsV2.Limit.getProtectionCount()` — тоже
* **FIX** (`modules/limits/LimitsModule.java`): `set()` и `save()` не проверяли `configuration == null`, хотя `limits.yml` загружается без извлечения (`Configuration.load(..., false)`) — на сервере без файла конверсия таблицы `limits` из 3.x падала на записи ключей
* **FIX** (`modules/modify/ModifyModule.java`): `/cmodify id:<id>` без базы падал NPE вместо «protection not found»
* **FIX** (`modules/history/HistoryModule.java`): `/lwc details <id>` и `/lwc history` обращались к базе без проверки (у пути с инструментом она была) — после релоада базы команда падала вместо «no results»
* **FIX** (`modules/{create,info,debug}/`, `listeners/LWCBlockListener.java`, `lwc/LWC.java`): `getMessageParser().parseMessage(...)` вызывалось без проверки на `null`, а `loadLocales()` при нечитаемом jar возвращает управление без парсера. Падало в `/lwc info`, `/lwc flag`, `/cmodify private` (тип уже сохранён), при авто-регистрации (защита уже в базе — и событие `POST_REGISTRATION` не рассылалось) и в уведомлении на каждом клике по защищённому блоку. Теперь парсер читается в локальную переменную с проверкой и запасным значением
* **FIX** (`modules/economy/EconomyModule.java`): кеш цен `cache` был обычным `HashMap`, который чистит `onReload` на главном потоке и читают расчёты цены в обработчике регистрации, плюс `containsKey()`+`get()` — теперь `synchronizedMap` и одно чтение с разбором значения. Счётчик защит для скидки `TOTAL` тоже больше не падает без базы

**Тесты:** новый `MessageParserGuardSourceTest` — сканирует исходники и падает, если `getMessageParser().parseMessage(...)` появится снова (плюс проверка, что `loadLocales()` по-прежнему может вернуться без парсера).

### 4.5.84
# 4.5.84
Аудит кода: убраны падения, которые срабатывали на реальных путях — «нет базы», «нет валюты», «нет локали», счётчики из разных потоков.

* **FIX** (`cache/MethodCounter.java`): счётчики `/lwc admin report` были обычным `HashMap` с неатомарным `get()`+`put()`. Их дёргают главный поток, поток сброса и асинхронные задачи (restore, purge), поэтому часть вызовов терялась, а отчёт, запущенный во время записи, мог упасть с `ConcurrentModificationException` прямо в `sortByValue()`. Теперь `ConcurrentHashMap` + короткий `synchronized` на изменение, а сортируется копия. `null`-имя метода больше не создаёт запись и не бросает
* **FIX** (`util/Statistics.java`): счётчик запросов был `static int` с `queries++` — то же самое, часть запросов терялась, и раздел «Queries» занижал нагрузку. Стал `AtomicLong`, добавлен `getQueryCount()`
* **FIX** (`util/Statistics.java`): `/lwc admin report` падал NPE, если `getPermissions()`/`getCurrency()` ещё не назначены или если `getPhysicalDatabase()` равен `null` (после `/lwc admin reload database`). Теперь пишет `none` / `not connected`
* **FIX** (`modules/history/HistoryModule.java`): обе строки `/lwc history` звали `lwc.getCurrency().getMoneyName()` без проверки. Добавлен `moneyName(LWC)`, который отвечает пустой строкой вместо исключения
* **FIX** (`lwc/LWC.java`): поля `permissions` и `currency` инициализированы (`SuperPermsPermissions` и `NoCurrency`) вместо `null` — окно между конструктором и `load()` больше не превращает любой вызов в NPE
* **FIX** (`util/ProtectionFinder.java`): `fullMatchBlocks()` на поисковике без базового блока клал в список `null`, а `getProtectionMatchers()` читал `baseBlock.getType()`. Добавлены проверки и публичный `setBaseBlock()`; `reset()` по-прежнему не вызывается — он бы стёр защиту, которую вызывающий ещё использует
* **FIX** (`modules/admin/AdminRebuild.java`): `/lwc admin rebuild confirm` падал NPE без базы и мог упасть посередине долгой перестройки, если база исчезла. Теперь сообщение и корректная остановка
* **FIX** (`modules/admin/{AdminFind,AdminRemove,AdminView,AdminForceOwner,AdminQuery}.java`): пять команд админа обращались к `getPhysicalDatabase()` без проверки (у `query` проверка была только в ветке «where»). Теперь отвечают «LWC is not connected to a database right now»
* **FIX** (`modules/setup/DatabaseSetupModule.java`): `/lwc setup database <type>` первым делом читал `getPhysicalDatabase().getType()` — на сервере с упавшим подключением это NPE из единственной команды, которая могла бы помочь
* **FIX** (`modules/free/FreeModule.java`): отложенный на `/lwc confirm` callback удаления всех защит падал NPE, если база успела исчезнуть
* **FIX** (`lwc/LWCPlugin.java`): `loadLocales()` читает `core.locale` в `try` — ошибка конфигурации больше не оставляет плагин без сообщений

**Тесты:** новые `MethodCounterConcurrencyTest` (8 потоков × 2000 на счётчик, отчёт во время записи, `null`-имя), `StatisticsQueryCounterTest` (8 × 5000 запросов), `ProtectionFinderEmptyTest`, `HistoryMoneyNameTest`.

### 4.5.83
# 4.5.83
Из раздела «Установка» в описании релиза убран четвёртый пункт.

* **REMOVE** (описание релиза, `.github/workflows/release.yml`): шага «Перезапустите сервер» больше нет — в списке остались три строки: скачать `LWC-v<версия>.jar`, положить в `plugins/`, удалить предыдущую версию LWC если она имеется. Перезапуск сервера — то, что администратор делает после любой замены плагина, отдельным пунктом он только удлинял список

**Тесты:** `theInstallStepsAreTheFourOnTheReleasePage` переименован в `theInstallStepsAreTheThreeOnTheReleasePage` — проверяет ровно три шага в правильном порядке и падает, если в блоке появится четвёртый. Всего **423/423**, сборка — CI этого коммита.

### 4.5.82
# 4.5.82
Названия разделов в описании релиза — **заголовки третьего уровня**, как на образце.

* **FIX** (описание релиза, `.github/workflows/release.yml`): жирного начертания (`**Установка**`) не хватало — слово терялось между таблицей и списком, не читалось как заголовок раздела. Теперь `### Внесённые изменения` и `### Установка`: это тот же заголовочный кегль и жирный шрифт, что и на образце, но **`h3` не подчёркивается** — подчёркивание GitHub дорисовывает только к `h1`/`h2` (это оно и давало две лишние линии в 4.5.80). Разделительная линия осталась одна — `---` между таблицей и блоком установки
* **Заодно** шаги установки не тронуты: те же четыре строки, тот же порядок, скачать → `plugins/` → удалить старую версию → перезапустить

**Тесты:** `theSectionTitlesAreNotHeadings` заменён на `theSectionTitlesAreThirdLevel` — требует `###` у обоих названий, запрещает любой `#`/`##`/`===` в выводимом теле (иначе подчёркивание вернётся) и проверяет порядок: название → таблица → линия → название → шаги. Всего **423/423**, сборка — CI этого коммита.

### 4.5.81
# 4.5.81
Убраны две лишние линии в описании релиза: под заголовками разделов.

* **FIX** (описание релиза, `.github/workflows/release.yml`): названия разделов были `##`-заголовками, а GitHub **по своему CSS подчёркивает `h1`/`h2` линией** — отсюда две линии: одна между «Внесённые изменения» и таблицей, вторая сразу под «Установка». Теперь названия разделов — жирные строки (`**Внесённые изменения**`, `**Установка**`). Разделов по-прежнему два, и они по-прежнему разделены единственной горизонтальной линией `---`, которая стоит там, где нужно — перед «Установка»

**Тесты:** `theBodyIsSplitByTwoHeadings` заменён на `theSectionTitlesAreNotHeadings` — запрещает `##` и setext-подчёркивание (`===`) в теле и проверяет, что оба жирных названия стоят выше своих половин (таблицы и списка). Всего **423/423**, сборка — CI этого коммита.

### 4.5.80
# 4.5.80
Раздел «Установка» в описании релиза — по образцу, плюс разделительная линия перед ним.

* **FIX** (описание релиза, `.github/workflows/release.yml`): шаги установки приведены к виду образца — ровно четыре строки: скачать `LWC-v<версия>.jar`, положить в `plugins/`, **удалить предыдущую версию LWC если она имеется**, перезапустить сервер. Убраны формулировка «из раздела **Assets** ниже» и лишний пятый шаг про проверку консоли. Шаг про удаление старой версии — не формальность: если оставить прежний JAR в `plugins/`, сервер может поднять именно его, и «обновление» тихо не произойдёт
* **FIX** (разделительная линия): между таблицей изменений и заголовком «Установка» добавлена горизонтальная линия (`---`). GitHub не рисует рамку между таблицей и следующим заголовком — без линии заголовок прилипал к таблице и читался как её последняя строка

**Тесты:** новый `aRuleSeparatesTheTableFromTheInstallation` — линия есть и стоит строго между таблицей и заголовком; `theInstallStepsAreAllThere` заменён на `theInstallStepsAreTheFourOnTheReleasePage` — все четыре шага на месте, в правильном порядке, дословно по образцу, и пятого шага не появилось. Всего **423/423**, сборка — CI этого коммита.

### 4.5.79
# 4.5.79
Вёрстка описания релиза приведена к виду страницы NuclearCraft: **заголовки разделов на месте**, таблица из **трёх колонок**.

* **FIX** (описание релиза, `.github/workflows/release.yml`): в 4.5.76–4.5.78 заголовки `## Внесённые изменения` и `## Установка` были убраны, и правка сделала хуже: полосы над разделами на странице релиза рисует **сам GitHub** под каждым `##`-заголовком, это не разметка, а рамка. Без заголовков таблица изменений и список шагов слиплись в один блок без разделителей. Теперь тело релиза снова состоит из двух половин — `## Внесённые изменения` с таблицей и `## Установка` с нумерованным списком — и `##` стоят именно там, где на образце: над своей половиной, а не под ней
* **FIX** (таблица изменений, `tools/release-notes.sh`): убрана колонка «Тип». Три столбца отжимали описание — единственное, что читатель ищет в таблице, — до нескольких слов в строке, а категория («Исправлено», «Добавлено») лишь повторяла формулировку самого пункта. Теперь `| # | Описание изменения | Коммит |`, как на образце; строки таблицы переписаны под новый заголовок, иначе таблица отрендерилась бы как текст

**Тесты:** `theBodyHasNoHeadingsButKeepsTheInstallSteps` заменён на три: `theBodyIsSplitByTwoHeadings` (оба заголовка есть и каждый стоит **выше** своей половины), `theInstallStepsAreAllThere` (шаги и нумерация на месте) и `theChangeTableHasNoTypeColumn` (заголовок таблицы без «Тип», строки совпадают с заголовком). Попутно поправлен `theNotesDegradeWhenGitIsUnavailable` — fallback-таблица тоже двухколоночная. Всего **422/422**, сборка — CI этого коммита.

### 4.5.78
# 4.5.78
Оформление блока установки в описании релиза: **жирный подзаголовок + нумерованный список**, как на скриншоте, вместо трёх строк, приклеенных сразу под таблицей.

* **FIX** (описание релиза, `.github/workflows/release.yml`): после 4.5.77 шаги шли «голым» списком сразу под таблицей изменений — визуально это читалось как продолжение таблицы, без отдельного блока. Теперь перед списком стоит отдельная строка `**Установка**` (жирная, не `##`-заголовок: сами заголовки остаются убранными, как и просили), затем пустая строка и список. Имена файлов и папок выделены кодом: `LWC-v<версия>.jar`, `plugins/`
* **FIX** (шаг 4): добавлена проверка результата — при включении LWC в консоли не должно быть `[SEVERE]` и `could not start`. Раньше инструкция заканчивалась на «перезапустите сервер», и единственным способом узнать, что плагин не встал, было заметить это потом в игре

**Тесты:** `ReleaseNotesTest.theBodyHasNoHeadingsButKeepsTheInstallSteps` дополнен проверкой оформления: наличие строки `**Установка**` и то, что она стоит **до** первого шага (иначе блок снова расплющится в продолжение таблицы). Плюс сохранены прежние проверки — ни одного `##`-заголовка в теле и все шаги на месте. Всего **420/420**, сборка — CI этого коммита.

### 4.5.77
# 4.5.77
Уточнение к 4.5.76: **инструкция по установке возвращена**, убраны только заголовки.

* **FIX** (описание релиза, `.github/workflows/release.yml`): в 4.5.76 вместе с заголовком «Установка» пропали и сами шаги — страница релиза осталась с одной таблицей изменений и ни словом о том, что делать со скачанным JAR. Заголовки (`## Внесённые изменения`, `## Установка`) действительно дублировали страницу: у неё есть собственный заголовок и список файлов в «Assets», — а вот три шага нужны. Теперь тело релиза — таблица изменений и сразу за ней нумерованный список: скачать `LWC-v<версия>.jar` из раздела **Assets**, положить в `plugins/`, перезапустить сервер. Ни одного markdown-заголовка в теле не осталось
* **FIX** (формулировка первого шага): «Скачайте … **ниже**» заменено на «из раздела **Assets** ниже» — теперь понятно, что файл не в тексте, а в списке файлов релиза

**Тесты:** `ReleaseNotesTest.theBodyIsOnlyTheChangeTable` заменён на `theBodyHasNoHeadingsButKeepsTheInstallSteps`: он требует, чтобы в теле не было ни одного заголовка, но при этом сохранились все три шага установки (проверяются и текст шагов, и нумерация `1.`/`2.`/`3.`), всего **420/420**, сборка — CI этого коммита.

### 4.5.76
# 4.5.76
Продолжение прохода по `PhysDB`/`LWC`: **`/lwc admin clear protections` удалял приват-ы, но не историю**, и `canAccessProtection` падал на блоке без локации.

* **FIX** (`PhysDB.removeAllProtections`): удалялись только строки `protections`. История (`protections.history`) оставалась в статусе `ACTIVE`, поэтому `/lwc history` продолжал показывать транзакции по локам, которых больше нет, а `History`-счётчики модуля истории считали их действующими. Теперь перед `DELETE` выполняется `UPDATE ... history SET status = <INACTIVE> WHERE status = <ACTIVE>` — та же пометка, что делает обычное `Protection.remove()` (массовое удаление её пропускало)
* **FIX** (`PhysDB.removeAllProtections`): вызывался `connection.createStatement()` **без проверки соединения**, а `Statement` закрывался только на успешной ветке. `/lwc admin clear` сразу после `/lwc admin reload database` (или при неудачном старте) падал `NullPointerException` прямо из команды, а сбой `DELETE` оставлял statement открытым
* **FIX** (`LWC.canAccessProtection(Player, Block)`): `findProtection(block.getLocation())` вызывался без проверки. `Location` у блока в выгруженном чанке равна `null` в момент выгрузки, а `canAccessProtection(player, block)` — это вход из обработчиков клика (`DoorsModule` открывает вторую половину двери именно через неё), и там падение выглядело как «внутренняя ошибка» после клика. Теперь «блока нет» — это «доступа нет ничего», т.е. `true` (как и `null`-приват в перегрузке); на приват не влияет

**Тесты:** в `ProtectionCountTest` добавлены `clearingEveryProtectionClosesTheHistoryOnes` (source-scan: `UPDATE ... history SET status` в `removeAllProtections`, проверка `connection == null`, закрытие в `finally`) и `aMissingBlockIsAccessible`, всего **419/419**, сборка — CI этого коммита.

### 4.5.75
# 4.5.75
Следующий проход по `PhysDB`/`LWC`: **счётчик приват-ов уходил в минус, и тогда любой блок считался незащищённым**.

* **FIX** (`PhysDB.decrementProtectionCount`, `removeProtection`): счётчик известных приват-ов — это число, с которым `hasAllProtectionsCached()` сравнивает размер кэша, а от этого ответа зависит, **разрешено ли `loadProtection()` вообще идти в базу**. Он уменьшался на 1 на каждый id списка массового удаления, ещё до того, как строка удалена: повторная команда по тому же/пересекающемуся списку (например `/lwc admin purge` дважды или `cleanup` после `expire`) вычитала уже удалённые id и уводила счётчик **ниже нуля**. При отрицательном значении `cache.size() >= protectionCount` истинно для любого кэша, включая пустой: LWC считал, что «всё уже в кэше», и отвечал «привата нет» на замкнутые блоки, которых в кэше не было, — то есть такой сундук можно было открыть. Теперь счётчик не может стать отрицательным (`Math.max(0, …)`), а `hasAllProtectionsCached()` отказывается считать кэш полным при отрицательном значении — на случай, если такое число уже лежит в памяти после обновления без перезапуска
* **FIX** (`LWC.fullRemoveProtections`): та же причина со стороны вызывающего — вычитание шло **по id до выполнения `DELETE`**, а не по реально удалённым строкам. Теперь пакет удаляется, берётся `executeUpdate()` (число затронутых строк) и вычитается именно оно: `decrementProtectionCount(removed)`. Сообщение «REMOVED n / total» печатается после пакета, как и раньше, но `n` теперь соответствует реальной границе пакета (в старом коде на последнем неполном пакете счётчик показывал на 1 больше)
* **FIX** (`PhysDB.removeProtection`): единичное удаление тоже идёт через кламп (`decrementProtectionCount(affected)`), чтобы `protectionCount` не стал отрицательным, если строку уже удалили параллельно

**Почему это было незаметно:** при обычной работе счётчик сходится (регистрация `++`, удаление `--`), и отрицательное значение появляется только после массовых административных команд по уже удалённым строкам. Проявление — не ошибка в логе, а «дыра»: часть замкнутых блоков вдруг перестаёт быть закрытой до `/lwc admin reload` или перезапуска.

**Тесты:** добавлен `ProtectionCountTest` (5 тестов): кламп при массовом удалении, обычное уменьшение, игнорирование `0`/отрицательного количества, правило `hasAllProtectionsCached()` при отрицательном/большом/полном счётчике, наличие самого guard'а в `PhysDB` и source-scan `fullRemoveProtections()` (падает, если вычитание снова станет «по одному id»). Всего **417/417**, сборка — CI этого коммита.

### 4.5.74
# 4.5.74
Замечание по релизам: **в таблице изменений на странице релиза все строки ссылаются на сам релиз**, а не на коммит с исправлением, и ссылка меняется при пересборке той же версии (у v4.5.73 все 8 строк указывали на последний коммит ветки).

* **FIX** (`.github/workflows/release.yml`): `actions/checkout@v4` по умолчанию клонирует **один** коммит. Генератор описания (`tools/release-notes.sh`) ищет коммит раздела через `git log -S "### <версия>" -- changelog.md` и берёт **самый старый** результат — «раздел впервые появился здесь». В клони из одного коммита единственный кандидат — тот, который собирается сейчас, поэтому каждой строке таблицы доставался SHA сборки: подпись «этот пункт сделан вот этим коммитом» была технически верной только для последнего коммита и бессмысленной для остальных. Теперь checkout идёт с `fetch-depth: 0`, и ссылка указывает на коммит, в котором пункт changelog действительно появился. Побочно исправлено: при повторном запуске сборки той же версии (`gh run rerun`, пере-публикация) ссылки больше не «переезжают» на новый SHA
* **FIX** (`tools/release-notes.sh` — поведение не менялось, но теперь работает как задумано): фолбэк на трёхколоночную таблицу остаётся для сборки из архива без `.git`; в обычной сборке он больше не срабатывает «случайно правильно»

**Тесты:** в `ReleaseNotesTest` добавлен `theWorkflowChecksOutTheWholeHistory` (падает, если у checkout снова нет `fetch-depth: 0` или появился `fetch-depth: 1`), всего **411/411**. Сборка и тесты — CI этого коммита.

### 4.5.73
# 4.5.73
Замечание по логу: **чистая установка LWC не запускается**. На пустом `lwc.db` плагин проходит цепочку
`Could not rename the LWC3 tables to the prefix "lwc_"` → `A database migration failed, so the schema is left as it is (no CREATE TABLE)` → `ModuleException: no such table: lwc_internal` → `LWC could not start: ... no such table: lwc_protections` и отключается. Ниже — причина и что исправлено.

* **FIX** (`PhysDB.load()`): перед созданием таблиц шёл список шагов обновления схемы (`doUpdate301/302/330/400_1/400_4/400_5/400_6`), и **каждый** из них сообщает «шаг отклонён», когда изменять нечего. На новой базе таблиц нет вообще, поэтому «отклонены» были все шаги, флаг `migrated` становился `false`, и `CREATE TABLE` не выполнялся — хотя мигрировать было нечего. Теперь это различается: `hasExistingTables()` проверяет, есть ли в базе хотя бы одна таблица с настроенным префиксом (`internal`/`protections`/`history`) или старая таблица `protections` без префикса (LWC 3.x, которую переименовывает 3.02). Шаги выполняются только если **есть что** обновлять. Пустая база сразу получает схему
* **FIX** (`PhysDB.doUpdate302()`): три `renameTable()` объединялись через `|=`, поэтому отсутствие исходной таблицы считалось ошибкой переименования — на чистой базе это и давало строку `Could not rename the LWC3 tables...`. Теперь `renameIfExists()` сначала проверяет наличие таблицы: **нет таблицы — переименовывать нечего, это успех**; ошибкой считается только реальный отказ `ALTER TABLE`. Вторым изменением: при пустом префиксе шаг возвращал `true` («не удалось»), хотя без префикса старые имена уже совпадают с теми, что использует весь `PhysDB` — старая установка с префиксом по умолчанию (`''`) отключала себя зря
* **FIX** (`PhysDB.doUpdate400_5()`, конвертация `flags` → флаги): метод возвращал **захардкоженный `true`**, то есть сообщал «миграция не удалась» ровно тогда, когда только что успешно сконвертировал строки. Для LWC 3.x-установки это гарантированно блокировало `CREATE TABLE`. Теперь ответ — результат `dropColumn(... flags)`: если колонку снять не удалось, следующий старт сконвертирует те же строки заново, и об этом нужно сказать
* **FIX** (`PhysDB.doUpdate301()`, таблица `limits`): проверка таблицы шла через `catch (Exception) → return true`, а сам `Statement` не закрывался. Теперь «таблицы `limits` нет» — это `false` (нечего конвертировать: и ковертированная установка, и восстановленный дамп), а `Statement` закрывается в `finally`. Плюс `getModule()`/`instanceof` — модуль лимитов мог быть `null` (или не тем типом), и обращение к нему падало уже внутри миграции
* **FIX** (`PhysDB.load()`): если миграция всё же не удалась, `load()` теперь **бросает** `ModuleException` с понятным текстом, а не продолжает на несуществующих таблицах. Раньше после этой строки шли `loadDatabaseVersion()` (отсюда и был `no such table: lwc_internal`) и `precache()` (`no such table: lwc_protections`) — то есть вторая, бессмысленная и путающая ошибка вместо первой
* **FIX** (`PhysDB.load()`): если соединения нет вовсе (`connect()` вернул `false` или объект создан без подключения — так делают бэкап и `admin cleanup` со своим `PhysDB`), шаг падал `NullPointerException` из `connection.createStatement()` посреди миграции. Теперь это `ModuleException("...it is not connected")`
* **FIX** (`LWC.reloadDatabase()`): результат `connect()` игнорировался — при недоступной базе `load()` работал на null-соединении, и перезагрузка выглядела как «миграция не удалась». Теперь при неудачном переподключении пишется одна понятная строка в `SEVERE`, старые данные остаются, а `ModuleException` из `load()` ловится отдельно и печатается как «The database could not be reloaded: …» вместо стектрейса
* **FIX** (там же): `LWC.load()` больше не глотает `ModuleException` в общем `catch (Exception e) { e.printStackTrace(); }` — ошибка схемы уходит наверх, в `LWCPlugin.failedToEnable`, то есть в `LWC could not start: <причина>` без двойного `no such table`

**Почему важно:** дефект проявлялся **только на чистой установке** — с готовой базой (где таблицы уже есть) шаги либо проходили, либо были не нужны, и всё работало. Поэтому его не было видно ни на одном сервере, обновившемся с прошлой версии, и он бил именно по новым пользователям: скачал JAR, поставил, плагин отключился.

**Тесты:** добавлен `FreshInstallSchemaTest` (6 тестов): таблица решений «есть ли что мигрировать» для пустой базы, базы 4.x и 3.x; «нет исходной таблицы — не ошибка» через исходник `renameIfExists()`/`doUpdate301()`; `doUpdate400_5()` больше не заканчивается захардкоженным `return true;`; и source-scan, который падает, если `load()` снова начнёт продолжать после неудачной миграции или запускать шаги без проверки подключения. Компилятора в песочнице по-прежнему нет (внешние загрузки JDK блокируются), синтаксис изменённых файлов проверен парсером, сборка и **410/410** — CI этого коммита.

### 4.5.72
# 4.5.72
Замечание по логу: **уведомление об обновлении печаталось на уровне `INFO`**.

* **FIX** (`Updater.checkForUpdate`): обе строки («Доступна новая версия LWC…» и «Скачать…») уходили через `LWC.log(...)`, а он пишет в `INFO`. Это уровень обычного хода работы — `Flushing protection updates (3)`, `Connecting to SQLite...` и т.п. Уведомление об обновлении к ним не относится: это единственная строка, которая говорит администратору, что сервер работает на устаревшей сборке. На `INFO` она не выделялась в логе вовсе и первой терялась при фильтрации по уровню (а на панелях хостинга `INFO` часто и не показывается). Теперь уведомление идёт через новый `LWC.warn(...)` → `Logger.warning(...)`, то есть
  ```
  [18:49:21 WARN]: [LWC] Доступна новая версия LWC: v4.5.72 (у вас v4.5.68).
  [18:49:21 WARN]: [LWC] Скачать: https://github.com/Max-Haswell/LWC/releases
  ```
* **Почему не на каждой проверке**: уровень поднят, а не добавлен новый вывод. Уведомление по-прежнему появляется **только когда обновление действительно есть** (проверка `latest.newerThan(local)`), один раз за запуск сервера, и при недоступном GitHub или актуальной версии в лог не пишется ничего — так что «вечного WARN на каждом старте» не будет

**Тесты:** в `UpdateNoticeLocaleTest` добавлен `theNoticeIsLoggedAsAWarning` (источник больше не зовёт `lwc.log(renderUpdateNotice(...))`, а зовёт `lwc.warn(...)`), всего **404/404**. Компиляция и полный набор — CI этого коммита.

### 4.5.71
# 4.5.71
38-й проход, третья порция: **состояние «мир выгружен» и «локаль не загрузилась»** — те же null-источники, что и раньше, но приходящие из Bukkit, а не из самого плагина.

* **FIX** (`ProtectionCache.getProtection(Block/BlockState)`, `isKnownBlock`): приват может описывать блок в мире, который уже выгружен. Тогда `protection.getBlock()` возвращает null, а у блока выгружаемого мира `getWorld()` равен null. Оба случая разыменовывались без проверки — NPE вылетал из обработчика взаимодействия. Теперь ответ «привата нет»
* **FIX** (`ProtectionCache.addKnownNull`): при отсутствии мира `cacheKey()` возвращает null, и в карту «здесь привата точно нет» попадал **null-ключ**. После этого `isKnownNull(null)` отвечал `true` для всех таких блоков, то есть отрицательный кэш начинал врать на всю категорию
* **FIX** (`LWC.findProtection(Block)` / `findProtection(BlockState)`): блок из выгруженного мира (null) и блок без мира больше не разыменовываются; это входные точки клика, открытия контейнера и взрыва
* **FIX** (`LWC.sendLocale`): если `loadLocales()` не смог открыть jar (ветка `IOException` логирует и возвращает управление), парсер сообщений остаётся null — и **любая** команда падала в NPE. Теперь игроку/консоли уходит понятное сообщение, а не исключение
* **FIX** (`LWC.materialToString`): тот же парсер используется в отчётах об ошибках — проверка добавлена и здесь, иначе обработчик ошибки падал при формировании текста
* **FIX** (`HistoryModule.historyTool`): инструмент истории остаётся «в руке» после `/lwc admin reload database`; при отсутствии базы игрок получает сообщение, а не внутреннюю ошибку

Дополнительно в `LWCPlugin` добавлен `hasMessageParser()`, чтобы состояние локали можно было проверить явно.

**Тесты:** новых тестов нет — локального компилятора в песочнице по-прежнему нет (внешние загрузки JDK блокируются), а перечисленные классы требуют живого `LWC`/Bukkit, которого в JUnit-наборе нет. Синтаксис всех изменённых файлов проверен парсером, компиляция и **403/403** — CI этого коммита.

### 4.5.70
# 4.5.70
38-й проход, продолжение: тот же класс ошибки (`NullPointerException` на изменяемом указателе плагина), но теперь — **`databaseThread` и админ-/async-команды**, которые до него дотягиваются. Плюс закрыт `wrapPlayer() == null` в обработчике уничтожения привата.

В 4.5.69 закрыты пути обычного клика по блоку. Оставались места, которые вызываются вручную или из отдельного потока — там падение выглядело как «внутренняя ошибка команды» или, хуже, теряло данные.

* **FIX** (`Protection.save`): каждое открытие защищённого сундука ставит приват в очередь на сохранение. Между `LWC.destruct()` и следующим `load()`, а также после старта, который не дошёл до создания потока, `getDatabaseThread()` возвращает null — и `addProtection(...)` падал **из обработчика взаимодействия**. Теперь запись просто не ставится в очередь
* **FIX** (`Protection.save()` и `History.saveNow()/remove()`, `LWCPlayer.getHistory/getRelatedHistory`, `Protection.loadHistory`): те же проверки для очереди истории — `/lwc history` и флаш-поток больше не падают при выключении/перезагрузке
* **FIX** (`BackupManager.restoreBackup`): восстановление идёт в async-задаче; если базу успели уничтожить, строки уже записаны, и падать на финальном `precache()` незачем — теперь это просто пропуск перестройки кэша, а не `FAILURE` после фактически успешного восстановления
* **FIX** (`AdminCleanup`, поток очистки): проверка базы **внутри** задачи, а не только в команде. Раньше `Exception caught during cleanup: null` — то есть NPE без текста — оставлял прогон недоделанным
* **FIX** (`AdminFlush`): `/lwc admin flush` печатал «Flushing Update Thread..», падал на null-потоке и **не печатал «Done.»**; теперь отвечает корректно
* **FIX** (`AdminPurge`, `AdminPurgeBanned`, `AdminExpire`): финальный `precache()` после массового удаления больше не падает, когда служебные сообщения уже отправлены (раньше «удалено» печаталось, а команда завершалась исключением)
* **FIX** (`WorldGuard`, `purgeregion`/`protectregion`): команды региона проверяют базу до записи — это не путь блока, поэтому NPE здесь никто не ловил
* **FIX** (`LWCMCPCSupport.onDestroyProtection`): `event.getPlayer()` может быть null (событие уничтожения собирается и из команды, и другим модулем), а `wrapPlayer()` для не-игрока возвращает null — `player.getName()` падал прямо в диспетчере событий. Теперь выход без изменений

**Тесты:** новых тестов нет — по той же причине, что в 4.5.69: локального `javac`/ECJ в песочнице нет (внешние загрузки JDK блокируются), а тесты LWC собираются без моков Bukkit, так что «наполовину выключенный» плагин в них не воспроизвести. Синтаксис всех изменённых файлов проверен парсером, компиляция и полный набор **403/403** — CI этого коммита.

### 4.5.69
# 4.5.69
38-й проход: продолжение аудита по тому же классу ошибки, что и в 4.5.68 — `NullPointerException` на null-ссылке. Теперь проверено не кэш конфигурации, а **второй изменяемый указатель плагина — `physicalDatabase`** (и `databaseThread` рядом с ним).

`LWC.reloadDatabase()` по очереди делает `dispose()` старого `PhysDB` и `new PhysDB()`, `LWC.destruct()` обнуляет оба поля, а `load()` может не дойти до `connect()` (неудачный старт). Всё это время `getPhysicalDatabase()` возвращает **null**, и любой код, который в этот момент дёргает базу, падал. Раньше это маскировалось тем, что сбой старта останавливал плагин целиком; после `/lwc admin reload database` (и в async-задачах, которые переживают reload) окно стало реальным. Проверены все 59 мест разыменования `getPhysicalDatabase()` — исправлены те, где падение выходит наружу или теряет данные.

* **FIX** (`ProtectionFinder.tryLoadProtection`): самое важное — это путь обычного правого клика. Поиск привата на блоке шёл в `loadProtection(...)` без проверки, и при отсутствующей базе из обработчика события вылетал NPE. Теперь «базы нет» = «привата нет» (`E_NOT_FOUND`)
* **FIX** (`LWC.findProtection`, `LWC.canAccessProtection`, `LWC.findEntityProtection`): те же три точки входа, через которые идут клик, открытие контейнера и взаимодействие с рамками/картинами; возвращают «ничего не защищено» вместо исключения
* **FIX** (`DatabaseThread`): `flushDatabase()` падал на `database.setAutoCommit(false)`, а вызывается он ещё и напрямую из `stop()` — то есть падение утаскивало за собой несохранённые изменения при выключении; `pingIfNecessary()` проверял `isConnected()` на null (`null &&` без проверки). Обе точки закрыты
* **FIX** (`LWC.reloadDatabase`): `databaseThread.flush()` до `new DatabaseThread(...)` — при повторном reload после неудачного старта (поток ещё не создан) или после `destruct()` (уже обнулён) это был NPE, и reload вообще ничего не делал
* **FIX** (`CreateModule`, `LWCBlockListener.onBlockPlace`): создание привата и авто-регистрация сундука проверяют базу до `registerProtection(...)`; игрок получает `protection.interact.create.failed` («Блок НЕ защищён»), а не «внутренняя ошибка»
* **FIX** (`Protection`): `remove()` больше не падает, если база/очередь уже уничтожены — иначе приват оставался в кэше призраком после `/lwc remove`; `saveNow()` и `loadHistory()` тихо пропускают запись/чтение вместо NPE из флаш-потока
* **FIX** (`History.saveNow/remove`, `LWCPlayer.getHistory/getRelatedHistory`): очередь истории и `/lwc history` больше не падают, когда базы нет
* **FIX** (`RestorableProtection.restore`): восстановление из бэкапа идёт в async-задаче; один отсутствующий `PhysDB` больше не обрывает весь файл — строка пропускается с сообщением в лог
* **FIX** (`BackupManager.createBackup`): async-задача создания бэкапа проверяет базу до чтения счётчика строк и корректно удаляет недописанный файл
* **FIX** (админ-команды `AdminClear`, `AdminCleanup`, `AdminQuery`, `LWC.fastRemoveProtections*`, `MySQLPost200`): вместо NPE и «внутренней ошибки» — понятное «LWC is not connected to a database right now»; миграция SQLite→MySQL при `null` просто не запускается

**Что важно про диагностику:** проверялся именно весь класс «null вместо объекта», а не отдельные строки. `PhysDB.prepare()` уже бросает внятное `IllegalStateException`, когда `connection == null`, поэтому дублирующие проверки на соединение внутри `PhysDB.*` не добавлялись: единственный новый случай — сам объект `PhysDB`.

**Тесты:** новых тестов нет, и это осознанно: все правки — охранные проверки в местах, где объект берётся из статического состояния плагина, а существующий набор тестов собирается без моков Bukkit (создать «наполовину выключенный» `LWC` в JUnit нельзя, не подменяя поле рефлексией, — такой тест проверял бы мок, а не код). Компиляция и полный набор **403/403** проверяются CI этого коммита; локальный тулчейн в песочнице недоступен (нет `javac`, внешние загрузки JDK блокируются), поэтому синтаксис дополнительно проверен парсером `javalang`.

### 4.5.68
# 4.5.68
**Срочное исправление регрессии 4.5.65.** Ошибка воспроизводилась на Crucible 1.7.10 (LWC 4.5.66) при установке предмета в своём привате и при открытии контейнера.

* **FIX** (`NullPointerException` в `LWC.resolveProtectionConfiguration`, виновата моя же правка 4.5.65): в 34-м проходе кэш конфигурации блоков был заменён с `HashMap` на `ConcurrentHashMap` — из-за гонки с async-задачей `/lwc admin cleanup`. Но `ConcurrentHashMap.put(...)` **бросает NPE на null-значении**, а `HashMap` его спокойно хранил. В поставляемом `core.yml` ключа `protections.enabled` нет вообще (есть только `protections.blocks.<имя>.enabled`), поэтому для любого незащищённого блока — травы, земли, камня — значение равно **null**, и `put()` падал:

  ```
  java.lang.NullPointerException
      at java.util.concurrent.ConcurrentHashMap.putVal
      at com.griefcraft.lwc.LWC.resolveProtectionConfiguration
      at com.griefcraft.lwc.LWC.isProtectable
      at ...LWCPlayerListener.onPlayerInteract / onInventoryOpen
  ```

  То есть на 4.5.65/4.5.66 правый клик по любому незащищённому блоку и открытие любого контейнера валили обработчик события. Теперь «ключа нет» — это явно закэшированное состояние (`ProtectionConfigurationCache`), а не null в карте: исключение не бросается, и ответ при этом всё равно запоминается — повторные клики не перечитывают конфиг (раньше null каждый раз уходил в конфигурацию заново)
* **FIX** (потокобезопасность сохранена): вынесенный `ProtectionConfigurationCache` остаётся на `ConcurrentHashMap` внутри, `LWC.reload()` по-прежнему очищает его целиком
* **FIX** (пустое значение ≠ отсутствие): `autoRegister:` без значения даёт пустую строку, и она теперь отличима от «ключ не задан» — раньше оба случая были `null`

**Тесты:** `ProtectionConfigurationNullTest` (5) — точный сценарий из лога: незащищённый блок, повторный клик, пустое значение, конкуренция чтения/записи. Проверено мутацией: возврат к `ConcurrentHashMap.put(key, null)` даёт ровно тот NPE, что в отчёте. Всего **403/403**.

### 4.5.67
# 4.5.67
36-й проход, продолжение: оформление релизов. Изменений в коде плагина нет.

* **FIX** (описание релиза): в конце каждого релиза печаталась одна и та же строка «Сборка: `<sha>`». На странице релиза она ничего не добавляет — GitHub и так связывает релиз с коммитом (`tag -> target`, строка «commit»), а сам SHA был шумом в каждом выпуске. Строка убрана; история коммитов никуда не делась, описания по-прежнему генерируются из `changelog.md`
* **NEW** (описание релиза): таблица изменений получила колонку **«Коммит»** — у каждой строки кликабельная ссылка на коммит, который это изменение внёс. Коммит определяется по истории `changelog.md` (раздел версии появляется в том же коммите, что и код выпуска), так что ссылка ведёт на сам выпуск, а не на отдельный файл
* **FIX** (сборка описания без git): если каталог собран из архива без `.git`, таблица всё равно формируется — просто без колонки «Коммит», а не пустая

**Тесты:** `ReleaseNotesTest` (4) → всего **398/398**.

### 4.5.66
# 4.5.66
36-й проход: локализация консоли, продолжение обхода. Найдено 3 дефекта, все исправлены, добавлен 1 тест.

**Уведомление об обновлении игнорировало язык (`core.locale`)**
* **FIX** (`Updater.checkForUpdate`): сообщение о новой версии было **захардкоженной английской строкой** и передавалось напрямую в `lwc.log(...)`, минуя парсер сообщений. Ключ `core.locale: ru` на него не действовал вообще — на русском сервере ровно одна строка лога оставалась английской («A new LWC release is available: …» и «Download it here: …»), при `core.locale: en` или без настройки — английской и должна быть. Теперь оба сообщения идут через `parseMessage(...)`: русская локаль печатает «Доступна новая версия LWC: v… (у вас v…)» / «Скачать: …», английская — прежний текст. Ключи добавлены в `lwc_en.properties` и `lwc_ru.properties`
* **FIX** (маркеры цвета в консоли): `protection.admin.version.finalize` содержит `%red%`/`%green%`, а цветовые маркеры и знак `§` в консоли печатаются буквально. Общий рендерер `renderUpdateNotice(...)` вырезает маркеры и коды `§`, а многострочное значение properties сворачивает в одну строку — по одному факту на строку лога
* **FIX** (пропажа уведомления без парсера): если локаль ещё не загружена (проверка идёт в async-задаче, в т.ч. во время `/lwc admin reload`), печатается встроенный английский текст с подставленными версиями — уведомление больше не теряется

**Тесты**
* `UpdateNoticeLocaleTest` (7): перевод, оба ключа в en/ru, откат на английский при отсутствии ключа, отсутствие парсера, вычищение цветов и склейка строк, и сторожевой тест на сам вызов — `checkForUpdate()` обязан идти через `renderUpdateNotice(...)`, а не через литерал

Всего **394/394**.

### 4.5.65
# 4.5.65
35-й проход: SQL-слой (кэш statements, схема и миграции) и ленивая загрузка истории защит. Найдено 9 дефектов, все исправлены, добавлено 4 теста.

**Кэш prepared statements (`Database`)**
* **FIX** (`prepare(sql, true)` отдавал чужой statement): кэш ключуется по тексту SQL, а флаг `RETURN_GENERATED_KEYS` в ключ не входит. `saveHistory()` открывает INSERT с этим флагом, flush-поток и главный поток пишут историю одновременно — второй вызов получал statement, открытый с **другим** флагом, и `getGeneratedKeys()` бросал «Generated keys not requested»: строка истории теряла id, ошибка уходила в лог как ошибка БД. Теперь statements с этим флагом не кэшируются вовсе
* **FIX** (утечка server-side statements): те же INSERT'ы оставались в кэше на всё время соединения. На активном сервере это неограниченное число открытых statements у драйвера (MySQL: рост памяти и «too many connections»)
* **FIX** (гонка в кэше): `HashMap` писался из flush-потока и главного одновременно, а keepalive (`openNewConnection()`) чистит его. `containsKey()` + `get()` могли вернуть `null` в один из 44 вызовов, а `clear()` параллельно с `put()` ломал таблицу. Стало `ConcurrentHashMap` с одним `get()`
* **FIX** (`executeUpdateNoException` на потерянном соединении): `connection` = null давал `NullPointerException` посреди `load()`, хотя метод обязан возвращать «не удалось». Странно было и обратное — имя и javadoc говорят «true, если было исключение», а вызывающие (миграции) читают ответ именно так

**Схема и миграции (`PhysDB`)**
* **FIX** (`timestamp` с типом `long`): это не SQL-тип. SQLite его принимает (NUMERIC affinity), MySQL 5.7 и MariaDB **отвергают CREATE TABLE** — на свежей установке MySQL таблицы истории не появлялось вовсе
* **FIX** (`CREATE TABLE` после провалившейся миграции): шаги `doUpdate*` глотали свои ошибки, а `CREATE TABLE IF NOT EXISTS` затем «успешно» проходил на существующей таблице без нужной колонки. LWC рапортовал загруженную базу, а любой `SELECT` этой колонки падал — сервер работал **без единой защиты** и без строки в логе о причине. Шаги теперь сообщают о провале (`renameTable`/`addColumn` возвращают признак ошибки), и при провале таблицы не создаются — в лог идёт объяснение
* **FIX** (потеря полной версии схемы в префиксной установке): `Table.execute()` читал префикс заново из конфига, а не `Database.getPrefix()`. При недоступном в этот момент конфиге (`/lwc reload` строит временную БД после сброса старого) таблица создавалась как `protections`, а все запросы искали `lwc_protections`; `IF NOT EXISTS` на следующем старте уже не помогал — «неправильная» таблица существовала
* **FIX** (`setDatabaseVersion` на таблице без строки `version`): выполнялся только `UPDATE`, который не трогает ни одной строки и не сообщает об ошибке (база из дампа, почищенные руками `internal`). Версия не сохранялась, и все миграции выполнялись заново при каждом старте. Теперь при `0` затронутых строк вставляется строка

**История защит**
* **FIX** (запрос истории на каждое сохранение): `getRelatedHistory()` грузил лениво по `historyCache.isEmpty()`, а защита **без** строк истории (логирование было выключено при создании, строки вычищены purge'ем) пустой и остаётся — `SELECT * FROM history WHERE protectionId = ?` выполнялся при каждом открытии, смене пароля и владельца. Загрузка запоминается флагом `historyLoaded`

**Тесты (новые)**
* `StatementCacheKeyTest` — statements с `RETURN_GENERATED_KEYS` не кэшируются и не смешиваются с обычными (проверено мутацией)
* `VersionRowWriteTest` — отсутствующая строка `version` вставляется, существующая только обновляется
* `MigrationFailureTest` — провал миграции блокирует `CREATE TABLE`; тип колонки `timestamp` — `BIGINT`
* `HistoryLoadOnceTest` — пустая история больше не запрашивается повторно

Всего **386/386**. `verify-haswellcore.sh` — 251 класс, 988 ссылок, 245/251 загружено (6 OPTIONAL), 27 обработчиков, 0 несвязанных; `-Xlint:all` — 181 предупреждение, 0 ошибок.

### 4.5.64
# 4.5.64
34-й проход: полный аудит — потокобезопасность кэшей, работа с файлами команд, разрешение имён/UUID, интеграции Towny/WorldGuard, настройка лимитов и дамп локали. Найдено 12 дефектов, все исправлены, добавлено 6 сторожевых тестов.

**Кэш защит и история (потокобезопасность)**
* **FIX** (`PhysDB.precache()` писала в кэш из чужого потока): `clearCacheSafely()` уже переносил очистку на главный поток, но следующая строка — цикл `cache.addProtection(...)` — выполнялась в вызывающем потоке. `/lwc admin backup restore` восстанавливает в async-задаче и затем вызывает `precache()`: запись в `LRUCache` (обычный `LinkedHashMap` в access-order) параллельно с чтением из главного потока могла испортить карту или бросить `ConcurrentModificationException` прямо в обработчике клика игрока. Заполнение вынесено в `fillCacheSafely()`, который так же переносит работу на серверный поток и дожидается её
* **FIX** (`LWC.protectionConfigurationCache` — обычный `HashMap`): `resolveProtectionConfiguration()` вызывается из async-задачи `/lwc admin cleanup` (через `isProtectable()` для каждой защиты), пока главный поток читает и пишет ту же карту. Испорченная карта отвечает `null`, и cleanup считает блок «неконфигурируемым» — то есть удаляет защиты, которые не смог классифицировать. Карта стала `ConcurrentHashMap`
* **FIX** (`Protection.historyCache` — `HashSet`): набор истории защиты читается и пишется из нескольких потоков (создание/удаление защиты на главном, backup restore и admin cleanup в async), а `getRelatedHistory()` отдавал **живое** множество через `unmodifiableSet(...)`. Запись во время обхода вызывающим давала `ConcurrentModificationException`, а resize мог испортить набор. Набор стал потокобезопасным, а наружу отдаётся снимок

**Файлы, которые пишут команды**
* **FIX** (`/lwc admin dump locale`): `createNewFile()` вызывался **до** поиска ресурса локали в jar. Для локали, которой в jar нет, оставался пустой `locale/lwc.properties`, и проверка «файл уже существует» отказывала всем последующим запускам; хуже того, пустой файл с этим именем перекрывает встроенные сообщения — все строки на сервере становились пустыми. Ресурс теперь открывается первым, а неудачное копирование удаляет недописанный файл
* **FIX** (`LWCPlugin.loadLocales()`): `file.getJarEntry(...)` возвращает `null` для отсутствующей записи, и `getInputStream(null)` бросал `NullPointerException` — не `IOException` и не `MissingResourceException`, поэтому он вылетал из `onEnable()` без объяснения (перепакованный/shaded jar, потерянная папка `lang/`). Добавлен `openLocaleEntry()`, который сообщает о пропавшем ресурсе понятным исключением

**Имена и UUID**
* **FIX** (негативный кэш `UUIDRegistry`): при **исключении** (Mojang недоступен, HTTP 429, таймаут) имя тоже попадало в `unresolvedNames` — и оставалось там до перезапуска сервера. Дальше `getUUID()` для этого игрока всегда отвечал `null`, и его защиты, записанные по UUID, выглядели для `/lwc admin find`, `/lwc admin purge` и модуля лимитов как отсутствующие. Теперь запоминается только настоящий ответ «такого аккаунта нет»
* **FIX** (состояние `AuthGate` при сбое API): при ошибке плагина логина сбрасывались `active` и `check`, но не `pluginName`, поэтому `/lwc admin debug` показывал «AuthMe (active)» для только что отключённой проверки

**Интеграции и настройка**
* **FIX** (`Towny.load` / `WorldGuard.load`): `getPlugin(...)` отдаёт то, что лежит в менеджере плагинов под этим именем, и приведение типа без проверки на shaded/переименованной сборке бросало `ClassCastException` из загрузки модулей — а это обрывает **весь** список модулей, то есть перестают грузиться и все последующие. Теперь проверяется `instanceof`, при несовпадении интеграция отключается с записью в лог
* **FIX** (`/lwc setup limits`): `(LimitsV2) getModule(LimitsV2.class)` без проверки на `null`. Если `limitsv2.yml` отсутствует, модуль не регистрируется, и команда падала с `NullPointerException` вместо объяснения
* **FIX** (`/lwc setup database` — утечка соединения): соединение со старой базой (`fromDatabase`) не закрывалось ни на успешном пути, ни на ошибочном. Каждая конвертация оставляла живое MySQL-соединение; теперь `dispose()` в `finally`

**Тесты (новые)**
* `DoubleChestDepositTest` — оба остатка двойного сундука доходят до второй половины (проверено мутацией: старый код даёт `expected <2> but was <1>`)
* `DanglingWrapperTest` — все публичные методы `LWCPlayer` на обёртке без игрока
* `CacheThreadSafetySourceTest` — `precache()` обязан идти через `fillCacheSafely()`
* `AdminDumpLocaleTest` — неудачный дамп не оставляет файла
* `UUIDNegativeCacheTest` — сбой сети не делает имя «несуществующим»
* `AuthGateStateTest`, `ProtectionHistorySnapshotTest` — состояние хака логина и снимок истории

Всего **374/374**.

### 4.5.63
# 4.5.63
33-й проход: полный аудит оставшихся подсистем — перенос предметов, срок жизни защит, миграция баз данных, разбор конфигов и банов. Найдено 10 дефектов, все исправлены.

**Потеря предметов**
* **FIX** (`LWC.depositItems`, двойной сундук): в вторую половину передавался только **первый** остаток из `addItem()`, после чего `remaining` перезаписывался ответом второй половины. Если первая половина почти полна, а стопка больше одного слота, `addItem()` возвращает несколько записей — остальные молча терялись, а пустой ответ читался как «всё вложено», и `DropTransferModule` удалял дроп. Теперь второй половине передаётся весь массив остатков
* **FIX** (`DropTransferModule.onDropItem`): при полном инвентаре `bPlayer.getInventory().addItem(temp)` возвращал остаток, который никто не проверял, а следующая строка `item.remove()` удаляла дроп — предмет исчезал без сообщения. Остаток, который не влез, теперь выбрасывается в мир рядом с игроком

**Удаление защит (самое опасное)**
* **FIX** (`/lwc admin expire` с отрицательным сроком): порог считается как `now - time`, поэтому `-1 day` уводил границу в **будущее** и условие `last_accessed <= threshold` совпадало со всеми защитами — команда стирала все замки на сервере. Отрицательный и нулевой срок теперь отвергаются
* **FIX** (переполнение `int` в `/lwc admin expire`): порог хранился в `int`, поэтому `1000 years` давало 271845072 (1978 год) и удаляло все защиты, у которых `last_accessed = 0` (ни разу не открывались). Порог стал `long`, плюс отказ на срок больше текущего времени

**Миграция базы данных**
* **FIX** (`/lwc setup database` не работал вообще): `migrator.migrate(fromDatabase, ...)` вызывался с объектом, который `reloadDatabase()` только что закрыл, — `getProtectionCount()` на закрытом соединении бросал исключение, и команда на любой выбор отвечала «конвертация не удалась», никогда ничего не перенося. Старая база теперь открывается заново со своим прежним движком, ошибки открытия обрабатываются
* **FIX** (переименование `lwc.db` при открытом соединении): SQLite-соединение не закрывалось перед `renameTo()`, поэтому на Windows файл не переименовывался («FAILED TO RENAME lwc.db» при уже успешной копии), а на всех платформах оставался открытый дескриптор. Файл, оставшийся на месте, конвертировался повторно при следующем старте, дублируя защиты

**Конфигурация и баны**
* **FIX** (`/lwc admin purgebanned` ничего не находил): `banned-players.txt` открывался относительно рабочего каталога JVM — на сервере, запущенном из другого места (панель, сервис-менеджер), файл не находился и команда «чистила» пустой список. Теперь файл ищется в нескольких местах
* **FIX** (формат 1.7.10+): начиная с 1.7.10 список банов — это `banned-players.json`, а читатель брал от каждой строки часть до `|` (формат старого текстового файла), т.е. не находил ни одного имени. Добавлен построчный разбор поля `name` (без зависимости от JSON-библиотеки), старый формат сохранён
* **FIX** (молчание при отсутствии файла): если файла банов нет вообще, в лог пишется строка об этом, а не тихий успех

**Тесты:** `PurgeBannedNameTest` (5) → всего **355/355**. `-Xlint:all` — 181 предупреждение, 0 ошибок; `verify-haswellcore.sh` — 250 классов, 987 ссылок, 244/250 загружено (6 OPTIONAL), 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.61
# 4.5.61
32-й проход: обёртка игрока (CommandSender), метаданные истории, доступ по регионам WorldGuard, типы защит. Найдено 9 дефектов, все исправлены. Плюс добавлен сторожевой тест на «null-семейство». Изменений в ядре не требуется.

**Обёртка игрока (`LWCPlayer`)**
* **FIX** (NPE в `/lwc history`): и `getRelatedHistory()` (без страницы), и версия со страницей передавали в `PhysDB.loadHistory()` **экземпляр** `Player`/собственное поле — а `LWCPlayer` реализует `CommandSender` и живёт дольше игрока, которого оборачивает. Обёртка без плеера (создана через `wrapPlayer()` до выхода, передана другому потоку) давала `null` в `playerClause()`/`split()`, т.е. исключение из команды. Ключ имени вынесен в `storageKey()`, пустой ключ даёт пустой список
* **FIX** (NPE из любого места через интерфейс `CommandSender`): `getName()`, `getUniqueId()`, `isOp()`, `hasPermission(...)`, `isPermissionSet(...)`, `getEffectivePermissions()`, `addAttachment(...)`, `removeAttachment(...)`, `recalculatePermissions()`, `getServer()` разыменовывали `player` без проверки. `LWCPlayer` — публичный `CommandSender`, его передают в API-хуки и асинхронные задачи; после выхода игрока любой такой вызов падал. Ответы: `null`/`false`/пустой набор (а «да» для `hasPermission` было бы ещё хуже — прошли бы все проверки)

**История и сообщения**
* **FIX** (`StringIndexOutOfBoundsException` при чтении метаданных): `History.getBoolean/getString/getInteger/getDouble` делали `substring((key + "=").length())` **после** проверки только на `null`. Метаданные — свободный текст, который админ правит руками; значение `creator=` (ключ без значения) короче самого префикса, и каждое чтение падало: показ `/lwc history`, возвраты денег и подсчёт скидок в экономике. Добавлена проверка длины
* **FIX** (NPE в `Protection.typeToString()`): `type.toString()` без проверки. Тип защиты хранится числом (ordinal), а строка из сборки с большим числом типов или правленая руками даёт `null` — падало в `enforceAccess()`, `/lwc admin find` и уведомлении об удалении. Неизвестный тип печатается как `Unknown`
* **FIX** (`NullPointerException` в `Protection.toString()`): `flag.toString()` в цикле — в карте флагов может оказаться `null`-запись из правленой строки

**Интеграции**
* **FIX** (недоступность защит в регионе): `WorldGuard.onAccessRequest` брал `worldGuard.wrapPlayer(event.getPlayer())` и передавал результат в `Region#isMember()`. Для неизвестного/только что вошедшего игрока WorldGuard возвращает `null`, а `isMember(null)` в старых версиях WG бросает: вся проверка доступа обрывалась исключением вместо ответа «нет доступа». Теперь `null` = «регион не даёт прав», и остальные права проверяются как обычно. Заодно проверяется `event.getProtection()`

**Сторожевой тест (защита от рецидивов)**
* **NEW** `NullGuardSourceTest`: проходит по исходникам и валит сборку, если результат `wrapPlayer(...)` или `getAction(...)` разыменовывается без проверки на `null` до конца блока. Именно эта форма дала большинство дефектов проходов 29–31 (консоль → `wrapPlayer() == null`; действие удалено → `getAction() == null`). Сайты, где значение безопасно, перечислены в `KNOWN_SAFE` с пояснением, и второй тест проверяет, что список не «протух» (строка исчезла из исходника → запись обязана исчезнуть). Поиск корней исходников не зависит от рабочего каталога (`Maven` запускает тесты `core/` с `user.dir = core/`, поэтому пути `core/src/...` и `modules/...` там не находятся), пустой результат — ошибка, а не «всё хорошо»; сама проверка проверена на откате фикса в `PersistModule` (тест падает)

**Тесты:** `NullGuardSourceTest` (3), `HistoryBareKeyTest` (6) → всего **350/350**. `-Xlint:all` — 181 предупреждение, 0 ошибок; `verify-haswellcore.sh` — 250 классов, 987 ссылок, 244/250 загружено (6 OPTIONAL интеграций), 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.60
# 4.5.60
31-й проход: обработчики взаимодействия и команд, состояния игрока, кэш блока защиты, перестройка базы, интеграции. Найдено 16 дефектов, все исправлены. Изменений в ядре не требуется.

**Обработчики взаимодействия и команд**
* **FIX** (NPE при клике по блоку с включённым режимом создания): `CreateModule.onBlockInteract()` брал `player.getAction("create")` и сразу разыменовывал. `event.hasAction()` отвечает по **снимку** имён действий (набор собран до рассылки события), поэтому действие к моменту обработки уже может быть удалено — другим модулем в этой же рассылке, выходом игрока, `removeModes()`. Теперь `null`-действие (и данные без содержимого) аккуратно сбрасывают режимы и отменяют событие
* **FIX** (NPE в `/lwc -owners` при клике): тот же `getAction("owners")` без проверки на `null`. Страница по умолчанию = 1 вместо падения
* **FIX** (NPE/исключение в `/cmodify` при клике): `ModifyModule.onProtectionInteract()` веткой `else` разыменовывал `protection.getBlockId()` при `protection == null` (`canAdminProtection(null, …)` возвращает `true`, т.е. ветка «можно администрировать» выполнялась с `null` и падала в `processRightsModifications()`). Плюс `action.getData()` без проверки на `null`-действие. Добавлены guard'ы на `null`-защиту и на отсутствующее действие
* **FIX** (`ArrayIndexOutOfBoundsException` в `/cmodify`): `LWC.processRightsModifications()` читал `arguments[0]` без проверки длины. `/cmodify` без прав (`/cmodify id:42` без остатка, пустой ввод) приходит с пустым массивом, и исключение выходило из обработчика взаимодействия/команды
* **FIX** (NPE в `AdminForceOwner`/`FreeModule`/`FixModule`/`BaseFlagModule`): те же два класса дефектов — `getAction(...)` без проверки на `null`, а также `protection == null` перед `protection.getBlock()`/`getBlockId()`/`isOwner()`. В `FixModule` дополнительно падало `block.getType().toString()` на блоке мода без `Material` — теперь в сообщение идёт числовой id
* **FIX** (NPE при `/lwc mode`, `/lwc flag` из консоли): `PersistModule`, `NoSpamModule`, `DropTransferModule` и `BaseFlagModule` вызывали `lwc.wrapPlayer(sender)` и сразу `player.hasMode(...)`/`getName()`. Для консоли и командного блока `wrapPlayer()` документированно возвращает `null` — команда валила NPE вместо «только для игроков»
* **FIX** (`removeAction(null)`, `addAction(null)`): `LWCPlayer.removeAction()` разыменовывал аргумент, а `FixModule` вызывает его ровно как `removeAction(getAction("fix"))` — при уже удалённом действии это NPE из обработчика клика. `addAction()` без имени клал действие под `null`-ключ, откуда его никто не достанет

**Состояния и кэши игрока**
* **FIX** (потеря действий и режимов между потоками): `LWCPlayer.actions`/`modes` (и `accessibleProtections`) были обычными `HashMap`/`HashSet`, тогда как сам `LWCPlayer` раздаётся через `ConcurrentHashMap`-кэш: главный поток и асинхронная задача/другой плагин держат один объект. Чтение во время resize отвечает `null` — только что выданное `/lock` или режим тихо исчезает. Все три коллекции переведены на `ConcurrentHashMap` (`Collections.newSetFromMap`)
* **FIX** (устаревший блок в кэше защиты): `Protection.cachedBlock` кэшировался навсегда, а координаты защиты меняются при жизни объекта — при разрушении одной половины двойного сундука защита переносится на уцелевшую (`LWCBlockListener:203`), это же делают перестройка базы и API. Все `getBlock()` после переноса возвращали **старый** блок; теперь `setX/setY/setZ/setWorld` сбрасывают кэш. Поле объявлено `volatile`: пишется на главном потоке, читается из redstone/async вызовов

**Перестройка базы и интеграции**
* **FIX** (`NaN% conversion ratio`): `AdminRebuild` делил на `created + failed` без проверки — на пустой истории (свежая база) `/lwc admin rebuild confirm` заканчивался строкой «NaN% conversion ratio». Расчёт вынесен в `conversionRatio()`
* **FIX** (ложный «Registered N blocks»): `WorldGuard.protectregion` считал блок зарегистрированным независимо от результата `registerProtection()`, которая возвращает `null`, если строку не удалось прочитать сразу после `INSERT` — админ видел успех при частично незащищённом регионе
* **FIX** (NPE в `Towny.onAccessRequest`): `town.getMayor().getName()` — у города без мэра (расформированный/недосозданный) `getMayor()` равен `null`. Исключение ловилось тем же `try`, поэтому права `TOWN` просто молча не применялись
* **FIX** (`StringIndexOutOfBoundsException` в `UUIDFetcher`): `toUUID()` резал id профиля пятью `substring()` без проверки длины; обрезанный/пустой id обрывал весь пакет имён, а не только сломанную запись. Теперь проверяются длина и формат (`[0-9a-fA-F]{32}`), нечитаемый профиль пропускается

**Тесты:** `RebuildRatioTest` (5), `LWCPlayerActionsTest` (9), `ProtectionBlockCacheTest` (6), `UUIDFetcherTest` (2) → всего **341/341**. `-Xlint:all` — 181 предупреждение (плюс одно в `FixModule` из-за `getTypeId()`), 0 ошибок; `verify-haswellcore.sh` — 250 классов, 987 ссылок, 244/250 загружено (6 OPTIONAL интеграций), 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.59
# 4.5.59
30-й проход: полный повторный обход плагина — команды админа, миграция БД, загрузчик модулей, флаги, интеграции, локали, версия. Найдено 13 дефектов, все исправлены. Изменений в ядре не требуется.

**Админ-команды**
* **FIX** (`[remove]` в конце команды игнорировался): `plugin.yml` и справка документируют опцию **в конце** (`/lwc admin purge <игроки> [remove]`, `/lwc admin expire <время> [remove]`), а `AdminPurge` смотрел только `args[1]`. В документированной форме `purge bob remove` слово «remove» уходило в список игроков (удалялся ник «remove», т.е. никто), а `expire 2 weeks remove` работал лишь случайно: `TimeUtil.parseTime()` пропускает непонятные слова, поэтому срок считался верно, но блоки не удалялись. Добавлены `StringUtil.indexOfFlag(args, offset, flag)` и `StringUtil.removeIndex(args, index)`; флаг ищется в любом месте после команды, `AdminPurge`, `AdminPurgeBanned` и `AdminExpire` переведены на них
* **FIX** (исключение в обработчике регистрации): `EconomyModule` разбирал тип скидки через `DiscountType.valueOf(...)`, значение берётся из `iconomy.yml` и из permission-узла — пустое (секция задаёт только `active`/`amount`) или с опечаткой даёт `IllegalArgumentException`, который **не** является `NumberFormatException`: `catch` рядом его не ловил, исключение выходило из `onRegisterProtection()`, `ModuleLoader` заворачивал его в `ModuleException` — игрок видел «внутреннюю ошибку», защита не создавалась. Добавлен `StringUtil.parseEnum(Class, String)` (регистронезависимый, `null`/пусто → `null`), неизвестный тип откатывается на `TOTAL`
* **FIX** (исключение при клике по защите): `BaseFlagModule.onProtectionInteract()` брал `action.getData()` и сразу вызывал `substring(0,1)`/`substring(1)`. Действие обычно содержит `<+|-><флаг>`, но бывает и без данных (действие добавил другой плагин, `/lwc flag` отменён на середине) — `NullPointerException` / `StringIndexOutOfBoundsException` из обработчика взаимодействия, причём результат (`CANCEL`) уже выставлен, т.е. вместо ответа игрок получал внутреннюю ошибку на каждый клик. Теперь проверяются `null` и длина, и в этом случае отправляется `protection.internalerror`, режимы сбрасываются

**Миграция и загрузчик модулей**
* **FIX** (проверка миграции сравнивала значение с самим собой): `DatabaseMigrator.migrate()` после копирования сверял `expectedProtections` с `fromDatabase.getProtectionCount()`, т.е. со **счётчиком источника**, который во время конвертации только читается. Предупреждение «Weird, only N protections…» не могло сработать никогда, и потеря строк при конвертации выглядела полным успехом. Теперь берётся `toDatabase.getProtectionCount()`. Соединение источника закрывается в `finally`, а не только на успешном пути (иначе каждая неудачная конвертация теряла соединение)
* **FIX** (модули не загружались): `ModuleLoader.loadAll()` безусловно клал в новую карту `pluginModules.get(lwc.getPlugin())` — если для плагина ничего не зарегистрировано (LWC упал на старте, `registerModule` вызван с другим объектом плагина), в карте оказывался `null` и цикл загрузки падал на разыменовании: ни один модуль не загружался, все события уходили в пустоту
* **FIX** (события после выключения): `ModuleLoader.shutdown()` чистил только карту по плагинам, а `dispatchEvent()` обходит `fastModuleCache` с теми же объектами модулей — после reload/disable старое поколение модулей продолжало получать все события с закрытой БД. Кэш событий и `overrideCache` (ключ — имя класса, тоже не инвалидировался) теперь очищаются; `registerModule(null)` и `getModule()` больше не падают на `null`-записях
* **FIX** (NPE при выключении): `LWC.destruct()` писал `databaseThread.size()` до проверки на `null` — если `load()` упал раньше создания потока (БД не открылась), `onDisable()` падал с NPE и не закрывал БД

**Интеграции**
* **FIX** (NPE при защите блока): в `WorldGuard.onRegisterProtection()` `RegionManager` для мира, которым WorldGuard не управляет (мир создан после старта WG или исключён в его конфиге), равен `null` и разыменовывался — исключение из обработчика регистрации, т.е. защита не создавалась. Теперь такой мир обрабатывается как «вне регионов» (`worldguard.allowProtectionsOutsideRegions`); в `purgeregion`/`protectregion` выводится понятное сообщение вместо NPE
* **FIX** (NPE и обрыв прохода магнита): `MagnetModule` в `catch` писал `block.toString()`, а блок может быть `null` (мир защиты выгрузился между сканированием и обработкой очереди) — второй NPE обрывал весь проход. Кроме того, одна неудачная запись делала `return` вместо `continue`, выбрасывая остаток очереди

**Утилиты и версия**
* **FIX** (NPE в `LocaleUtil.iso639ToEnglish`): `iso639.toLowerCase()` вызывался без проверки — отсутствующий/пустой код языка давал NPE вместо задокументированного отката на «English»
* **FIX** (`4.5.59 null` в версии): `LWCInfo.setVersion()` склеивал версию с `Package.getImplementationVersion()`, который равен `null`, когда плагин запущен не из jar с манифестом (dev-сервер); в `/lwc debug` и в апдейтере появлялось `4.5.59 null`, а `null`-аргумент `Version` вообще бросал NPE в `onEnable()`. Пустая реализационная версия больше не добавляется, `null`-версия превращается в `0.0.0`
* **FIX** (`NumberFormatException` в `LWC.getVersion()`): `Double.parseDouble(описание плагина)` падал на версии с суффиксом (`4.5.59-beta1`). Теперь используется самый длинный числовой префикс, при его отсутствии — `0`

**Тесты:** `TrailingFlagTest` (8), `EnumParsingTest` (4), `LocaleCodeTest` (4), `MigrationCountCheckTest` (3), `ModuleLoaderShutdownTest` (4), `VersionDisplayTest` (6), `FlagActionDataTest` (3) → всего **320/320**. `-Xlint:all` — 180 предупреждений, 0 ошибок; `verify-haswellcore.sh` — 250 классов, 986 ссылок, 244/250 загружено (6 OPTIONAL интеграций), 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.58
# 4.5.58
29-й проход: история, экономика, админ-команды, интеграции, статистика. Найдено 16 дефектов, все исправлены. Изменений в ядре не требуется.

**История**
* **FIX** (никто не видел свою историю): колонка `history.player` хранит UUID (`LWCPlayer.createHistoryObject` и `PhysDB.registerProtection` пишут `UUIDRegistry.toStorageKey`), а `/lwc details <id>` и history-tool сравнивали её с `player.getName()` — условие не выполнялось ни для кого, кроме админа. Добавлен `HistoryModule.isHistoryOwner(String, String, UUID)` (+перегрузка для `History`), принимающий ник, UUID с дефисами и без; `null` в строке — «не владелец»
* **FIX** (UUID вместо ника в выводе): `/lwc history` и заголовок `/lwc details` печатали сырое значение колонки, то есть `069a79f4-44e9-4726-a5be-fca90e38aaf5` вместо имени. Вывод идёт через `UUIDRegistry.formatPlayerName()`; старые строки с ником проходят без изменений
* **FIX** (отрицательный LIMIT): `LWCPlayer.getRelatedHistory(int page)` считал `(page - 1) * ITEMS_PER_PAGE` без проверки — `0` и отрицательная страница давали отрицательное смещение, большая переполняла `int` в другое отрицательное. Та же арифметика в `HistoryModule` была исправлена раньше, эта копия — нет

**Экономика**
* **FIX** (деньги не возвращались): `EconomyModule.onPostRemoval()` искал получателя возврата через `Bukkit.getServer().getPlayer(history.getPlayer())`. `getPlayer(String)` ищет **по нику**, а в строке UUID — для всех современных записей возврат молча пропускался. Добавлен `findPlayer()`: UUID (через `UUID.fromString` после `normalizeUUID`) либо точное совпадение ника
* **FIX** (исключение в POST_REGISTRATION): `onPostRegistration()` при пустом списке транзакций писал `logger.severe`, а затем безусловно брал `transactions.get(transactions.size() - 1)`, то есть `get(-1)` — `IndexOutOfBoundsException` из обработчика события и пропущенная очистка `priceCache`
* **FIX** (`NumberFormatException` в событии): цена из `priceCache` разбиралась через `Double.parseDouble` без проверки, а также не проверялась на `null` после `get()` (между `containsKey` и `get` запись может исчезнуть). Нечитаемая цена теперь логируется, запись снимается с кэша, транзакция не портится

**Ядро**
* **FIX** (NPE в сообщении): `LWC.materialToString(Block)` разыменовывал блок; защита в невыгруженном мире даёт `null` (`getBlock()`), и вместо сообщения «здесь нечего защищать» игрок получал NPE. Для `null` возвращается пустая строка
* **FIX** (блоки из разных миров «равны»): `LWC.blockEquals(Block, Block)` и его `BlockState`-перегрузка сравнивали тип, координаты и data, но **не мир** — сундук на 10/64/10 в аду был равен сундуку в обычном мире. От этого зависит, переносится ли защита разрушенного двойного сундука на уцелевшую половину (`LWCBlockListener:201`) и какая запись выкидывается из `ProtectionFinder#removeBlock()`. Добавлен `sameWorld()` (неразрешимый/null-мир считается «тот же», чтобы не менять поведение там, где сравнивать нечего) и null-guard

**Админ-команды**
* **FIX** (`/lwc admin clear rights` ничего не делал): ветки `rights` в `AdminClear` не существовало — команда отвечала «Removed all protection rights», а списки доступа оставались нетронутыми (`Protection#removeAllPermissions()` не вызывался ниоткуда). Ветка реализована (обход `loadProtections()`, `saveNow()`), а для `protections` добавлены очистка кэша (иначе блоки продолжали отвечать «защищено» до вытеснения записи) и `refreshProtectionCount()`, так как массовый `DELETE` не идёт через `Protection.remove()`. Неизвестный аргумент теперь даёт usage вместо пустого ключа локали
* **FIX** (отрицательный LIMIT в `/lwc admin find`): страница из командной строки не проверялась — `0` и `-2` давали отрицательный `start`, большая переполняла `int`; добавлены проверка `< 1` и защита от переполнения
* **FIX** (NPE в `/lwc admin query select`): `PhysDB.resolveProtection()` возвращает `null` для нечитаемой строки (внутри ловится `SQLException`), а результат разыменовывался — одна битая строка обрывала весь список. Теперь пропускается
* **FIX** (потеря версии БД): `PhysDB.setDatabaseVersion()` имел пустой `catch (SQLException) {}` — неудачная запись версии не оставляла следа, версия в БД оставалась старой, и миграция повторялась при каждом старте. Ошибка теперь логируется

**Интеграции и статистика**
* **FIX** (`/lwc admin report` печатал `NaN`/`Infinity`): `Statistics.getAverage()` делил на `getTimeRunningSeconds()`, который равен 0 в первую секунду после `init()` (и до неё) — в отчёте было `Infinity / second` (`NaN` для нулевого счётчика); процент заполнения кэша делился на `totalCapacity()`, который равен 0 при `core.cacheSize: 0`. Оба расчёта вынесены в проверяемые методы `getAverage(long, int)` и `cachePercentFilled(int, int)`
* **FIX** (Towny отказывал в доступе): `Towny.onAccessRequest()` при несуществующем городе в правах делал `return` вместо `continue` — все последующие TOWN-права не проверялись, включая то, которое давало бы доступ. В `catch` тоже добавлен `continue`; в `onRegisterProtection()` после рефлексии проверяется `world == null` (метод может вернуть `null` без исключения)
* **FIX** (`lwc.acl.limitreached` на полном списке): `InfoModule` выводит 9 прав и печатал «есть ещё», когда `index == 9`, то есть и при ровно девяти строках. Теперь сообщение только когда что-то действительно не показано (`size() > index`)
* **FIX** (устаревший login-hook): `LWCServerListener.onPluginDisable()` не сбрасывал `AuthGate` — после перезапуска/выключения логин-плагина кэшированная проверка указывала на старый экземпляр и падала на каждом взаимодействии («login check disabled»). Добавлен `AuthGate.reset()`

**Тесты:** `HistoryOwnerTest` (6), `StatisticsReportTest` (6) → всего **288/288**. `-Xlint:all` — 180 предупреждений, 0 ошибок; `verify-haswellcore.sh` — 250 классов, 986 ссылок, 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.57
# 4.5.57
28-й проход: полный повторный обход плагина — модели, кэши, слушатели, модули, бэкапы, локали. Найдено 18 дефектов, все исправлены. Изменений в ядре не требуется.

**Модели и JSON-колонка**
* **FIX** (NPE в невыгруженном мире): `Protection.isBlockInWorld()` вызывал `getBlock().getWorld()`, а `getBlock()` для невыгруженного (или удалённого) мира возвращает `null` — в `LWCBlockListener:441` и `ProtectionFinder:325` проверка валила NPE вместо ответа. Возвращается `true`, а не `false`: `false` означает «защита битая» и **удаляет** её
* **FIX** (объект не равен сам себе): `Protection.equals()` начинался с `owner != null && owner.equals(...)`, поэтому защита без владельца (только что созданная запись, строка из бэкапа) не была равна даже самой себе; `hashCode()` при этом учитывал `creation`, которого нет в `equals` — равные объекты попадали в разные бакеты, и `references` (`LinkedHashMap`) держал дубли одной защиты. Теперь `this == object` первым, `owner`/`world` сравниваются null-safe, `creation` из `hashCode` убран
* **FIX** (класс не загружался): `Permission.decodeJSON()` кастовал `node.get("rights")` прямо в `Long` и `"name"` в `String`. Запись без значения давала NPE, запись со строкой (`"rights":"Admin"` — ручная правка строки в БД или конвертированный бэкап) — `ClassCastException`; и то и другое не ловится, то есть **вся защита** не загружалась. Числа читаются через новый `numberAt()` (Long/строку/отсутствие), имя — через `toString()`
* **FIX** (NPE): `Flag.decodeJSON()` вызывал `node.get("id").toString()` — флаг без `id` ронял ту же загрузку защиты. Добавлена проверка на `null`

**Бэкапы**
* **FIX** (защита терялась в бэкапе): `BackupManager.writeBatch()` вызывал `RestorableBlock.wrapBlock(protection.getBlock())`, а для защиты в невыгруженном мире блок `null`; NPE ловился широким `catch`, который **пропускал запись целиком** — вместе со строкой самой защиты, так что восстановление не могло её вернуть. Теперь при `null` пишется только строка защиты
* **FIX** (NPE на каждую проверку конфига): `LWC.resolveProtectionConfiguration(Block, node)` разыменовывал блок без проверки; `null` блок доходит сюда из `DestroyModule`, `FreeModule`, `ModifyModule` и др. Для `null` возвращается глобальное значение `protections.<node>`
* **FIX** (NPE `/lwc fix`): `FixModule.onBlockInteract()` сразу вызывал `block.getType()` для блока полученной защиты — та же ситуация, добавлен ранний `return`
* **FIX** (мусор после restore): `Backup.readRestorable()` читал id блока, id предмета и слот через `readShort()`. Id блоков модов > 32767 превращались в отрицательные, предметы попадали в «негативные» слоты, а `new ItemStack(id, amount, damage)` на нулевом количестве бросает `IllegalArgumentException` — не `IOException`, то есть пробивал `catch` и обрывал восстановление на середине файла. Теперь `readUnsignedShort()`, а нечитаемая запись предмета пропускается с сообщением
* **FIX** (restore падал стектрейсом): `BackupManager.restoreBackup()` и `restoreBackup(String)` ловили только `IOException`. Повреждённый файл или неизвестный тип записи (`UnsupportedOperationException` из `readRestorable`) вылетали из команды. Обе точки теперь возвращают `FAILURE`

**Потоки, кэши, локали**
* **FIX** (потеря actions/modes): `LWCPlayer.getPlayer()` делал `containsKey` + `put` — два потока (главный и асинхронная задача бэкапа/cleanup) могли не увидеть запись друг друга и затереть `actions`/`modes`. Теперь `get` + `putIfAbsent`; `removePlayer()` больше не создаёт запись через `getPlayer()`
* **FIX** (утечка Statement): `LWC.fullRemoveProtections()` закрывал `Statement` только на успешном пути: ошибка `DELETE` посреди purge тысяч строк оставляла его открытым. `close()` перенесён в `finally`
* **FIX** (NPE после `/reload`): `History.getProtection()` обращался к `LWC.getInstance().getPhysicalDatabase()` без проверки; до подключения БД, при disable и после неудачного reload это `null`. Теперь возвращается `null` («защиты нет»)
* **FIX** (переводы других плагинов игнорировались): в `LWCResourceBundle.getObjectFromExtensionBundles()` `catch (MissingResourceException)` стоял **вне** цикла, поэтому ключ, отсутствующий в первом бандле расширения, прекращал поиск и все последующие бандлы пропускались. `try` перенесён внутрь цикла
* **FIX** (NPE в парсере сообщений): `SimpleMessageParser` подставлял `parseMessage(alias + ".basic")` в `String.replace`, а неизвестный ключ даёт `null` (`String.replace(x, null)` → NPE) — падала любая команда, отправившая такое сообщение. `null` теперь пропускается
* **FIX** (плагин не стартовал): `Configuration.load(InputStream)` ловил только `ConfigurationException`, тогда как `yaml.load()` сообщает о синтаксической ошибке через `YAMLException extends RuntimeException`. Один неверный символ в `core.yml` валил `onEnable()`/`/lwc reload`, хотя контракт метода — «все ошибки проглатываются». Добавлен `catch (RuntimeException)`

**Интеграции**
* **FIX** (NPE на каждое взаимодействие): `WorldGuard.onAccessRequest()` брал `protection.getBlock()` в цикле прав — защита в невыгруженном мире роняла NPE, который `ModuleLoader` заворачивал в `ModuleException` и пробрасывал наружу
* **FIX** (NPE на каждом свипе): `MagnetModule` разыменовывал `protection.getBlock().getState()` для MAGNET-защиты в невыгруженном мире
* **FIX** (NPE в обработчике): `EconomyModule` падал на entity-защите (сундук в вагонетке — у неё нет блока) и на невыгруженном мире; добавлена проверка `protectedBlock == null`

**Тесты:** `ProtectionIdentityTest` (5), `RowJsonDecodingTest` (6), `LWCResourceBundleTest` (4), `SimpleMessageParserTest` (5) → всего **276/276**. `-Xlint:all` — 180 предупреждений, 0 ошибок; `verify-haswellcore.sh` — 250 классов, 985 ссылок, 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.56
# 4.5.56
27-й проход: последние непросмотренные места — слушатели, история, лимиты, старт базы. Найдено 12 дефектов, все исправлены. Изменений в ядре не требуется.

**Старт базы данных**
* **FIX** (гонка при старте): `DatabaseThread` создаётся прямо перед `LWC.load()` подключает базу, поэтому на всём этом окне `isConnected()` ложно без всякой аварии. Прошлый проход научил keepalive-поток переподключаться в состоянии «не подключено» — и он честно подключался **вторым** `PhysDB` (со своим autoCommit, `prepare()` и `load()`) параллельно с основным потоком, который в этот момент ещё подключался. Добавлен `started`/`markStarted()`: «ещё не начинали» и «соединение потеряно» теперь различимы, `connect()` синхронизирован, флаг ставится в обоих местах (`load()` и `reloadDatabase()`)
* **FIX** (адаптер решался до конвертации): `LWCPlugin.onEnable()` вызывал `loadDatabase()` **до** `LWC.load()`, а внутри `load()` тем же `database.adapter` управляет `ConfigPost300` (переписывает старый `lwc.properties`). Решение принималось по значению, которое миграция ещё могла изменить. Разрешение адаптера перенесено в `LWC.load()`, сразу после конвертации и до создания `PhysDB`

**Лимиты**
* **FIX** (лимиты из прав не работали никогда): `findLimitsViaPermissions()` резал `lwc.protect.<блок>.<число>` через `split(".")`. В регулярном выражении `.` — «любой символ», то есть строка распадалась посимвольно, и следующая проверка `split.length != 2` отбрасывала **каждую** ноду. Пер-блочные лимиты, выданные правами, не применялись вообще — игрок всегда получал лимит по умолчанию. Теперь точка экранируется, как этого требует regex

**История**
* **FIX** (`UnsupportedOperationException`): `History.removeMetaData()` делал `Arrays.asList(metadata)` и вызывал `remove()` — у списка фиксированного размера это исключение, а не удаление. Теперь копия в `ArrayList`, исходный массив не меняется
* **FIX** (NPE): `History.addMetaData/getMetaDataStartsWith/getSafeMetaData` разыменовывали массив напрямую; строка без колонки метаданных (`setMetaData(null)`) роняла запись истории. Все обращения идут через приватный геттер, `null`-элементы пропускаются
* **FIX** (`/lwc history`): `(page - 1) * ITEMS_PER_PAGE` считалось в `int` — страница 0 или отрицательная давала отрицательный SQL `OFFSET`, а `/lwc history 200000000` переполнялся в отрицательное число. Теперь страница зажимается в `>= 1`, смещение считается в `long` и слишком большое отклоняется
* **FIX** (число страниц): `pageCount` делилось на `page * ITEMS_PER_PAGE` (сколько строк на *текущей* странице) и затем добивалось циклом по одной странице — на большой истории это тысячи итераций на команду, а ответ всё равно был номером запрошенной страницы. Теперь округление вверх от общего числа строк

**Слушатели**
* **FIX** (защита снималась зря): `WallMatcher.tryMatchBlock()` проверял значение data побитовыми масками. У настенной таблички data — не битовое поле, а одно из 2,3,4,5, поэтому `(data & 0x04) == 0x04` истинно и для 4, и для 5: табличка «на восток» считалась прикреплённой и к восточному, и к западному блоку. `matches()` возвращает по первому совпадению, так что поиск защиты мог уйти (и закэшироваться) на чужой блок. Теперь значения сравниваются, правило вынесено в `matchesAttachment()`; у люков направление маскируется от битов «открыт»/«верхняя половина»
* **FIX** (предметы исчезали): `LWC.depositItems()` для блока, который не является контейнером (табличка, дверь, блок из снятого мода), возвращал **пустую** карту — а это для вызывающих значит «всё влезло». `DropTransferModule` сразу после этого удаляет выброшенный предмет, то есть стак **пропадал**. Теперь возвращается исходный стак; заодно проверяется вторая половина двойного сундука (иначе `ClassCastException`), а полная печь тоже больше не «съедает» стак
* **FIX** (NPE после выключения): `addMetaData` не единственное место без проверки состояния — `LWCPlayerListener.onMoveItem/onInventoryClick` и `LWCEntityListener.entityInteract/entityBreakDoor` вызывали `findProtection()` без `LWC.ENABLED` и без проверки отмены, единственные в своих классах
* **FIX** (недостижимый код): в `onBlockPlaceMonitor()` проверка `if (type == null)` стояла после `valueOf()`, который сам бросает `IllegalArgumentException`, — сообщение `LWC_INVALID_CONFIG_autoRegister` не могло быть показано никогда. Разбор идёт через `matchType()`, реально неизвестное значение пишется в лог; `onBlockMultiPlace()` получил тот же `LWC.ENABLED`-гард, что и остальные обработчики

**Конфигурация и модули**
* **FIX** (`ClassCastException`): `ConfigurationNode.removeProperty()` кастовал промежуточные значения в `Map`; путь через список или строку (`optional.blacklistedBlocks.5`) валил обычный вызов конфига. Теперь не-раздел просто завершает обход
* **FIX** (NPE в логе): `Configuration.extractFile()` не проверял `getResourceAsStream()` на `null` — отсутствующий ресурс давал голый NPE вместо внятной ошибки, а конфиг оставался пустым файлом
* **FIX** (чужие модули): кэш `ModuleLoader.doesObjectOverrideMethod()` был ключован `getSimpleName() + имя метода`, поэтому два плагина с классами `HistoryModule`/`FlyModule` в своих пакетах делили одну запись — одному из них сообщали, что он переопределяет метод, которого у него нет. Ключ теперь полное имя класса

**Тесты:** `HistoryMetaDataTest` (5), `ConfigurationRemoveTest` (4), `HistoryPagingTest` (6), `LimitsV2PermissionSplitTest` (4), `DatabaseStartupStateTest` (3), `WallMatcherAttachmentTest` (8), `DepositItemsTest` (2) → всего **256/256**. `-Xlint:all` — 181 предупреждение (новых нет); `verify-haswellcore.sh` — 250 классов, 985 ссылок, 27 обработчиков, 0 несвязанных.

### 4.5.55
# 4.5.55
26-й проход: запуск и служебные подсистемы. Найдено 9 дефектов, все исправлены. Изменений в ядре не требуется.

**База данных**
* **FIX** (`adapter: mariadb` не работал): core.yml прямо документирует `sqlite, mysql или mariadb`, а `loadDatabase()` сравнивал значение с литералом `"mysql"` и на всём остальном падал в SQLite. Сервер, настроенный по документации, **никогда не подключался к MariaDB**, а тихо поднимал свежий локальный файл — то есть все замки сервера выглядели пропавшими. Теперь используется `Type.matchType()` (он знает mariadb), неизвестное значение по-прежнему даёт SQLite, но с записью в лог
* **FIX**: `Database.Type.matchType(null)` бросал NPE из `equalsIgnoreCase` — это `/lwc setup database` без аргумента

**UUID / имена игроков**
* **FIX**: `UUIDRegistry.getUUID()` проверял «это UUID?» **после** кэша имён и негативного кэша, поэтому UUID, которого не было в кэше имён, уходил в сетевой `UUIDFetcher` — запрос по строке вида `0f2b3c4d-...`, которая никогда не является ником. На свежей базе это блокирует главный поток на секунды при каждой такой проверке. Проверка UUID перенесена вперёд
* **FIX**: `getUUID(null)` и `getUUID("")` бросали NPE из `toLowerCase()` — то есть из проверки доступа, `/lwc admin find` или лимитов, где строку берут прямо из строки БД. `updateCache(uuid, null)` падал так же, из события входа игрока

**Кэши**
* **FIX** (память): `ProtectionCache.adjustCacheSizes()` выставлял лимит **всех** кэшей в полный размер, включая два маленьких буфера — `byKnownNulls` (ответы «здесь ничего нет», лимит 10000) и `byEntity` (защиты сущностей, 2000). Адаптивное расширение запускается именно тогда, когда сервер загружен и кэш полон, то есть когда эти два растут быстрее всего: память могла многократно превысить `core.cacheSize`
* **FIX** (утечка): `ProtectionCountCache` не ограничивал размер — по записи на каждого владельца и тип блока на всё время работы сервера. Теперь записи, не тронутые 30 минут, вычищаются (заметание только при превышении 2000 записей)

**Модули**
* **FIX** (повтор разрушительной команды): `/lwc confirm` **не снимал** ожидающее действие. Подтверждение для `removeall`, `purge`, dev-mode можно было повторять сколько угодно раз без нового запроса — в том числе случайно, строкой из истории чата. Теперь действие снимается до запуска callback'а, а при отсутствии ожидания приходит внятное сообщение вместо тишины
* **FIX** (утечка потоков): поток титров (`CreditsModule`) был non-daemon и жил по `while (LWC.ENABLED)`, а `LWC.ENABLED` снова становится `true` при следующем включении плагина — каждый reload оставлял ещё один живой поток навсегда. Теперь поток daemon, останавливается по собственному флагу, а новый экземпляр модуля останавливает поток предыдущего

**Конфигурация и строки**
* **FIX** (плагин не стартовал): `ConfigUpdater.getKeysDepth2()` перебирал результат `getKeys(key)`, который возвращает `null` для любого не-раздела. Опечатка вида `optional: false` вместо секции давала NPE из загрузки конфига, то есть из старта LWC — на файле, который этот класс как раз должен был починить
* **FIX**: `StringUtil.capitalizeFirstLetter(null)`, `transform(null, …)`, `hasFlag(null, …)` и `fastReplace(…, null, …)` бросали NPE — все четыре вызываются со значениями из чата/конфига/БД

**Тесты:** `ProtectionCacheSizingTest` (4), `StringUtilNullTest` (4), `DatabaseAdapterTest` (4) → всего **225/225**. `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 984 ссылки, 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.54
# 4.5.54
25-й проход: интеграции с валютами, миграции, гонки бэкапа и обрыв MySQL. Найдено 12 дефектов, все исправлены. Изменений в ядре не требуется.

**Экономика**
* **FIX** (деньги из воздуха): `iConomy5Currency.removeMoney` / `iConomy6Currency.removeMoney` проверяли `hasEnough()` **после** того, как зачисляли сумму на счёт серверного банка. Игрок, которому не хватало денег, платить отказывался — а банк сервера всё равно получал сумму. `BOSECurrency.removeMoney` кредитовал банк вообще без проверки баланса игрока и без знака (передавал положительное `money` в `addPlayerMoney`). Теперь сначала проверяется и списывается с игрока, потом кредитуется банк
* **FIX** (списание из пустоты): `addMoney` искал счёт игрока **после** того, как снимал деньги с банка сервера. Игрок без аккаунта в iConomy — и сумма исчезала из банка, не приходя никому. Порядок обратный: сначала счёт игрока
* **FIX** (NPE в `/lwc history`): `VaultCurrency` держит `economy == null`, если Vault стоит без плагина экономики, а `HistoryModule` печатает `getMoneyName()`/`format()` без проверки `isActive()`. То же во всех остальных реализациях (`Essentials`, `iConomy5/6`, `BOSE`) — теперь они возвращают пустое имя и `Double.toString()`
* **FIX** (NPE на старте): `BOSECurrency` разыменовывал результат `getPlugin("BOSEconomy")` без проверки. `getMoneyName()` у iConomy 6 падал с `IndexOutOfBoundsException`, если список валют пуст
* **FIX**: `removeMoney` в `Vault`/`Essentials`/`BOSE` не нормализовал знак — отрицательная сумма в Vault-мостах означает **депозит**
* **FIX**: `EconomyModule` не читал конфиг на `/lwc admin reload` — цены держались в `cache`/`priceCache` до рестарта. Плюс бесплатная защита (`charge == 0`) навсегда оставляла запись в `priceCache` (утечка + старая цена на том же блоке)

**Миграции**
* **FIX** (NPE на старте после конвертации): `ConfigPost300` кастовал `getModule(WorldGuard.class)` и сразу обращался к нему. Модуль регистрируется только при запущенном WorldGuard, поэтому на всех остальных серверах с `enforce-worldguard-regions` в старом конфиге следующий запуск падал в самом начале загрузки
* **FIX** (миграция не запускалась): значение старого ключа `database` (например `MySQL`) копировалось как есть, а адаптер разбирается `Type.matchType()`, который знает только `mysql`/`sqlite`. Теперь значение нормализуется, включая старые `mysql-5`/`mariadb`
* **FIX**: список `worldguard-allowed-regions` копировался без `trim()` — `" spawn"` не совпадает ни с одним регионом, то есть конвертированный белый список не разрешал ничего. Пустые элементы тоже отбрасываются
* **FIX**: `FileInputStream` в `ConfigPost300` не закрывался, если `load()` бросал исключение (на Windows это ещё и блокировало `delete()` файла)

**Бэкап**
* **FIX** (потеря бэкапа): имя файла по умолчанию имеет разрешение в минуту. Два бэкапа в одну минуту (расписание + `/lwc admin backup create`) писали в один путь: второй `FileOutputStream` обрезал файл, который ещё писала первая нить, и обе нити дописывали в один файл. Теперь имя получает суффикс
* **FIX** (недописанный бэкап): `createBackup()` возвращается до записи данных, поэтому восстановление могло начать читать файл, который ещё пишется, и «успешно» вернуть часть защит. Файлы, которые пишутся прямо сейчас, не открываются на восстановление
* **FIX**: слот предмета из файла мог выйти за размер инвентаря (`ArrayIndexOutOfBoundsException` посреди восстановления). Теперь такой предмет пропускается с сообщением

**Обрыв MySQL**
* **FIX** (LWC навсегда без БД): `pingDatabase()` при ошибке звал `reconnect()`, а тот видел «соединение не closed» (умерший сокет MySQL так и выглядит) и ничего не делал. Теперь ошибка пинга закрывает соединение принудительно и открывает новое
* **FIX**: `DatabaseThread.pingIfNecessary()` пинговал только при `isConnected() == true`, поэтому после неудачного восстановления связи не пробовал снова никогда. Теперь при `false` зовётся `reconnect()`
* **FIX**: `LWC.reloadDatabase()` не закрывал старое соединение — каждый `/lwc admin setup dbreload` и конвертация SQLite→MySQL оставляли живое соединение

**Тесты:** `ConfigPost300Test` (4), `BackupFileNamingTest` (3) → всего **213/213**. `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 984 ссылки, 27 обработчиков, 0 несвязанных; модуль economy собирается без ошибок.

### 4.5.53
# 4.5.53
24-й проход: группы прав. Найдено 3 дефекта в `SuperPermsPermissions.getGroups()`, все исправлены. Изменений в ядре не требуется.

* **FIX** (доступ через снятую группу): `getEffectivePermissions()` возвращает не только выданные узлы, но и **запрещённые** — с `getValue() == false`. Старый код смотрел только на префикс и добавлял такой узел как членство. Плагин прав снимает группу, наследованную от другой группы, именно так (узел `group.<name>: false`), поэтому игрок, выведенный из группы, **продолжал проходить проверку по групповой записи в списке доступа** — то есть сохранял доступ к чужим сундукам. Теперь значение проверяется через `hasPermission()` (с откатом на `getValue()` при сбое)
* **FIX**: вложенный узел (`group.admin.rank.5`) давал «группу» с именем `admin.rank.5`, а `group.` и `group.*` — пустую группу и звёздочку. Ни одна запись ACL и ни один лимит `groups.<name>.*` с таким именем совпасть не может, то есть мусор в списке групп на каждой проверке доступа. Теперь такие узлы пропускаются
* **FIX**: дубликаты не убирались, а групп может прийти две с разным регистром или от двух плагинов прав одновременно. Совпадение с ACL и лимитами и так регистронезависимое, поэтому дубликаты схлопываются (с сохранением порядка)
* **FIX**: `getGroups(null)` бросал NPE; `LimitsV2` передаёт туда игрока из асинхронной задачи
* **Тесты** (5 новых, всего 206/206): `GroupResolutionTest` — обычные узлы, запрещённая группа, вложенные узлы, дубликаты, `null`-игрок. Тест вызывает настоящий метод через прокси-`Player`
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 983 ссылки, 27 обработчиков, 0 несвязанных

### 4.5.52
# 4.5.52
23-й проход: версия формата бэкапа. Найден 1 дефект (регрессия из 4.5.51), исправлен. Изменений в ядре не требуется.

* **FIX** (совместимость): в 4.5.51 раскладка поля `data` в файле бэкапа изменилась (вместо `writeUTF` — `int` длина + байты), но **номер ревизии остался `1`, и при чтении он вообще не проверялся**. Итог: все бэкапы, сделанные предыдущими сборками, при восстановлении читались бы по новой раскладке — то есть мусор вместо JSON, защиты восстанавливались бы без прав и флагов (или чтение падало) без единого внятного сообщения. Теперь: `CURRENT_REVISION = 2`, при чтении раскладка выбирается по ревизии из заголовка (rev 1 → `readUTF`, rev 2 → `int` + UTF-8), а файл с ревизией **новее** текущей отвергается с понятным сообщением вместо декодирования наугад. Поле `revision` в заголовке было и раньше — просто не использовалось
* **Тесты** (2 новых, всего 201/201): `BackupRevisionTest` — файл ревизии 1 (собранный вручную старым способом) читается правильно: данные, координаты, дата; новые бэкапы пишутся ревизией 2
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.51
# 4.5.51
22-й проход: формат файла бэкапа. Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **FIX** (данные не попадали в бэкап): `data`-колонка (JSON со всеми правами и флагами) писалась через `writeUTF()`, у которого длина — 16 бит без знака, то есть максимум 65535 **байт**. В JSON повторяется имя каждой записи, а UUID со служебными полями — это ~70 байт, поэтому сундук с несколькими сотнями людей в списке доступа (база фракции, магазин) переполнял лимит: `writeRestorable()` бросал `UTFDataFormatException: encoded string too long`, файл оставался недописанным, и **восстановление теряло защиту целиком**. Теперь длина пишется полноценным `int` (`writeInt` + байты UTF-8), чтение симметрично
* **FIX**: `readHeader()` читал зарезервированные 10 байт через `read(byte[])`, который по контракту имеет право вернуть меньше запрошенного. Проверки версии/длины в `BackupManager` после этого смотрели на мусор (или нули), то есть валидный бэкап мог быть отброшен как «неподходящей версии». Заменено на `readFully`
* **Тесты** (3 новых, всего 199/199): `BackupLongDataTest` — данные >65535 байт переживают запись и чтение целиком (в старой схеме это был `UTFDataFormatException`), обычные данные, пустые данные
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.50
# 4.5.50
21-й проход: чтение строки защиты (`data`-колонка), `mergeInventories`, `findAdjacentDoubleChest`. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX**: `PhysDB.resolveProtection()` разбирал флаги по проверке, написанной для прав: `if (flags != null && (rights instanceof JSONArray))` — а внутри всё равно `(JSONArray) flags`. Две поломки сразу: у защиты **с флагами, но без списка доступа** (обычный `/lwc flag magnet on` на приватном сундуке, куда больше никого не добавляли) `rights == null`, условие ложное, и флаги **молча терялись** — магнит/воронка/автозакрытие «не работали» после перезапуска сервера; а если в `data` лежит `rights`-массив и флаги неверной формы (строка после правки руками), вылетал `ClassCastException` прямо при чтении строки, не перехваченный нигде, — защита не загружалась. Теперь проверяется `flags`
* **FIX**: `LWC.mergeInventories()` писал в массив на 54 слота без проверки индекса, а `catch (Exception e)` вызывал **тот же метод с теми же аргументами** — то же исключение, бесконечно, то есть `StackOverflowError` вместо результата. Достаточно полного двойного сундука (54 слота) плюс любого второго контейнера — типичная связка «двойной сундук + воронка». Вынесено в `copyStacks()` с проверкой границы и без рекурсии
* **FIX**: `findAdjacentDoubleChest()` бросал `UnsupportedOperationException`, если блок не сундук. На модовом сервере блок без `Material` (`getType() == null`) доходил сюда из обработчика разрушения — исключение вылетало посреди события. Теперь отвечает `null`
* **Тесты** (9 новых, всего 196/196): `ProtectionRowDataTest` — флаги без прав читаются, флаги и права вместе, только права, флаги неверной формы игнорируются; `MergeInventoriesTest` — копирование с начала, полный двойной сундук, обрезка лишнего (регрессия на рекурсию), продолжение с индекса, `null`/пустые
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.49
# 4.5.49
20-й проход: права, выданные упакованному игроку (`LWCPlayer`). Найден 1 крупный дефект (обход прав) и 1 мелкий, оба исправлены. Изменений в ядре не требуется.

* **FIX** (критично, обход прав): `com.griefcraft.model.LWCPlayer` реализует `CommandSender`, но **не** `Player` — а все проверки прав в `LWC` начинаются с «не Player ⇒ разрешено» (так задумано для консоли). Модули же передают туда именно обёртку (`lwc.isAdmin(player)`, где `player` — `LWCPlayer`), поэтому **у любого обычного игрока каждая такая проверка отвечала «да»**:
  * `/lwc flag magnet on` — проверка «запрещённый флаг только админу» проходила, обычный игрок включал restricted-флаги;
  * `/lwc -r` по чужому сундуку — `hasAdminPermission(player, "lwc.admin.remove")` отвечал «да» (обёртка вместо игрока в `FreeModule`), защита удалялась чужой рукой.
  Добавлен `LWC.getBukkitPlayer(CommandSender)`, который разворачивает `LWCPlayer` в настоящего `Player` (для консоли — `null`), и через него теперь работают `isAdmin(CommandSender)` и `hasPermission(CommandSender, …)`; `BaseFlagModule` вызывает `isAdmin(...)` уже с развёрнутым игроком. Обхода больше нет
* **FIX**: `isAdmin(CommandSender)`/`hasPermission(CommandSender, …)` для обёртки возвращали `true` ещё и в `BaseModeModule` (`/lwc mode <выключенный режим>` был доступен всем) и `sendFullHelp` показывал всем раздел «/lwc admin»
* **Тесты** (4 новых, всего 187/187): `WrappedSenderPermissionTest` — `getBukkitPlayer` возвращает `Player`, перегрузки для `CommandSender` и `Player` на месте, и (по исходнику) обе проверки прав действительно идут через разворачивание
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.48
# 4.5.48
19-й проход: `/lwc setup limits g:<группа>` и приоритет блочных прав в `LimitsModule`. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX**: `/lwc setup limits g:Admins` отвечал «Group override not found», хотя лимит группы существует. `LimitsV2.loadLimits()` складывает группы в `groupLimits` **в нижнем регистре**, а поиск шёл по строке как её ввели. Касалось любой группы с заглавной буквой — то есть почти всех (`Admins`, `Mods`, `VIP`). Теперь поиск идёт по `toLowerCase()`, как и в ветке для игрока
* **FIX**: `LimitsModule.mapProtectionLimit()` проверял блочное право `lwc.limit.block.<id>.<n>` через `!= -1`. Это работало случайно: `-1` — единственное «не найдено», а `0` (валидный лимит «больше нельзя») проходил правильно только потому, что сравнение было именно с `-1`. Приведено к явному `>= 0`, чтобы нулевой лимит нельзя было спутать с отсутствующим правом
* **Тесты** (4 новых, всего 183/183): `LimitLookupTest` — группа в смешанном регистре находится, в нижнем находится, без нормализации — нет (регрессия), неизвестная группа по-прежнему отсутствует
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.47
# 4.5.47
18-й проход: `/lwc setup limits`, `/lwc setup database`, `/lwc owners`. Найдено 4 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX**: `/lwc setup limits <игрок> stone 5 dirt` (непарный ключ) падал с `ArrayIndexOutOfBoundsException` прямо из обработчика команды. Проверка была `if ((index + 1) > args.length)`, то есть ровно тот случай, когда `index + 1 == args.length`, проходил дальше в `args[index + 1]`. Теперь условие `>=` и внятное сообщение «Missing value for "dirt"». Заодно сообщение о неизвестном материале показывало **значение** (`5`) вместо самого материала — теперь показывает ключ
* **FIX**: `/lwc setup database <неверный тип>` записывал результат `matchType()` в `Database.DefaultType` **до** проверки на `null`. После опечатки в команде `DefaultType` оставался `null`, и следующий же `new PhysDB()` (любой `/lwc admin reload`, бэкап, purge) отвечал «Invalid database engine» — сервер работал без базы до перезапуска. Теперь тип записывается только после проверки
* **FIX**: неудачная конвертация базы (`/lwc setup database mysql` при недоступном MySQL) оставляла LWC на **новой пустой** базе до конца сессии: все защиты выглядели пропавшими, а `core.yml` продолжал указывать на старую, поэтому перезапуск «возвращал» данные без объяснений. Теперь при ошибке тип откатывается к прежнему и база переподключается. Вторая, лишняя `reloadDatabase()` в конце (третья подряд) убрана
* **FIX**: `/lwc owners <страница>` не проверял диапазон. Страница 0 или отрицательная давала отрицательный `start` и заголовок «Showing results -15-15»; страница за концом — «61-20 of 20»; вторая страница из 20 прав — «15-35 of 20». Теперь страница зажимается в `1..pages`, а заголовок показывает реальный диапазон текущей страницы (`16-20`)
* **Тесты** (11 новых, всего 179/179): `LimitPairParsingTest` — пары читаются, одиночная пара, непарный ключ отклоняется (и воспроизводится старое исключение), пустой список; `OwnersPageTest` — первая/вторая/последняя страница, страница 0, отрицательная, за концом, пустой список доступа
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.46
# 4.5.46
17-й проход: идентичность `History` в кэше, «загружено ≠ изменено», `StringUtil.join`, аргументы `/lwc admin locale`. Найдено 4 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`History` не имел `equals()`/`hashCode()`, а `historyCache` — это `HashSet`.** Одна и та же строка базы, прочитанная дважды (как объект защиты и через `loadHistory()`), хранилась двумя записями. Вдобавок `resolveHistory()` заполняет объект обычными сеттерами, а каждый из них ставит `modified = true` — то есть **прочитанная** строка считалась изменённой, и `checkAndSaveHistory()` писала её обратно при каждом взаимодействии с защитой. Теперь строки сравниваются по `id` (без id — по ссылке, чтобы два новых объекта не слились), а чтение заканчивается `markClean()`
* **FIX**: `Protection.equals()`/`hashCode()` сверяли `creation` (строку) — при `null` (защита, созданная в этой сессии, до `INSERT`/чтения) это `NullPointerException`; при этом сам `equals` `creation` **не** сравнивает, то есть нарушался контракт (равные объекты с разными хэшами). Теперь с обеих сторон сравнивается одно и то же
* **FIX**: `StringUtil.join(arr, offset)` при `offset` за концом массива молча возвращал `""`, а при отрицательном — `ArrayIndexOutOfBoundsException`. Оба варианта приходят из разбора команд: пустая строка неотличима от «аргументов нет», исключение вылетает из команды. Теперь offset нормализуется
* **FIX**: `/lwc admin locale` резал аргументы с индекса 3 вместо 2. Синтаксис — `locale <key> <name> <value> ...`: `args[0]` = «locale», `args[1]` = ключ, значит связки начинаются с `args[2]`. Старый код выкидывал **первый ключ** каждой проверочной строки и сдвигал остальные слова: `name Notch` превращалось в `Notch`, `%name%` не подставлялся
* **Тесты** (10 новых, всего 168/168): `HistoryIdentityTest` — одна и та же строка = одна запись в наборе, разные строки не сливаются, два несохранённых объекта не равны, `null`/чужой объект не равны, прочитанная строка не «изменена»; `StringJoinTest` — offset в середине/в конце/за концом/отрицательный, `null` и пустой массив
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.45
# 4.5.45
16-й проход: реестр режимов игрока, кэш `LWCPlayer`, режим `persist` по имени, `NoSpamModule`. Найдено 4 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`disableMode()` снимал только одну копию режима.** Режимы лежали в `HashSet<Mode>`, а у `Mode` нет ни `equals()`, ни `hashCode()` — значит «множество» сравнивало объекты по ссылке. Каждый `enableMode()` с тем же именем добавлял ещё одну запись, а `disableMode()` (которому передают **другой** экземпляр — `DropTransferModule` создаёт новый `Mode` на `/cdroptransfer off`) удалял ровно одну. На практике: выбрать сундук, `/cdroptransfer on`, затем ещё раз `/cdroptransfer on` — и `/cdroptransfer off` оставлял игрока в режиме переноса, а режим `dropTransfer` с id цели мог указывать на старый сундук. Теперь режимы хранятся по имени, повторное включение заменяет запись
* **FIX**: **`LWC.notInPersistentMode(String)` падал `NullPointerException`**, если игрока с таким именем нет на сервере (`Bukkit.getPlayer()` → `null` → `wrapPlayer(null)` → `null.hasMode(...)`). Через него идёт `removeModes()`, то есть почти каждая команда LWC. Теперь проверка идёт по объекту игрока и отсутствие игрока означает «не в persist-режиме»
* **FIX**: `NoSpamModule.onSendLocale` разыменовывал результат `wrapPlayer()` без проверки на `null` — для отправителя, который не является игроком, это исключение прямо в обработчике события
* **FIX**: `LWCPlayer.playerCache` — обычный `HashMap`, в который пишут события входа/выхода и читает каждая команда; при конкурентном доступе он может отдать `null` (или зациклиться в resize), а «свежий» `LWCPlayer` означает потерянные действия и режимы. Переведён на `ConcurrentHashMap`
* **Тесты** (5 новых, всего 158/158): `LWCPlayerModesTest` — повторное включение не плодит копии, `disableMode` снимает режим при другом экземпляре, повторное включение заменяет данные (id сундука), неизвестный режим, режим без имени не добавляется и не бросает
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.44
# 4.5.44
15-й проход: `DatabaseThread` (видимость между потоками), `ProtectionFinder.reset()`, поток регистрации защит у сущностей. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/centity` полностью обходил лимиты защит.** `/cprivate` и авто-регистрация рассылают `LWCProtectionRegisterEvent`, на который подписаны `LimitsModule` и `LimitsV2` (плюс проверки WorldGuard/Towny), а `EntityModule` писал защиту сущности прямо в базу. То есть игрок с лимитом «1 защита» мог наставить `/centity` сколько угодно рамок и картин, и никакой плагин-хук этого не видел. Теперь событие рассылается и до регистрации: отмена (лимит, регион) — защита не создаётся. Блока у сущности нет, поэтому в событие идёт блок, на котором она стоит — именно по block id считают лимиты
* **FIX**: **`DatabaseThread.running` и `lastFlush` не были `volatile`.** `stop()` и `flush()` вызываются из главного потока, а читает их цикл своего потока: без `volatile` цикл не обязан увидеть новое значение, и остановка сервера могла оставить поток, продолжающий флашить до выхода JVM. `lastFlush` — ещё и `long`, который на 32-битных JVM не гарантированно пишется атомарно (рваное значение → пропущенный или лишний флаш). Заодно `pingInterval` раньше читался **после** запуска потока: первая итерация шла с нулём и пинговала базу каждый проход
* **FIX**: `ProtectionFinder.reset()` очищал блоки, `baseBlock` и `searched`, но **не `matchedProtection`**. `matchBlocks()` при непустом `matchedProtection` сразу возвращает `true`, а `loadProtection()` отдаёт его как есть — то есть finder, использованный для второго блока, вернул бы **первую** защиту. Сейчас все вызовы создают новый finder, но это неявное предусловие, которое ни один метод не объявляет (и комментарий над `matchBlocks()` прямо говорит «First, reset»)
* **Тесты** (2 новых, всего 153/153): `DatabaseThreadVisibilityTest` — `running` и `lastFlush` объявлены `volatile` (проверка по модификаторам поля: другого способа увидеть этот дефект без живого сервера нет)
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 981 ссылка, 27 обработчиков, 0 несвязанных

### 4.5.43
# 4.5.43
14-й проход: многопоточность вокруг кэша защит, парсер сообщений, `ZipFile` в `ConfigUpdater`. Найдено 4 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/lwc admin cleanup` чистил кэш защит из асинхронного потока.** Сам cleanup идёт в отдельном потоке, а `ProtectionCache` — это `LinkedHashMap` в access-order, который главный поток читает и пишет **на каждом клике по блоку**. `clear()` из чужого потока может испортить структуру карты (битые ссылки, потерянные записи) или бросить `ConcurrentModificationException` прямо внутри обработки клика игрока. Теперь очистка уходит на главный поток через `callSyncMethod` и завершение команды не рапортуется раньше неё. То же сделано в `PhysDB.precache()` — он вызывается из `/lwc admin backup restore`, который тоже асинхронный, а сброс кэша внутри `precache()` был точно таким же
* **FIX**: **`SimpleMessageParser` падал `NullPointerException` на `null`-значении сообщения.** `parseBinds()` спокойно кладёт `null` в карту (это проверялось и в 4.5.38 — на ключе кэша), но строка, подставляющая значения, делала `object.toString()`. `null` приходит штатно: имя игрока, которого ещё нет, цель команды и т.п. Теперь подставляется пустая строка
* **FIX**: **коллизия ключей в кэше сообщений.** Ключ собирался склейкой значений без разделителя, поэтому пары `("ab","c")` и `("a","bc")` давали один ключ — и второе сообщение отдавалось с подстановками от первого. Теперь в ключ идут длины и разделитель. Заодно `bindMessageCache` (он хранит имена игроков и координаты) получил предел в 4096 записей: раньше он рос без ограничений всё время работы сервера
* **FIX**: `ConfigUpdater` открывал `ZipFile` своего jar-файла и **никогда не закрывал** — открытый дескриптор держит jar, и на Windows его нельзя заменить при обновлении плагина до перезапуска сервера. Плюс каждый `getInputStream()` отдавался без закрытия
* **Тесты** (5 новых, всего 151/151): `MessageParserBindsIntegrationTest` — `null`-значение не бросает и даёт пустую подстановку, обычная подстановка, неизвестный ключ → `null`, неподставленный плейсхолдер остаётся, пары `("ab","c")`/`("a","bc")` не делят запись кэша
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 251 класс, 980 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.42
# 4.5.42
13-й проход: разбор всех `parseInt`/`parseDouble`/`parseLong` без `try`, кэш имён UUID, миграция имён в UUID, `History.getDouble`. Найдено 5 дефектов, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`UUIDRegistry.getUUID()` на втором обращении к неизвестному имени бросал NPE.** Неразрешённое имя запоминалось как `null`-значение в `HashMap`, и следующий запрос делал `nameToUUIDCache.get(name).getUUID()`. Падение гасилось общим `catch` внизу метода — ответ всё равно был `null`, но каждый повторный запрос шёл через исключение, а сам кэш «неизвестных» имён раздувался без предела. Теперь неизвестные имена хранятся отдельным множеством, а кэш переведён на `ConcurrentHashMap` (его читают и асинхронные потоки cleanup/backup, обычный `HashMap` там мог испортиться)
* **FIX**: `PhysDB.convertColumn()` (миграция имён игроков в UUID, версия БД 6) делал `UPDATE` **внутри** открытого курсора `SELECT` на том же соединении. SQLite на это отвечает `database is locked`, MySQL терпит только пока результат полностью вычитан. Теперь сначала читаем строки в список, потом пишем
* **FIX**: `PhysDB.loadDatabaseVersion()` — `Integer.parseInt` по текстовой колонке без проверки. Кривая строка давала `NumberFormatException` → общий `catch` → **повторный `INSERT` второй строки `version`** в таблицу `internal`. Теперь безопасный разбор с сохранением текущего значения
* **FIX**: `History.getDouble("charge")` — `Double.parseDouble` по свободной метадате из базы; значение-текст валило `/lwc history` целиком (та же ошибка, что `getInteger` в 4.5.40)
* **FIX**: `HistoryModule` — `Long.parseLong(destroyerTime)` на метадате, которую может править админ; `ModifyModule` — `Integer.parseInt` по id прямо из аргументов игрока (`/cmodify id:99999999999` → исключение); `Version` — `parseInt` по номеру сборки в строке версии падал при старте плагина
* **Тесты** (3 новых, всего 146/146): `UUIDRegistryTest` — неизвестное имя отвечает трижды и не бросает, известное имя резолвится из кэша в любом регистре, кэш перекрывает прежний «промах»
* **Проверено**: `-Xlint:all` — 192 предупреждения (новых нет); `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.41
# 4.5.41
12-й проход по всему плагину: проверка утечек JDBC/сетевых ресурсов во всех 170 классах, `args[0]` во всех командах, `clear()`/`removeProtection()` кэша, доступ к миру защиты. Найдено 10 дефектов, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/lwc admin query` не закрывал `Statement` вообще, а `/lwc admin cleanup` — при ошибке UPDATE.** Первое: каждая команда оставляла открытый statement на основном соединении; второе — `statement.close()` стоял после цикла, и исключение из `executeUpdate` (таймаут, потеря соединения) проходило мимо него. Теперь оба закрываются в `finally`
* **FIX**: стриминговые курсоры закрывались только на «счастливом» пути — `LWC.fastRemoveProtections` (`/lwc admin purge`), `AdminCleanup`, `BackupManager.createBackup`. С `setFetchSize(Integer.MIN_VALUE)` MySQL отдаёт строки по одной и **не выполняет следующий запрос**, пока result set открыт: ошибка в середине обхода оставляла соединение в этом состоянии. Плюс в purge курсор теперь закрывается **до** DELETE, а не после
* **FIX**: `PhysDB.doUpdate301` и `doUpdate400_2` (миграции) читали и не закрывали `ResultSet`/`Statement` — миграция прав LWC3 падала на первой же кривой строке и оставляла курсор на соединении, с которым дальше делают `DROP TABLE`
* **FIX**: `/lwc mode` без аргумента падал `ArrayIndexOutOfBoundsException` из `StringUtil.hasFlag(args, ...)`: `DropTransferModule`, `PersistModule` и `NoSpamModule` читали `args[0]` **до** проверки длины. Теперь проверка есть и в `hasFlag`, и в модулях
* **FIX**: кэш защит: `clear()` не чистил `byEntity` (после `/lwc admin cleanup` и `purge` удалённая защита сущности продолжала отвечать «это защищено»), а `removeProtection()` не удалял ключ из `byCacheKey` — блок продолжал резолвиться в только что удалённую защиту
* **FIX**: `Protection.getBukkitWorld()` на защите без мира делал `getWorlds().get(0)` — при пустом списке миров (выключение/перезагрузка) это `IndexOutOfBoundsException` из обычного геттера
* **FIX**: строка защиты, которую не удалось прочитать, даёт `null` из `resolveProtection()` — `fastRemoveProtections` (purge) и `AdminCleanup` разыменовывали его: purge обрывался на середине (ловится только `SQLException`), cleanup падал целиком
* **FIX**: `PhysDB.resolveHistory()` делал `getString("metadata").split(",")` — в колонке может быть `NULL` (строка старше колонки, правка руками), и NPE вылетал из всего запроса, `/lwc history` не показывал ничего. То же в `HistoryModule` на `history.getPlayer().equalsIgnoreCase(...)`
* **FIX**: `DoorsModule.loadAction()` — `getString("doors.action")` на урезанном/старом `doors.yml` даёт `null`, и `equalsIgnoreCase` валил `load()`: плагин не стартовал из-за необязательной настройки двери. Ничего не поделать — `toggle`
* **FIX**: `NameFetcher`/`UUIDFetcher` не закрывали поток ответа и не вызывали `disconnect()` — каждый запрос имени/UUID оставлял сокет до сборки мусора; `Backup` при битом gzip-заголовке оставлял открытым файловый поток (на Windows файл потом не удалить/не заменить)
* **Тесты** (7 новых, всего 143/143): `CommandArgumentsTest` — пустой и `null` список аргументов, флаг с дефисом и без, регистр; `DoorsActionTest` — отсутствующий `doors.action` не бросает, `openAndClose` в любом регистре, остальное → `toggle`
* **Проверено**: `-Xlint:all` — 192 предупреждения (было 193: минус одно в `DoorsModule` после выноса логики в `resolveAction`, новых нет); `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.40
# 4.5.40
Сплошной прогон по всему плагину (автоматический поиск по всем 170 файлам, а не по отдельным). Найдено 9 дефектов, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **одна кривая строка в базе делала нечитаемой всю таблицу защит.** Тип защиты — это число в колонке, и читалось оно как `Protection.Type.values()[type]`. Строка с типом вне диапазона (база от сборки с большим числом типов, правка руками, сломанная миграция) давала `ArrayIndexOutOfBoundsException` **внутри** `resolveProtections()`, а он обрывается на первом исключении — то есть пропадали сразу все защиты сервера. Теперь `resolveType()`: неизвестный тип читается как `PRIVATE` (самый строгий — не станет открытее, чем было) и пишется в лог
* **FIX**: тот же класс ошибки ещё в 4 местах: `Permission.decodeJSON()` (`rights`/`type` из JSON-колонки `data`), права и типы при их чтении из базы, `History` (колонки `type`/`status` — `/lwc history` не показывал ничего вообще). Добавлены `Permission.typeAt()`/`accessAt()` и проверки диапазона
* **FIX**: `Flag.decodeJSON()` проверял `ordinal > values.length` вместо `>=`: id, равный длине, проходил проверку и падал на `values[ordinal]`
* **FIX**: `/cunlock` падал `NullPointerException`, если у защиты пустой пароль (колонка nullable, старые/правленые строки). Теперь — «неверный пароль», и пустая попытка не может совпасть
* **FIX**: `StringUtil.encrypt(null)` бросал NPE
* **FIX**: `History.getInteger()` падал на нечисловой метадате (`creator=`) — она текстом в базе и её правят руками. Плюс `HistoryModule`/`OwnersModule` падали на нечисловом номере страницы в action
* **FIX**: `LWCPlayerListener` падал `NullPointerException` на `protection.getOwner().equals(...)` — на **каждом** перемещении предмета воронкой, если у защиты нет владельца. NPE отменял событие, то есть ломал все переносы на сервере. То же в `HistoryModule`
* **FIX**: `ConfigPost300` падал на `Material.getMaterial(id)` для модового блока (`null.toString`) — конвертация старого `lwc.properties` не выполнялась, и LWC стартовал без настроек
* **FIX** (регресс из 4.5.32): в русском `help.admin` я оставил двойной обратный слэш в конце строки, из-за чего `\n\` не продолжал строку, и в файл попал мусорный ключ. Наборы ключей en/ru снова совпадают полностью (232/232, проверено загрузкой через `Properties`)
* **Тесты** (9 новых, всего 136/136): `StoredOrdinalTest` — валидные значения резолвятся как раньше, вне диапазона не бросают, `values[length]` ловится, «одна плохая строка не прячет остальные»
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.39
# 4.5.39
Аудит `LimitsV2` (старый модуль лимитов, загружается рядом с `LimitsModule`). Найден 1 дефект, исправлен. Изменений в ядре не требуется.

* **FIX**: `orderLimits()` безусловно делал `limits.remove(defaultLimit); limits.add(0, defaultLimit)`. Если в секции `limitsv2.yml` **нет** ключа `default` — а это обычный случай, лимит задают только по блокам — `defaultLimit` остаётся `null`, и в голову списка вставлялся `null`. Каждый список лимитов возвращался с `null` первым элементом, и все потребители (`sendLimits`, `getEffectiveLimit`, `findLimit`) обязаны были его проверять
* **Тесты** (5 новых, всего 127/127): `LimitsV2OrderTest` — секция без `default` не даёт `null`, старое поведение зафиксировано, `default` уезжает в голову, пустая секция не трогается
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.38
# 4.5.38
Аудит разбора аргументов локалей (`SimpleMessageParser`). Найден 1 дефект, исправлен. Изменений в ядре не требуется.

* **FIX**: **нечётное число аргументов локали бросало исключение наружу.** `parseBinds()` делал `throw new IllegalArgumentException("The given arguments length must be equal")`, и это исключение выходило из парсера сообщений — то есть из команды, которая в этот момент работала. Проще всего воспроизводилось через `/lwc admin locale <key> <args>`: админ дописывает одно лишнее слово — и вместо сообщения видит внутреннюю ошибку. Теперь лишний ключ без значения просто игнорируется, а сообщение уходит с теми связками, которые полные
* **FIX**: `null` в аргументе давал `NullPointerException` при построении ключа кэша (`argument.toString()`) и при `args[index].toString()`. В `sendLocale(...)` такие значения приходят нормально (например, имя игрока, которого ещё нет)
* **Тесты** (6 новых, всего 122/122): `MessageParserBindsTest` — полные пары, нечётная длина не бросает и сохраняет полные пары, `null`-ключ и `null`-значение, старое поведение зафиксировано
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.37
# 4.5.37
Аудит админ-команд (`AdminView`, `AdminRemove`). Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/lwc admin view <id>` открывал блок в мире администратора, а не в мире защиты.** Код брал `player.getWorld().getBlockAt(protection.getX(), ...)`. На сервере с несколькими мирами это совершенно другой блок, а если он оказался контейнером — админу показывали **его** содержимое как содержимое запрошенной защиты. Теперь блок берётся через `protection.getBukkitWorld()`; если мир уже не существует — «защита не найдена», а не догадка
* **FIX**: `/lwc admin remove <id>` отвечал «Защита успешно удалена» даже когда `loadProtection()` ничего не нашёл (опечатка в id, защита уже удалена). Теперь, как и `/lwc admin find`, — `lwc.protectionnotfound`
* **Тесты** (4 новых, всего 116/116): `AdminCommandLookupTest` — старое поведение (мир админа) зафиксировано как неверное, новое берёт мир защиты, несуществующий мир репортится
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.36
# 4.5.36
Аудит бэкапов (`BackupManager`, `RestorableProtection`). Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **каждый бэкап и каждая очистка оставляли открытое соединение с базой.** `BackupManager.createBackup()` и `AdminCleanup` открывают для потокового чтения отдельный `PhysDB database = new PhysDB(); database.connect(); ...` и **никогда** его не закрывали. На MySQL это кончилось `Too many connections` у сервера, который бэкапится по расписанию; на SQLite — незакрытым файлом, который на Windows потом не заменить. Оба места теперь закрывают соединение в `finally`
* **FIX**: защита с нечитаемой датой создания **молча выпадала из бэкапа**. `RestorableProtection.wrapProtection()` парсил дату через `SimpleDateFormat(...).parse(...)`, а `ParseException` превращался в `null` — то есть «эту защиту забэкапить нельзя», и в файл она не попадала. `null`/пустая дата давали не `ParseException`, а `NullPointerException`, который ловился ещё выше. Теперь `parseCreation()`: непонятная дата — это 0 («неизвестна»), а защита сохраняется
* **FIX**: при сбое создания бэкап-файл оставался на диске с заголовком и частью данных. Следующий бэкап с тем же именем (имя — дата с точностью до минуты) писал в тот же путь, а «успешное» восстановление старого файла возвращало усечённый набор. Теперь неполный файл удаляется
* **Тесты** (5 новых, всего 112/112): `BackupCreationDateTest` — нормальная дата `Timestamp`, пустая, `null` (раньше NPE), мусор; старое поведение зафиксировано как «null на всю защиту»
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 976 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.35
# 4.5.35
Аудит миграции SQLite → MySQL (`MySQLPost200`, `DatabaseMigrator`). Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **неудачная конвертация отключала запись в базу до перезапуска.** `migrate()` ставил `autoCommit(false)` на **живом** соединении и снимал его только в конце успешного пути. Любое исключение (а SQLite-конвертация — это как раз место, где оно бывает) оставляло соединение с выключенным автокоммитом, и все последующие записи LWC молча не коммитились. Теперь восстановление в `finally`, плюс `rollback()` при ошибке — раньше половина данных оставалась в целевой базе
* **FIX**: история копировалась через `history.sync()`, а это **очередь** `DatabaseThread`, а не запись. Строки истории попадали в то соединение, которое окажется живым к моменту сброса очереди, — то есть не обязательно в целевое, и уж точно не в транзакцию миграции. Теперь `saveNow()` и `commit()`
* **FIX**: `MySQLPost200.run()` продолжал работу, если старую SQLite-базу не удалось открыть: `migrate()` видел пустой источник, возвращал «успех», и файл `lwc.db` **переименовывался в `.old`** — данные не конвертированы, но и повторной попытки при следующем старте уже не будет. Теперь при ошибке открытия конвертация прерывается, файл остаётся на месте
* **Тесты** (4 новых, всего 107/107): `MigrationTransactionTest` — автокоммит возвращается и при успехе, и при провале; при провале — откат; старый файл не переименовывается, если конвертация не удалась или источник не открылся
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 976 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.34
# 4.5.34
Аудит прав доступа (`Protection`) и ACL. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/cmodify - <игрок>` не убирал доступ, если имя напечатано в другом регистре.** `removePermissions()` сравнивал имена через `equals()`, а `getAccess()` — через `equalsIgnoreCase()`. Запись, добавленная как `Notch`, не удалялась командой `/cmodify - notch`: админ видел, что команда «сработала», а игрок сохранял доступ к сундуку. Теперь сравнение в обе стороны без учёта регистра
* **FIX**: `isRealOwner()` вызывал `UUID.fromString(owner)` для любого валидного UUID, а `UUID.fromString` понимает **только** форму с дефисами, тогда как `isValidUUID()` принимает и неразделённую (`069a79f444e94726a5befca90e38aaf5`). Владелец, записанный без дефисов (строки от сторонних утилит, ручная правка базы), давал `IllegalArgumentException` прямо в проверке владельца при каждом взаимодействии. Все остальные места разбора владельца проходят через `normalizeUUID()` — теперь и это
* **FIX**: `getAccess()` вызывал `permission.getName().equalsIgnoreCase(name)` — при `name == null` это `NullPointerException`. Имя игрока на 1.7.10 может быть `null` сразу после входа; в `canAdminProtection()` защиты от этого не было вообще, а проверка выполняется на каждом клике. Теперь `null` даёт `Access.NONE`
* **Тесты** (7 новых, всего 103/103): `ProtectionAccessTest` — поиск без учёта регистра, удаление при другом регистре, `null`-имя и `null`-тип не бросают, wildcard чистит только свой тип
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 976 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.33
# 4.5.33
Аудит создания защиты (`CreateModule`, авто-регистрация при установке блока). Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **«Защита установлена» отправлялось даже когда её не было.** `PhysDB.registerProtection()` возвращает `null`, если строку не удалось прочитать сразу после `INSERT` — то есть именно в момент сбоя записи. `CreateModule` слал `protection.interact.create.finalize` во всех трёх ветках (public / password / private-donation) без проверки результата: игрок уходил от сундука с уверенностью, что он заперт, а в базе не было ничего. Теперь при `null` — отдельное сообщение `protection.interact.create.failed` («Блок НЕ защищён») и никаких сообщений об успехе
* **FIX**: в ветке `password` защита добавлялась в `player.addAccessibleProtection(...)` до проверки на `null` → в список прав игрока попадал `null`; в ветке `private`/`donation` `processRightsModifications(player, null, rights)` вызывался до проверки, и без защиты оставались и права, и сообщение
* **FIX**: та же ошибка в авто-регистрации (`LWCBlockListener.onBlockPlaceMonitor`): `protection.onplace.create.finalize` («Created a … successfully») отправлялось при `protection == null`, теперь сообщение об ошибке
* **Тесты** (3 новых, всего 96/96): `CreateFailureTest` — `null` от базы во всех четырёх типах даёт «failed», реальная защита даёт успех, старое поведение зафиксировано как «всегда успех»
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 976 ссылок, 27 обработчиков, 0 несвязанных; оба новых ключа локализации читаются `Properties` (проверено загрузкой файла)

### 4.5.32
# 4.5.32
Аудит кэша лимитов защит. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **лимит защит никогда не обновлялся — игрок навсегда оставался на том числе, что было при первой установке блока.** `LimitsModule` кэширует `COUNT(*)` по ключу `имя:blockId`, а хуки регистрации и удаления корректировали записи по **владельцу** защиты, то есть по UUID (`f493435`). Ключи не совпадали никогда, `adjustCounts()` не находил ни одной записи, и счётчик не менялся до перезапуска сервера. Теперь ключ строится из UUID игрока (`player.getUniqueId()`), он же в `owner`, а `ProtectionCountCache.adjust()` дополнительно узнаёт запись по имени — для строк, записанных до перехода на UUID
* **FIX**: `adjustCounts()` декрементировал **все** записи владельца, включая другие `blockId`. Игрок с лимитом «по типам» (`type: custom`) мог обойти лимит на сундуки, удаляя защиты печей: счётчик сундуков тоже уменьшался. Теперь двигаются только запись «все блоки» и запись изменённого `blockId`
* **FIX**: массовые команды (`/lwc admin purge`, `expire`, `cleanup`, `clear`, `admin query`) и восстановление бэкапа меняют таблицу сырым SQL и не проходят через события, на которые подписан модуль, — после них счётчики оставались завышенными, и игрок продолжал получать «лимит исчерпан» при нуле защит. Инвалидация добавлена в `PhysDB.precache()` (его вызывают все эти команды), в `refreshProtectionCount()` (cleanup) и в `removeAllProtections()`, а `BackupManager.restoreBackup()` теперь перестраивает кэш по завершении
* **FIX**: справка. Команда `purge` принимает `[remove]` (удалять и сами блоки), но в `help.admin` для en и ru этого не было — администратор не знал, что можно убрать и блоки
* **Тесты** (12 новых, всего 93/93): `ProtectionCountCacheTest` — ключ из UUID (в том числе неразделённая форма), старые записи по имени, «двигается только изменённый blockId», отрицательных значений нет, отсутствующая запись не выдумывается
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 250 классов, 976 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.31
# 4.5.31
Аудит матчеров. Найден 1 дефект, исправлен. Изменений в ядре не требуется.

* **FIX**: **блок под дверью попадал в защиту двери.** В `DoorMatcher.matches()` ветка «нижняя половина» добавляла `aboveBaseBlock` (верхнюю половину — верно) и вдобавок `block.getRelative(BlockFace.DOWN)` — то есть блок **под** дверью. Симметрично ветка «верхняя половина» добавляла `bottomHalf.getRelative(BlockFace.DOWN)` — тоже блок под дверью. Все блоки, попавшие в `ProtectionFinder`, регистрируются в `ProtectionCache` как блоки этой защиты, поэтому сундук, стоявший вплотную под дверью, становился **алиасом** двери: открывался и ломался по её правам. Теперь обе ветки возвращают ровно два блока двери
* **FIX**: при клике по **нижней** половине вторая половина не добавлялась вовсе (покрывалось только `calculateProtectables`), то есть содержимое защиты зависело от того, по какой половине кликнули
* **Тесты** (4 новых, всего 80/80): `DoorMatcherHeightsTest` — пара высот для обеих половин, регресс старого поведения (`[y+1, y-1]`), дверь у верхней границы мира (`y = 255` не даёт 256)
* **Проверено**: `-Xlint:all` — 179 предупреждений, **столько же, сколько до правок**; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.30
# 4.5.30
Аудит `ProtectionFinder` и чтения из базы. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **прочитанная из базы защита не попадала в кэш.** В `ProtectionFinder.tryLoadProtection()` стояло `cache.addProtection(matchedProtection)`, а `matchedProtection` в этой ветке ещё **null** — он присваивается только ниже. Кэш от null защищён, поэтому ничего не падало: просто каждый следующий поиск того же блока снова шёл в базу, то есть самый частый путь плагина (открытие сундука) терял попадание в кэш
* **FIX**: `registerProtection()` вызывал `protection.removeCache()` **до** проверки на null. `loadProtection()` возвращает null как раз тогда, когда строку не удалось прочитать сразу после `INSERT` — то есть в самой вероятной аварийной ситуации. Итог: `NullPointerException` вместо регистрации, и запись оставалась в базе без записи в кэше
* **FIX**: `getProtectionCount()` (все три варианта) вызывал `.toString()` на результате `fetch()`, а `fetch()` возвращает **null**, когда запрос не выполнился. На сломанной базе вопрос «сколько защит» падал `NullPointerException` вместо возврата числа
* **Тесты** (6 новых, всего 76/76): `ProtectionFinderCacheTest` (кэшируется именно загруженная защита; старый вариант с `null` зафиксирован как не кэширующий ничего) и `PhysDBCountTest` (null, мусор и настоящие числа)
* **Проверено**: `-Xlint:all` — 193 предупреждения, **столько же, сколько до правок**; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.29
# 4.5.29
Аудит загрузки модулей и локалей. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **выключенный плагин продолжал получать все события LWC.** `ModuleLoader.removeModules()` чистил только `pluginModules`, а диспетчеризация идёт по `fastModuleCache`, где лежат **те же самые объекты модулей**. То есть `PluginDisableEvent` (и `/reload`) не отключал сторонний модуль вообще: он продолжал обрабатывать команды, доступ к защитам и события блоков со своим старым состоянием и старыми загруженными классами. Теперь модуль убирается из всех списков диспетчеризации, по идентичности объекта
* **FIX**: `registerModule()` для `null`-плагина всегда создавал **новый** список и затирал предыдущий — модули, зарегистрированные с `null`-ключом, терялись при следующей регистрации
* **FIX**: `loadLocales()` не закрывал `JarFile`. Метод вызывается заново на каждом `/lwc admin reload`: дескриптор утекал каждый раз, а на Windows работающий сервер после этого не давал заменить jar. Закрытие теперь в `finally`
* **FIX**: пустое значение `core.locale:` (легко получить случайно) давало `new Locale("")`, а это **не** то же самое, что `"en"`: `ResourceBundle` начинал искать базовый бандл, и сервер работал со встроенным английским, хотя админ задал свой язык. Заодно из этого же значения строился путь `lang/lwc_.properties`, которого не существует
* **Тесты** (6 новых, всего 70/70): `ModuleLoaderCacheTest` воспроизводит старый `removeModules()` рядом с новым и фиксирует, что выключенный плагин перестаёт получать события, а модули других плагинов (и другие экземпляры того же класса) остаются
* **Проверено**: `-Xlint:all` — 193 предупреждения, **столько же, сколько до правок**; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.28
# 4.5.28
Аудит `Database` — того, что происходит при обрыве связи с базой. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **после обрыва MySQL соединение не восстанавливалось никогда.** `pingDatabase()` писал «Keepalive packet (ping) failed!» и всё, а JDBC сам закрытое соединение не переоткрывает. Итог: сервер терял базу навсегда, до перезапуска, при этом плагин продолжал считать себя загруженным. Появился `Database.reconnect()`: сбрасывает кэш выражений, переподключается и пишет результат в лог; пинг теперь вызывает его вместо простой записи в лог
* **FIX**: `prepare()` возвращал **null** при ошибке, а из 44 мест вызова **ни одно** не проверяет результат — на упавшей базе каждая команда превращалась в голый `NullPointerException` из середины SQL-слоя. Теперь бросается `ModuleException`, как и во всём остальном слое
* **FIX**: `dispose()` не сбрасывал флаг `connected`, поэтому keepalive продолжал пинговать соединение, которого уже нет
* **FIX**: конструктор `Database` и `log()` падали `NullPointerException` без `LWC.getInstance()`. Это ровно те два места, которые вызываются при разрушении плагина и в аварийных ветках (`/lwc reload` создаёт временную базу) — то есть в момент, когда и так что-то пошло не так. Теперь есть безопасная подстановка и вывод в консоль
* **Тесты** (5 новых, всего 64/64): `DatabaseConnectionTest` проверяет, что `prepare()` без соединения сообщает причину (а не возвращает `null`), что `dispose()` оставляет `isConnected() == false` и что `reconnect()` без драйвера завершается отказом, а не исключением
* **Проверено**: `-Xlint:all` — 193 предупреждения, **столько же, сколько до правок**; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.27
# 4.5.27
Аудит фоновой записи в базу и оставшихся admin-команд. Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **любая ошибка базы данных навсегда останавливала поток записи.** `DatabaseThread.flushDatabase()` не имел `try/finally`, а `Database.printException()` не логирует, а **бросает** `ModuleException`. Исключение уходило в тело потока, где его никто не ловил: поток умирал, и дальше любое изменение защиты (замок, пароль, смена владельца, права) оставалось в очереди навсегда — до перезапуска сервера, без единой строчки в логе о причине. Теперь сбой сохраняется в лог, соединение в любом случае возвращается в `autoCommit`, а сам цикл тоже защищён от исключений (включая keepalive-пинг, который раньше выполнялся только при непустой очереди)
* **FIX**: запись удалялась из очереди **до** сохранения. Если сохранение падало, изменение терялось безвозвратно; теперь запись убирается только после успешного `saveNow()` и повторяется на следующем проходе
* **FIX**: имя игрока склеивалось в SQL без проверки. `/lwc admin purge` отсеивал кавычки сам, но `/lwc admin purgebanned` берёт имена прямо из `banned-players.txt` и **не проверял ничего** — кавычка в файле завершала строковый литерал и остаток строки становился SQL. Проверка перенесена в `fastRemoveProtectionsByPlayer()` (одно место для всех вызывающих), плюс `LWC.isSafePlayerName()`
* **Проверено (дефекта нет)**: `loadProtectionsByPlayer` и `getProtectionCount` работают через `playerClause()` с `PreparedStatement`-биндингом — там инъекции нет; `admin find` заодно прокликивается по всей цепочке
* **Тесты** (7 новых, всего 59/59): `DatabaseThreadFlushTest` (запись не теряется при сбое и повторяется; старый порядок «удалить-потом-сохранить» теряет её — зафиксировано тестом) и `PlayerNameSafetyTest` (кавычки, `;`, переводы строк, `\0`, `\` — отклоняются; UUID и обычные ники — проходят)
* **Проверено**: `-Xlint:all` — 193 предупреждения, **столько же, сколько до правок**; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.26
# 4.5.26
Проверка оставшихся пунктов аудита — admin-команды массового удаления и кэш защит. Найдено 3 дефекта, все исправлены. Изменений в ядре не требуется.

* **FIX** (главный): **`/lwc admin cleanup` проверял только первую пачку из 250 защит.** Условие было `if (protections.size() != BATCH_SIZE)`, то есть обработка запускалась и тогда, когда пачка **полная** — а элемент, который её наполнил, в неё уже не попадал. Практический результат: на сервере с 300 защитами cleanup проверял 250, писал «checked 250» и оставлял 50 мусорных замков на месте; на 500 — те же 250. Теперь пачка обрабатывается по `>=`, а остаток после цикла проверяется отдельно, тем же кодом (`checkBatch`)
* **FIX**: `precache()` не перечитывал счётчик защит, а массовые `DELETE` в `purge`/`expire`/`admin cleanup` не проходят через `removeProtection()` — единственное место, где этот счётчик обновляется. Завышенное значение навсегда делает `hasAllProtectionsCached()` ложным, и тогда `loadProtection()` ходит в базу на каждый блок, даже когда кэш уже полон: это горячий путь каждого открытого сундука. Теперь `precache()` (и новый `refreshProtectionCount()`) перечитывают число строк
* **FIX**: `/lwc admin purgebanned` вообще не обновлял кэш защит, в отличие от `/lwc admin purge`. Сундуки забаненных оставались «запертыми» для сервера до вытеснения записей из кэша. Теперь `precache()` вызывается так же, как в `purge`
* **FIX**: `/lwc admin cleanup` удалял строки, но не чистил кэш защит — блок в мире уже не protectable, а кэш продолжал отвечать «это защита». Теперь после удаления кэш перестраивается
* **FIX**: `/lwc admin updateprotections <where>` менял строки напрямую, без обновления кэша (`deleteprotections` это делал, `updateprotections` — нет). После смены владельца прежний владелец продолжал открывать сундук. Теперь кэш обновляется при `affected > 0`
* **Проверено (дефекта нет)**: пакетная логика `fullRemoveProtections` (по 10 000 id) и `AdminCleanup.push` (по 100 000) просчитана на 1, 2, 5, 9999, 10000, 10001, 19999, 20000, 20001, 25000 — удаляются ровно все id, ни один не теряется и не дублируется
* **Тесты** (4 новых, всего 52/52): `AdminCleanupBatchTest` воспроизводит старый цикл рядом с новым и фиксирует, что 251/300/500 защит теперь проверяются полностью, а старый код на 300 проверял ровно 250
* **Проверено**: `-Xlint:all` по всему дереву — 193 предупреждения, **ровно столько же, сколько до правок** (посчитано по файлам против `HEAD`), новых нет; `verify-haswellcore.sh` — 249 классов, 975 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.25
# 4.5.25
Проверка кэша чтения конфига — того места, через которое проходит любая настройка, включая исправленный в 4.5.23 `core.groupPrefix`. Найдено 2 дефекта, оба исправлены; ещё одна ветка оказалась исправной и не менялась. Изменений в ядре не требуется.

* **FIX** (главный): `ConfigurationNode.setProperty()` не сбрасывал кэш прочитанных значений, а `getProperty()` проверяет кэш **раньше** настоящего дерева. Чтение вложенного ключа (`optional.blacklistedBlocks`) кэширует не только сам путь, но и **родительскую** `Map`, поэтому запись «применялась наполовину»: `MapModule` добавлял Hoppers в `optional.blacklistedBlocks`, `save()` писал это в `core.yml` **правильно**, и работающий сервер продолжал отдавать старый список, потому что путь уже был прочитан при старте. Внешне — «настройка сохраняется и игнорируется». Теперь запись сбрасывает кэш целиком
* **FIX**: `ConfigurationNode.removeProperty()` чистил кэш только по точному пути, а закэшированная родительская `Map` продолжала держать удалённый узел. Это било по `ConfigUpdater` при обновлении конфига: ключи, которых нет в эталоне, удалялись из дерева, оставались в кэше и продолжали отдаваться через `getKeys()`/`getProperty()` родителя. Теперь сброс кэша такой же, как у записи
* **Проверено (дефекта нет)**: путь `/lwc admin reload` → `Configuration.reload()` → `load(File)` был исправен **до** этой версии — `cache.clear()` в `load(File)` стоял ещё в 4.5.24. Переставлен в `read(Object)`, потому что именно `read()` подменяет `root`: так же закрыт `load(InputStream)`, который раньше писал `root` в обход кэша, и ветка ошибки при неудачном разборе YAML
* **Проверено (дефекта нет)**: ошибка чтения файла в `load(File)` теперь тоже сбрасывает кэш — иначе при отсутствующем/нечитаемом `core.yml` в памяти оставались бы старые значения рядом с пустым `root`
* **Тесты** (11 новых, всего 48/48): `ConfigurationCacheTest` и `ConfigurationReloadTest` работают на настоящем дереве `Map` без сервера. На коде 4.5.24 они дают падения (`expected 1 got 0`, `expected null got old`), на исправленном — 0, то есть тесты действительно ловят дефект, а не просто проходят. Проверка перезагрузки написана против того, что записано в файле (`документ без ключа`), а не против «пустого результата разбора», чтобы тест вёл себя одинаково и на заглушке YAML, и на настоящем snakeyaml в CI
* **Проверено**: `-Xlint:all` по `Configuration`, `ConfigurationNode`, `ConfigUpdater` — 0 предупреждений; `verify-haswellcore.sh` — 248 классов, 976 ссылок, 27 обработчиков, 0 несвязанных

### 4.5.24
# 4.5.24
PEX-путь, вторая часть: устойчивость к недоступному API. Найден 1 дефект, исправлен. Изменений в ядре не требуется.

* **FIX**: `PEXPermissions.getGroups()` вызывал `PermissionsEx.getPermissionManager().getUser(player)` без проверки. Менеджер равен `null`, пока PEX выключен или выгружается (например `/reload`, или плагин отключён вручную при живом классе), и тогда `NullPointerException` вылетал из **проверки доступа**, то есть из открытия сундука. Теперь недоступный или пустой ответ PEX уводит на обычные SuperPerms-права, а не в исключение: необязательный плагин не может запереть игрока в его собственном сундуке
* **FIX**: `getGroupsNames()` мог вернуть `null` или пустой массив — теперь это тоже откат на `super.getGroups()`, то есть на настроенный `core.groupPrefix`. Именно этот префикс (`lwc.group.`, `group.`) остаётся единственным способом найти группы на серверах, где PEX отдаёт их только как permission-узлы
* **Проверено компиляцией**: класс собран **против настоящей `PermissionsEx.jar` 1.13** из `core/lib/plugins`, а не против заглушки — имена `PermissionManager`, `getUser(Player)`, `getGroupsNames()` совпадают с API

### 4.5.23
# 4.5.23
Проверка пути PermissionsEx (по запросу: сервер работает на PEX) и префикса групп. Найдено 2 дефекта, оба исправлены. Изменений в ядре не требуется.

* **Проверено (дефекта нет)**: на PEX интеграция работает. `PEXPermissions` не кэширует менеджер — `PermissionsEx.getPermissionManager()` вызывается на каждом `getGroups()`, поэтому порядок загрузки (`load: startup`) ей не мешает. По байткоду `PermissionsEx.jar` 1.13 подтверждено, что `getPermissionManager()`, `PermissionManager.getUser(Player)` и `PermissionUser.getGroupsNames()` существуют, и что сами классы PEX вызывают `getPermissionManager()` — API живо
* **FIX**: `core.groupPrefix` читался **только** в конструкторе `SuperPermsPermissions`. Объект создаётся один раз при старте, поэтому новый префикс не применялся ни после правки `core.yml`, ни после `/lwc admin reload` — админ «исправлял» настройку и не видел эффекта. Теперь префикс перечитывается на каждом `getGroups()`
* **FIX**: конструктор `SuperPermsPermissions` падал бы `NullPointerException`, если бы LWC ещё не был инициализирован (этот класс — запасной вариант для любого сервера без Vault/PEX), потому что читал конфиг без проверки. Добавлена безопасная подстановка `group.`
* **DOC**: в ответе на вопрос «почему не работали группы» теперь есть точная причина для каждой интеграции: PermissionsBukkit — кэш `null` из-за `load: startup` (исправлено в 4.5.22); PEX — не кэширует, но префикс групп застывал (исправлено здесь); Vault — переспрашивает провайдера и перерегистрируется при `/lwc admin reload`

### 4.5.22
# 4.5.22
Третий заход аудита — по порядку загрузки плагинов, правам и многопоточности. Найден 1 дефект, он исправлен. Изменений в ядре не требуется.

* **FIX**: `PermissionsBukkit` не работал никогда. LWC объявлен как `load: startup` (ему нужно видеть блоки, поставленные до полной загрузки мира), поэтому его `onEnable()` выполняется **раньше** permission-плагинов. `BukkitPermissions` захватывает `PermissionsPlugin` в конструкторе и запоминает `null` навсегда: `isAvailable()` возвращал false всё время работы сервера. Следствие — группы игроков всегда пустые, то есть **лимиты по группам и записи ACL для групп молча не работали** на серверах с PermissionsBukkit. Класс больше не выбирается при старте; PermissionsBukkit, как и раньше, отдаёт свои данные через SuperPerms, а `Vault` (который единственный из интеграций переспрашивает провайдера на каждом вызове) перерегистрируется по `/lwc admin reload`
* **Проверено и дефектом не является**: обработчики на `EventPriority.MONITOR` (`onPlayerJoin`, `onPlayerQuit`, `onEntityExplodeMonitor`, `onBlockPlaceMonitor`) не меняют состояние, которое читают другие плагины, а `onBlockPlaceMonitor` — документированный приём: он вызывается после того, как все остальные решили голосовать; все четыре listener-класса зарегистрированы; у всех 22 admin-модулей есть `hasFlag("a", "admin")`, и ни одна ветка «access denied» не продолжает выполнение; нигде нет сравнения строк через `==`; `SimpleDateFormat` не хранится в статическом поле

### 4.5.21
# 4.5.21
Второй заход аудита — по тем классам дефектов, которые `-Xlint` **не видит** в принципе: разбор пользовательского конфига, перезагрузка, согласованность локалей. Найдено ещё 5 дефектов, все исправлены. Изменений в ядре не требуется.

* **FIX** (крупный): **одна опечатка в `limitsv2.yml` не давала плагину запуститься.** `LimitsV2.findLimits()` вызывал `Integer.parseInt` на любом ключе секции, включая `type: custom`, а конструктор модуля вызывается из `onEnable()`. `NumberFormatException` (и `NullPointerException`, если секции нет) уходил наверх, и сервер писал «Error occurred while enabling LWC». Проверено на обоих поставляемых файлах: `master.type: custom` и `groups.Example.type: custom` — ровно те значения, которые есть в стандартном конфиге. Теперь `type` пропускается, нечисловое значение логируется и пропускается, отсутствующая секция даёт пустой список
* **FIX** (крупный): та же картина для `optional.blacklistedBlocks` в `core.yml` — `loadAndProcessConfig()` вызывается из конструктора `LWCBlockListener`, то есть из `onEnable()`. Запись `166c`, `166:abc` или пустая строка означала, что LWC не включается целиком. Теперь такая запись пропускается с сообщением в лог, а список ещё и очищается перед перечитыванием (иначе `/lwc admin reload` копил дубликаты)
* **FIX**: `LimitsModule.parseInt()` падал `NumberFormatException`-ом на нечисловом значении в `limits.yml`. Этот код уже работает **внутри** обработчика регистрации защиты, где `ModuleLoader` перебрасывает исключение как `ModuleException` — игрок видел internal error вместо защиты. Теперь значение игнорируется и пишется в лог
* **FIX**: `optional.useProtectionLimits` читался только в конструкторе модулей лимитов. Владелец сервера, который правил флаг и делал `/lwc admin reload`, продолжал жить со старым значением до перезапуска. `LimitsV2.onReload` и новый `LimitsModule.onReload` перечитывают опцию (и сбрасывают кэш счётчиков)
* **FIX**: в `lang/lwc_en.properties` у `lwc.job.setarguments` не было закрывающего `%%` (`\"%arguments\"`), из-за чего в игре вместо аргументов выводился литерал `%arguments`
* **FIX**: в русской локали `protection.admin.version.finalize` печатала «Internal: %internal_version%» — код такие параметры никогда не передавал, поэтому игрок видел сырые `%internal_color%%internal_version%` вместо версий. Строка приведена к тому же набору подстановок, что и английская (версия ядра и так видна в `/lwc admin debug`)
* **NEW**: проверка согласованности локалей теперь делается скриптом, а не глазами: 0 ключей с непарным `%`, 0 расхождений набора подстановок между `ru` и `en`, 0 вызовов `sendLocale` с ключом, которого нет в файле (231 ключ, 153 используются кодом)
* **DOC**: `docs/improvements.md` — 4.5.21 отмечен в таблице работ

### 4.5.20
# 4.5.20
Полный аудит на ошибки. Весь `core/src/main/java` прогнан через ECJ с `-Xlint:all`: **190 предупреждений**, каждое разобрано, 8 оказались настоящими дефектами — все исправлены. Ни одного изменения в ядре не требуется, и ни одной новой зависимости. Тестов стало **37**.

* **FIX** (крупный): защиты сущностей из 4.5.18 не читались обратно. Колонка `entity` писалась, но `resolveProtection()` её не разбирал, поэтому рамка, картина или вагонетка загружались как защита блока `0,0,0`: `isEntityProtection()` возвращал false, `/cinfo`, `/cunlockentity` и `/cmodify` их не видели, а `cleanup` считал такие строки нормальными блоками. Исправлено одной строкой — после всех `SELECT` колонка уже выбиралась
* **FIX** (крупный): `/lwc admin backup restore` восстанавливал защиты неправильно. В поле `type` файла писался маркер типа записи (всегда `0`), поэтому **любая** защита после восстановления становилась `PUBLIC`; JSON прав и флагов при этом целиком попадал в колонку пароля, а сами права, флаги, пароль и даты терялись. Теперь тип пишется настоящий, права и флаги разбираются обратно, пароль и UUID сущности едут внутри `data` (формат описан в [`docs/backups/Format.md`](docs/backups/Format.md))
* **FIX** (крупный): `/lwc admin backup` не сохранял ничего. Последняя, неполная партия писалась только если её размер совпал с **общим** числом защит, поэтому на любой обычной базе (меньше 250 защит) создавался пустой файл. Партия вынесена в `writeBatch()`, остаток дописывается после цикла, `finally` закрывает файл и при ошибке
* **FIX**: `RestorableProtection.restore()` падал с `ArrayIndexOutOfBoundsException` на неизвестном типе защиты и обрывал весь остаток бэкапа; теперь запись пропускается с сообщением в лог
* **FIX**: восстановление блока в удалённом мире проверяло `world == null` вместо `bworld == null` и падало с NPE; блок без инвентаря с сохранёнными вещами логировал предупреждение и всё равно делал приведение к `InventoryHolder` → `ClassCastException`
* **FIX**: `findAdjacentProtectionsOnAllSides()` сравнивал `Block` с `Location`, поэтому аргумент `ignoreList` не работал никогда — соседний блок всегда попадал в результат. Правка ровно та, на которую указывает `-Xlint:all`
* **FIX**: `item:`-право с нечисловым значением (`/cmodify item:diamond`) роняло проверку доступа `NumberFormatException`-ом: игрок видел internal error, а защита не открывалась даже владельцу. Теперь такое право просто пропускается; пустая рука проверяется на `null`
* **FIX**: `/centity` и `/cinfo` для сущностей опираются на `getAccess(player.getName(), ...)` — имя на 1.7.10 может быть `null` сразу после входа
* **FIX**: `byteArray2Hex()` создавал `Formatter` (он не закрывался) на каждый `encrypt()`. Заменён на `StringBuilder`; результат побайтово тот же, поэтому старые хеши паролей остаются валидными
* **FIX**: `admin purgebanned` не закрывал `BufferedReader`, не резал строки формата `name|uuid|reason` и печатал стектрейс; `/lwc admin view foo` роняло `NumberFormatException`; `admin dump` оставлял открытыми оба потока при ошибке посреди копирования
* **NEW**: защита рамок и картин теперь работает и на серверах, где ядро публикует только устаревшее `PaintingBreakEvent` — раньше обработчика для него не было вовсе, и такая рамка была без защиты. Оба обработчика используют одно правило `mayBreak()`, отмена идемпотентна
* **NEW**: 8 тестов на бэкап (`BackupRoundTripTest`): тип защиты переживает файл, пароль и UUID сущности едут в `data`, пустой пароль не пишется, права и флаги пишутся массивами
* **DOC**: `docs/backups/Format.md` — описаны поля `password` и `entity` внутри `data` и то, какие старые файлы восстановить уже нельзя

### 4.5.19
# 4.5.19
Проверка, а не новые возможности: сверены документы о совместимости с ядром и добавлена проверка, которой не хватало — реальная загрузка классов. Изменений в ядре не требуется, и это теперь доказано дважды.

* **FIX**: `docs/haswellcore-request.md` давал неверные цифры (906 ссылок, 20 обработчиков, 239 классов) — теперь 973 ссылки, **26** обработчиков, **247** классов, и всё пересчитано
* **FIX**: вычеркнут неверный вывод по `EntityInteractEvent`. Событие ядро **публикует** — для кнопок, нажимных плит, грядок, красной пыли и tripwire (`patches/net/minecraft/block/*.java.patch`). Не публикуется оно только для **дверей жителей**, и это поведение upstream CraftBukkit, а не дефект ядра: правка «отменять открытие» привела бы к вечному циклу попыток жителя. Пункт снят с ядра
* **FIX**: пункт про старый Bukkit-API 2011 года (`PlayerListener`, `ServerListener`, `util.config.Configuration`) помечен как снятый: ради BOSEconomy/Essentials/PermissionsBukkit из 2011 года удалённый API в ядро не возвращаем, замены есть
* **NEW**: `tools/check-runtime.py` — рантайм-проверка, которой не было в репозитории. Грузит **каждый** класс LWC с API ядра, разрешая поля, конструкторы, методы, обобщённые типы и аннотации. Проверяет, что каждый из 26 `@EventHandler` привязан к существующему событию — именно такой обработчик молча никогда не вызывается, и компилятор этого не видит
* **NEW**: рантайм-проверка встроена в `tools/verify-haswellcore.sh` (шаг «Рантайм-загрузка классов LWC»). Отсутствие необязательного плагина (WorldGuard, Towny, iConomy) печатается как `OPTIONAL` и не считается ошибкой
* **NEW**: результат первого прогона: **246 из 247 классов загружаются**, 26 из 26 обработчиков привязаны. Единственный провал — модуль Towny и только из-за самого Towny 0.74 (переопределяет `final`-метод `JavaPlugin#getLogger()`, это разобрано в документе)
* **FIX**: `docs/issues.md` приведён в соответствие с тем, что уже сделано. Строка G (21 обращение про лаги) больше не «отложено» — закрыта в 4.5.16 тремя правками по коду и `/lwc admin debug`; строка D (2 обращения про жителей и двери) снята с ядра по проверке выше. Таблица «что применимо» пересчитана
* **NEW**: в документ добавлен раздел «События для защиты сущностей» — по патчам ядра проверено, что все шесть событий, на которых стоит 4.5.18 (рамки, вагонетки, посадка, открытие сундука в вагонетке), ядро действительно публикует. При переписывании `EntityHanging`/`EntityMinecartContainer` эти вызовы терять нельзя

### 4.5.18
# 4.5.18
Защита сущностей: рамки, картины и вагонетки с сундуком (#392, #691, #882). Новая подсистема, но без новой таблицы: это те же защиты, у которых заполнена новая колонка `entity` с UUID сущности. Подробно — в [docs/entity-protections.md](docs/entity-protections.md). Изменений в ядре не требуется.

* **NEW** (#392): `/centity` защищает предметную рамку или картину, на которую вы смотрите, `/cunlockentity` снимает защиту. Раньше рамку можно было снять рукой и забрать предмет, не тронув ни одного блока, поэтому ни одна проверка LWC её не видела
* **NEW** (#691, #882): защищённую вагонетку с сундуком или воронкой нельзя разрушить, ударить, открыть и увести. Открытие инвентаря перехватывается тем же `InventoryOpenEvent`, что и для сундуков с 4.5.12
* **NEW**: права, флаги (`/chopper`, `/credstone`), история, лимиты, `/cinfo`, `/cmodify`, `/cremove` работают для сущностей как для блоков — это та же таблица и тот же класс `Protection`
* **FIX**: `admin cleanup` больше не удаляет защиты сущностей. У них нет блока, а cleanup удаляет именно защиты без блока — без этой правки первая же чистка снесла бы их все
* **FIX**: `admin purge` и `BackupManager` пропускают защиты сущностей и читают новую колонку
* **FIX**: защита сущности больше не считается «повреждённой». `isBlockInWorld()` для неё всегда true: сравнение по блоку невозможно, а вызывающий код при false **удаляет** защиту — ровно та ошибка, из-за которой в 4.5.15 теряли защиту модовые блоки
* **NEW**: миграция базы — колонка `protections.entity VARCHAR(64)` добавляется при запуске, для старой базы тоже. Новая таблица не нужна
* **NEW**: опция `protections.entityBlocks` (`itemframe`, `painting`, `minecart`, по умолчанию все true) и 5 тестов на модель защиты сущности (всего тестов 29)
* **DOC**: [docs/entity-protections.md](docs/entity-protections.md) — что защищается, какие события перехватываются, что специально не сделано (удаление осиротевших защит, защита лошадей и ослов)

### 4.5.17
# 4.5.17
Двери из модов и логин-шлюз. Первое — #879, второе закрывает #714, #805, #660. Изменений в ядре не требуется: всё на стороне плагина.

* **FIX** (#879): дверь из мода защищалась только по той половине, по которой кликнули. Блок из мода не имеет `Material`, поэтому не попадал ни в один набор `DoorMatcher`, и вторая половина оставалась открытой. Теперь половина двери определяется по **id и биту `0x8`** в data — это свойство ванильного класса двери, а не материала, поэтому работает для любого мода, который его переиспользует. Проверка строгая: для ванильных блоков она не срабатывает никогда
* **NEW** (#879): двойные модовые двери. Вторая створка ищется по правилу «тот же id, обе на уровне пола, одинаковая сторона, бит открытия игнорируется»
* **NEW**: опция `doors.moddedDoorsOpenWhenClicked` (по умолчанию `true`). Деревянную дверь мод открывает сам при клике, «железную» состояние должен выставлять плагин — по `Material` это не различить, поэтому вынесено в настройку
* **FIX** (#714, #805, #660): игрок, который ещё не вошёл на сервер через AuthMe/LoginSecurity, мог открыть парольную защиту — его права (владелец, пароль, предметы-ключи) ничего не значат до входа. Теперь `canAccessProtection` отказывает такому игроку до всех этих проверок, а игрок видит причину (`protection.notauthenticated`), а не «заперто»
* **FIX** (#714, #805): незалогиненный игрок больше не может создать защиту (`/cprivate`, `/cpublic`, `/cpassword`) и получить автозащиту по `autoRegister` — иначе она оформлялась на чужое имя
* **NEW**: интеграция с логин-плагинами — **через рефлексию**, без прямой зависимости: AuthMe 3.x (`fr.xephi.authme.api.API`, эта ветка и работает на 1.7.10), AuthMe 5.x (`AuthMeApi`) и LoginSecurity (`getSessionManager().getPlayerSession(...).isLoggedIn()`). Прямой зависимости нет по той же причине, что и с CreeperHeal в 4.5.14: `NoClassDefFoundError` на лишнем классе роняет листенер целиком
* **NEW**: опция `optional.requireLogin` (по умолчанию `true`). Сервер без логин-плагина работает как раньше; если API плагина не подошёл или сломался — проверка отключается с одной записью в лог, а не блокирует весь сервер
* **NEW**: в `/lwc admin debug` добавлены строка «login plugin» (какой плагин найден и активен) и значение `requireLogin`
* **NEW**: 9 тестов на правила модовых дверей (`ModdedDoorTest`), всего тестов в проекте 24

### 4.5.16
# 4.5.16
Диагностика и горячие пути. Всё — только на стороне плагина, изменений в ядре не требуется.

* **NEW** (#618, #623, #667, #734, #795): `/lwc admin debug` — одна команда, которая печатает всё, что нужно для разбора «LWC не работает»: версию LWC/сервера/Java, список отключённых миров, настройки, которые чаще всего задают неправильно (`autoRegister`, `denyHoppers`, `denyRedstone`, лимиты), тип базы, число защит **с замером времени запроса**, размер кэша защит и список интеграций (Vault, WorldGuard, WorldEdit, Towny, Essentials и т.д.) с пометкой «включена / отсутствует». То же самое уходит в лог сервера, чтобы админ мог просто прислать файл
* **FIX** (#667, #618, #734): `onMoveItem` проверял базу и конфиг для **каждого** предмета, который двигает воронка. Теперь перед всей этой работой стоит ранний выход: если для этого места кэш уже знает, что защиты нет, событие сразу пропускается. Это самый частый источник нагрузки в замерах Timings
* **FIX** (#623, #734): `MethodCounter.increment()` на каждом обращении к кэшу делал `containsKey` + `get` + `put` и создавал новый объект `Integer`. Один `get` и один `put`
* **FIX** (#618, #795): при включённых лимитах **каждый** поставленный блок выполнял `SELECT COUNT(*)` по таблице защит (при 76 000 защит это секунды). Счётчики кэшируются на игрока (и на игрока+блок для `lwc.limit.block.*`) и правятся инкрементально при регистрации и удалении защиты, без очистки всего кэша
* **NEW**: `LWC.reportInternalError(player, where, block, error)` — вместо голого `printStackTrace()` и сообщения «Notify an admin immediately» в лог пишется путь, игрок, тип блока и id, мир и координаты, версия LWC и стек. Применено в `PLAYER_INTERACT` и `BLOCK_BREAK`

### 4.5.15
# 4.5.15
Поддержка блоков из модов и отключение по мирам. Первое закрывает шесть обращений, которые годами оставались без ответа: «LWC защищает только ванильные блоки».

* **FIX** (#762, #535): «An internal error occurred» при попытке защитить блок из мода. Причина не в LWC, а в Bukkit 1.7.10: `Block#getType()` — это `Material.getMaterial(id)`, а `Material` перечисляет только ванильные блоки, поэтому для модового блока возвращается **null**. Код вызывал `material.toString()` и падал. Теперь при отсутствии материала используется числовой id
* **FIX** (#676, #748, #847, #559): модовый блок вообще нельзя было включить в `core.yml` — `isProtectable` отказывал раньше, чем читался конфиг. Теперь решение принимает конфиг, и блок настраивается по `id` или `id:data`. Это включает защиту для Iron Chests, Better Furnaces, BiblioCraft и любых других контейнеров-`InventoryHolder`
* **FIX** (#653): `/cinfo` «перестаёт работать» после добавления модового блока — `materialToString` возвращал пустую строку. Теперь печатается `ID 6306`
* **FIX** (#559, #596): `Protection.isBlockInWorld()` делал `switch` по `null` и падал при каждом поиске защиты рядом; вызывающий код считал это «повреждённой защитой» и **удалял** её. Теперь сравнение по числовым id
* **FIX**: `resolveProtectionConfiguration(Material, node)` падал на `null` — теперь возвращает значение по умолчанию
* **NEW** (#407, #472, #815, #931, #949): `protections.disabledWorlds` — список миров, где LWC ничего не делает. Раньше единственным способом были права на миры, а они требуют прав-плагин на каждый мир
* **NEW**: логика ключей конфига вынесена в `LWC.configurationNames(...)` и покрыта тестами `BlockConfigurationKeysTest` (5 проверок, всего тестов в проекте 15)
* **NEW**: в `config/core.yml` появился пример настройки модового блока, в [docs/improvements.md](docs/improvements.md) — разбор «какие моды имеет смысл поддерживать и почему»

### 4.5.14
# 4.5.14
Ответ на вопрос «сколько из обращений об ошибках реально исправить». Из 421 обращения исключение со стектрейсом есть в 58; проверил каждое место из трейсов по текущему коду. Воспроизводимых осталось восемь, они и исправлены.

* **FIX** (#444 и родственные): `Database.prepare()` возвращал `null`, если соединения нет, — и **ни один из 42 вызовов результат не проверяет**. Сервер печатал голый `NullPointerException` из глубины SQL-слоя вместо «база не подключена». Теперь бросается `IllegalStateException` с понятным текстом
* **FIX** (#478): `LWC.depositItems()` возвращал `null`, если блок не контейнер или печь не принимает предмет, а `DropTransferModule` сразу вызывает `remaining.size()` → NPE. Возвращается пустая карта во всех ветках
* **FIX** (#752, #835): `Database.setAutoCommit()` ловил только `SQLException`, поэтому потерянное соединение давало `NullPointerException` из этого метода. Добавлена проверка `connection == null`, а ошибка печатается через `printException`, а не `printStackTrace`
* **FIX** (#825): `UUIDRegistry.getName()` трижды вызывал `OfflinePlayer.getName()` — 1.7.10 может вернуть `null`, и вызовы после проверки расходились с ней. Имя читается один раз
* **FIX** (#573, #556, #563): `findProtection(Location)` падал с NPE на `null` location и на `location.getWorld() == null` — это и были краши «PLAYER_INTERACT». `ProtectionCache.cacheKey(Location)` теперь возвращает `null`, и все четыре места, где он используется, это учитывают
* **FIX** (хопперы, #628 и родственные): в `handleMoveItemEvent` вызывался `Material.getMaterial(protection.getBlockId())` без проверки на `null` — защита может пережить свой блок. `resolveProtectionConfiguration(null, ...)` падал
* **FIX** (#672): `CreeperHeal` вызывался **напрямую** — `LWCEntityListener` импортировал `CreeperConfig` и вызывал `loadWorld(...)` как обычный метод. На сервере без CreeperHeal класс листенера не загружался вообще (`NoClassDefFoundError`), на другой версии плагина падал `NoSuchMethodError` из обработчика взрыва. Вызов переведён на рефлексию, `core/pom.xml` больше не зависит от `CreeperHeal.jar`
* **DOC**: в [docs/issues.md](docs/issues.md) добавлен раздел 6 — сколько из 421 содержат реальный стектрейс (58), сколько из них уже исправлено (19), сколько исправлено здесь (8) и какие невоспроизводимы

### 4.5.13
# 4.5.13
* **FIX** (#449): магнитный сундук подбирал предметы из области, смещённой к `-x/-y/-z`. В `PhysDB.loadProtections` кэш-ветка перебирала координаты с `x < base + radius`, а SQL-запрос и скан кэша — с `x <= base + radius`, поэтому дальняя грань радиуса не просматривалась. Границы выровнены
* **DOC**: в [docs/issues.md](docs/issues.md) раздел 5 заменён на точную раскладку всех 421 обращений — каждая строка ровно по одному обращению, сумма сходится: 19 вне платформы, 6 исправлено ранее, 18 исправлено здесь, 2 в ядро, 5 локалей, 17 закрываются существующей настройкой, 21 производительность, 1 дубль, 6 не наш дефект, 31 запрос функций, 15 устарело, 280 без воспроизводимого дефекта

### 4.5.12
# 4.5.12
Разобраны все 421 открытых обращения апстрима ([Hidendra/LWC/issues](https://github.com/Hidendra/LWC/issues)) — полный разбор в [docs/issues.md](docs/issues.md). Из них 15 оказались реальными дефектами с найденной в коде причиной; они и исправлены в этом выпуске.

* **FIX** (#983): `/lwc -c password` без пароля создавал защиту с **пустым** паролем — открыть её было нельзя ничем. Проверка `args.length < 2` не срабатывала, потому что команда приходит одним аргументом. Теперь печатается подсказка, защита не создаётся
* **FIX** (#983, `/cmodify password`): `protection.save()` вызывался **до** `setPassword()`, поэтому в очередь на запись уходила строка без хеша, и пароль не сохранялся. Порядок исправлен, добавлен отказ от пустого пароля
* **FIX** (#885, #572, #505, #550, #822): лимиты защит не работали. `searchPermissionsForInteger` брал **первый** подходящий узел прав в неопределённом порядке, и при наличии `lwc.limit.block.54.5` рядом с `lwc.limit.*` падал с `NumberFormatException` — проверка лимита обрывалась, защита создавалась без неё. Теперь перебираются все узлы, wildcard и нечисловые значения пропускаются, берётся максимум. Заодно: пустой `type:` больше не приводит к `UnsupportedOperationException`, неизвестный id блока — к `NullPointerException`
* **FIX** (#922, #945, #974): зажать правую кнопку и спамить shift открывало чужой сундук, спам правого клика открывал дверь. Отмена клика не мешала ванильному клиенту в том же тике синхронизировать контейнер. Добавлен перехват `InventoryOpenEvent`: инвентарь защищённого блока не открывается вообще, если нет доступа
* **FIX** (#921): липкий поршень выдёргивал блок из-под запертой двери — блок уезжал, дверь выпадала предметом. Добавлена проверка «на этом блоке стоит что-то защищённое» (два блока вверх) и для вытягивания, и для толкания
* **FIX** (#703): явный запрет прав перебивался запасным узлом. `-lwc.create.donation` не действовал, потому что fallback `lwc.protect` по умолчанию `true`. Теперь явно заданный узел (`isPermissionSet`) имеет приоритет над fallback-ами
* **NEW** (#985, #939): отказ от автозащиты. Новый узел `lwc.noprotect` и переключатель `optional.allowOptOut` в `config/core.yml`: игрок с этим узлом не получает автоматическую защиту на поставленные блоки, но может запирать вручную
* **FIX** (#848): `/lwc admin find` показывал «next page» даже на последней странице — сравнивалось общее число защит с размером страницы. Условие заменено на «последняя показанная строка меньше общего числа»
* **FIX** (#870, #625 и др.): `/lwc admin`, `/lwc setup`, `/lwc admin query`, `/lwc wg purgeregion` без аргументов падали с `ArrayIndexOutOfBoundsException` («Unhandled exception executing command»). Проверка длины добавлена в 18 admin-модулей, а также в `AdminQuery`, `LimitsSetup`, `DatabaseSetupModule`, `SetupSkel` и `WorldGuard`
* **FIX** (#934): `/lwc admin version` мог упасть с `NullPointerException`, если `LWCInfo.FULL_VERSION` ещё не заполнен. Сравнение версий выполняется только когда известны обе
* **NEW**: в `docs/haswellcore-request.md` добавлен пункт 4 — `EntityInteractEvent` в ядре 1.7.10 нигде не создаётся, поэтому `allowEntityInteract: false` не действует и жители открывают двери (#958, #764). Это дефект **ядра**, нужен вызов события в `CraftEventFactory` + `EntityVillager`
* **NEW**: в `docs/issues.md` — разбор всех 421 обращений по группам: 17 «другая версия/платформа», 6 уже исправлено в 4.5.9–4.5.11, 25 без воспроизводимого дефекта, 32 запроса функций, 5 локалей, 15 исправлено здесь, остальные требуют живого сервера

### 4.5.11
# 4.5.11
Проверены все 12 открытых пул-реквестов апстрима ([Hidendra/LWC/pulls](https://github.com/Hidendra/LWC/pulls)) — что из них уже есть у нас, что имеет смысл перенести, а что брать нельзя. Перенесено пять.

* **FIX** (PR #938): `findPlayer` проверял `plrY >= plrY` вместо `plrY >= minY` — условие всегда истинно, поэтому диапазон по высоте не проверялся и поиск игрока в области мог вернуть игрока вне её границ. Опечатка из апстрима, найдена и исправлена
* **FIX** (PR #946): после `/lwc mode persist` → выключения оставалось «заряженное» действие (`/lock`, `/cprivate`). Игрок случайно применял его на следующем ударе по блоку. Теперь при выключении persist очередь действий очищается
* **FIX** (PR #913, часть, которую не переносил автор): `Protection#getBukkitOwner()` искал игрока через `getPlayer(owner)`, то есть по **имени**, хотя владелец хранится как UUID, — метод всегда возвращал `null`. Из-за этого не работали скидки LWC-Economy владельцу (`resolveValue(null, ...)` → `NullPointerException`, отменявший оплату) и проверка «владелец — админ» для модераторов. Теперь UUID разбирается первым, с откатом на имя
* **FIX** (PR #913, защита): `resolveValue` в LWC-Economy больше не падает, если владелец офлайн — возвращает значение по умолчанию
* **FIX** (PR #721): корень данных плагина был жёстко прописан как `plugins/LWC/` в конфигах, локалях, бэкапах, миграциях и пути к базе. Если сервер переименовал папку плагинов (или грузит плагин из подпапки), LWC видел пустой конфиг. Теперь путь берётся из `getDataFolder()` (`ModuleLoader.ROOT_PATH` заполняется при старте), жёсткая строка осталась только запасным значением
* **FIX** (PR #784): в английской локали не было `brewing_stand` и `enchantment_table`, поэтому в чате показывалось `brewing_stand` с подчёркиванием. Добавлены в `en` и `ru`, заодно исправлено `spruce_fence_gate` («Fence gate»)
* **FIX** (PR #679): нормализация имени блока сравнивала `contains("Sign")` с уже приведённой к нижнему регистру строкой — ветка не срабатывала никогда. Приведено к нижнему регистру, как и требует ключ локали

Не перенесено (осознанно): #942 (новое API-событие магнита — расширение API, не баг), #810 (отдельный слушатель хопперов — у нас уже есть `denyHoppers`), #804 (поддержка H2 — третий движок без запроса), #862 (переписывание всего проекта под Spigot 1.8 — у нас 1.7.10), #890 (слизни — `SLIME_BLOCK` появился в 1.8, в API 1.7.10 его нет), #697 (французская локаль — ~370 расхождений ключей, отдельная работа).

### 4.5.10
# 4.5.10
* **FIX**: доведена до конца поддержка UUID — самая заметная незаконченность апстрима. Защиты создавались с UUID владельца, а искались по **имени**: `/climits` всегда показывал 0 из лимита, `/lwc admin find <игрок>` — пустой список, `/lwc admin purge <игрок>`, `/cremoveall` и `lwc history` ничего не находили и при этом рапортовали об успехе. Теперь все запросы ищут по обоим вариантам — UUID и имя, — поэтому работают и старые строки (с именем), и новые (с UUID)
* **FIX**: пагинация `/lwc admin find` имела обратную ошибку — она разыменовывала `UUIDRegistry.getUUID(...)` **до** проверки на null и на офлайн-игроке падала с `NullPointerException`
* **FIX**: `UUIDRegistry.isValidUUID` падал с `NullPointerException` на null и не понимал UUID без дефисов; теперь принимает оба вида, приводит к каноническому и не падает на пустых значениях
* **NEW**: миграция схемы БД версии 6 — существующие имена в `protections.owner` и `history.player` переписываются в UUID (идемпотентно, неразрешимые имена остаются как были и продолжают работать через поиск по имени). Это закрывает дыру, из-за которой после смены ника защита доставалась тому, кто занял освободившееся имя
* **NEW**: новая история пишется в том же формате, что и защиты (UUID), — `/lwc history` и `/lwc admin purge` теперь согласованы
* **NEW**: добавлены unit-тесты `UUIDRegistryTest` и `VersionTest` на разбор UUID, ключи хранения и сравнение версий

### 4.5.9
# 4.5.9
* **FIX**: `NoSuchMethodError: org.mcstats.Metrics.start()V` при включении плагина. Причина — не «битый» jar, а коллизия классов: `org.mcstats.Metrics` входил в jar под тем же именем, что и у библиотеки метрик других плагинов, а сервер (Cauldron/Crucible) отдаёт классы из общего реестра всем плагинам. Если другой плагин регистрировал свой `Metrics` первым, LWC получал чужой класс и падал. Библиотека метрик удалена из jar полностью — вместе с `optional.optOut` в конфиге: mcstats.org не работает с 2016 года, собирать было нечего
* **FIX**: проверка обновлений больше не пишет `LWC is up to date (vX)` при каждом запуске — строка появляется только когда действительно есть новая версия, а при отсутствии интернета проверка молчит. Статус по-прежнему можно посмотреть командой `/lwc admin version`
* **FIX**: SQLite теперь явно работает как локальный файл: каталог `plugins/LWC/` создаётся до подключения (раньше на чистом сервере подключение к файлу могло упасть, если папки ещё не было), путь в логе абсолютный — `Connecting to SQLite (local file: ...)`
* **NEW**: сбой при включении больше не маскируется: вместо серверного `Error occurred while enabling LWC (Is it up to date?)` плагин пишет причину с префиксом `[LWC]`, объясняет, что это конфликт классов, и штатно отключается
* **NEW**: в CI добавлен запрет класть в jar классы `org/mcstats/*` — та же ошибка не вернётся; добавлен unit-тест на сравнение версий, от которого зависит решение «есть обновление или нет»

### 4.5.8
# 4.5.8
* **NEW**: добавлен `tools/check-integrations.py` — проверяет, грузятся ли на ядре главные классы всех плагинов из `core/lib/plugins`; найденные провалы разбираются по причинам, а не «на глаз»
* **NEW**: оформлено задание агенту ядра — `docs/haswellcore-request.md` (симптом → причина → правка → команда проверки), с явным разделением «править в ядре» и «править в LWC»
* **FIX**: из прошлой ревизии задания убран ошибочный пункт про `JavaPlugin.getLogger()`: `final` добавлен в апстрим Bukkit коммитом `5bc7c5ad` (13.11.2012), а набор `final`-методов в ядре строка в строку совпадает с `1.7.9-R0.2`. Падение Towny 0.74 — ограничение самого плагина (2011 год, переопределяет `getLogger()` своим полем), а не дефект ядра
* **FIX**: удалён мёртвый дубликат модуля Towny (`com.griefcraft.modules.towny.TownyModule`) — на него не было ни одной ссылки ни в исходниках, ни в байткоде; живой модуль `com.griefcraft.modules.pluginsupport.Towny` не тронут

### 4.5.7
# 4.5.7
* **NEW**: совместимость с HaswellCore (1.7.10) проверена не «на глаз», а компиляцией: весь LWC собирается против API ядра (`tools/verify-haswellcore.sh`), плюс байткод-проверка всех 911 ссылок на `org.bukkit.*` (`tools/check-api-compat.py`)
* **FIX**: исправлено сообщение `Dropping old indexes`, которое печаталось при каждом запуске даже на актуальной базе — миграции применялись повторно из-за нулевой версии схемы; теперь о добавлении схемы сообщается один раз и с итоговой версией
* **FIX**: миграция `trapped_chest` больше не перезаписывает конфигурацию администратора: проверка выполнялась по полному пути, тогда как `getKeys()` возвращает относительные ключи, поэтому секция добавлялась заново при каждом обновлении базы
* **FIX**: убран вызов `Material#getId()` в миграции hopper (в API 1.7.10 такого метода нет — использовался id-литерал 154)
* **FIX**: `CREATE INDEX` для MySQL/MariaDB больше не выводится как ошибка при повторном запуске, а в лог добавлена запись о версии схемы БД

### 4.5.6
# 4.5.6
* **NEW**: описания изменений теперь на русском — changelog и таблица «Внесённые изменения» в релизах ведутся на русском языке
* **FIX**: совместимость с ядром **HaswellCore** (1.7.10, форк Crucible/Thermos) — убран 1.8-специфичный фикс ориентации сундука, который на 1.7.10 писал в data-байт недопустимое значение (`LWC#getApiVersion()` теперь отсекает такие правки)
* **FIX**: драйвер MySQL ищется сначала как `com.mysql.cj.jdbc.Driver` (убирает предупреждение `Loading class 'com.mysql.jdbc.Driver' ... deprecated` в логе сервера), с откатом на старый класс и реестр `DriverManager`
* **FIX**: в release-workflow добавлена проверка, что байткод артефакта не новее Java 8 (major ≤ 52) и в jar нет классов Bukkit 1.8+, иначе релиз падает

### 4.5.5
# 4.5.5
* **NEW**: релизы больше не удаляются — полная история версий остаётся на странице релизов, новая версия просто добавляется сверху
* **FIX**: в русской локали не хватало 24 строк (двери, калитки, сундук-ловушка и эндер-сундук, `/climits`, `/cstatus`, сообщения режима nospam и истечения срока защиты) — теперь переведены
* **FIX**: в английской локали отсутствовали `protection.admin.view.noexist`, `.noinventory`, `.viewing`, `protection.create.status.notsign` и `help.flags.redstone.allow|deny`, из-за чего `/lwc admin view` ничего не выводил англоязычным игрокам — добавлены
* **FIX**: из русской локали удалён ключ-опечатка `climited-basic`, а `help.flags` больше не пишет, что редстоун *может* открывать двери, когда флаг это разрешает
* **NEW**: `tools/check-locales.py` сравнивает любую локаль с `lwc_en.properties` и сообщает об отсутствующих и лишних ключах, дубликатах, пустых значениях, сломанных `%плейсхолдерах%`, неверном UTF-8 и непереведённых строках

### 4.5.4
# 4.5.4
* **NEW**: драйверы SQLite и MySQL/MariaDB вшиты в jar-файл плагина — LWC больше ничего не скачивает при запуске и работает на серверах без доступа к интернету
* **NEW**: проверка обновлений (`core.updateNotifier`) теперь смотрит на собственные релизы LWC на GitHub и пишет в консоль сообщение, если вышла новая версия; без интернета молча пропускается
* **NEW**: MariaDB полностью поддерживается — принимается `database.adapter: mariadb` (`mysql` продолжает работать), соединение открывается в UTF-8 и без SSL
* **FIX**: убран спам в консоли «The updater ran into a minor issue: update.griefcraft.com» — вместе с умершим файлохостингом
* **FIX**: `/lwc admin version` больше не падает, когда проверка обновлений не может достучаться до GitHub
* **FIX**: в манифест jar-файла теперь пишется версия сборки, поэтому сравнение версий точное

### 4.5.2
# 4.5.2
* **FIX**: проект снова собирается — мёртвые Maven-репозитории (`md-5`, `mcstats`, `kitteh`) заменены рабочими, удалены нерабочие зависимости `bPermissions`/MCStats, файлы локалей исключены из фильтрации ресурсов
* **NEW**: релизы собираются и публикуются автоматически при каждом изменении плагина (workflow `Release`) единым артефактом `LWC-v<версия>.jar`
* **NEW**: описание релиза генерируется из этого changelog в виде таблицы «Внесённые изменения»
* **FIX**: `StringUtil.capitalizeFirstLetter` выбрасывал `ArrayIndexOutOfBoundsException` на строках, заканчивающихся пробелом (проявлялось на именах флагов и типов)
* **FIX**: `lwc_hu.properties` был не в UTF-8, из-за чего падала сборка

### 4.5.1
# 4.5.1
* **NEW**: плагин собирается только как **релизная** версия (`-SNAPSHOT` отвергается сборкой)
* **NEW**: версия хранится в файле `VERSION` и дублируется во все pom-файлы
* **NEW**: каждое изменение плагина поднимает патч-версию (`tools/version.sh bump`, git-хук `pre-commit` из `tools/install-git-hooks.sh`); например, `4.5.0` → `4.5.1`

### 4.3.1
# 4.3.1
* Compatibility with Bukkit 1.4.4+. This retains compatibility with Bukkit 1.2.5+
* **NEW**: Add config option for allowing / disallowing cross world drop transferring (disabled by default)
* **NEW**: Thanks to AlphA, add config support for blacklisting blocks that can be placed beside chests. As well, allow blacklisting specific players (e.g '[BuildCraft]') to block them from destroying protections
* **OPT**: Highly optimize magnet chests to be significantly more efficient. This fixes a lot of issues with lots of wasted queries being done with magnet chests
* **FIX**: IC2 wrenches could break LWC protected machines (MCPC)
* **FIX**: `/lwc admin reload` should reload cached configuration values
* **FIX**: `/lwc limits <player>` did not give helpful output when used in the console
* **FIX**: Send output of `/lwc limits <player>` to the right player
* **FIX**: Hide an underlying issue in the database core where shared prepared statements could cause deadlocks
* **FIX**: For the `StructureGrowEvent` event save CPU by not checking blocks that are not protectable
* **FIX**: Fix a potential (rare) dupe when using magnet chests
* **FIX**: For magnet chests, only pickup items that have lived for longer than their set pick up delay. Fixes instantly picking up items and also improves compatibility with plugins that want items to NOT be picked up.
* **FIX**: For magnet chests, do not place items into the output slots of Furnace slots. This fixes exploits related to EXP. This is mostly in part to a patch by Brianum (Thanks!)
* **FIX**: Misc bug fixes in other locations
* **FIX**: Run `/lwc admin cleanup` in a separate thread. While it will still slow the server down a lot, it will not freeze it and kick everyone off
* **FIX**: When Vault is being used, fallback to SuperPerms if Vault does not return any groups for a player (which is often a bug)
* **FIX**: Fix the `AUTOCLOSE` flag

### 4.3.0
# LWC 4.3.0
* Stronger Tekkit/MCPC support - don't allow pipes to be placed adjacent to chests you cannot access. This prevents players from siphoning items out of your chest as long as it doesn't already have a pipe attached to it.
* Better compatibility with 1.3.1
* `/lwc debug` will now show which groups LWC sees you as having
* Normalize startup output to look the same
* Automatic updating will now default to OFF
* **NEW**/worldguard: Tighter integration with WorldGuard thanks to **@bencvt**
 * Adds the following types to `/cmodify` : `region:some_region` (or `r:some_region`) , `region:some_region:world` (or `r:some_region:world`) , and `region:#this`
 * `r:some_region` will allow any member of `some_region` to open and access the protection
 * `r:some_region:world` will allow any member of `some_region` (which is located in the world `world`) to open and access the protection
 * `r:#this` simply delegates access to WorldGuard. If the protection is inside a region, **and** the player can **BUILD** where the chest is located at, they can open and access the protection
* **NEW**/limits: Allow support for item IDs in limit v2 definitions
* **NEW**/mobarena: Add Mob Arena. Don't allow Drop Transfer to be used inside Mob Arenas
* **BUG**/core: Don't change the "last accessed time" on protections if you are an LWC Admin and are not the owner of the protection
* **BUG**/core: Don't allow villagers to open protected doors. Can be changed in core.yml
* **BUG**/core: Don't download config files if one is needed, copy it from the jar file instead
* **BUG**/core: Don't allow tree growth (i.e from saplings) to destroy protected blocks
* **BUG**/doors: Play the 'door toggle' sound effect when LWC opens or closes a door
* **BUG**/magnet: Don't pickup items with an amount equal to or less than 0
* **BUG**/modloader: Fix an issue with ModLoader items where some have a null material
* **BUG**/mcpc: Fix MCPC detection when using CB++ instead of CB

### 4.2.1
# LWC 4.2.1
* Bug fix for vault

### 4.2.0
# LWC 4.2.0
* **Significant** performance increases, in some cases upwards of 90%. In most cases, ProtectionInteract was >100k nanoseconds. It is now 20k-ish. The Redstone event, which accounted for 50% of the cpu time, at 20k nanoseconds/event, is now around 2k-3k nanoseconds per event.
* Vault Economy & Permissions support
* Added fence gates to the default configuration
* Less quiet exceptions when the updater fails for any reason
* CreeperHeal support - do not remove protections if creeper heal is activated & enabled :)
* Rewrote double door logic to be more reliable. It also does not reopen doors that are already closed.
* Work around a difficult to reproduce exploit that appears to be caused by a Bukkit bug, exact cause unknown (not on LWC's end, but it prevents it now)
* A block's protection history can be cycled through if you use the command `/lwc info history`

### 4.1.1
# LWC 4.1.1
* Minor bug fix for metrics

### 4.1.0
# LWC 4.1.0
* **R6 and Minecraft 1.2 support**
* **The following has been *COMPLETELY* REMOVED:**
 * `/lwc schedule`;
 * `/lwc menu`;
 * `/lwc dev`;
 * `/lwc admin config`;
 * List support;
 * EasyNotify;
 * Job support (requirement for schedules);
 * Kick traps;
 * Ban traps;
 * Deprecated `ProtectionTypes` class (use the Protection.Type enum instead!)
* Full LWC backups can be created using `/lwc admin backup create` -- this creates a full backup for the database and also every block along with it including any contents.
 * Backups can be restored using `/lwc admin backup restore NAME` where NAME is the backup's file name without the extension (`.lwc` or `.lwc.gz`). The backups are stored in `plugins/LWC/backups/`
 * At this time, the double chest side of double chests are not stored.
* Any /lwc admin protectregion NAME to protect all protectable LWC blocks in a WorldGuard region to 'LWCWorldGuard', the owner can be changed via /lwc admin updateprotections set owner = 'NewOwner' where owner ='LWCWorldGuard' (sorry for being so long spunk!)
* **Fix:** /cunlock could be used even after the correct password was used.

### LWC 4.0.9
* /lwc admin rebuild: a command to rebuild a wiped database, barring some missing data such as ACLs which is less important and unrecoverable without backups. See http://forums.bukkit.org/threads/60178/

### LWC 4.0.8
* Fix an exploit that allows some very dangerous commands to be executed on the server

### LWC 4.0.7
* Maintenance release to fix an index. Most servers will not notice any difference.

### LWC 4.0.6
* bPermissions group support
* Allow the group prefix for matching groups via Permissions be changed in core.yml (and also change the default to group. instead of lwc.group.)
* Don't allow freshly placed pressure plates to open a door that has the redstone flag
* `/lwc admin purge` would interfere with LWC-Econ discount type IN_USE and not allow people to get discounted.

### LWC 4.0.5
* Fix gravity-matched blocks such as wooden sign, rails, lever, etc
* Prevent players from using /lwc fix on protections they cannot administrate

### LWC 4.0.4
* Incompatible classes when a method's return type was changed, so 4.0.4 is a complete rebuild of 4.0.3, fixing some bugs
* No source file changes except for plugin.yml

### LWC 4.0.3
* **New:** When removing one side of a protected double chest, it won't REMOVE the protection now.
* **New:** Support custom protections via the data value ( 'id:data' , e.g '181:8' )
 * This means Industrial Craft, etc blocks that use the data value for the block are now supported individually.
* Found another area where queries were being wasted when clicking on certain blocks
* Fixes an exploit detailed by `spunkiie` which allows you to arbitrarily take over certain protections
* Fix `plugins/LWC/locale/lwc.properties` - it was not being loaded properly
* Fix removal of double step protections when a step is placed and protected
* Fix automatic upgrade from sqlite->mysql
* Only perform rights migration from LWC3 -> LWC4 once even if the old rights table fails to drop
* Located and restored `/lwc admin purgeregion` - it went AWOL but has came back.
* Fail with a more descriptive failure when LWC cannot connect to the database at startup
* Fix an NPE in limitsv2 that is normally only found when using /climits
* soft defend iConomy to fix a bug when using the serverBankAccount feature of LWC-Economy
* Also soft depend Permissions & PermissionsBukkit again
 * **NOTE:** If you use LWC-Economy and/or LWC-Spout, you may need to upgrade them as well.
* Group limits in limitsv2.yml are no longer case sensitive
* Fix the SQLite libraries being placed in the wrong location - should be `plugins/LWC/lib` not `plugins/LWC/lib/lib` :)
* Fix worldguard.allowProtectionsOutsideRegions: it was working in reverse (true meant it was blocked, false meant it was allowed)

### LWC 4.0.2
* Optimized out 1 to 2 unneeded queries that were used when touching a protected or unprotected door (for either they were two different things)
* Fix a bug where converted rights from LWC 3 were 'not able to access protections'
* Fix an exploit where a chest protection could be overridden by another protection in two very specific cases
* Minor additions to `/lwc credits` -- upgrade MonsterTKE and add imaxorz

### LWC 4.0.1
* Fix the german locale's file encoding (latin-1 -> utf-8)
* Fix a Spout bug (both in its RB and dev builds) that allow a sticky piston to destroy chests by pulling a wooden door over it
* Fix a bug in converting rights from LWC3 -> 4 format when the table is a bit tainted

### LWC 4.0.0
#### Licensing
* LWC 4 is now licensed under the **2-clause BSD license**

#### Translations
* **New translation! Hungarian, courtesy of dretax**
* Most languages have been fully updated to the latest changes.

#### Functionality
* The following commands have been added: (see the wiki for more in depth info)
 * `/lwc history`
 * `/lwc details`
 * `/lwc schedule`
 * `/lwc setup`
 * `/lwc fix`
 * New sub commands for `/lwc admin`
* Towny integration. You can now allow members of a specific Town access your Private protection, simply: `/cmodify t:TownName` or when creating it: `/cprivate t:TownName`
* The WorldGuard feature has been rewritten to be easier to use and now includes a blacklist feature, so you can blacklist specific regions from having protections.
* Add a new flag: `AUTOCLOSE` which makes a door automatically close after the configured amount of time in `plugins/LWC/doors.yml`. Usage: `/cautoclose on|off`
* Allow Fence Gates to be automatically closed by the autoclose flag & `doors.yml`
* Pressure plates will now be protected if they are placed in front of a door. Only players who have access to the protection can use the pressure plate.
 * If you use `/credstone on` on the door, no redstone except the attached pressure plate will work on the door, meaning now only those who have access to the protection can open it.
* A protection's type can now be changed via `/cmodify type` e.g: `/cmodify private` will make a chest private. You can change a password (or change it TO password) via: `/cmodify password ThePassword`
* Limits V2. New limits system that is a lot easier to manage and use -- see `plugins/LWC/limitsv2.yml` Example commands:
 * **`/climits` now fully functions as it should! Give the new updated version a shot!**
 * `/lwc setup limits Hidendra 0` -- give hidendra 0 default protections
 * `/lwc setup limits Hidendra default unlimited chest 5` -- give hidendra 5 chests and unlimited everything else
 * `/lwc setup limits g:default 5` -- give the default group 5 protections
 * `/lwc setup limits default 0` -- set the default amount of protections to 0
 * `/lwc setup limits hidendra 54 10 96 1` -- example of using block ids instead of names (10 chests, 1 trap door)
* add `quiet` under protections that can be set to a block that hides creation messages and notices

#### Cosmetics
* `/lwc admin report` has been beautified
* `/cinfo` has been given a new look and is now more helpful. It will give you a shortlist of players who can access a private protection if you have appropriate access to it.

#### Database
* Changes to the database format that make it not possible to downgrade from LWC4 to LWC3. However, LWC will still upgrade from 3 to 4 ok.
* All existing LWC 3 indexes have been wiped and LWC is now better indexed
* Startup time has been dramatically reduced (to nil) for those with a huge protection set
* More optimal caching techniques to ensure duplicate cache entries aren't present or created

#### Internal
* The "bug 656 workaround" has been replaced with an automatic feature that does not need to be enabled, but is used when required
* `/lwc admin reload` will now also reload the loaded locale file (including the one in `plugins/LWC/locale/`)
* New & better updater. You can now subscribe to updates to the STABLE branch or BLEEDING_EDGE, which is the latest Jenkins builds.
* Locale messages defined as `null` will now not send the message to the player
* **FIX:** Protected blocks could be pulled with a sticky piston
* **FIX:** Doors could be destroyed by using a piston to push a dirt block towards it.
* **FIX:** Limits will now use the highest group limit instead of the first one found.
* **FIX:** The magnet module would sometimes not work as expected when used across multiple worlds.
* Metrics API for measuring plugin usage across the world using non-identifiable data.
 * Developed by myself, all implementation specific details and backends are open source.
 * View the data online: http://metrics.griefcraft.com/plugin/LWC
 * Backend source: https://github.com/Hidendra/metrics.griefcraft.com
* `loadProtection(int id)` now utilizes the protection cache

### 4.0.0-alpha7
* Added `worldguard.allowProtectionsOutsideRegions` to the WorldGuard portion of LWC to decide if you want to allow protections outside of WorldGuard regions.
* Added `optional.onlyProtectWhenOwnerIsOffline` and `optional.onlyProtectWhenOwnerIsOnline` config options to core.yml. They allow protections to only be "active" (protecting items) when the owner of the protection is offline or online respectively.
* API: Added `removeProtectionsByPlayer` to PhysDB
* Added the commands: `/lwc admin updateprotections` `/lwc admin deleteprotections` `/lwc admin selectprotections` Delete/Select take a where argument and must be specified; e.g `/lwc admin deleteprotections world='World1'` and Update takes a Where and/or Set statement: `/lwc admin updateprotections set world='World2' where world='World1'`
* On the fly database conversion using `/lwc setup database NewType` and does not require plugin reloads or server restarts. E.g if you're on MySQL and want to go back to SQLite: `/lwc setup database sqlite`
* **FIX:** `/lwc admin report` would throw an exception
* **FIX:** Internal database version was not updating
* Startup time has been dramatically increased for those with a very large amount of protections.
* The bug 656 workaround has been replaced with a feature that is automatically used when chunk bug are detected.
* It is now **no longer possible (!!)** to easily downgrade to 3.5x without losing some data.

### 4.0.0-alpha6
* LWC is now licensed under the **2-clause BSD license**. All code prior to this point is still GPL, however.

### 4.0.0-alpha5
* Add `/lwc details <HistoryId>` which allows you to view specific information on a history item.
* Add `/lwc history` - used to view history items for a specific player or all latest ones. To be used hand in hand with `/lwc details` which views specific information on any given history item. The arguments for `/lwc history` are dynamic and as such, all of the following uses are valid: `/lwc history` `/lwc history *` `/lwc history 2` (page 2) `/lwc history 2 *` `/lwc history * 2` `/lwc history Hidendra` `/lwc history Hidendra`  ... and so on!
* The way chests were facing were broken when upgrading from a pre-1.8 map to 1.8. The first time you click a protected chest you can access, it will reorient itself. Alternatively, you can use `/lwc fix` after this to manually orient a chest.
* **FIX:** Limits will now use the highest group limit instead of the first one found.
* **FIX:** The magnet module would sometimes not work as expected when used across multiple worlds.
* Added `t:TownName` and `town:TownName` to `/cmodify` and `/cprivate` for Towny integration. Allows residents of the town named to access that protection.
* Locale messages defined as `null` will now not send the message to the player
* New `AUTOCLOSE` flag, which allows doors to automatically close themselves after 3 seconds. Both sides of a double door must have this flag or doors may become out of sync.
* New LWC versions or builds can now be reloaded in without having to restart the server

### 4.0.0-alpha4
* `/lwc admin reload` will now also reload the loaded locale file (including the one in `plugins/LWC/locale/`)
* Added the `/lwc admin dump locale` utility - it dumps the current locale file into `plugins/LWC/locale/lwc.properties`
* Flags now support data. No utility to set data yet, however.
* The command `/lwc admin purgeregion <RegionName> [WorldName]` has been added to the WorldGuard module. If you are using it from the console, you must also specify the world that the region is in. If the region is in a different world than the player you use the command from, you must again also provide the world name.
* New updater + downloader. Currently, the default method of updating is via BLEEDING_EDGE. This is a build-by-build update and is currently set to manual by default. You can check your version with `/lwc admin version` and/or update to the latest with `/lwc admin update`. If you want automatic updating, in core.yml set core.updateMethod to: `updateMethod: AUTOMATIC`

### 4.0.0-alpha3
* **FIX:** Protected blocks could be pulled with a sticky piston
* **FIX:** Piston exploit that allowed protections such as Doors to be destroyed via:  PISTON -> BLOCK -> PROTECTED DOOR
* Towny integration. Protections cannot be made outside of Towns, e.g the wild. Set `core.townyBorders` to true
* Double wooden doors will now function properly
* The openAndClose feature of double doors has been fixed
* Out of sync double doors can be fixed with the `/lwc fix` or `/lwc fixdoor` commands
* Fixes a duplication exploit related to the Magnet feature and the Showcase plugin
* The database is no longer used for LWC's in-memory database. It is now stored in-memory objects and even if the database connection is lost, LWC won't be totally unusable.
* Added the Expire job. It allows you to automatically expire protections - equivilent to `/lwc admin expire`. If you want to expire protections every week, that haven't been accessed in at least 2 weeks, do this: `/lwc schedule create test expire` `/lwc schedule arguments test 2 weeks` `/lwc schedule autoRun test 1 week`  Done! If you want the block + inventory contents of the block to also be removed, you can add -remove after arguments, e.g: `/lwc schedule arguments test -remove 2 weeks`
* Added the Cleanup job. Allows you to automatically run `/lwc admin cleanup`
* Job scheduler. It allows you to manually run specific jobs or automatically run them at a given time (they can be provided by outside sources, too.)
* `/lwc schedule create JOBNAME TYPE` - Creates a job, for example: `/lwc schedule create weekly cleanup`
* `/lwc schedule run JOBNAME` - Manually run a job, for example: `/lwc schedule run weekly`
* `/lwc schedule check JOBNAME` - Look up when the job will next run, if it's to be automatically ran. It will tell you how long until the job runs.
* `/lwc schedule autorun JOBNAME TIME` - Schedule a job to automatically run. For example, run the weekly job every week: `/lwc schedule autorun weekly 1 week` - you can combine times, e.g: `/lwc schedule autorun weekly 2 days 12 hours` = every 60 hours
* `/lwc schedule list` - List all of the known jobs. YELLOW represents a job that is not automatically scheduled and must be automatically ran. GREEN represents a job that is automatically scheduled but is not a candidate to be ran yet. RED represents a job that is waiting to be ran.
* `/lwc schedule arguments JOBNAME ARGUMENTS` - for example: `/lwc create JOBNAME expire` , `/lwc schedule arguments JOBNAME -remove 2 weeks` makes the job JOBNAME which removes protections + blocks of protections that have not be accessed in at least 2 weeks.
* `/lwc tasks` can be used instead of `/lwc schedule`

### 4.0.0-alpha2
* `/lwc admin report` has had a makeover and now also shows cache read/writes
* Protection rights have been inlined with the main protections table
* Multi-group support has been added for Permissions 3.0+
* Permissions support has been modified to always depend on Superperms, while LWC's own implementations will only be used for groups. This **breaks Permissions 2/3 support** unless you have SuperpermsBridge!
