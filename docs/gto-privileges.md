# Донат-привилегии GTO: конфигурация и локальная проверка

Цель — Forge 1.20.1, LuckPermsForge 5.4.102, FTB Ranks 2001.1.7,
FTB Essentials 2001.2.4. Это артефакты для ревью и тестового сервера.
На сервере, в Downloads и на сайте ничего не применено. Ни LP-команды,
ни FTB-фрагменты сами по себе не устанавливают Java/KubeJS-реализации.

## Политика

| Ранг | Бонус homes | Бонус claims | Бонус force-load | Новые права |
| --- | ---: | ---: | ---: | --- |
| Thorium | 1 | 25 | 0 | `/feed`, `/heal` |
| Uranium | 2 | 25 | 10 | `/repair`, включая `all` |
| Plutonium | 3 | 50 | 25 | KeepInventory, `/charge` |
| Quantum | 4 | 100 | 50 | `/fly`, отсутствие подтверждённых cooldown |
| Fusion | 5 | 150 | 75 | `/god`, `/maxcharge`, цвет чата в кабинете |
| Singularity | 6 | 150 | 75 | `//dset`, `/tpl`, self-toggle `/vanish`, префикс/цвет префикса/цвет имени в кабинете |

Ранги наследуют нижестоящие: `thorium → uranium → plutonium → quantum → fusion → singularity`.
Бонус определяется **одним максимальным рангом**, а не суммой. Например,
Fusion вместе с Plutonium даёт +5 homes и +150/+75 chunks.
Singularity наследует 150/75: дополнительных чисел на скриншоте нет.
Значения GTNH 300/150 сюда не перенесены. Каноническая таблица —
[`policy.json`](../tools/gto-privileges/policy.json).

## LuckPerms и FTB Ranks — два независимых слоя

[`luckperms-setup.txt`](../tools/gto-privileges/luckperms-setup.txt) содержит
готовые отдельные консольные команды, не формат `lp import` и не автозапуск.
Он добавляет родителей через `parent add`, не меняет основную группу,
не использует `parent set`, `setprefix`, OP и wildcard-права.
Существующие посторонние родители не удаляются. Файлы очищают старые донатные
LP-grants команд FTB Essentials/Vanishmod, чтобы доступ выдавался только вместе
с ограничениями FTB Ranks. Прямые права пользователя, default, персонала,
других родителей и wildcard-права нужно сверить отдельно.

Основной файл **не меняет веса**. Отдельный
[`luckperms-weights.review.txt`](../tools/gto-privileges/luckperms-weights.review.txt)
содержит только закомментированный пример, который можно активировать после
проверки текущего `primary-group-calculation`, весов всех эпох/персонала/донатов
и meta stacking rules. Для `parents-by-weight`/`all-parents-by-weight` каждый
донатный вес должен быть строго ниже применимых весов эпохи/персонала.
Пример 1–6 годится только при минимальном таком весе >6; при Stone=0 он опасен.
Даже новый донат с весом по умолчанию 0 может создать опасное равенство;
отсутствие `setweight` не исправляет уже существующие донатные веса.
До выдачи доната проверьте сохранение epoch primary на фактической стратегии.
Если подходящего диапазона нет, требуется отдельное решение по primary policy;
файлы не меняют её, эпохи или персонал автоматически и не предполагают поддержку
отрицательных весов. **Для меток доната веса не нужны**: косметический порт выбирает
максимальную известную контекстную группу по фиксированному порядку и читает её
собственную `cointcoregto.donor_prefix` MetaNode. Основной `getPrefix()` эпохи/персонала
сохраняется независимо от этой метки. Весовой шаблон не входит в установку.
Родителя `default`/ранг эпохи к Thorium добавлять не требуется.

`me.lucko.luckperms.forge.util.BrigadierInjector.buildPermissionNode` из
проверенного вложенного JAR действительно строит **`command.` + literal path**,
в нижнем регистре. Примеры: `command.feed`, `command.repair.all`.
Имена argument-узлов LP пропускает. Положительное разрешение вызывает исходный
predicate с permission level 4, а не безусловно возвращает true.
Это не OP для игрока и не отменяет проверку LP внутри тела KubeJS-команды.
Для `/feed`, `/heal`, `/fly`, `/god`, `/vanish` и `/v` **положительных LP-grants
в установочных файлах нет**: FTB Ranks выдаёт собственные явные true/false.
Иначе при снятии донатного FTB-ранга из-за ошибки моста LP true восстановит
level-4 fallback и может открыть целевые варианты команд. В LP остаются
родители донатных групп и права, которые проверяет тело core/KubeJS-команды.

FTB Ranks тоже оборачивает Brigadier в `command.*`, но включает имена аргументов
(например, `command.feed.player`). `RankCommandPredicate` использует явный
FTB boolean, включая **false**, и только при отсутствии значения вызывает
исходный predicate. Поэтому одного LP true недостаточно при FTB false.
FTB-конфиг запрещает целевые варианты `feed/heal/fly/god <player>` отдельными
argument-нодами; это надо проверить без OP на реальном дереве команд.
LP-нода `command.feed.player` для такого ограничения не подходит.

FTB Essentials `PermissionsHelper` выбирает `FTBRanksIntegration` **раньше**
`LuckPermsIntegration`, если установлены оба мода. Поэтому `lp ... meta set
ftbessentials.home.max ...` и LP integer permissions здесь не настраивают
homes/cooldown. Числа читаются из FTB Ranks через `PermissionValue.asInteger()`.

## FTB-конфиг и назначение

[`ftbranks-donors.manual.snbt`](../tools/gto-privileges/ftbranks-donors.manual.snbt)
— фрагмент для ручного слияния в **текущий** `<world>/serverconfig/ftbranks/ranks.snbt`.
Он не заменяет файл целиком. В FTB Ranks 2001.1.7 не обнаружено встроенного
условия `luckperms`; зарегистрированы `always_active`, `rank_added`,
`rank_applies`, `not`, `or`, `and`, `xor`, `op`, `spawn`, `dimension`,
`playtime`, `stat`, `fake_player`, `creative_mode`. Расширение возможно через
`RankEvent.REGISTER_CONDITIONS`, но наличие такого мостика на сервере не доказано.

Во фрагменте `condition` намеренно отсутствует: `RankImpl.create` устанавливает
`DefaultCondition`, проверяющее ручное `rank.isAdded(player)`.
Не подставляйте вымышленное LP-условие, `always_active` или голое `rank_added`:
последнее предназначено для ссылки на **другой FTB-ранг**, не на группу LP.
Один этот фрагмент не синхронизирует LP. Для этого подготовлен отдельный
[`gto_donor_ftbranks_bridge.js`](../tools/gto-privileges/kubejs/gto_donor_ftbranks_bridge.js).
Мост назначает ровно один `donor_*` по текущему максимальному донату на входе
и каждые **100 серверных тиков** (около 5 секунд при 20 TPS); на выходе снимает
донатные FTB-назначения. Он использует онлайн-адаптер LP с текущими QueryOptions,
сверяет контекстное дерево наследования и дополнительно проверяет `getValue()`,
`hasExpired()` и контексты **каждого ребра**, включая временных предков.
Блокирующих `loadUser().join()`/чтения офлайн-профилей в tick нет.

Обновление чисел делегировано `global.gtoDonorBonusReconcile` из текущего
квестскрипта. Опция патчера `--with-bridge-hook` добавляет этот экспорт только
после проверки четырёх существующих имён/сигнатур функций. Hook вызывает
`applyDonateChunkBonus`, `clearTechnicalHomeFtbRanks`, `applyDonateHomeBonus`
с собственным рангом прогрессии или null и **контекстным, не истёкшим desired**
от моста. Старый `getHighestDonateRankForPlayer`, не проверяющий expiry, для
этого пересчёта не вызывается. Существующая проверка admin homes остаётся внутри
`applyDonateHomeBonus`; технический максимум 28 не снижается.

При входе, повышении, понижении и expiry мост сначала снимает прежние FTB-права,
пересчитывает бонусы, затем выдаёт новый FTB-ранг. Числа пересчитываются только
при входе/изменении доната; успешное состояние кешируется. При отсутствующем,
ошибочном или не подтвердившем завершение hook донатные FTB-права сняты,
новое состояние не кешируется и попытка повторяется через 100 тиков.
При ошибке получения **LP-состояния** снимаются только донатные FTB-права:
числа и кеш сохраняются, поскольку неизвестный статус не равен отсутствию доната
и недоступный LP может помешать корректному чтению эпохи.

Мост управляет только шестью именами `donor_*`; ранги эпох/персонала не трогает.
Сам он не записывает базы homes/chunks: hook использует существующие функции.
**В существующей логике `extra_claim_chunks`/`extra_force_load_chunks` полностью
принадлежат этому скрипту и записываются через `set`.** Независимые купленные или
ручные extras не складываются автоматически. До установки нужно убедиться,
что их нет либо они учитываются текущим скриптом; отдельный учёт покупок не добавлен.
Без `--with-bridge-hook` один патч таблиц не обеспечивает онлайн-пересчёт чисел.

Все донатные FTB powers равны **20**: выше предоставленных эпох 0–17 и ниже
предоставленного персонала 22+. Сверьте это с текущим файлом:
индивидуальное FTB-значение проверяется раньше рангов, а среди активных рангов
первое значение берётся по убыванию power, с fallback к родительскому имени
permission. Более высокий power не означает сложение чисел.
Не копируйте в донаты `ftbessentials.home.max` или `ftbchunks.max_*` с бонусами:
они подменят базовый лимит эпохи.

Для `homes_0`…`homes_28` есть отдельный
[`ftbranks-homes.manual.snbt`](../tools/gto-privileges/ftbranks-homes.manual.snbt):
добавляйте только недостающие определения, сохраняя актуальные более высокие
пределы. Их высокий power касается исключительно `ftbessentials.home.max`.

## Патч текущего квестскрипта

Файл `Downloads/quest_ranks_chunk_homes (6).js` — датированный образец,
не источник для перезаписи актуального server_scripts. Даже совпадающий размер
29.64 KiB не подтверждает совпадение содержимого. Сначала возьмите свежую копию
**актуального** файла и выполняйте команды на ней:

```powershell
node tools/gto-privileges/patch-quest-ranks.cjs --script "C:/review/current-quest-ranks.js" --with-bridge-hook
node tools/gto-privileges/patch-quest-ranks.cjs --script "C:/review/current-quest-ranks.js" --with-bridge-hook --apply
```

Первая команда — dry-run без записей. Вторая вызывается явно после ревью:
точная соседняя `.bak`, запись временного файла в том же каталоге, `fsync`
и атомарный `rename` без предварительного удаления оригинала. Изменение файла
после чтения прекращает применение. Другие редакторы/синхронизаторы на время
применения остановите: окончательное сравнение и rename не являются общей
транзакцией с внешним писателем. Windows sharing violation не обходится удалением.
На Windows новый файл наследует ACL каталога; индивидуальный ACL заранее учитывается.

По умолчанию меняются только инициализаторы `DONATE_RANK_ORDER`,
`DONATE_CHUNK_BONUSES`, `DONATE_HOME_BONUSES`. Предел
`MAX_TECHNICAL_HOME_LIMIT` распознаётся как число или `RANK_ORDER.length + N`
и только повышается при недостаточности: исходные 18+10 **остаются 28**.
UTF-8 BOM, строки вне замен, окончания строк и остальной код сохраняются.
Комментарии за пределами этих инициализаторов сохраняются тоже и могут содержать
старые числа. Нестатический/неизвестный header, дубликаты, другая форма таблиц,
изменённые сигнатуры hook, пользовательский hook, symlink/hardlink и неверный
UTF-8 приводят к отказу. KubeJS при подготовке не исполняется.
`--with-bridge-hook` дополнительно добавляет один маркированный блок в конец;
без этой опции никакие функции не заменяются/не добавляются.

На тестовой копии объедините FTB-фрагменты, включите FTB-команды, установите
подготовленный мод, свежую пропатченную копию квестскрипта, мост и подготовленный
`kubejs/charge_command.js`. Примените основные LP-команды и отдельный Vanish-файл
очистки старых донатных grants. После перезапуска проверьте синхронизацию,
доступ к своим командам и отказ после снятия донатного FTB-ранга.
Никаких живых установок эти
инструменты сами не выполняют. При снятии моста удалите оставшиеся `donor_*`
FTB-назначения и его маркированный hook из тестовой копии; другие ранги сохраните.

## Подтверждённые команды и ограничения

| Возможность | Источник и право | Что важно |
| --- | --- | --- |
| `/feed`, `/heal` | FTB Essentials; FTB `command.feed`, `command.heal` | Без LP true для этих команд; в этой версии нет их timed cooldown |
| `/repair`, `/repair all` | предоставленный `repair.js`; оба проверяют `command.repair` | Cooldown отсутствует; `command.repair.all` дополнительно открывает literal Brigadier |
| `/charge` | подготовленная копия `tools/gto-privileges/kubejs/charge_command.js`; `command.charge` | Исходный Downloads-скрипт не проверял LP, имел 60 сек и OP-only bypass; одного LP true недостаточно для исправления |
| `/maxcharge` | обновлённая копия того же скрипта; `command.maxcharge` | В двух исходных файлах команды не было; требует установки и отдельного теста подготовленной копии |
| Без cooldown | Quantum: `cointcoregto.cooldown.bypass` в обновлённом KubeJS и 7 чисел `ftbessentials.*.cooldown: 0` в FTB Ranks | Это два разных механизма; неизвестные cooldown других скриптов не меняются |
| KeepInventory | `cointcoregto.keepinv` | Существующий модовый permission; проверять на не-OP |
| `/fly`, `/god` | FTB Essentials; FTB `command.fly`, `command.god` | Без LP true; проверить запрет управления другим игроком в FTB-обёртке |
| `/tpl` | существующий CointCoreGTO; `cointcoregto.tpl` | Есть одноимённая команда FTB Essentials; проверять фактический обработчик и LP/FTB verbose |
| `//dset` | отдельный порт; `cointcoregto.command.dset` | Никаких прав WorldEdit; только безопасный обработчик мода, проверки территории и блоков |
| `/vanish`, `/v` | предоставленный Vanishmod 1.20.1–1.1.21; FTB `command.vanish`, `command.v` и `.toggle` | Без LP true; FTB запрещает `.toggle.player`, `.get`, `.queue`, `.trace`. Установка провайдера на сервере отдельно проверяется |

Quantum обнуляет cooldown только `home`, `back`, `rtp`, `tpa`, `spawn`,
`playerspawn`, `warp`, а Fusion/Singularity повторяют эти числа явно.
Warmup — отдельная настройка; здесь он сохранён. Другие команды и их права
эти числовые настройки не открывают. FTB Essentials-команда с `enabled: false`
вообще не регистрируется: permission не создаёт её заново.

Точное имя раздела FTBEssentials 2001.2.4 — **`admin`**, не `cheats`.
[`ftbessentials-enabled.manual.snbt`](../tools/gto-privileges/ftbessentials-enabled.manual.snbt)
показывает только `admin.feed/heal/fly/god.enabled: true` для слияния в текущий
`<world>/serverconfig/ftbessentials.snbt`. Остальной конфиг сохраняется.
`defaultconfigs/ftbessentials-server.snbt` действует для новых миров.
После изменения disabled handler включается при перезапуске тестового сервера.

Vanishmod проверен по предоставленному `Vanishmod-1.20.1-1.1.21 (1).jar`:
собственных LP-нод `.self`/`.others`/`.see` нет, корневой predicate проверяет
настраиваемый vanilla permission level. LP пропускает argument-имя, поэтому
**LP-only self-toggle безопасно не ограничивается**. Отдельный
[`luckperms-vanish.after-ftb.txt`](../tools/gto-privileges/luckperms-vanish.after-ftb.txt)
очищает старые донатные LP-grants обоих alias, а не открывает их. Self-toggle
выдаёт только FTB-ранг `donor_singularity`; целевого игрока ограничивает
FTB `.toggle.player: false` для обоих alias, а `get/queue/trace` запрещены целиком.
При снятии FTB-ранга нет положительного LP-grant, который восстановит доступ.
Проверка предполагает отсутствие иных явных grants/wildcards и non-OP игрока;
существующие права персонала нужно сверить отдельно. Уровень see-vanished не меняется.
Поведение Discord online и существующих явных тегов остаётся отдельной политикой.

Порт `//dset` выбирает позиции на уровне ног игрока: `//dset pos1`,
`//dset pos2`, затем, например, `//dset minecraft:stone_bricks`.
Есть `//dset undo` и `//dset cancel`, также работает одинарный `/dset`.
Нужны загруженные чанки своего FTB-привата и членство в команде; гостевого
доступа недостаточно. Выделение WorldEdit и неприватные личные измерения
не подключены. Разрешены только проверенные декоративные блоки; ресурсные,
инвентарные и активные блоки запрещены и как исходные, и как результат.

## Метки доната и кабинет

`cointcoregto.donor_prefix` — LP **meta**, не основной LP prefix.
Команды содержат шестицветные метки с завершающим пробелом **внутри кавычек**:
`"§a[Thorium] "`, `"§6[Uranium] "`, `"§9[Plutonium] "`,
`"§5[Quantum] "`, `"§d[Fusion] "`, `"§b[Singularity] "`.
Косметический порт выбирает собственную meta максимального контекстного донора
и совмещает её с фактическим `getPrefix()` эпохи/персонала; личный префикс заменяет
донатный слот. Веса и `meta setprefix` для выбора этой метки не используются.

Права кабинета: Fusion `cointcoregto.cosmetic.chat_color`; Singularity
дополнительно `.prefix`, `.prefix_color`, `.name_color`.
Это права отображения, а не OP-fallback. Сохранённые предпочтения проверяются
при каждом отображении; при утрате права эффект скрывается, значение хранится.

Адаптер косметики доступен только консоли/RCON:

```text
cointcosmetic <authenticated-UUID> <prefix|prefix_color|name_color|chat_color> <base64-UTF8|reset>
cointcosmetic get <UUID>
```

`get` возвращает JSON предпочтений и online-статус разрешений; для офлайн-игрока
нельзя трактовать отсутствие онлайн-проверки как подтверждённый entitlement.
Настройки можно хранить офлайн. Доверенный backend кабинета обязан проверять
UUID авторизованного аккаунта и его право, затем передавать base64 UTF-8 или
literal `reset`. Ограничения поля/цветов сверяются с фактическим портом.
Корень `cointshop`, покупки и общий shop/status API этим адаптером не реализуются.

Сайт — отдельная интеграция через `cointcosmetic`. LP-права и метки сами не
создают UI кабинета, backend, RCON-маршрут или синхронизацию между серверами.
Активный сайт этой подготовкой не изменён.

## Проверки перед переносом

На отдельной копии текущего скрипта сначала примените dry-run патчера таблиц,
проверьте diff и сохранение остального кода. Затем на тестовом сервере без OP:

1. Проверьте каждую ступень, комбинацию прямых групп, повышение/понижение и
   истечение временного доната. Сохраните epoch primary group и prefix.
2. Проверьте base homes эпохи + ровно 1–6, верхний technical home rank 28,
   chunks 25/25/50/100/150/150 и force-load 0/10/25/50/75/75.
3. Проверьте `/repair all`, Plutonium `/charge` повторно за 60 сек,
   Quantum без cooldown, Fusion `/maxcharge`; убедитесь в отказе нижним рангам.
4. Проверьте FTB numeric cooldown и прежний warmup отдельно, а также запрет
   `/feed <other>`, `/heal <other>`, `/fly <other>`, `/god <other>`.
5. Проверьте `//dset` в своей/чужой территории, запрещённые блоки, undo,
   снятие доната; `/tpl` с реальным поставщиком команды.
6. Проверьте метку и кабинет при смене доната/expiry, `get` online/offline,
   не-OP вызов адаптера, скрытие сохранённой косметики без права.
7. Проверьте `/vanish`, `/vanish toggle`, `/v`, `/v toggle` для себя и отказы
   на `toggle <other>`, `get`, `queue`, `trace` для обоих alias. Повторите после
   expiry и с рангом персонала; проверьте текущие individual FTB overrides.
8. На тестовой копии снимите `donor_*` FTB-ранг, сохранив LP-донат, и проверьте
   отсутствие доступа к FTB Essentials/Vanishmod. Повторите при недоступном
   hook/LP. Обход через старый прямой или wildcard LP-grant надо устранить.

`lp verbose on` → одна команда тестовым игроком → `lp verbose off` помогает
подтвердить LP-проверки; FTB-only false может не появиться в LP verbose.
`ftbranks refresh_readme` формирует локальное дерево FTB-нод; проверяйте
активные ranks/individual overrides и реальный provider перед изменением прав.
После ручного слияния FTB-файла используется `ftbranks reload` на тестовой
копии. Момент reload KubeJS выбирается по способу установки текущего сервера;
никакого автоматического reload/перезапуска инструменты не выполняют.

## Выполненные локальные проверки

```powershell
node --check tools/gto-privileges/patch-quest-ranks.cjs
node --test tools/gto-privileges/tests/patch-quest-ranks.test.cjs tools/gto-privileges/tests/bridge.test.cjs
node --test tools/gto-privileges/tests/permissions.test.cjs
node tools/gto-privileges/kubejs/charge_command.test.cjs
```

15 регрессионных тестов патчера/моста прошли: точность замен, BOM/CRLF,
идемпотентность, 28→28, guarded hook, отказ неизвестному source, dry-run,
точный backup, конкурирующая запись, ошибка rename, контексты/наследование/expiry,
снятие старого ранга, отказ при сбое hook и отсутствие числовых записей при
ошибке LP. Также прошли 7 VM-тестов `/charge`/`/maxcharge` и 4 проверки политики
команд: оба порядка LP/FTB-обёрток, self/other, очистка старых grants и отзыв FTB-ранга.
Это Node/VM-проверки логики с API-моками, не запуск KubeJS/Forge и не подтверждение
работы на сервере. `gradlew.bat test build --offline` завершился успешно:
25 Java-тестов, готовый `build/libs/CointCoreGTO-1.0.7.jar`. Проверок в игре не было.

Локальный bytecode-аудит: `BrigadierInjector`/`InjectedPermissionRequirement`,
FTB `RankCommandPredicate`, `FTBRanksCommandManager`, `DefaultCondition`,
`FTBRanksAPIImpl.registerConditions`, Essentials `PermissionsHelper`/
`FTBRanksIntegration`/`CheatCommands`/`FTBEConfig`, Vanishmod `VanishCommand`/`VanishUtil`.
Исходники API LP 5.4 и `javap` подтвердили используемые методы контекстов,
`InheritanceNode`, `hasExpired`, FTB `Rank.add/remove/isAdded`.

| Проверенный файл | SHA-256 |
| --- | --- |
| `build/permissions-audit/luckperms-forge.jar` (из LP Forge 5.4.102) | `6cc05b76a15f33874c4c041e3b6dc0eaa1255d340739482f9ccebda3b114496e` |
| `ftb-ranks-forge-2001.1.7.jar` | `ec654cb94b3be8217da91f114667d7b0170c7be2ed533ac7e4faa337d1f5b872` |
| `ftb-essentials-forge-2001.2.4.jar` | `e0022bfe29dc10e373947701dae1bc4ce75ee15fe21f6d89269677fbb9aebf73` |
| `Vanishmod-1.20.1-1.1.21 (1).jar` | `98c2a27875fdbc08ce78e9728faf9c4457256c3b0b7227a5f6e7f5627682e514` |
