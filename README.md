# RabbitMQ v1.4 · 消息持久化

把 A 和 B 发到同一个持久化队列。两条消息都获得发布 ACK，如果先重启 RabbitMQ 再消费，还能收到哪一条？

| 消息 | 发送时的 deliveryMode | 直接消费 | 重启同一个 RabbitMQ 容器后再消费 |
|---|---|---|---|
| A | PERSISTENT（2） | 收到 A | 收到 A |
| B | NON_PERSISTENT（1） | 收到 B | 收不到 B |

本例使用单节点 RabbitMQ 4 的经典队列（classic）。上表假设两条消息都已入队，重启前没有消费者处理它们，重启时保留原节点的数据。

## 在 IDEA 做实验

在项目目录执行 `docker compose up -d`。使用 JDK 21 运行 `RabbitMqDemoApplication`，在“编辑配置 → 程序实参”中切换参数。先在[管理界面](http://localhost:15673)查看 `demo.queue`，确认没有其他消费者。如果队列已有旧消息，数量会叠加，程序不会清空它们。

1. **先看正常收发**。不填参数运行。A 和 B 都能收到并确认。点停止按钮，避免这个消费者拿走下一轮消息。
2. **只发送**。填入 `--store` 运行一次。两条日志都应显示 `ack=true returned=false`，随后 Java 进程自动退出。管理界面中应有 2 条 Ready、0 条 Unacked。此时不要点击 Get messages。
3. **重启 RabbitMQ**。在项目终端运行 `docker compose restart rabbitmq`，等服务重新就绪。先别启动 Java，刷新管理界面，此时队列仍在，Ready 变为 1。
4. **只消费**。将参数替换为 `--consume` 运行。程序不会发送新消息，只收到 A。消费者发出 ACK 后队列变空，程序继续监听，实验结束时点停止。

验证时可以在第 2、3、4 步分别运行下面的命令查看队列。只看 `demo.queue` 这一行。

```powershell
docker compose exec rabbitmq rabbitmqctl list_queues name type durable messages_ready messages_persistent messages_unacknowledged consumers
```

## 命令行运行

已安装 JDK 21 和 Maven 时，可在项目目录依次执行。不要与 IDEA 中的消费者同时运行。

```powershell
docker compose up -d
mvn -q package
java -jar target/rabbitmq-demo-1.4.jar --store
docker compose restart rabbitmq
docker compose exec rabbitmq rabbitmqctl await_startup
java -jar target/rabbitmq-demo-1.4.jar --consume
```

只重启 Java 应用时，RabbitMQ 仍在运行，A 和 B 都可以被消费。实验要重启同一个 RabbitMQ 容器，并保留原数据卷。删除数据卷或换用空数据目录会丢失实验数据。

## 跟着代码看一条消息

1. [RabbitMqConfig](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 声明持久化直连交换机 `demo.exchange` 和持久化队列 `demo.queue`。二者的绑定键为 `demo.message`。交换机决定路由，队列保存待投递的消息。
2. [RabbitMqDemo.run](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 发送两条消息。监听器设置了 `autoStartup = "false"`，只有显式执行 `listeners.start()` 才会接收消息。`--store` 跳过这一步，`--consume` 跳过发送。
3. `send()` 在消息发出前调用 `setDeliveryMode(mode)`。对于本例中已路由到持久化队列、正在等待消费的 A，RabbitMQ 持久化后才发发布 ACK。B 也能取得发布 ACK，但重启时会被丢弃。现代 RabbitMQ 可能将非持久化消息写入磁盘，判断持久化应看恢复语义。
4. 生产者沿用 [v1.3 的发布确认与退回](https://github.com/cumtlax/rabbitmq/tree/v1.3)。当前配置下要检查 `ack=true` 且 `returned=false`。超时意味着结果未知，示例停止实验，不自动重发。
5. 重启后，消费者从 `getReceivedDeliveryMode()` 读取收到的模式。A 在重启前没有投递过，所以第一次收到时可以是 `redelivered=false`。处理完成后，`basicAck(tag, false)` 告诉 RabbitMQ 这次投递已完成，消息可以从队列移除。

默认启动只发送 A 和 B。消费者仍保留 `retry` 和 `invalid` 两个分支，可以在管理界面向 `demo.exchange` 使用路由键 `demo.message` 手动发布这两段文本，复习重新入队和拒绝。

## 本地实测

使用 JDK 21 和独立的 RabbitMQ 4.4.1 容器。发送后 Java 退出，两条消息都收到发布 ACK 且没有退回。重启后、Java 再次启动前，直接查询 Broker，队列与绑定仍存在。

| 时点 | Ready | 持久化消息数 | Unacked |
|---|---:|---:|---:|
| 只发送后 | 2 | 1 | 0 |
| Broker 重启后 | 1 | 1 | 0 |
| 消费 A 并确认后 | 0 | 0 | 0 |

无重启对照中 A、B 都收到并确认。随后再次重启，队列仍为空。这个实验验证了同一容器正常重启时的恢复行为，未模拟磁盘损坏或节点丢失。

进一步阅读 [RabbitMQ 队列与持久化](https://www.rabbitmq.com/docs/queues#durability) 和 [发布确认与消费确认](https://www.rabbitmq.com/docs/confirms)。
