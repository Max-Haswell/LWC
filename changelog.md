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
