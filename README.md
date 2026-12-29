# RabbitMQ v1.9 · 同一组事件，四种交换机怎么分发？

博主发布旅行笔记，Feed 和通知服务都要收到。博主只是更新笔记时，Feed 需要更新，粉丝无需再次收到发布通知。如何让交换机做出这个选择？

## 运行

在项目目录执行 `docker compose up -d`。等待 RabbitMQ 就绪，在 IDEA 使用 JDK 21 运行 `RabbitMqDemoApplication`，无需参数。也可用 Maven 打包运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.9.jar
```

[生产者](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 向四个交换机分别发布下面四条模拟事件，共发布 16 次。每个交换机绑定两条独立的临时队列。输出按队列分组，来自 RabbitMQ 的实际接收结果。

| 事件 | 路由键 | category | visibility |
|---|---|---|---|
| A 发布旅行笔记 | note.published | travel | public |
| B 更新美食笔记 | note.updated | food | public |
| C 私密旅行笔记审核通过 | note.review.passed | travel | private |
| D 关注用户 | user.followed | other | private |

## 先预测，再对照控制台

| 交换机 | 队列用途 | 绑定规则 | 实测收到 |
|---|---|---|---|
| Direct | Feed | note.published 或 note.updated | A、B |
| Direct | 通知 | note.published | A |
| Fanout | 审计 | 全部广播 | A、B、C、D |
| Fanout | 统计 | 全部广播 | A、B、C、D |
| Topic | 搜索 | note.* | A、B |
| Topic | 历史 | note.# | A、B、C |
| Headers | 推荐 | travel 和 public 都满足 | A |
| Headers | 候选 | travel 或 public 至少满足一个 | A、B、C |

1. **Direct** 按路由键精确匹配。A 在这个交换机只发布一次，两个绑定都匹配，两条队列各有一份。B 只进入 Feed。
2. **Fanout** 忽略路由键，D 也会进入审计、统计两条队列。
3. **Topic** 按点号分段。星号匹配恰好一段，井号匹配零段或多段。C 在 note 后有 review 和 passed 两段，所以只有历史队列匹配。
4. **Headers** 比较消息头。C 满足 travel，未满足 public，所以只进入候选。这里仅展示路由，进入候选队列不代表有权公开展示私密内容。

## 对照代码

先读 [RabbitMqConfig.routes()](src/main/java/com/example/rabbitmq/RabbitMqConfig.java)，看八条队列各自绑定了什么。再读 RabbitMqDemo 的 publishEvents()、send() 和 show()，跟踪一组消息从发布到读取的过程。

程序等每组发布确认完成后，主动读取两条队列，读完自动退出。实验允许无匹配消息被丢弃，mandatory 设为 false。发布 ACK 本身不能证明进入队列。想在[管理页面](http://localhost:15673)查看绑定，可在 show() 中打断点。程序退出后临时队列会自动删除。

[v1.8](https://github.com/cumtlax/rabbitmq/tree/v1.8) 中两个消费者竞争同一条队列，每次投递分给其中一个。本节的不同服务各有一条队列，同一条消息可以同时匹配多条队列。

## 动手练习

只把 C 的 visibility 从 private 改为 public。预测哪些结果会变化，再运行。推荐队列会新增 C，候选队列仍然只有一份 C，其他三组结果保持一致。
