package com.example.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 一个可以从头看到尾的最小示例：发送一条消息，再由消费者接收并确认。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    private static final String BODY = "你好，RabbitMQ！";

    private final RabbitTemplate rabbit;
    private final RabbitAdmin admin;
    private final CountDownLatch consumed = new CountDownLatch(1);

    public RabbitMqDemo(RabbitTemplate rabbit, RabbitAdmin admin) {
        this.rabbit = rabbit;
        this.admin = admin;
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        // 清掉上次运行残留的消息，让每次实验都从一条新消息开始。
        admin.purgeQueue(RabbitMqConfig.QUEUE);

        System.out.println("1. 生产者发送消息");
        System.out.println("   exchange=" + RabbitMqConfig.EXCHANGE);
        System.out.println("   routingKey=" + RabbitMqConfig.ROUTING_KEY);
        System.out.println("   body=" + BODY);

        // 消息先发给交换机；交换机根据 routing key 找到绑定的队列。
        rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, RabbitMqConfig.ROUTING_KEY, BODY);

        System.out.println("2. 等待消费者处理……");
        if (!consumed.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("10 秒内没有收到消息，请检查 RabbitMQ 是否启动");
        }
        System.out.println("3. 消费完成，程序结束");
    }

    /**
     * Spring 启动后会持续监听 demo.queue。
     * 方法正常执行完之前，消息处于未确认状态；basicAck 表示业务处理成功。
     */
    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL")
    public void consume(String body, Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        System.out.println("   消费者收到：" + body);

        // 这里代表“业务处理成功”。真实项目中通常先完成数据库操作，再执行 basicAck。
        channel.basicAck(deliveryTag, false);
        System.out.println("   消费者确认：basicAck");
        consumed.countDown();
    }
}
