# Spark108-CoreChat

Мод для Forge 1.7.10 определяет канал на сервере и передаёт его вместе с сообщением. Другие моды читают канал через API. CoreChat сохраняет обычную рассылку Minecraft и не добавляет вкладок, фильтрации или других изменений GUI.

## Установка

Для передачи и чтения каналов положите `Spark108-CoreChat-1.0.0.jar` и `Spark108-Core-1.2.jar` в `mods` сервера и клиента. Для CoreChat требуется Spark108-Core версии 1.2 или выше. Клиент без CoreChat продолжит получать текст стандартным способом. Для разработки аддона используйте варианты с суффиксом `-dev.jar`.

При переходе с предыдущей сборки замените старый JAR на обеих сторонах. Изменились ModID, пакет Java и имя сетевого канала. Дополнительные каналы перенесите в раздел `channels` нового JSON. Старый Forge-конфиг автоматически не импортируется.

## Правила сервера

При запуске сервера менеджер конфигураций Spark108-Core создаёт `config/spark108/corechat/config.json`. Изначально дополнительные каналы и привязки пусты, `autoDetectSender` включён, `logSenders` выключен. Без привязок и диагностики мод не собирает стек вызовов.

| ID | Название | Когда используется |
|---|---|---|
| `system` | Система | По умолчанию, в том числе для неизвестных ID |
| `world` | Мир | По метке или правилу сервера |
| `local` | Локальный | По метке или правилу сервера |

«Все» означает выборку без фильтра. Идентификатор `all` зарезервирован. Префикс, цвет, текст, имя игрока и радиус рассылки никак не определяют канал.

В [примере конфига](examples/config.json) показаны все виды привязок. Имена `TradeMod` и `example.*` условные. Замените их значениями из серверного журнала. Поле `channels` сопоставляет ID дополнительного канала с названием, например `{"trade":"Торговля"}`.

Сервер выбирает первое подходящее правило в порядке приоритета.

| Приоритет | Источник | Пример |
|---|---|---|
| 1 | Явная метка через API, включая `system` | `ChannelMessage.mark(Channel.LOCAL, message)` |
| 2 | `methodBindings` | `example.market.events.NearbySale#announceToAll` |
| 3 | `classBindings` | `example.market.events.NearbySale` |
| 4 | `packageBindings` | `example.market.events` и его подпакеты |
| 5 | `modBindings` | `TradeMod` |
| 6 | Нет совпадений | `system` |

Учитывается регистр. Сравнение идёт по всему стеку создания исходящего `S02PacketChat`. При одинаковом приоритете побеждает ближайший к созданию пакета вызов. Для одного класса среди подходящих пакетов выбирается самый длинный префикс по границе точки. Имена методов берутся из работающей сборки, перегрузки с одним именем попадают под одно правило. Вложенные классы записываются через `$`.

CoreChat определяет ModID по главному классу и списку пакетов активных модов Forge. Для общих пакетов дополнительно сверяет источник класса с JAR мода и кеширует результат. Если владельца нельзя установить однозначно, используйте более точную привязку. Инфраструктурные классы Java, Minecraft, Forge, Netty и CoreChat пропускаются. В `ignoredPackages` добавьте пакеты библиотек-посредников, чтобы правила учитывали вызывающий их мод.

### Настройка без перезапуска

1. Выполните `/cmgr set spark108.corechat.config.logSenders true` и вызовите нужное сообщение.
2. Найдите в серверном логе `mod`, `caller`, `rule` и `channel`. Диагностика не записывает текст сообщений. Для явно помеченных сообщений поиск отправителя пропускается.
3. Измените JSON и выполните `/cmgr reload`. Новые правила применяются к следующим пакетам. Подключённые клиенты с CoreChat получают обновлённый список каналов на серверном тике.
4. Выключите диагностику через `/cmgr set spark108.corechat.config.logSenders false`.

Пример команд администратора

```text
/cmgr list spark108.corechat.config
/cmgr get spark108.corechat.config.modBindings
/cmgr set spark108.corechat.config.modBindings {"TradeMod":"world"}
/cmgr set spark108.corechat.config.autoDetectSender false
```

Команда `set` заменяет поле целиком. Отключение `autoDetectSender` сохраняет явные метки API. Привязка к отсутствующему каналу пропускается с предупреждением. Если синтаксис файла или тип поля неверен, при перезагрузке Spark108-Core сохраняет предыдущие настройки.

Допускается до 64 дополнительных каналов. ID длиной до 32 символов начинается с цифры или строчной латинской буквы. Затем допускаются также точка, дефис и подчёркивание. Название ограничено 64 символами.

## Отправка на сервере

В примерах `player` имеет тип `EntityPlayerMP`. Код выполняется на сервере. Метка описывает сообщение. Правила доступа, проверка прав, радиус и список получателей определяются до отправки обычным кодом сервера.

```java
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import ru.spark108.corechat.Channel;
import ru.spark108.corechat.ChannelCatalog;
import ru.spark108.corechat.ChannelMessage;
```

Один игрок получает обычное уведомление. Без совпадения с правилами канал будет `system`

```java
player.addChatMessage(new ChatComponentText("Награда получена"));
```

Если известен только ник, сначала найдите игрока среди подключённых

```java
EntityPlayerMP target = MinecraftServer.getServer().getConfigurationManager().func_152612_a("Spark108");
if (target != null) {
    target.addChatMessage(new ChatComponentText("Награда получена"));
}
```

Всем игрокам онлайн отправляется сообщение в канале `world`

```java
ServerConfigurationManager players = MinecraftServer.getServer().getConfigurationManager();
players.sendChatMsg(ChannelMessage.mark(Channel.WORLD, new ChatComponentText("Событие началось")));
```

Игроки в радиусе 64 блоков в текущем измерении получают сообщение в канале `local`

```java
IChatComponent nearby = ChannelMessage.mark(Channel.LOCAL, new ChatComponentText("Всем привет!"));
MinecraftServer.getServer().getConfigurationManager().sendToAllNear(
    player.posX, player.posY, player.posZ, 64.0, player.dimension, new S02PacketChat(nearby));
```

Сообщение из дополнительного канала `trade` получает один игрок

```java
Channel trade = ChannelCatalog.server().resolve("trade");
player.addChatMessage(ChannelMessage.mark(trade, new ChatComponentText("Предмет продан")));
```

`resolve(id)` возвращает `Channel.SYSTEM` при неизвестном ID. Для строгой проверки используйте `find(id)`, он вернёт `null`. Весь список доступен через `values()`.

### Интеграция с готовым модом

Для нового корневого компонента используйте `ChannelMessage.mark(channel, message)`. Метод возвращает тот же объект. Если компонент переиспользуется, передайте в существующий вызов рассылки `ChannelMessage.copyFor(channel, message)`. Это создаёт отдельную копию для выбранного канала. Менять метку уже отправленного объекта нельзя.

Если мод создаёт пакеты через очередь, в стеке может остаться только обработчик очереди. Если один метод отправляет несколько типов сообщений с одинаковым стеком, правила их не разделят. В этих случаях пометьте компонент через API там, где известен канал. Автоматический выбор привязан к пакету, поэтому один исходный компонент можно использовать в разных рассылках.

## Чтение на клиенте

Пример обработчика для регистрации в `MinecraftForge.EVENT_BUS`

```java
@SubscribeEvent(priority = EventPriority.HIGHEST)
public void onChat(ClientChatReceivedEvent event) {
    Channel channel = ChannelMessage.channelOf(event.message);
    // channel.id и channel.label доступны без разбора текста.
}
```

Текущий список переданных сервером каналов доступен через `ChannelCatalog.client().values()`. После отключения остаются встроенные каналы. Данные привязаны к экземпляру корневого компонента через слабые ссылки. Если обработчик заменяет компонент новым, метку можно перенести вызовом `ChannelMessage.mark(ChannelMessage.channelOf(old), replacement)`.

## Протокол и совместимость

- При входе и обновлении настроек сервер передаёт справочник дополнительных каналов только клиентам, зарегистрировавшим FML-канал `CoreChat|1`. Серверные правила и стек вызовов остаются на сервере.
- Трансформер изменяет вызовы сериализатора в `S02PacketChat`. У сообщения с меткой появляется дополнительное корневое поле JSON, например `{"text":"Привет","corechat:channel":"world"}`. Стандартный клиент 1.7.10 пропускает неизвестное поле и получает сообщение обычного типа.
- Для `system` используется исходная сериализация. Если метка увеличивает JSON сверх 32767 байт, отправляется исходный JSON без метки.
- Входящие сообщения игроков `C01PacketChatMessage` не изменяются. Выбор канала остаётся за доверенным серверным кодом. Мод не производит дополнительную рассылку.
- Замена компонента, пересборка JSON посредником или собственный сетевой пакет другого мода могут потерять метку. Для таких путей требуется отдельная интеграция. Метка не служит проверкой прав.

## Сборка

JDK 8, Gradle Wrapper 7.6.1, Forge 10.13.4.1614. В PowerShell выполните `.\gradlew.bat clean build`. Зависимость для компиляции находится в `libs/Spark108-Core-1.2-dev.jar` и не включается в итоговый JAR. Результаты сборки находятся в `build/libs`. Тесты проверяют передачу через стандартный и изменённый `S02PacketChat`, сохранение компонентов, приоритеты привязок, пример JSON, обновление конфигурации через Spark108-Core и синхронизацию справочника FML.

Файл `LICENSE` сохранён из исходного шаблона LuxinfineTeam.
