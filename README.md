# RabbitMQ v1.7 · TTL 与延迟消息

张三发布笔记 8888。平台希望 30 分钟后查看它的热度，决定是否扩大推荐。本实验把等待时间缩短到 **5 秒**，用固定的 120 个赞模拟查询结果。为复习幂等消费，同一个评估任务会发布两次。

## 直接运行

在项目目录执行 `docker compose up -d`，等待 RabbitMQ 就绪。用 JDK 21 在 IDEA 运行 `RabbitMqDemoApplication`，清空程序实参。也可以使用 Maven 打包运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.7.jar
```

先看到两次发布确认。约 5 秒后，两条消息的原因均为 `expired`。第一条触发热度评估，第二条被识别为重复任务。程序保持监听，观察完点停止或按 Ctrl+C。

## 消息经过哪里

```text
生产者发布笔记 8888
  ↓ note.published
demo.v17.delay.exchange
  ↓
demo.v17.delay.queue        没有消费者，每条消息入队后等待 5000 毫秒
  ↓ 过期后由 RabbitMQ 重新发布，使用 note.evaluate
demo.v17.evaluate.exchange
  ↓
demo.v17.evaluate.queue     消费者只监听这里
  ↓
按任务 ID 去重 → 模拟热度评估 → 手动 ACK
```

[配置类](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 在等待队列上设置三个参数。

| 参数 | 作用 |
|---|---|
| x-message-ttl | 队列里每条消息的有效期，单位为毫秒。队列本身不会在 5 秒后消失 |
| x-dead-letter-exchange | 指定过期消息的目标交换机 |
| x-dead-letter-routing-key | 指定转发时的路由键，匹配评估队列的绑定 |

[收发代码](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 在 run() 生成任务 ID，send() 写入消息 ID 和发送时间，consume() 读取 RabbitMQ 添加的 x-first-death-reason。v1.5 中的拒绝和本次的过期都能触发死信转发。本次的过期代表可以开始评估。

## 分步观察

先停止其他 v1.7 实例。从空队列开始，在 IDEA 程序实参中填入 `--store` 运行一次。Java 进程发送完就退出。打开[管理界面](http://localhost:15673)，查看两条队列的 Ready 数量。也可以在终端查询。

```powershell
docker compose exec rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged consumers
```

| 时点 | delay.queue | evaluate.queue |
|---|---:|---:|
| 刚发送完 | 2 | 0 |
| 两条消息都过期，Java 仍未启动 | 0 | 2 |
| 换成 --consume 运行，消费确认完成 | 0 | 0 |

日志耗时包含消息传输、排队以及等待消费者上线的时间。若等一分钟才启动消费者，耗时就可能超过一分钟。发布确认只覆盖首次发布，不能证明后续死信转发和评估已成功。

## 动手练习

把模拟点赞数改为 80，重新运行，观察推荐结果和去重次数。再思考把监听器改到等待队列后，为什么消息可能在过期前就被取走。

每轮运行生成新的任务 ID，两次发布沿用同一 ID。去重记录仅在当前 Java 进程内有效。示例没有接入真实的笔记数据库或推荐服务。

## 课程进度

[基础收发](https://github.com/cumtlax/rabbitmq/tree/v1.1) → [消费确认](https://github.com/cumtlax/rabbitmq/tree/v1.2) → [发布确认](https://github.com/cumtlax/rabbitmq/tree/v1.3) → [持久化](https://github.com/cumtlax/rabbitmq/tree/v1.4) → [死信与重试](https://github.com/cumtlax/rabbitmq/tree/v1.5) → [幂等消费](https://github.com/cumtlax/rabbitmq/tree/v1.6) → **v1.7 延迟评估**。下一节用粉丝 Feed 分发学习多消费者和 Prefetch。
