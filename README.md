# RabbitMQ v1.3 · 生产者发布确认与消息退回

为什么一条没有进入任何队列的消息，生产者仍能收到 `ack=true`？运行这个示例，对比 `ok` 和 `unroutable` 的日志。

## 运行

在项目目录执行 `docker compose up -d`。等 RabbitMQ 启动后，用 JDK 21 在 IDEA 运行 `RabbitMqDemoApplication`，不需要参数。也可以使用 Maven 打包运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.3.jar
```

程序每次启动发送 4 条消息，随后保持监听。结束实验时点 IDEA 停止按钮或按 Ctrl+C。启动时保留队列里的旧消息，观察时请只运行一个实例。

## 跟着一条消息读代码

1. [RabbitMqConfig](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 将队列 `demo.queue` 绑定到直连交换机 `demo.exchange`，绑定键为 `demo.message`。
2. [application.yml](src/main/resources/application.yml) 开启逐条关联发布确认（`publisher-confirm-type: correlated`）、接收退回（`publisher-returns: true`）和要求退回无法路由的消息（`template.mandatory: true`）。
3. [RabbitMqDemo](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 的 `run()` 先注册退回回调，再调用 `send()`。每次发送使用独立的 `CorrelationData`，让 Spring 把发布结果和退回信息关联到同一次发送。
4. `send()` 最多等待 5 秒获取发布确认，再检查 `data.getReturned()`。如果消息无法路由，RabbitMQ 先发退回再发确认，Spring 会在确认完成前把退回信息写入该对象。回调负责打印原消息和原因，判断结果无需等待日志。
5. 只有送入队列的消息才可能触发 `consume()`。消费者的手动 ACK、NACK、REJECT 都回复给 RabbitMQ。生产者不会从发布确认中获知消费结果，两个线程的日志也可能交错。

## 如何读懂日志

下表对应默认设置、空队列和本项目的绑定规则。

| 消息体 | 路由键 | 发布 ack | returned | 消费者行为 |
|---|---|---|---|---|
| ok | demo.message | true | false | 处理成功，ACK |
| unroutable | wrong.key | true | true | 退回 312 NO_ROUTE，未进入队列 |
| retry | demo.message | true | false | 首次 NACK 并重新入队，再次投递后 ACK |
| invalid | demo.message | true | false | REJECT 且不重新入队，当前未配置死信交换机，消息丢弃 |

本例中 4 次发送有 3 条消息进入队列。`retry` 被投递两次，因此 `consume()` 总共执行 4 次。

- `ack=true` 表示 RabbitMQ 已完成这次发布的处理。没有匹配队列时也可以收到这个结果。
- 默认开启 mandatory 且退回处理正常时，结合 `returned=false` 才能判断至少有一条队列接收了消息。
- `ack=false` 表示发布未得到肯定确认，可查看原因。等待超时表示结果未知，直接重发可能产生重复消息。本示例只记录结果，不自动重发。

## 动手验证

**关闭 mandatory**。停止程序，在 IDEA 的程序实参中填入 `--spring.rabbitmq.template.mandatory=false` 再运行。观察 `unroutable` 的确认变为 `ack=true returned=false`，消费者依然收不到它。实验后移除该参数。

**暂停消费者**。在 `channel.basicAck(tag, false)` 处打断点，暂停策略选 Thread。打开 [管理界面](http://localhost:15673) 查看 `demo.queue`。即使消费者还没发 ACK，生产者也能收到发布确认。若从空队列开始，等四次发布完成且管理界面刷新后，通常可见 1 条 Unacked 和 2 条 Ready。停止 Java 进程后，未确认消息会重新入队。重启还会再发 4 条新消息。

更多细节见 [RabbitMQ 发布确认与消费确认](https://www.rabbitmq.com/docs/confirms) 和 [Spring AMQP 发布确认与退回](https://docs.spring.io/spring-amqp/reference/amqp/template.html)。
