package com.example.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 启动时发三条消息，用消息内容模拟三种处理结果。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    private final RabbitTemplate rabbit;

    public RabbitMqDemo(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 每条只发送一次。重投由 RabbitMQ 完成，启动时也保留上次未处理的消息。
        for (String body : new String[]{"ok", "retry", "invalid"}) {
            System.out.println("生产者发送 " + body);
            rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, RabbitMqConfig.ROUTING_KEY, body);
        }
    }

    // 每次投递，Spring 都会调用一次 consume。MANUAL 表示由我们决定如何回复。
    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL")
    public void consume(String body, Message message, Channel channel) throws IOException {
        // tag 只在当前通道内标识本次投递。重投时要用新收到的 tag。
        long tag = message.getMessageProperties().getDeliveryTag();
        boolean redelivered = message.getMessageProperties().isRedelivered();
        System.out.printf("消费者收到 %s  tag=%d  redelivered=%s%n", body, tag, redelivered);

        if ("retry".equals(body) && !redelivered) {
            // 仅模拟首次处理失败。redelivered 是重投标志，不能用来统计重试次数。
            channel.basicNack(tag, false, true); // 只处理这一条，重新入队
            System.out.println("  NACK 暂时失败，重新入队");
            return; // 本次投递已回复，不能再对同一个 tag 发 ACK
        }

        if ("invalid".equals(body)) {
            channel.basicReject(tag, false); // 不重新入队，本示例未配置死信交换机
            System.out.println("  REJECT 无效消息，丢弃");
            return;
        }

        // ok 和重新投递的 retry 都会走到这里。先处理业务，再确认这一次投递。
        System.out.println("  处理成功 " + body);
        channel.basicAck(tag, false);
        System.out.println("  ACK 已发送确认");
    }
}
