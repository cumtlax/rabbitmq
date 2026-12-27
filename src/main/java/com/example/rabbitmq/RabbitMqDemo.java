package com.example.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 同一个持久化队列，发送两条持久化标志不同的消息。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    private final RabbitTemplate rabbit;
    private final RabbitListenerEndpointRegistry listeners;

    public RabbitMqDemo(RabbitTemplate rabbit, RabbitListenerEndpointRegistry listeners) {
        this.rabbit = rabbit;
        this.listeners = listeners;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (args.containsOption("store") && args.containsOption("consume")) {
            throw new IllegalArgumentException("--store 和 --consume 请分两次运行");
        }
        if (args.containsOption("consume")) {
            System.out.println("只消费已有消息，本次不发送新消息");
            listeners.start();
            return;
        }

        // 只注册一次。Spring 收到 basic.return 时会自动调用这里，打印被退回的原消息。
        rabbit.setReturnsCallback(returned -> {
            String body = new String(returned.getMessage().getBody(), StandardCharsets.UTF_8);
            System.out.printf("[生产者] RETURN body=%s key=%s 原因=%d %s%n",
                    body, returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText());
        });

        send("A", MessageDeliveryMode.PERSISTENT);
        send("B", MessageDeliveryMode.NON_PERSISTENT);

        // --store 时不启动消费者，让两条消息都留在队列里，等待 RabbitMQ 重启。
        if (args.containsOption("store")) {
            System.out.println("只发送，不消费。请重启 RabbitMQ，再用 --consume 运行。");
            return;
        }
        listeners.start();
    }

    private void send(String body, MessageDeliveryMode mode) throws Exception {
        // 每次发送都创建一个新对象，让 Spring 把确认和可能的退回关联到这次发送。
        CorrelationData data = new CorrelationData();
        System.out.printf("[生产者] 发送 body=%s deliveryMode=%s%n", body, mode);
        rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, RabbitMqConfig.ROUTING_KEY, body, message -> {
            // 转换成消息后、发给 RabbitMQ 前，显式设置这条消息的持久化标志。
            message.getMessageProperties().setDeliveryMode(mode);
            return message;
        }, data);

        // 等待发布确认，确保重启前已经拿到两次发布的结果。
        try {
            var confirm = data.getFuture().get(5, TimeUnit.SECONDS);
            // Spring 会在确认完成前填入本次退回信息，无需额外等待回调打印。
            boolean returned = data.getReturned() != null;
            System.out.printf("[生产者] CONFIRM body=%s ack=%s returned=%s%n",
                    body, confirm.isAck(), returned);
            if (!confirm.isAck() || returned) {
                throw new IllegalStateException("消息未成功路由或发布未获确认，停止实验 body=" + body);
            }
        } catch (TimeoutException ex) {
            // 可能已经入队，直接重发会有重复风险。
            throw new IllegalStateException("等待确认超时，发布结果未知 body=" + body, ex);
        }
    }

    // 先关闭自动监听，只有 run() 执行 listeners.start() 后才开始接收消息。
    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL", autoStartup = "false")
    public void consume(String body, Message message, Channel channel) throws IOException {
        // tag 只在当前通道内标识本次投递。重投时要用新收到的 tag。
        long tag = message.getMessageProperties().getDeliveryTag();
        boolean redelivered = message.getMessageProperties().isRedelivered();
        System.out.printf("[消费者] 收到 body=%s deliveryMode=%s tag=%d redelivered=%s%n",
                body, message.getMessageProperties().getReceivedDeliveryMode(), tag, redelivered);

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

        // 即使是持久化消息，RabbitMQ 收到消费 ACK 后也会将它移出队列。
        System.out.println("[消费者] 处理成功 " + body);
        channel.basicAck(tag, false);
        System.out.println("[消费者] ACK 已发送确认 " + body);
    }
}
