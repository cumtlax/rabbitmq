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

/** 笔记发布后延迟评估热度。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private RabbitListenerEndpointRegistry listeners;

    // 同一个评估任务在本进程只处理一次，重启后集合清空。
    private final Set<String> evaluated = ConcurrentHashMap.newKeySet();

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

        // 模拟同一个笔记发布事件重发，沿用 v1.6 的幂等实验。
        String taskId = java.util.UUID.randomUUID().toString();
        send(taskId, "8888");
        send(taskId, "8888");
        System.out.printf("任务已发布，等待队列的消息 TTL 为 %d 毫秒%n", RabbitMqConfig.DELAY_MS);

        // --store 退出后，RabbitMQ 仍会独立计时并转发过期消息。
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
            // 记录发送时刻，方便观察从发送到消费的实际耗时。
            message.getMessageProperties().setHeader("sentAt", System.currentTimeMillis());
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

    // 只监听评估队列。若监听等待队列，消息可能在 TTL 到期之前就被取走。
    @RabbitListener(queues = RabbitMqConfig.EVAL_QUEUE, ackMode = "MANUAL", autoStartup = "false")
    public void consume(String noteId, Message message, Channel channel) throws IOException {
        var properties = message.getMessageProperties();
        String id = properties.getMessageId();
        Long sentAt = properties.getHeader("sentAt");
        long tag = properties.getDeliveryTag();
        if (id == null || id.isBlank() || sentAt == null) {
            channel.basicReject(tag, false);
            System.out.println("缺少任务 ID 或发送时间，拒绝消息");
            return;
        }

        // x-first-death-reason 由 RabbitMQ 添加，expired 表示消息曾在等待队列中过期。
        Object reason = properties.getHeader("x-first-death-reason");
        System.out.printf("[评估队列] 笔记=%s 原因=%s 耗时=%dms%n",
                noteId, reason, System.currentTimeMillis() - sentAt);
        if (evaluated.add(id)) {
            // 用固定点赞数模拟此时查询到的最新数据。
            int likes = 120;
            System.out.printf("[热度评估] 笔记=%s 点赞=%d 结果=%s%n",
                    noteId, likes, likes >= 100 ? "进入推荐池" : "保持普通推荐");
        } else {
            System.out.println("[幂等] 已评估，跳过重复任务 " + id);
        }
        channel.basicAck(tag, false);
    }
}
