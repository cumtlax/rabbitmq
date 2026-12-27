# RabbitMQ 最小完整示例

本项目只演示一条链路：

生产者 -> 交换机 -> 绑定规则 -> 队列 -> 消费者 -> basicAck确认

核心文件：

- RabbitMqDemoApplication：Spring Boot入口
- RabbitMqConfig：声明交换机、队列和绑定
- RabbitMqDemo：发送、接收和确认消息

## 运行

先启动 RabbitMQ：

    cd D:\lax\hm\rabbitmq
    docker compose up -d

然后在 IDEA 中运行 RabbitMqDemoApplication，或者执行：

    mvn -q package
    java -jar target\rabbitmq-demo-1.0.0.jar

正常输出会包含：

    1. 生产者发送消息
       exchange=demo.exchange
       routingKey=demo.message
       body=你好，RabbitMQ！
    2. 等待消费者处理……
       消费者收到：你好，RabbitMQ！
       消费者确认：basicAck
    3. 消费完成，程序结束

## 完整流程

RabbitMqConfig 创建一个 direct 交换机 demo.exchange、一条队列 demo.queue 和一条绑定。
绑定的路由键是 demo.message，所以发送到 demo.exchange 且路由键为 demo.message 的消息会进入 demo.queue。

RabbitMqDemo 使用 RabbitTemplate 发送消息：

    rabbit.convertAndSend("demo.exchange", "demo.message", "你好，RabbitMQ！");

RabbitMqDemo 使用 @RabbitListener 监听 demo.queue。收到消息后，basicAck 表示业务处理成功，RabbitMQ 才会删除这条消息。

生产者和消费者在同一个 Java 进程中只是为了学习方便；真实项目中它们通常是两个服务，消息流程相同。

管理界面：http://localhost:15673，用户名和密码都是 guest。
