# RabbitMQ v2.0 · 发布笔记、Outbox 本地消息表与最终一致性

博主发布《新疆旅游攻略》，系统要给一位关注者生成站内通知。数据库和 RabbitMQ 之间可能断线，消息也可能重复。这个实验观察一篇笔记怎样经过三轮投递，最终只新增一条通知。

## 直接运行

在项目目录执行 `docker compose up -d`，等 RabbitMQ 就绪。用 JDK 21 在 IDEA 刷新 Maven，运行 `RabbitMqDemoApplication`，不填参数。也可以在命令行运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-2.0.jar
```

程序每轮扫描结束后等 3 秒再扫描，观察约 10 秒。看到“幂等”后可停止。H2 文件库在项目目录 data 下，重启保留数据，请在同一工作目录一次运行一个实例。每次默认启动创建一篇新笔记，使用新的 ID。

## 跟踪同一个 ID

| 时刻 | 发生了什么 | outbox_task | 本篇笔记的通知数 |
|---|---|---|---|
| 发布 | 笔记与待发任务一起提交 | PENDING | 0 |
| 第一轮 | 故意发往 wrong.key，收到 NO_ROUTE | PENDING | 0 |
| 第二轮 | 路由正确，模拟程序在更新任务前中断，消费者写入通知 | PENDING | 1 |
| 第三轮 | 再次发送，更新任务，消费者通过唯一键识别重复 | SENT | 1 |

表中假设每轮消费及时完成。投递器和消费者并行运行，日志可能交错。第二轮用跳过状态更新模拟中断。生产者收到发布 ACK 并检查无退回后才写 SENT。它只表示消息成功投递，通知结果需要查看 notification 表。

## 两个额外实验

- 在 IDEA 程序实参中填 `--rollback`。插入笔记后故意抛出异常，启动失败是预期结果。事务回滚，笔记和任务都不会新增。
- 填 `--pause` 启动，看到事务提交后停止进程。将参数替换为 `--resume` 再启动。程序不会创建新笔记，会扫描并投递之前的 PENDING 任务。对照两次日志中的 ID，确认是同一篇笔记。恢复旧任务时不再模拟两次故障。

## 阅读顺序

1. [表结构](src/main/resources/schema.sql) 包含笔记、待发送任务和通知。每篇笔记只有一次发布事件、一个接收者，所以三张表可以共用一个 ID。
2. [NoteService](src/main/java/com/example/rabbitmq/NoteService.java) 的 publish 方法用 Spring 事务和 MyBatis-Plus 同时插入笔记和任务。notifyFollower 在另一个事务里保存通知。
3. [RabbitMqDemo](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 中 run 创建笔记，dispatch 定期找出 PENDING 任务，publish 等待确认并检查退回，consume 在通知事务提交后发送消费 ACK。重复插入的事务回滚后，消费者确认该次重复投递。
4. [RabbitMqConfig](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 将 note.published 路由到 demo.v20.notify。其他消费异常会拒绝消息并转入 demo.v20.dead。可在[管理界面](http://localhost:15673)查看。

## 可靠性边界

任务表允许重试，通知主键防止重复插入。要让通知最终生成，需要投递器持续运行、服务恢复并处理死信。此示例对发布失败固定间隔重试，消费失败进入死信后需人工排查。多实例投递还需要任务抢占或租约，多位粉丝需要按事件 ID 和接收者 ID 联合去重。

[上一节 v1.9](https://github.com/cumtlax/rabbitmq/tree/v1.9) 对比了四种交换机。本节复用了发布确认、持久化、手动 ACK、死信与幂等消费。
