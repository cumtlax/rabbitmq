# RabbitMQ v1.8 · 多消费者、竞争消费与 Prefetch

博主发布笔记 8888，系统把 100 万粉丝分成 10 批，每批 10 万人。生产者发送 10 条批次消息。两个消费者监听同一条队列，快消费者每批耗时 200 ms，慢消费者每批耗时 800 ms。示例通过休眠模拟写入 Feed 收件箱，不需要 Redis。

## 在 IDEA 对比两次运行

1. 在项目目录执行 `docker compose up -d`，等 RabbitMQ 启动。
2. 使用 JDK 21 运行 `RabbitMqDemoApplication`，清空程序实参。默认 prefetch 为 1，记录最后一行分工和耗时。
3. 将程序实参设为 `--spring.rabbitmq.listener.simple.prefetch=10` 再运行一次。观察快消费者完成最后一批后，慢消费者还剩多少批。

也可以使用 Maven 打包后在终端运行。

```powershell
mvn -q package
java -jar target/rabbitmq-demo-1.8.jar
java -jar target/rabbitmq-demo-1.8.jar --spring.rabbitmq.listener.simple.prefetch=10
```

## 两个消费者如何分工

[配置类](src/main/java/com/example/rabbitmq/RabbitMqConfig.java) 每次启动创建一条名称以 demo.v18.feed. 开头的临时队列。[示例代码](src/main/java/com/example/rabbitmq/RabbitMqDemo.java) 中的 fastWorker 和 slowWorker 都引用 feedQueue.name，所以竞争同一条队列中的消息。

1. run() 等两个消费者都完成订阅，再通过默认交换机按队列名发送 10 条消息。
2. RabbitMQ 每次把一条消息交给一个可接收消息的消费者。并行处理时，完成顺序可以不同于发送顺序。
3. distribute() 模拟处理一批粉丝，再通过当前通道手动 ACK。每发出一次 ACK，消费者就可以腾出一个未确认消息名额。
4. 主线程等 10 次处理完成，输出统计并关闭连接。临时队列随之删除。程序运行时可在[管理界面](http://localhost:15673)观察 Consumers、Ready 和 Unacked。

## 为什么调大 Prefetch 反而可能变慢

[application.yml](src/main/resources/application.yml) 的 prefetch 控制每个消费者最多能持有多少条未确认消息。两个监听方法各有一个消费线程。调大预取值并不会创建更多处理线程。

| 本地一次实测 | 快消费者 | 慢消费者 | 从开始发送到最后一次处理完成 |
|---|---:|---:|---:|
| prefetch=1 | 8 批 | 2 批 | 1730 ms |
| prefetch=10 | 5 批 | 5 批 | 4057 ms |

预取为 1 时，慢消费者处理第一批的 800 ms 内，快消费者可以多次完成处理并取得新任务。预取为 10 时，慢消费者可能提前收到 5 批，依次处理约需 4 秒。快消费者无法直接拿走已经投递给慢消费者的任务，所以即使 Ready 为 0，仍可能有未完成的工作。

这里的分配比例和耗时受调度影响。网络延迟较高、处理速度接近时，适当增大预取也可能提高吞吐量。可以尝试把两个消费者都改成 200 ms，再做对比。

## 实验范围

为方便直接比较，这一版每次启动都在同一进程内完成发送和消费，不使用 --store 或 --consume。不要启动两个实例模拟同一队列的竞争，每个实例会创建自己的队列。统计按完成次数计算，异常重投时可能重复计数。真实分发需要按笔记及批次保证幂等。

之前的实验可从 [v1.6 幂等消费](https://github.com/cumtlax/rabbitmq/tree/v1.6) 和 [v1.7 TTL 延迟评估](https://github.com/cumtlax/rabbitmq/tree/v1.7) 查看。
