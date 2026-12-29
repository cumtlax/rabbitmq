package com.example.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 笔记 8888 发布后，给 100 万粉丝分发 Feed。用不同耗时模拟两台机器。 */
@Component
public class RabbitMqDemo implements ApplicationRunner {

    private static final int BATCHES = 10;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private AnonymousQueue feedQueue;

    @Value("${spring.rabbitmq.listener.simple.prefetch}")
    private int prefetch;

    private final AtomicInteger fast = new AtomicInteger();
    private final AtomicInteger slow = new AtomicInteger();
    private final CountDownLatch finished = new CountDownLatch(BATCHES);

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String queue = feedQueue.getName();
        // 两个消费者都订阅成功后再发送，避免先启动的消费者提前拿走全部任务。
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (rabbit.execute(channel -> channel.consumerCount(queue)) != 2) {
            if (System.nanoTime() >= deadline) {
                throw new IllegalStateException("等待两个消费者订阅超时");
            }
            Thread.sleep(50);
        }

        System.out.printf("队列=%s  消费者=2  prefetch=%d%n", queue, prefetch);
        long start = System.nanoTime();
        for (int batch = 1; batch <= BATCHES; batch++) {
            // 默认交换机按队列名路由。每批只发一次，两个消费者竞争同一批任务。
            String task = "笔记8888 第" + batch + "批（粉丝 " + ((batch - 1) * 100000 + 1)
                    + " 到 " + (batch * 100000) + "）";
            rabbit.convertAndSend(queue, task);
        }

        // Ready 降到 0 时仍可能有未确认的投递，等消费者完成处理并发出 ACK 再统计。
        if (!finished.await(20, TimeUnit.SECONDS)) {
            throw new IllegalStateException("分发超时，未完成批次 " + finished.getCount());
        }
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        System.out.printf("分发完成  快消费者=%d 批  慢消费者=%d 批  耗时=%d ms%n",
                fast.get(), slow.get(), elapsed);
    }

    // 两个监听方法引用同一个队列 Bean。每个方法各启动一个消费者。
    @RabbitListener(queues = "#{feedQueue.name}", ackMode = "MANUAL")
    public void fastWorker(String task, Message message, Channel channel) throws Exception {
        distribute("快", 200, fast, task, message, channel);
    }

    @RabbitListener(queues = "#{feedQueue.name}", ackMode = "MANUAL")
    public void slowWorker(String task, Message message, Channel channel) throws Exception {
        distribute("慢", 800, slow, task, message, channel);
    }

    private void distribute(String worker, int millis, AtomicInteger count,
                            String task, Message message, Channel channel)
            throws InterruptedException, IOException {
        Thread.sleep(millis); // 模拟写入粉丝收件箱，实际不访问 Redis。
        channel.basicAck(message.getMessageProperties().getDeliveryTag(), false);
        count.incrementAndGet();
        System.out.printf("[%s消费者] 已完成 %s%n", worker, task);
        finished.countDown();
    }
}
