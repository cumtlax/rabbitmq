# RabbitMQ v1.2 · 消费者确认与重新投递

先看 [RabbitMqDemo.java](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 里的两个方法。启动时 `run()` 发送三条消息，每次 RabbitMQ 投递消息时，Spring 调用一次 `consume()`。

## 运行

在项目目录执行 `docker compose up -d`，等 RabbitMQ 启动后，在 IDEA 用 JDK 21 运行 `RabbitMqDemoApplication`，无需参数。也可以用 Maven 打包运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.2.jar
```

程序会一直监听，结束实验时点 IDEA 停止按钮或按 Ctrl+C。启动时会保留队列里的旧消息，并再发送三条。为方便观察，请只运行一个实例。

## 为什么发送三条，消费四次？

[配置类](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 将队列 `demo.queue` 绑定到直连交换机 `demo.exchange`，绑定键是 `demo.message`。三条消息都用这个路由键。消费者根据消息内容模拟不同的处理结果。

| 消息 | 首次投递 | 再次投递 |
|---|---|---|
| ok | 处理成功，ACK | — |
| retry | 暂时失败，NACK 并重新入队 | 处理成功，ACK |
| invalid | 拒绝且不重新入队，当前未配置死信交换机，消息被丢弃 | — |

观察两行 `消费者收到 retry`。第一次的 `redelivered=false` 触发模拟失败，第二次变为 `true`，跳过失败分支。两次投递分别使用当次的 `tag` 回复。这个编号仅在当前通道内有效，重连后可能再次从 1 开始。

`basicNack(tag, false, true)` 的第二个参数表示只否定当前投递，第三个参数表示重新入队。调用后立即 `return`，避免在同一次调用里再发 ACK。重投标志只能说明消息曾经投递过，不能统计重试次数或证明上次业务已成功。

## 在 ACK 前停一下

1. 打开 [管理界面](http://localhost:15673)，进入 Queues and Streams，点开 `demo.queue`。首次运行后才会有这条队列。
2. 在 `channel.basicAck(tag, false)` 这一行打断点，断点暂停策略选 Thread，启动 Debug。此时打印了处理成功，ACK 还没发出。
3. 从空队列开始，等管理界面刷新。当前 `prefetch=1`，所以通常能看到 1 条 Unacked 和 2 条 Ready。继续执行可观察正常确认。
4. 想观察断线重投，可以再跑一次，在同一断点直接停止 Java 进程，保持 RabbitMQ 运行。RabbitMQ 检测到连接关闭后，未确认的消息会回到队列。此时应有 3 条 Ready 和 0 条 Unacked。
5. 取消断点再启动。注意区分上次的 `ok`（重投标志为 true）和本次新发的 `ok`（首次投递为 false）。如果上一次已经写入业务数据，重投时要避免重复写入。
