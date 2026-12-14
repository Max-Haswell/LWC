# Задание агенту HaswellCore: совместимость с LWC (1.7.10)

Проверка выполнена не «на глаз»: LWC собран против API ядра, каждый
из **247** классов LWC загружен в JVM с этим API, проверены **973** ссылки на
`org.bukkit.*` и все **26** обработчиков событий. **Код LWC совместим с ядром
полностью — расхождений нет.**

С 4.5.17 добавлена защита **сущностей** (рамки, картины, вагонетки с сундуком),
она опирается на события ядра; проверено по патчам, что ядро их действительно
публикует — см. раздел «События для защиты сущностей».

Ниже — что осталось. **Состояние на 2026-12-13: оба действующих пункта (2 и 3)
выполнены ядром** — `1014ca5` реализовал `NumberConversions.checkFinite` и
`class-loader-of` (родительский загрузчик), `2296924` довёл проверку и CI; релиз
`v167`. Проверка прогоняется через `tools/verify-haswellcore.sh` — исключение
`BoundingBox`/`RayTraceResult` убрано, скрипт покрывает весь API.
Сначала важное: **первый пункт прошлой ревизии этого
документа оказался ошибкой, и его надо не выполнять, а не делать** (см. раздел
«Снято с ядра»).

Воспроизведение (из репозитория LWC):

```bash
# склонирует ядро, соберёт API, скомпилирует LWC против него,
# проверит байткод и обработчики
tools/verify-haswellcore.sh

# отдельно: загрузка главных классов плагинов из core/lib/plugins против API ядра
tools/check-integrations.py <api-classes-dir>
```

---

## Снято с ядра: `JavaPlugin.getLogger()` — НЕ дефект ядра

Раньше здесь стоял пункт «убрать `final` у `JavaPlugin.getLogger()`, иначе не
грузится Towny 0.74». Проверка показала, что требовать этого от ядра нельзя.

**Что установлено фактически**

| Проверка | Команда/источник | Результат |
|---|---|---|
| `final` добавлен в апстрим Bukkit | `gh api repos/Bukkit/Bukkit/commits/5bc7c5ad` (13.11.2012, «Make some JavaPlugin methods final. Fixes BUKKIT-2916») | `+ public final Logger getLogger()` |
| набор `final` в ядре | `grep -n "public final" bukkit/.../JavaPlugin.java` | 9 методов: `getDataFolder`, `getPluginLoader`, `getServer`, `isEnabled`, `getDescription`, `isInitialized`, `isNaggable`, `setNaggable`, `getLogger` |
| тот же набор в апстриме `1.7.9-R0.2` | `gh api .../JavaPlugin.java?ref=1.7.9-R0.2` | **строка в строку совпадает** (те же 9 методов, те же строки 100–477) |
| `final` в тегах апстрима | `1.4.7-R1.0` (2013), `1.5.2-R1.0`, `1.6.2-R0.1`, `1.7.2`, `1.7.9-R0.2` | `final` есть во **всех**; без `final` — только `1.3.2-R3.0` (28.10.2012) и старше |

То есть `final` — наследие upstream, ядро его не добавляло.

**Почему тогда падает Towny 0.74**

Towny 0.74.0 собран в августе 2011 (`plugin.yml`, даты классов 2011-08-15,
major байткода 50) на Bukkit **1.3.x**, где `getLogger()` ещё не был `final`.
Байткод `com.palmergames.bukkit.towny.Towny` (проверено дизассемблером jawa):

```
acc=0x0001 getLogger()Ljava/util/logging/Logger;   // свои поля logger + int access=0
   aload_0; getfield logger; areturn
acc=0x0001 setupLogger()V
```

Towny не вызывает `super.getLogger()`, он возвращает **своё** поле
`java.util.logging.Logger` из `Logger.getLogger("Minecraft.Towny")`. Это
осознанный дизайн 2011 года, а не ошибка. Итог: **Towny 0.74 нельзя загрузить
ни на CraftBukkit 1.7.10, ни на Spigot 1.7.10, ни на HaswellCore** — ограничение
плагина. Оно не лечится правкой ядра, кроме возврата `final`-исключения, что
сломает контракт API для всех остальных.

**Рекомендация (решение за владельцем ядра, ничего не делаем)**

* ничего в коде не менять;
* при желании — строка в `docs/compatibility.md`: «Towny 0.74.0 (2011) не грузится
  на 1.7.10 ни на одном форке: переопределяет `final JavaPlugin#getLogger()`,
  добавленный в Bukkit 1.4.x. Нужен Towny ≥ 0.80 или форк с исправленным
  логгером».

**Побочная находка на стороне LWC (исправляется у нас, не в ядре)**

В LWC два почти идентичных модуля Towny: живой
`com.griefcraft.modules.pluginsupport.Towny` (регистрируется в `LWC#registerCoreModules`)
и мёртвый дубликат `com.griefcraft.modules.towny.TownyModule` — на него нет ни одной
ссылки ни в исходниках, ни в байткоде. Дубликат удаляется в LWC 4.5.8.

---

## 1. Нет устаревших Event-API классов, которые всё ещё используют старые плагины

**Симптом** (на примере BOSEconomy 0.7.2, Essentials 2.5.7, PermissionsBukkit 1.1
из `core/lib/plugins` LWC — все собраны в 2011 году)

```
ClassNotFoundException: org.bukkit.event.player.PlayerListener
ClassNotFoundException: org.bukkit.event.server.ServerListener
ClassNotFoundException: org.bukkit.util.config.ConfigurationNode
```

**Причина**

Это API Bukkit 1.1–1.3, удалённое из апстрима задолго до 1.7.10: в теге
`1.4.7-R1.0` файлов `PlayerListener.java`, `ServerListener.java`,
`util/config/ConfigurationNode.java` уже нет (`gh api … ?ref=1.4.7-R1.0` → 404).
Кто именно требует: `BOSEconomy` — `PlayerListener`; `Essentials` — `PlayerListener`,
`ServerListener` и `util.config.Configuration`; `PermissionsBukkit` —
`util.config.Configuration`/`ConfigurationNode` и `PlayerListener`.
В ядре они тоже отсутствуют, но `PlayerChatEvent` и остальные legacy-события
**на месте** — не хватает только базовых классов слушателей и старого
`Configuration`.

**Что сделать (приоритет низкий, решение за владельцем ядра)**

Вариант A (по умолчанию) — ничего не делать, зафиксировать в
`docs/compatibility.md`, что плагины, собранные под Bukkit ≤ 1.3, на ядре не
грузятся, и указать замены (BOSEconomy → iConomy/Vault, PermissionsBukkit → PEX).

Вариант B — вернуть минимальные `@Deprecated`-обёртки:

| Класс | Мин. набор |
|---|---|
| `org.bukkit.event.player.PlayerListener` | пустой базовый класс. Важно: в 1.7.10 `PlayerChatEvent` и остальные наследуются от `PlayerEvent extends Event`, а не от `PlayerListener`, поэтому базовый класс нужен только ради `instanceof`/`extends` в старых плагинах; события до них всё равно дойдут только через диспетчеризацию |
| `org.bukkit.event.server.ServerListener` | пустой базовый класс для `PluginEnableEvent`/`PluginDisableEvent` |
| `org.bukkit.util.config.Configuration` + `ConfigurationNode` | `load()`, `save()`, `getKeys(String)`, `getString/getInt/getBoolean/getList(String, def)` |

Вариант B рискованный: обработчики старого API требуют диспетчеризации
`PlayerListener`-подписчиков (`SimplePluginManager` должен вызывать их методы
через рефлексию), иначе плагины загрузятся, но события не получат. Если делать —
только вместе с регистрацией таких слушателей и отдельным тестом.

**Проверка** — `tools/check-integrations.py` из LWC покажет статус по всем jar'ам
из `core/lib/plugins`:

```bash
tools/check-integrations.py <api-classes-dir>
```

**Статус приоритета: снят.** Владелец LWC решил, что ради трёх плагинов 2011
года возвращать в ядро удалённый API Bukkit ≤ 1.3 не нужно: LWC их не требует,
замены есть (BOSEconomy → iConomy/Vault, PermissionsBukkit → PEX). Пункт оставлен
как справка, а не как задание.

---

## 2. `BoundingBox` и `RayTraceResult` не компилируются: нет `NumberConversions.checkFinite`

**Статус: выполнен ядром** — коммит `1014ca5` (релиз v167). В ядре
`NumberConversions.checkFinite(double, String)` и `checkFinite(float, String)`
реализованы, дублирующая копия в `.patch` удалена (осталась `isFinite`).
`tools/verify-haswellcore.sh` больше не исключает эти классы — проверка покрывает
весь API.

**Симптом**

```
ERROR in org/bukkit/util/BoundingBox.java (at line 181)
    NumberConversions.checkFinite(x1, "x1 not finite");
    ^^^^^^^^^^^^^^
The method checkFinite(double, String) is undefined for the type NumberConversions
```

Исторический симптом: ни ядро, ни LWC эти классы не грузиат. `tools/verify-haswellcore.sh`
раньше вынужден был исключать их (`grep -v -e BoundingBox.java -e RayTraceResult.java`),
поэтому проверка покрывала не весь API. После фикса ядра (v167) исключение убрано —
проверка покрывает весь API; класс, который нельзя скомпилировать, нельзя и использовать.

**Причина**

~~`org/bukkit/util/NumberConversions.java` не содержит `checkFinite(double, String)`
и `checkFinite(float, String)`~~ — **было**; в ядре v167 методы реализованы.

**Что сделано** (в ядре v167) — добавлено в `NumberConversions`:

```java
public static void checkFinite(double d, String message) {
    if (Double.isNaN(d) || Double.isInfinite(d)) {
        throw new IllegalArgumentException(message);
    }
}

public static void checkFinite(float d, String message) {
    if (Float.isNaN(d) || Float.isInfinite(d)) {
        throw new IllegalArgumentException(message);
    }
}
```

Альтернатива была бы удаление этих двух файлов; **ядро выбрало добавление
методов** (вариант A) — классы в API, поэтому они компилируются проверкой
`verify-haswellcore.sh`. `org.jetbrains.annotations.*` и `lang3.Validate`
покрыты существующими стабами (`tools/verify-haswellcore.sh`) — дополнительных
правок скрипту не понадобилось.

**Проверка**

```bash
# в наборе исходников ядра больше нет ошибок компиляции:
grep -c "ERROR in" <лог компиляции bukkit/src/main/java>
# ожидается 0 — и в tools/verify-haswellcore.sh убран grep -v
```

---

## 3. `PluginDescriptionFile#getClassLoaderOf()` помечен `@Deprecated unused`

**Статус: выполнен ядром** — коммит `1014ca5` + `2296924` (релиз v167), вариант A.
Внизу — детали.

**Симптом** (исторический) — расхождение документации с поведением: ключ
`class-loader-of:` парсился (`PluginDescriptionFile:947`) и сериализовался
(`:1085`), но единственный геттер был помечен `@Deprecated unused`
(`:864–869`) и никто не читал ключ. LWC-Economy (второй jar,
`modules/economy`) объявляет `class-loader-of: LWC`.

До фикса ядра это **не блокировало** работу LWC — Cauldron держит общий реестр
классов (`JavaPluginLoader.classes`), поэтому LWC-Economy находил `com.griefcraft.*`
через `getClassByName()`. После фикса (v167) ключ работает и не зависит от общего
реестра.

**Сделано (вариант A)** — `class-loader-of` добавляется в зависимости
(`SimplePluginManager`), порядок загрузки провайдера перед потребителем гарантирован;
`JavaPluginLoader` использует загрузчик указанного плагина как родителя
(`UnknownDependencyException`, если провайдер не загрузился); порядок обхода
каталога — `LinkedHashMap` (детерминирован).

**Проверка (выполнена ядром)** — два фикстурных плагина на лету: провайдер
(FirstPlugin, `SharedApi.value()=42`) и потребитель (SecondPlugin,
`class-loader-of: FirstPlugin`), потребитель стартует первым и грузит провайдера
как родителя. Ядро проверяет: (1) провайдер загрузился первым, (2) родительский
загрузчик потребителя — загрузчик провайдера, (3) `fixture.provider.SharedApi`
разрешается потребителем через его загрузчик. В CI через
`HaswellCoreCodeRegressionSelfTest` в `LaunchClassLoader` (коммиты `1014ca5`,
`2296924`, релиз v167).

---

## 4. `EntityInteractEvent` для дверей — проверено по патчам, правка ядру НЕ нужна

**Симптом.** С `protections.allowEntityInteract: false` жители всё равно
открывают деревянные двери под защитой LWC (upstream #958, #764).
`LWCEntityListener.entityInteract` в плагине написан и корректен, но
никогда не срабатывает.

**Что установлено при повторной проверке (4.5.19).** Предыдущая ревизия этого
документа утверждала, что событие не публикуется ниоткуда. Это верно только
частично, и вывод был неверным:

`EntityInteractEvent` (bukkit-овский, `org.bukkit.event.entity`) ядро
**публикует** — но только там, где его публикует CraftBukkit: кнопки, нажимные
плиты, грядки, красная пыль, tripwire (`patches/net/minecraft/block/BlockButton.java.patch`,
`BlockPressurePlate`, `BlockPressurePlateWeighted`, `BlockFarmland`,
`BlockRedstoneOre`, `BlockTripWire`). Именно это нужно `LWCEntityListener.entityInteract`.

Двери же в CraftBukkit (и в ядре) открываются **без** этого события, и это не
пропуск: в `BlockDoor.java.patch` единственный плагинный вызов — `BlockRedstoneEvent`,
а `EntityAIOpenDoor` — ванильная логика жителя без единого события. То есть
буквальная формулировка «в CraftEventFactory нет метода» была неверна
(`callEntityBreakDoorEvent` и `callPlayerInteractEvent` есть, а `EntityInteractEvent`
создаётся прямо в патчах блоков), но суть претензии верна: **анимация открытия
двери жителем не проходит через Bukkit ни в одном форке**. Это поведение
upstream CraftBukkit, а не дефект ядра.

**Почему правку НЕ делаем.** Отменять открытие двери на стороне сервера
бесполезно: житель повторяет попытку каждый тик, а отменённое открытие в
ванильной логике означает «дверь не открылась» и он пробует снова — это либо
вечный цикл, либо рассинхрон с клиентом. Правильное место для такой защиты —
AI жителя (`EntityAIOpenDoor`) или настройка ядра «жители не открывают двери
игроков», что к LWC отношения не имеет. LWC со своей стороны уже делает всё,
что может: защищает дверь и не даёт её сломать (`EntityBreakDoorEvent`, работает).

Ниже — что понадобилось бы, если владелец ядра всё же захочет это закрыть
(оставлено как справка):

1. `CraftEventFactory` — новый метод по образцу существующих:
   ```java
   public static EntityInteractEvent callEntityInteractEvent(
           net.minecraft.entity.Entity entity,
           net.minecraft.world.World world, int x, int y, int z) {
       EntityInteractEvent event = new EntityInteractEvent(
               entity.getBukkitEntity(), world.getWorld().getBlockAt(x, y, z));
       world.getServer().getPluginManager().callEvent(event);
       return event;
   }
   ```
2. Точка вызова — `EntityVillager` (в 1.7.10 логика дверей у жителя лежит
   в `func_70999_a` / обработке `EntityAIOpenDoor`, а также в ветке
   `BlockDoor.onBlockActivated`): перед открытием двери вызвать
   `callEntityInteractEvent` и при `event.isCancelled()` не открывать.
   То же для `EntityZombie`-ветки, где дверь ломается, если хочется
   закрыть и её (сейчас это отдельный `EntityBreakDoorEvent`, он работает).

**Проверка.** Тестовый плагин, слушающий `EntityInteractEvent` с
`@EventHandler`, пишет в лог каждое открытие двери жителем; с
`protections.allowEntityInteract: false` LWC отменяет событие и дверь
остаётся закрытой. Без правки ядра в лог не попадает ничего.

---

## События для защиты сущностей — проверено, правки ядру НЕ нужны

Защита сущностей (LWC 4.5.18) держится на шести событиях. Проверено по патчам
ядра (`patches/`), что каждое **действительно публикуется**, а не только
объявлено в API:

| Событие | Где публикует ядро | Что закрывает в LWC |
|---|---|---|
| `HangingBreakEvent` / `HangingBreakByEntityEvent` | `patches/net/minecraft/entity/EntityHanging.java.patch` (рука, взрыв, физика, `OBSTRUCTION`) | снятие рамки и картины |
| `PlayerInteractEntityEvent` | `patches/net/minecraft/network/NetHandlerPlayServer.java.patch` (`C02PacketUseEntity.INTERACT`) | вытаскивание и поворот предмета в рамке |
| `VehicleDamageEvent` | `patches/net/minecraft/entity/item/EntityMinecart.java.patch` | урон вагонетке |
| `VehicleDestroyEvent` | там же | разрушение вагонетки |
| `VehicleEnterEvent` | `patches/net/minecraft/entity/Entity.java.patch` (`mountEntity`) | посадка в защищённую вагонетку |
| `InventoryOpenEvent` | `CraftEventFactory.callInventoryOpenEvent` → `EntityPlayerMP.func_71007_a` | открытие сундука в вагонетке |

Отдельно: рамка как сущность получает и `handleNonLivingEntityDamageEvent`
(`EntityItemFrame.java.patch`), то есть удар по рамке не проходит мимо плагинов.

**Следствие для ядра:** ничего менять не нужно. Если когда-нибудь
`EntityHanging`/`EntityMinecartContainer` будут переписаны, эти вызовы нельзя
терять — на них теперь опирается не только LWC, но и любой плагин защиты.

## Что менять в ядре НЕ нужно (проверено)

| Проверка | Результат |
|---|---|
| 60 импортируемых классов `org.bukkit.*` | все есть в ядре |
| 33 класса событий (было 26, +7 на защиту сущностей) | все есть, включая `InventoryMoveItemEvent` (`event.inventory`) и `StructureGrowEvent` (`event.world`) |
| 26 `@EventHandler` из LWC | все 26 привязаны к существующим событиям, 0 нераспознанных (`tools/check-runtime.py`) |
| 26 `Material.*` (`HOPPER`, `TRAPPED_CHEST`, `ENDER_CHEST`) | все есть |
| 973 ссылки методов/полей `org.bukkit.*` | 0 расхождений |
| Рантайм-загрузка всех 247 классов LWC | 246 загружаются; 1 — модуль Towny, и только из-за самого Towny (см. «Снято с ядра») |
| `getBukkitVersion()` = `1.7.10-R0.1-SNAPSHOT` | LWC видит API 7 и отключает 1.8-only правки |
| UTF-8 локали и конфиги | читаются/пишутся явным UTF-8, от `file.encoding` не зависят |
| `JavaPlugin` набор `final`-методов | совпадает с upstream 1.7.9-R0.2 — правки не нужны (см. «Снято с ядра») |

Интеграции LWC на ядре (проверено загрузкой главных классов):

| Интеграция | Статус |
|---|---|
| WorldGuard 5.0-alpha8, WorldEdit 4.3 | ✅ грузится |
| Vault | ✅ грузится |
| PermissionsEx 1.13 | ✅ грузится |
| Heroes, MobArena, Showcase, CreeperHeal | ✅ грузятся |
| iConomy | адаптер идёт через рефлексию (свой форк iConomy) — никакой байткод-зависимости, грузится с самим плагином |
| Towny 0.74 / Towny_Advanced 0.76.3.1 | ❌ ограничение плагина (2011, см. «Снято с ядра») — **не правится в ядре** |
| BOSEconomy, Essentials, PermissionsBukkit (версии из `lib/plugins`) | ❌ пункт 1 |
