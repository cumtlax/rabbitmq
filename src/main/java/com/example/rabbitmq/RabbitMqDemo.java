package com.example.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 对比生产者收到的发布结果和消费者对每次投递的处理结果。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    private final RabbitTemplate rabbit;

    public RabbitMqDemo(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        // 只注册一次。Spring 收到 basic.return 时会自动调用这里，打印被退回的原消息。
        rabbit.setReturnsCallback(returned -> {
            String body = new String(returned.getMessage().getBody(), StandardCharsets.UTF_8);
            System.out.printf("[生产者] RETURN body=%s key=%s 原因=%d %s%n",
                    body, returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText());
        });

        send(RabbitMqConfig.ROUTING_KEY, "ok");
        send("wrong.key", "unroutable"); // 交换机存在，但没有队列绑定这个键

        // 沿用 v1.2 的实验。即使消费者重投或拒绝，生产者也能收到发布 ACK。
        send(RabbitMqConfig.ROUTING_KEY, "retry");
        send(RabbitMqConfig.ROUTING_KEY, "invalid");
    }

    private void send(String routingKey, String body) throws Exception {
        // 每次发送都创建一个新对象，让 Spring 把确认和可能的退回关联到这次发送。
        CorrelationData data = new CorrelationData();
        System.out.printf("[生产者] 发送 body=%s key=%s%n", body, routingKey);
        rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, routingKey, body, data);

        // 逐条等待便于观察。这里只等发布确认，消费者可以同时处理消息。
        try {
            var confirm = data.getFuture().get(5, TimeUnit.SECONDS);
            // Spring 会在确认完成前填入本次退回信息，无需额外等待回调打印。
            boolean returned = data.getReturned() != null;
            System.out.printf("[生产者] CONFIRM body=%s ack=%s returned=%s%n",
                    body, confirm.isAck(), returned);
            if (!confirm.isAck()) {
                System.out.println("[生产者] 发布失败，原因=" + confirm.getReason());
            }
        } catch (TimeoutException ex) {
            // 可能已经入队，直接重发会有重复风险。
            System.out.println("[生产者] 等待确认超时，发布结果未知 body=" + body);
        }
    }

    // 每次投递，Spring 都会调用一次 consume。MANUAL 表示由我们决定如何回复。
    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL")
    public void consume(String body, Message message, Channel channel) throws IOException {
        // tag 只在当前通道内标识本次投递。重投时要用新收到的 tag。
        long tag = message.getMessageProperties().getDeliveryTag();
        boolean redelivered = message.getMessageProperties().isRedelivered();
        System.out.printf("[消费者] 收到 body=%s tag=%d redelivered=%s%n", body, tag, redelivered);

        if ("retry".equals(body) && !redelivered) {
            // 仅模拟首次处理失败。redelivered 是重投标志，不能用来统计重试次数。
            channel.basicNack(tag, false, true); // 只处理这一条，重新入队
            System.out.println("[消费者] NACK 暂时失败，重新入队 " + body);
            return; // 本次投递已回复，不能再对同一个 tag 发 ACK
        }

        if ("invalid".equals(body)) {
            channel.basicReject(tag, false); // 不重新入队，本示例未配置死信交换机
            System.out.println("[消费者] REJECT 无效消息，丢弃 " + body);
            return;
        }

        // ok 和重新投递的 retry 都会走到这里。先处理业务，再确认这一次投递。
        System.out.println("[消费者] 处理成功 " + body);
        channel.basicAck(tag, false);
        System.out.println("[消费者] ACK 已发送确认 " + body);
    }
}
