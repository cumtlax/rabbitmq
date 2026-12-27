# RabbitMQ v1.5 · 死信队列与消息重试

本版本继续使用一个简单的生产者和消费者，增加死信交换机与死信队列。

生产者 -> 主交换机 -> 主队列 -> 消费者

消费者处理失败后：

- 暂时失败的 retry 第一次使用 NACK 重新入队
- retry 第二次仍失败，使用 REJECT 进入死信队列
- 永久无效的 invalid 直接 REJECT，进入死信队列
- 正常的 ok 使用 ACK，从主队列删除

## 运行

    docker compose up -d
    mvn -q package
    java -jar target\rabbitmq-demo-1.5.jar --store

只发送三条消息，不启动消费者。然后执行：

    java -jar target\rabbitmq-demo-1.5.jar --consume

本版本使用带 v15 后缀的 RabbitMQ 对象，避免和之前版本创建的队列参数冲突。

查看队列：

    docker compose exec rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged consumers

正常实验结束后应该看到：

    demo.v15.queue       0    0    0
    demo.v15.dead.queue  2    0    0

死信队列中的两条消息是 retry 和 invalid。

## 拓扑结构

RabbitMqConfig 声明了两个交换机和两条队列。

    demo.v15.exchange
             |
             | routingKey=demo.v15.message
             v
    demo.v15.queue
             |
             | x-dead-letter-exchange=demo.v15.dead.exchange
             | x-dead-letter-routing-key=demo.v15.dead
             v
    demo.v15.dead.exchange
             |
             | routingKey=demo.v15.dead
             v
    demo.v15.dead.queue

主队列的关键配置是 QueueBuilder.durable(QUEUE) 加上两个 x-dead-letter 参数。这表示主队列中的消息满足死信条件后，RabbitMQ 会把它重新发布到死信交换机，死信交换机再根据死信路由键把它放进死信队列。

## 消费者代码流程

RabbitMqDemo 的消费者使用 MANUAL 模式。代码明确决定每次投递的结果。

ok 消息执行 basicAck，RabbitMQ 从主队列删除它。

retry 第一次收到时，redelivered=false，代码执行 basicNack(tag, false, true)。第三个参数为 true，表示重新入队。RabbitMQ 再次投递时，redelivered 变为 true。

retry 第二次收到时，代码执行 basicReject(tag, false)。这次不再重新入队。因为主队列配置了死信交换机，消息进入死信流程。

    主队列
        -> basicReject(requeue=false)
        -> demo.v15.dead.exchange
        -> demo.v15.dead.queue

本示例用 redelivered 模拟一次重试。它只能表示消息曾经被重新投递，不能表示准确的重试次数。生产项目通常要记录尝试次数、失败原因和业务消息 ID，并设置最大重试次数。

invalid 从第一次开始就无法处理，所以直接拒绝。由于 requeue=false，它不会回到主队列，而是进入死信队列。

## 完整运行日志

只发送后会看到三次发布确认。

    [生产者] 发送 body=ok
    [生产者] CONFIRM body=ok ack=true returned=false
    [生产者] 发送 body=retry
    [生产者] CONFIRM body=retry ack=true returned=false
    [生产者] 发送 body=invalid
    [生产者] CONFIRM body=invalid ack=true returned=false

启动消费者后会看到：

    [消费者] 收到 body=ok ... redelivered=false
    [消费者] 处理成功 ok
    [消费者] ACK 已发送确认 ok

    [消费者] 收到 body=retry ... redelivered=false
    [消费者] 第一次失败，重新入队

    [消费者] 收到 body=retry ... redelivered=true
    [消费者] 重试仍失败，REJECT，转入死信队列

    [消费者] 收到 body=invalid ... redelivered=false
    [消费者] 永久无效，REJECT，转入死信队列

生产者发送 3 条消息，消费者收到 4 次。retry 被投递两次，最终进入死信队列。

## 死信和重新入队的区别

    basicNack(tag, false, true)
        暂时失败
        消息回到主队列
        之后还会再次投递

    basicReject(tag, false)
        当前消费者拒绝消息
        消息不回主队列
        主队列的 DLX 配置将它转到死信队列

死信队列不会自动修复消息。需要查看失败原因，修复问题后再决定是否重新发布。

## 本版本的边界

本版本为了保持代码简单，只用 redelivered 模拟一次重试。它没有加入延迟重试、重试计数表、死信消费者和自动恢复任务。

真实项目还需要考虑：

- 重试次数上限
- 重试间隔和退避
- 幂等消费
- 死信告警
- 死信重新发布
- 业务消息 ID
- 死信交换机不可用时的处理

当前实验的目标是先看清这条链路：

消息处理失败 -> NACK 重新入队 -> 再次投递 -> REJECT -> 死信交换机 -> 死信队列
