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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 演示幂等消费、有限重试和进入死信队列。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private RabbitListenerEndpointRegistry listeners;

    // 用集合模拟订单表，插入订单本身就是业务操作。仅在当前进程内有效。
    private final Set<String> orders = ConcurrentHashMap.newKeySet();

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

        send("order-1001", "ok");
        // 业务消息 ID 相同，模拟生产者重试或网络重复发送。
        send("order-1001", "ok");
        send("order-1002", "ok");
        send("order-retry-1", "retry");
        send("order-invalid-1", "invalid");

        // --store 时不启动消费者，让消息都留在主队列里，等待 --consume。
        if (args.containsOption("store")) {
            System.out.println("只发送，不消费。请用 --consume 启动消费者。");
            return;
        }
        listeners.start();
    }

    private void send(String messageId, String body) throws Exception {
        // 每次发送都创建一个新对象，让 Spring 把确认和可能的退回关联到这次发送。
        CorrelationData data = new CorrelationData();
        System.out.printf("[生产者] 发送 messageId=%s body=%s%n", messageId, body);
        rabbit.convertAndSend(RabbitMqConfig.EXCHANGE, RabbitMqConfig.ROUTING_KEY, body, message -> {
            // 消息持久化只影响 RabbitMQ 中的消息，Java 内存里的订单不会一起保存。
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            // 幂等键必须由业务生成并在重试时保持不变，不能使用 deliveryTag。
            message.getMessageProperties().setMessageId(messageId);
            return message;
        }, data);

        // 每次发布分别等待确认，即使两次使用相同的业务 ID。
        try {
            var confirm = data.getFuture().get(5, TimeUnit.SECONDS);
            // Spring 会在确认完成前填入本次退回信息，无需额外等待回调打印。
            boolean returned = data.getReturned() != null;

            System.out.printf("[生产者] CONFIRM messageId=%s ack=%s returned=%s%n",
                    messageId, confirm.isAck(), returned);

            if (!confirm.isAck() || returned) {
                throw new IllegalStateException("消息未成功路由或发布未获确认，停止实验 messageId=" + messageId);
            }
        } catch (TimeoutException ex) {
            // 可能已经入队，直接重发会有重复风险。
            throw new IllegalStateException("等待确认超时，发布结果未知 messageId=" + messageId, ex);
        }
    }

    // 先关闭自动监听，只有 run() 执行 listeners.start() 后才开始接收消息。
    @RabbitListener(queues = RabbitMqConfig.QUEUE, ackMode = "MANUAL", autoStartup = "false")
    public void consume(String body, Message message, Channel channel) throws IOException {
        // tag 只在当前通道内标识本次投递。重投时要用新收到的 tag。
        long tag = message.getMessageProperties().getDeliveryTag();
        boolean redelivered = Boolean.TRUE.equals(message.getMessageProperties().isRedelivered());
        String messageId = message.getMessageProperties().getMessageId();
        System.out.printf("[消费者] 收到 messageId=%s body=%s tag=%d redelivered=%s%n",
                messageId, body, tag, redelivered);

        if (messageId == null || messageId.isBlank()) {
            channel.basicReject(tag, false);
            System.out.println("[消费者] 缺少业务 ID，拒绝并转入死信队列");
            return;
        }

        // 模拟写入前失败，不能提前把失败的订单记为成功。
        if ("retry".equals(body)) {
            if (!redelivered) {
                channel.basicNack(tag, false, true);
                System.out.println("[消费者] 第一次失败，重新入队");
                return;
            }
            channel.basicReject(tag, false);
            System.out.println("[消费者] 重试仍失败，REJECT，转入死信队列");
            return;
        }

        if ("invalid".equals(body)) {
            channel.basicReject(tag, false);
            System.out.println("[消费者] 永久无效，REJECT，转入死信队列");
            return;
        }

        // 本例每个 ID 只代表一次创建订单。add 原子地判断并插入，重复时返回 false。
        if (orders.add(messageId)) {
            System.out.println("[消费者] 创建订单 " + messageId);
        } else {
            System.out.println("[消费者] 跳过重复订单 " + messageId);
        }

        // 两次投递各自需要 ACK，即使第二次没有新增订单。
        channel.basicAck(tag, false);
        System.out.printf("[消费者] ACK tag=%d 当前订单数=%d%n", tag, orders.size());
    }
}
