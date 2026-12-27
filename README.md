# RabbitMQ v1.6 · 幂等消费

同一个创建订单请求发送两次，消费者收到两条消息，最终只创建一份订单。项目用 Java 集合模拟订单表，无需数据库。

## 运行

先执行 `docker compose up -d`，再用 JDK 21 在 IDEA 运行 `RabbitMqDemoApplication`，无需参数。也可以在项目目录运行以下命令。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.6.jar
```

请只开一个消费者。程序会持续监听，按 Ctrl+C 或点击 IDEA 停止按钮结束。要分步观察，可以先用 `--store` 只发送，等程序退出后用 `--consume` 只消费。

## 观察订单数

打开 [RabbitMqDemo.java](src/main/java/com/example/rabbitmq/RabbitMqDemo.java)。先看 run() 发送的前三条消息，再在 consume() 的 `orders.add(messageId)` 处打断点。

| 发送顺序 | messageId | 消息体 | add 返回值 | 当前订单数 |
|---|---|---|---|---|
| 1 | order-1001 | ok | true | 1 |
| 2 | order-1001 | ok | false | 1 |
| 3 | order-1002 | ok | true | 2 |

这里的业务操作就是把订单 ID 插入集合。同一个 ID 只能插入一次。两次发送都有各自的发布确认，消费者也要用各自的 deliveryTag 回复 ACK。第二次收到 order-1001 时，仍可能看到 redelivered=false，因为生产者独立发布了两次。

- messageId 由生产者设置。同一次创建订单操作重发时要沿用原 ID。若同一订单还有支付、取消等不同事件，应为不同事件分配独立 ID。
- deliveryTag 只标识当前通道上的一次投递，用于 ACK。
- redelivered 标记 RabbitMQ 的重新投递，无法识别所有业务重复。

另外两条沿用 v1.5 的失败实验。retry 在写入前失败，重新入队一次后被拒绝。invalid 直接被拒绝。缺少业务 ID 的消息也会被拒绝。这些失败都不会创建订单。

从空队列开始运行一次，在[管理界面](http://localhost:15673)可以看到主队列 demo.v16.queue 已清空，死信队列 demo.v16.dead.queue 新增两条。重复运行会累积死信。

## 实验边界

集合仅在当前 Java 进程中有效，重启后会清空，多实例之间也不共享。RabbitMQ 的消息持久化不会保存 Java 集合。实际项目可以让数据库用唯一约束防止重复创建订单。如果另外维护消费记录，应将记录和业务写入放在同一事务中，提交后再 ACK。

动手试一试，把第二次发送的 order-1001 改为 order-1003，重新运行。三条消息的正文仍然都是 ok，但订单数会变成 3。
